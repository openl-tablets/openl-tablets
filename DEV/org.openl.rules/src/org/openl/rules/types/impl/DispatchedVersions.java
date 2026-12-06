package org.openl.rules.types.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.PropertiesHelper;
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
    /** The checks of the properties at least one version gives a value to. */
    private final DispatchPlan.Check[] checks;
    /** The value each version gives to the property of each check. */
    private final @Nullable Object[][] values;
    /** The classes of the values the versions give to the property of each check. */
    private final Class<?>[][] types;

    DispatchedVersions(List<IOpenMethod> candidates, DispatchPlan plan) {
        var count = candidates.size();
        var properties = new ITableProperties[count];
        for (var i = 0; i < count; i++) {
            properties[i] = PropertiesHelper.getTableProperties(candidates.get(i));
        }
        var order = new Integer[count];
        Arrays.setAll(order, i -> i);
        Arrays.sort(order, (first, second) -> plan.comparePriority(properties[first], properties[second]));

        this.methods = new IOpenMethod[count];
        this.priorities = new int[count];
        for (var i = 0; i < count; i++) {
            methods[i] = candidates.get(order[i]);
            priorities[i] = i > 0 && plan.comparePriority(properties[order[i - 1]], properties[order[i]]) == 0
                    ? priorities[i - 1]
                    : i;
        }

        var used = new ArrayList<DispatchPlan.Check>();
        for (var check : plan.checks()) {
            if (Arrays.stream(properties).anyMatch(version -> version.getPropertyValue(check.property()) != null)) {
                used.add(check);
            }
        }
        this.checks = used.toArray(DispatchPlan.Check[]::new);
        this.values = new Object[count][checks.length];
        this.types = new Class<?>[checks.length][];
        for (var c = 0; c < checks.length; c++) {
            var classes = new LinkedHashSet<Class<?>>();
            for (var i = 0; i < count; i++) {
                var value = properties[order[i]].getPropertyValue(checks[c].property());
                values[i][c] = value;
                if (value instanceof Object[] list) {
                    Arrays.stream(list).forEach(element -> classes.add(element == null ? Void.class : element.getClass()));
                } else if (value != null) {
                    classes.add(value.getClass());
                }
            }
            types[c] = classes.toArray(Class<?>[]::new);
        }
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

        var first = -1;
        int[] fitting = null;
        var size = 0;
        for (var i = 0; i < methods.length; i++) {
            var lower = first >= 0 && priorities[i] != priorities[first];
            if (lower && plain) {
                break;
            }
            if (fits(i, expected) && !lower) {
                if (first < 0) {
                    first = i;
                } else {
                    if (fitting == null) {
                        fitting = new int[Math.min(methods.length, 8)];
                        fitting[size++] = first;
                    } else if (size == fitting.length) {
                        fitting = Arrays.copyOf(fitting, Math.min(methods.length, size * 2));
                    }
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
                    // an equal or unknown intersection does not affect the order
                    default -> { }
                }
            }
        }
        return nested == contains ? 0 : nested ? -1 : 1;
    }
}
