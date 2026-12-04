package org.openl.rules.types.impl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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
@NullMarked
public final class DispatchPlan {

    private static final DispatchPlan BUILT_IN = new DispatchPlan(PropertyModel.builtIn());

    private final List<Check> checks;
    private final List<Comparator<ITableProperties>> priority;
    private final Comparator<ITableProperties> order;

    public DispatchPlan(PropertyModel model) {
        var compared = new ArrayList<Check>();
        for (var dimension : model.dimensions()) {
            dimension.properties()
                .stream()
                .filter(property -> property.role() != Role.LABEL && dimension.status() != Status.DISABLED)
                .forEach(property -> compared.add(new Check(property.name(), dimension.name(), property.role())));
        }
        this.checks = List.copyOf(compared);
        this.priority = model.priority()
            .stream()
            .filter(rule -> !isDisabled(model.dimensionOf(rule.property())))
            .map(DispatchPlan::comparator)
            .toList();
        Comparator<ITableProperties> rules = this::comparePriority;
        this.order = rules.thenComparing(new IntersectedPropertiesPriorityRule(this));
    }

    private static boolean isDisabled(@Nullable Dimension dimension) {
        return dimension != null && dimension.status() == Status.DISABLED;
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
        return checks.stream().filter(check -> context.getValue(check.attribute()) != null).toList();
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

    private static Comparator<ITableProperties> comparator(PriorityRule rule) {
        var name = rule.property();
        return switch (rule.kind()) {
            case MAX -> Comparator.comparing(properties -> comparable(properties.getPropertyValue(name)),
                Comparator.nullsLast(Comparator.reverseOrder()));
            case MIN -> Comparator.comparing(properties -> comparable(properties.getPropertyValue(name)),
                Comparator.nullsLast(Comparator.naturalOrder()));
            case SPECIFIC -> Comparator.comparing(properties -> size(properties.getPropertyValue(name)),
                Comparator.nullsLast(Comparator.naturalOrder()));
        };
    }

    @SuppressWarnings("unchecked")
    private static @Nullable Comparable<Object> comparable(@Nullable Object value) {
        return (Comparable<Object>) value;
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
                // an equal or unknown intersection does not affect the order
                default -> { }
            }
        }
        return nested == contains ? 0 : nested ? -1 : 1;
    }

    /**
     * A table property compared with an attribute of the runtime context.
     *
     * @param property  the name of the table property
     * @param attribute the name of the context attribute
     * @param role      how the property is compared with the attribute
     */
    public record Check(String property, String attribute, Role role) {

        /**
         * Tells whether a table fits the context by this property.
         *
         * <p>A table with no value of the property, or with an empty list, fits every context. A context with no
         * value of the attribute takes every table.
         */
        public boolean fits(ITableProperties properties, IRulesRuntimeContext context) {
            var expected = context.getValue(attribute);
            var value = properties.getPropertyValue(property);
            if (value == null || expected == null) {
                return true;
            }
            return switch (role) {
                case FROM -> compare(value, expected) <= 0;
                case TO -> compare(value, expected) >= 0;
                case IS -> compare(value, expected) == 0;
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
            var firstValue = first.getPropertyValue(property);
            var secondValue = second.getPropertyValue(property);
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
                return compare(firstValue, secondValue) == 0 ? IntersectionType.EQUALS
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
                if (compare(value, expected) == 0) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Compares two values of one dimension. A constant of a built-in enum and a code are the same value when
         * the code is the name of the constant, so a table compiled with the enum and a context filled with a code
         * still match.
         */
        @SuppressWarnings("unchecked")
        private static int compare(Object value, Object expected) {
            if (value instanceof Enum<?> != expected instanceof Enum<?>) {
                return code(value).compareTo(code(expected));
            }
            return ((Comparable<Object>) value).compareTo(expected);
        }

        private static String code(Object value) {
            return value instanceof Enum<?> constant ? constant.name() : value.toString();
        }
    }
}
