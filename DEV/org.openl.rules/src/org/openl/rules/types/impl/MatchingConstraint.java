package org.openl.rules.types.impl;

import java.lang.reflect.Array;
import java.util.function.BiPredicate;
import java.util.function.Function;

import lombok.RequiredArgsConstructor;

import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.table.properties.ITableProperties;

@RequiredArgsConstructor
public class MatchingConstraint<P, C> {

    private final Function<ITableProperties, P> propertyValue;
    private final Function<IRulesRuntimeContext, C> contextValue;
    private final BiPredicate<P, C> notNullsMatcher;

    public MatchingResult match(ITableProperties properties, IRulesRuntimeContext context) {
        var contextValue = this.contextValue.apply(context);
        var propertyValue = this.propertyValue.apply(properties);
        return matchValues(propertyValue, contextValue);
    }

    public MatchingResult matchValues(P propertyValue, C contextValue) {

        if (propertyValue == null || contextValue == null) {
            return MatchingResult.MATCH_BY_DEFAULT;
        }

        if (propertyValue.getClass().isArray() && Array.getLength(propertyValue) == 0) {
            return MatchingResult.MATCH_BY_DEFAULT;
        }

        if (notNullsMatcher.test(propertyValue, contextValue)) {
            return MatchingResult.MATCH;
        }

        return MatchingResult.NO_MATCH;
    }

    @SuppressWarnings("unchecked")
    public static <T> boolean le(Comparable<T> cmp1, Comparable<T> cmp2) {
        return cmp1.compareTo((T) cmp2) <= 0;
    }

    @SuppressWarnings("unchecked")
    public static <T> boolean ge(Comparable<T> cmp1, Comparable<T> cmp2) {
        return cmp1.compareTo((T) cmp2) >= 0;
    }

    @SuppressWarnings("unchecked")
    public static <T> boolean eq(Comparable<T> cmp1, Comparable<T> cmp2) {
        return cmp1.compareTo((T) cmp2) == 0;
    }

    @SuppressWarnings("unchecked")
    public static <T> boolean contains(Comparable<T>[] cmp1, Comparable<T> cmp2) {

        for (Comparable<T> element : cmp1) {
            if (element.compareTo((T) cmp2) == 0) {
                return true;
            }
        }

        return false;
    }

}
