package org.openl.rules.types.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.PropertiesHelper;
import org.openl.rules.table.properties.model.Role;
import org.openl.types.IOpenMethod;

/**
 * The versions of a table overloaded by business properties, prepared for choosing one by a runtime context.
 *
 * <p>The versions are kept by their priority, the highest first, each with the values it gives to the compared
 * properties. A property no version gives a value to is not compared at all. So a choice reads the context once
 * and stops at the first group of versions of one priority that has a fitting version.
 *
 * <p>The chosen version is the one the versions compared one by one give: the fitting versions of the highest
 * priority, and among them the ones whose values are nested into the values of the others.
 *
 * @author Yury Molchan
 */
@NullMarked
final class DispatchedVersions {

    private final IOpenMethod[] methods;
    /** The place of a version among the priorities: versions the priority rules do not tell apart share it. */
    private final int[] priorities;
    /** Every version, in the order of the priorities. */
    private final int[] all;
    /** The checks of the properties at least one version gives a value to. */
    private final DispatchPlan.Check[] checks;
    /** The value each version gives to the property of each check. */
    private final @Nullable Object[][] values;
    /** The classes of the values the versions give to the property of each check. */
    private final Class<?>[][] types;
    /**
     * For a check of codes: the versions that take a code, by the code, each list in the order of the versions.
     * A check that is compared in another way, or whose lists would be too long, has none.
     */
    private final @Nullable Map<String, int[]>[] byCode;
    /** For a check of codes: the versions that take every code, which are the ones that give no code. */
    private final int[] @Nullable [] anyCode;

    DispatchedVersions(List<IOpenMethod> candidates, DispatchPlan plan) {
        var count = candidates.size();
        var properties = candidates.stream()
            .map(PropertiesHelper::getTableProperties)
            .toArray(ITableProperties[]::new);
        var order = new Integer[count];
        Arrays.setAll(order, i -> i);
        Arrays.sort(order, (first, second) -> plan.comparePriority(properties[first], properties[second]));

        this.methods = new IOpenMethod[count];
        this.priorities = new int[count];
        this.all = new int[count];
        for (var i = 0; i < count; i++) {
            methods[i] = candidates.get(order[i]);
            all[i] = i;
            var same = i > 0 && plan.comparePriority(properties[order[i - 1]], properties[order[i]]) == 0;
            priorities[i] = same ? priorities[i - 1] : i;
        }

        this.checks = plan.checks()
            .stream()
            .filter(check -> Arrays.stream(properties)
                .anyMatch(version -> version.getPropertyValue(check.property()) != null))
            .toArray(DispatchPlan.Check[]::new);
        this.values = new Object[count][checks.length];
        this.types = new Class<?>[checks.length][];
        for (var c = 0; c < checks.length; c++) {
            for (var i = 0; i < count; i++) {
                values[i][c] = properties[order[i]].getPropertyValue(checks[c].property());
            }
            types[c] = typesOf(c);
        }
        this.byCode = newIndexes(checks.length);
        this.anyCode = new int[checks.length][];
        if (count >= INDEXED) {
            for (var c = 0; c < checks.length; c++) {
                index(c);
            }
        }
    }

    /** The classes of the values the versions give to the property of a check. */
    private Class<?>[] typesOf(int check) {
        var classes = new LinkedHashSet<Class<?>>();
        for (var version : values) {
            for (var element : given(version[check])) {
                classes.add(element == null ? Void.class : element.getClass());
            }
        }
        return classes.toArray(Class<?>[]::new);
    }

    /** The values a version gives to a property: the elements of its list, its only value, or none. */
    private static @Nullable Object[] given(@Nullable Object value) {
        if (value instanceof Object[] list) {
            return list;
        }
        return value == null ? NONE : new Object[]{value};
    }

    private static final Object[] NONE = {};

    /** The least number of versions that are worth an index: fewer are compared one by one as fast. */
    private static final int INDEXED = 16;

    @SuppressWarnings("unchecked")
    private static @Nullable Map<String, int[]>[] newIndexes(int checks) {
        return new Map[checks];
    }

    /**
     * Lists the versions by the codes they give to the property of a check, when the property holds codes: texts
     * or constants of an enum. A version that gives no code is in the list of every code.
     */
    private void index(int check) {
        var role = checks[check].role();
        var codes = types[check].length > 0 && Arrays.stream(types[check]).allMatch(DispatchedVersions::isCode);
        if (role != Role.IN && role != Role.IS || !codes) {
            return;
        }
        var listed = new HashMap<String, List<Integer>>();
        var any = new ArrayList<Integer>();
        var places = 0;
        for (var i = 0; i < methods.length; i++) {
            var given = given(values[i][check]);
            if (given.length == 0) {
                any.add(i);
            }
            for (var code : given) {
                var versions = listed.computeIfAbsent(code(code), key -> new ArrayList<>());
                if (versions.isEmpty() || versions.getLast() != i) {
                    versions.add(i);
                    places++;
                }
            }
        }
        if (places + listed.size() * any.size() > 8 * methods.length) {
            return;
        }
        var index = HashMap.<String, int[]>newHashMap(listed.size());
        listed.forEach((code, versions) -> index.put(code,
            Stream.concat(versions.stream(), any.stream()).mapToInt(Integer::intValue).sorted().toArray()));
        byCode[check] = index;
        anyCode[check] = any.stream().mapToInt(Integer::intValue).toArray();
    }

    private static boolean isCode(Class<?> type) {
        return type == String.class || Enum.class.isAssignableFrom(type);
    }

    private static String code(Object value) {
        return value instanceof Enum<?> constant ? constant.name() : (String) value;
    }

    /**
     * Chooses the versions for a context.
     *
     * @return the chosen version alone; no version when none fits; several when the context does not tell them apart
     * @throws IllegalArgumentException when a value of the context is not of the type of the property it is
     *                                  compared with
     */
    List<IOpenMethod> select(IRulesRuntimeContext context) {
        var expected = new Object[checks.length];
        // A value of the type of the property is compared with no surprise, so the versions of a lower priority
        // need no look. Any other value is compared with every version, to be reported as it always was.
        var plain = true;
        for (var c = 0; c < checks.length; c++) {
            var value = context.getValue(checks[c].attribute());
            expected[c] = value;
            plain = plain && (value == null || isOfTypes(value, types[c]));
        }

        // The versions that take the code of the context are the only ones that may fit; the shortest list of
        // them is looked through.
        return choose(plain ? narrowed(expected) : all, plain, expected);
    }

    /** The versions that take the codes of the context: the shortest list of them, or every version. */
    private int[] narrowed(@Nullable Object[] expected) {
        var narrowed = all;
        for (var c = 0; c < checks.length; c++) {
            var index = byCode[c];
            if (index != null && expected[c] != null) {
                var taking = index.getOrDefault(code(expected[c]), anyCode[c]);
                if (taking.length < narrowed.length) {
                    narrowed = taking;
                }
            }
        }
        return narrowed;
    }

    /**
     * Chooses among the looked versions, which go in the order of the priorities.
     *
     * @param plain whether the versions of a lower priority than a fitting one need no look
     */
    private List<IOpenMethod> choose(int[] looked, boolean plain, @Nullable Object[] expected) {
        var first = -1;
        int[] fitting = null;
        var size = 0;
        for (var i : looked) {
            var lower = first >= 0 && priorities[i] != priorities[first];
            if (lower && plain) {
                break;
            }
            if (fits(i, expected) && !lower) {
                if (first < 0) {
                    first = i;
                    size = 1;
                } else {
                    fitting = grown(fitting, size, first);
                    fitting[size++] = i;
                }
            }
        }
        if (first < 0) {
            return List.of();
        }
        if (fitting == null) {
            return List.of(methods[first]);
        }
        return mostSpecific(fitting, size, expected);
    }

    /** The fitting versions with a place for one more; a new list starts with the first fitting version. */
    private int[] grown(int @Nullable [] fitting, int size, int first) {
        if (fitting == null) {
            var started = new int[Math.min(methods.length, 8)];
            started[0] = first;
            return started;
        }
        return size == fitting.length ? Arrays.copyOf(fitting, Math.min(methods.length, size * 2)) : fitting;
    }

    private boolean fits(int version, @Nullable Object[] expected) {
        var given = values[version];
        for (var c = 0; c < checks.length; c++) {
            if (!checks[c].fits(given[c], expected[c])) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the value compares with the values of the classes without a {@link ClassCastException}: it is of
     * their class, or one of the two is a code and the other one a constant of an enum.
     */
    private static boolean isOfTypes(Object value, Class<?>[] classes) {
        var type = value.getClass();
        for (var given : classes) {
            var sameType = given == type && value instanceof Comparable<?>;
            var codeAndConstant = given == String.class && value instanceof Enum<?>
                    || Enum.class.isAssignableFrom(given) && type == String.class;
            if (!sameType && !codeAndConstant) {
                return false;
            }
        }
        return true;
    }

    /**
     * Leaves the versions whose values are nested into the values of the other fitting versions: a version more
     * specific than all the kept ones replaces them, a version less specific than all of them is dropped, any
     * other version is kept beside them.
     */
    private List<IOpenMethod> mostSpecific(int[] fitting, int size, @Nullable Object[] expected) {
        var kept = new int[size];
        var keptSize = 0;
        for (var f = 0; f < size; f++) {
            var candidate = fitting[f];
            var higher = 0;
            var lower = 0;
            for (var k = 0; k < keptSize; k++) {
                var nesting = compareNesting(candidate, kept[k], expected);
                if (nesting < 0) {
                    higher++;
                } else if (nesting > 0) {
                    lower++;
                }
            }
            if (keptSize == 0 || higher == keptSize) {
                keptSize = 0;
                kept[keptSize++] = candidate;
            } else if (lower != keptSize) {
                kept[keptSize++] = candidate;
            }
        }
        var chosen = new ArrayList<IOpenMethod>(keptSize);
        for (var k = 0; k < keptSize; k++) {
            chosen.add(methods[kept[k]]);
        }
        return chosen;
    }

    /** See {@link DispatchPlan#compareNesting}; only the properties the context gives a value to are compared. */
    private int compareNesting(int first, int second, @Nullable Object[] expected) {
        var nested = false;
        var contains = false;
        for (var c = 0; c < checks.length; c++) {
            if (expected[c] != null) {
                switch (checks[c].intersection(values[first][c], values[second][c])) {
                    case NESTED -> nested = true;
                    case CONTAINS -> contains = true;
                    case NO_INTERSECTION, PARTLY_INTERSECTS -> {
                        return 0;
                    }
                    default -> {
                        // an equal or unknown intersection does not affect the order
                    }
                }
            }
        }
        if (nested == contains) {
            return 0;
        }
        return nested ? -1 : 1;
    }
}
