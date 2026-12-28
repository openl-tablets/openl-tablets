package org.openl.rules.testmethod.result;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.function.IntFunction;

import org.jspecify.annotations.Nullable;

import org.openl.rules.helpers.NumberUtils;
import org.openl.util.ClassUtils;

public final class TestResultComparatorFactory {

    private TestResultComparatorFactory() {
    }

    public static TestResultComparator getComparator(@Nullable Class<?> clazz, @Nullable Tolerance tolerance) {
        if (clazz == null) {
            return GenericComparator.INSTANCE;
        } else if (clazz.isArray()) {
            return new ArrayComparator(clazz.getComponentType(), tolerance);
        } else if (String.class == clazz) {
            return StringComparator.INSTANCE;
        } else if (NumberUtils.isNumberType(clazz)) {
            return getNumberComparator(clazz, tolerance);
        } else if (ClassUtils.isAssignable(clazz, Comparable.class)) {
            // Expected result and actual result can be different types (StubSpreadsheet)
            return ComparableComparator.INSTANCE;
        } else if (ClassUtils.isAssignable(clazz, Collection.class)) {
            return tolerance == null ? CollectionComparator.INSTANCE : new CollectionComparator(tolerance);
        } else if (ClassUtils.isAssignable(clazz, Map.class)) {
            return tolerance == null ? MapComparator.INSTANCE : new MapComparator(tolerance);
        } else if (Object.class == clazz || Serializable.class == clazz) {
            return tolerance == null ? ObjectComparator.INSTANCE : new ObjectComparator(tolerance);
        }
        return GenericComparator.INSTANCE;
    }

    /** The comparator of each element of an array or a collection, by the index of the element. */
    static IntFunction<TestResultComparator> getElementComparators(Class<?> clazz, @Nullable Tolerance tolerance) {
        if (tolerance instanceof Tolerance.Elements elements) {
            return index -> getComparator(clazz, elements.of(index));
        }
        var comparator = getComparator(clazz, tolerance);
        return index -> comparator;
    }

    private static TestResultComparator getNumberComparator(Class<?> clazz, @Nullable Tolerance tolerance) {
        return switch (tolerance) {
            // let's use Comparable comparator
            case null -> NumberUtils.isNonFloatPointType(clazz) ? ComparableComparator.INSTANCE
                    : NumberComparator.INSTANCE;
            case Tolerance.Delta(BigDecimal value) -> new NumberComparator(value);
            case Tolerance.Figures figures -> new FiguresComparator(figures);
            case Tolerance.Elements elements ->
                throw new IllegalArgumentException("A number has no elements to compare: " + elements);
        };
    }
}
