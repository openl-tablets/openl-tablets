package org.openl.rules.types.impl;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.expressions.sequence.IntersectedPropertiesPriorityRule;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PriorityRule;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.Role;
import org.openl.rules.table.properties.model.Status;

/**
 * How the tables overloaded by business properties are told apart, as a model of the business properties declares.
 *
 * <p>The plan holds a check per table property that is compared with the runtime context, and the priority rules
 * in their order. A label is compared with nothing, so it has no check.
 *
 * @author Yury Molchan
 */
// Sonar reads the annotation of the class as one of its nested classes too.
@SuppressWarnings("java:S6665")
@NullMarked
public final class DispatchPlan {

    private static final DispatchPlan BUILT_IN = new DispatchPlan(PropertyModel.builtIn());

    private final List<Check> checks;
    private final List<Comparator<ITableProperties>> priority;
    private final Comparator<ITableProperties> order;

    private DispatchPlan(PropertyModel model) {
        var compared = new ArrayList<Check>();
        for (var dimension : model.dimensions()) {
            dimension.properties()
                .stream()
                .filter(property -> property.role() != Role.LABEL && dimension.status() != Status.DISABLED)
                .forEach(property -> compared
                    .add(new Check(property.name(), dimension.name(), property.role(), codes(dimension))));
        }
        this.checks = List.copyOf(compared);
        this.priority = model.priority()
            .stream()
            .filter(rule -> !isDisabled(model.dimensionOf(rule.property())))
            .map(rule -> comparator(rule, codes(model.dimensionOf(rule.property()))))
            .toList();
        Comparator<ITableProperties> rules = this::comparePriority;
        this.order = rules.thenComparing(new IntersectedPropertiesPriorityRule(this));
    }

    private static boolean isDisabled(@Nullable Dimension dimension) {
        return dimension != null && dimension.status() == Status.DISABLED;
    }

    /** The plan of the business properties of a model. */
    public static DispatchPlan of(PropertyModel model) {
        return model == PropertyModel.builtIn() ? BUILT_IN
                : model.derived(DispatchPlan.class, () -> new DispatchPlan(model));
    }

    /** The plan of the business properties OpenL Tablets ships. */
    public static DispatchPlan builtIn() {
        return BUILT_IN;
    }

    /** Every check, in the order of the dimensions. */
    public List<Check> checks() {
        return checks;
    }

    /** The checks a context takes part in: those of the attributes it gives a value. */
    public List<Check> checks(IRulesRuntimeContext context) {
        var taken = new ArrayList<Check>(checks.size());
        for (var check : checks) {
            if (context.getValue(check.attribute()) != null) {
                taken.add(check);
            }
        }
        return taken;
    }

    /**
     * Compares two tables by the priority rules.
     *
     * @return a negative number when the first table wins, a positive one when the second does, zero when the rules
     *     do not tell them apart
     */
    public int comparePriority(ITableProperties first, ITableProperties second) {
        for (var rule : priority) {
            var result = rule.compare(first, second);
            if (result != 0) {
                return result;
            }
        }
        return 0;
    }

    /** The order of the versions of a table: by the priority rules, then the more specific one first. */
    public Comparator<ITableProperties> order() {
        return order;
    }

    /** The codes of the dimension in the order of its file; none for a dimension that takes any value. */
    private static List<String> codes(@Nullable Dimension dimension) {
        return dimension == null || dimension.codes().isEmpty() ? List.of() : new Codes(dimension.codes());
    }

    /** The codes of a dimension, which finds the place of a code without going through the list. */
    // Two lists are equal by their codes, which is what the parent compares: the places are found from them.
    @SuppressWarnings("java:S2160")
    private static final class Codes extends AbstractList<String> {

        private final List<String> list;
        private final Map<Object, Integer> places = new HashMap<>();

        Codes(List<String> codes) {
            this.list = codes;
            for (var place = codes.size() - 1; place >= 0; place--) {
                places.put(codes.get(place), place);
            }
        }

        @Override
        public String get(int index) {
            return list.get(index);
        }

        @Override
        public int size() {
            return list.size();
        }

        @Override
        public int indexOf(Object code) {
            return places.getOrDefault(code, -1);
        }
    }

    private static Comparator<ITableProperties> comparator(PriorityRule rule, List<String> codes) {
        var name = rule.property();
        Comparator<Object> values = (first, second) -> compare(codes, first, second);
        return switch (rule.kind()) {
            case MAX -> Comparator.comparing(properties -> properties.getPropertyValue(name),
                Comparator.nullsLast(values.reversed()));
            case MIN -> Comparator.comparing(properties -> properties.getPropertyValue(name),
                Comparator.nullsLast(values));
            case SPECIFIC -> Comparator.comparing(properties -> size(properties.getPropertyValue(name)),
                Comparator.nullsLast(Comparator.naturalOrder()));
        };
    }

    /**
     * Compares two values of one dimension. Two codes of the list go by their order in it: a later code is
     * greater. Any other values go by their natural order.
     *
     * <p>A constant of a built-in enum and a code are the same value when the code is the name of the constant, so
     * a table compiled with the enum and a context filled with a code still match.
     */
    @SuppressWarnings("unchecked")
    private static int compare(List<String> codes, Object value, Object expected) {
        var first = codes.isEmpty() ? -1 : codes.indexOf(code(value));
        var second = first < 0 ? -1 : codes.indexOf(code(expected));
        if (second >= 0) {
            return Integer.compare(first, second);
        }
        if (value instanceof Enum<?> != expected instanceof Enum<?>) {
            return code(value).compareTo(code(expected));
        }
        return ((Comparable<Object>) value).compareTo(expected);
    }

    private static String code(Object value) {
        return value instanceof Enum<?> constant ? constant.name() : value.toString();
    }

    /** The number of the listed values; a table that lists none has no size and loses. */
    private static @Nullable Integer size(@Nullable Object value) {
        return value instanceof Object[] values && values.length > 0 ? values.length : null;
    }

    /**
     * Compares two tables by how the values they give to the checked properties intersect: the table whose values
     * are nested into the values of the other table goes first.
     *
     * @return {@code -1} or {@code 1} for nested values, or {@code 0} when the values are equal, not intersected,
     * partly intersected, or nested both ways
     */
    public static int compareNesting(List<Check> checks, ITableProperties first, ITableProperties second) {
        var nested = false;
        var contains = false;
        for (var check : checks) {
            switch (check.intersection(first, second)) {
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
        if (nested == contains) {
            return 0;
        }
        return nested ? -1 : 1;
    }

    /**
     * A table property compared with an attribute of the runtime context.
     *
     * @param property  the name of the table property
     * @param attribute the name of the context attribute
     * @param role      how the property is compared with the attribute
     * @param codes     the codes of the dimension in their order, which is the order of a range; empty when the
     *                  dimension takes any value
     */
    public record Check(String property, String attribute, Role role, List<String> codes) {

        /**
         * Tells whether a table fits the context by this property.
         *
         * <p>A table with no value of the property, or with an empty list, fits every context. A context with no
         * value of the attribute takes every table.
         */
        public boolean fits(ITableProperties properties, IRulesRuntimeContext context) {
            return fits(properties.getPropertyValue(property), context.getValue(attribute));
        }

        /**
         * Tells whether a value of this property fits a value of the attribute of the context; see
         * {@link #fits(ITableProperties, IRulesRuntimeContext)}.
         *
         * @param value    the value a table gives to the property, or {@code null} when it gives none
         * @param expected the value the context gives to the attribute, or {@code null} when it gives none
         */
        public boolean fits(@Nullable Object value, @Nullable Object expected) {
            if (value == null || expected == null) {
                return true;
            }
            try {
                return compared(value, expected);
            } catch (ClassCastException e) {
                throw new IllegalArgumentException(
                    "Value '%s' of the attribute '%s' of the runtime context is of the type %s, which is not the type of the property '%s'."
                        .formatted(expected, attribute, expected.getClass().getSimpleName(), property),
                    e);
            }
        }

        private boolean compared(Object value, Object expected) {
            return switch (role) {
                case FROM -> compare(codes, value, expected) <= 0;
                case TO -> compare(codes, value, expected) >= 0;
                case IS -> same(value, expected);
                case IN -> ((Object[]) value).length == 0 || contains((Object[]) value, expected);
                case LABEL -> true;
            };
        }

        /**
         * Tells how the values two tables give to this property relate.
         *
         * <p>A table with no value takes every context, so it contains the other one. The bounds of a period are
         * not compared: the answer is {@link IntersectionType#UNKNOWN}.
         */
        public IntersectionType intersection(ITableProperties first, ITableProperties second) {
            if (role != Role.IN && role != Role.IS) {
                return IntersectionType.UNKNOWN;
            }
            return intersection(first.getPropertyValue(property), second.getPropertyValue(property));
        }

        /**
         * Tells how two values of this property relate; see
         * {@link #intersection(ITableProperties, ITableProperties)}.
         */
        public IntersectionType intersection(@Nullable Object firstValue, @Nullable Object secondValue) {
            if (role != Role.IN && role != Role.IS) {
                return IntersectionType.UNKNOWN;
            }
            if (firstValue == secondValue) {
                return IntersectionType.EQUALS;
            }
            if (firstValue == null) {
                return IntersectionType.CONTAINS;
            }
            if (secondValue == null) {
                return IntersectionType.NESTED;
            }
            if (role == Role.IS) {
                return same(firstValue, secondValue) ? IntersectionType.EQUALS
                        : IntersectionType.NO_INTERSECTION;
            }
            return intersection((Object[]) firstValue, (Object[]) secondValue);
        }

        private static IntersectionType intersection(Object[] first, Object[] second) {
            var smaller = first.length > second.length ? second : first;
            var larger = first.length > second.length ? first : second;
            var common = 0;
            for (var value : smaller) {
                if (contains(larger, value)) {
                    common++;
                }
            }
            if (common < smaller.length) {
                return common > 0 ? IntersectionType.PARTLY_INTERSECTS : IntersectionType.NO_INTERSECTION;
            }
            if (first.length == second.length) {
                return IntersectionType.EQUALS;
            }
            return first.length > second.length ? IntersectionType.CONTAINS : IntersectionType.NESTED;
        }

        private static boolean contains(Object[] values, Object expected) {
            for (var value : values) {
                if (same(value, expected)) {
                    return true;
                }
            }
            return false;
        }

        /** Whether the two are one value of the dimension, whatever its order. */
        private static boolean same(Object value, Object expected) {
            return compare(List.of(), value, expected) == 0;
        }
    }
}
