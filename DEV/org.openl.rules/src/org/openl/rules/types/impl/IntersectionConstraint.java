package org.openl.rules.types.impl;

import java.util.function.BiFunction;
import java.util.function.Function;

import lombok.RequiredArgsConstructor;

import org.openl.rules.table.properties.ITableProperties;

@RequiredArgsConstructor
public class IntersectionConstraint<P> {

    private final Function<ITableProperties, P> propertyValue;
    private final BiFunction<P, P, IntersectionType> notNullsMatcher;

    public IntersectionType match(ITableProperties firstProperties, ITableProperties secondProperties) {
        var firstValue = propertyValue.apply(firstProperties);
        var secondValue = propertyValue.apply(secondProperties);
        return matchValues(firstValue, secondValue);
    }

    protected IntersectionType matchValues(P firstValue, P secondValue) {
        if (firstValue == secondValue) {
            return IntersectionType.EQUALS;
        }

        if (firstValue == null) {
            return IntersectionType.CONTAINS;
        }
        if (secondValue == null) {
            return IntersectionType.NESTED;
        }

        return notNullsMatcher.apply(firstValue, secondValue);
    }

    @SuppressWarnings("unchecked")
    protected static <T> IntersectionType intersectionForEQ(Comparable<T> firstValue, Comparable<T> secondValue) {
        return firstValue.compareTo((T) secondValue) == 0 ? IntersectionType.EQUALS : IntersectionType.NO_INTERSECTION;
    }

    protected static <T> IntersectionType intersectionForCONTAINS(Comparable<T>[] firstValue,
                                                                  Comparable<T>[] secondValue) {
        IntersectionType resultForNoAbsentElements;
        if (firstValue.length > secondValue.length) {
            resultForNoAbsentElements = IntersectionType.CONTAINS;

            var swap = firstValue;
            firstValue = secondValue;
            secondValue = swap;
        } else {
            resultForNoAbsentElements = firstValue.length < secondValue.length ? IntersectionType.NESTED
                    : IntersectionType.EQUALS;
        }

        var hasEqualElements = false;
        var hasAbsentElements = false;
        for (Comparable<T> value : firstValue) {
            if (MatchingConstraint.contains(secondValue, value)) {
                hasEqualElements = true;
            } else {
                hasAbsentElements = true;
            }
        }
        if (!hasAbsentElements) {
            return resultForNoAbsentElements;
        }

        return hasEqualElements ? IntersectionType.PARTLY_INTERSECTS : IntersectionType.NO_INTERSECTION;
    }
}
