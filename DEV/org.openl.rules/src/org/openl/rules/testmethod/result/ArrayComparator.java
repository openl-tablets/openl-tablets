package org.openl.rules.testmethod.result;

import java.lang.reflect.Array;

import org.jspecify.annotations.Nullable;

import org.openl.util.ArrayElements;

/**
 * @author Yury Molchan
 */
class ArrayComparator extends GenericComparator<Object> {

    private final TestResultComparator elementComparator;

    ArrayComparator(Class<?> clazz, @Nullable Tolerance tolerance) {
        this.elementComparator = TestResultComparatorFactory.getComparator(clazz, tolerance);
    }

    @Override
    boolean fit(Object expected, Object actual) {
        return (expected == null || expected.getClass().isArray()) && (actual == null || actual.getClass().isArray());
    }

    @Override
    boolean isEmpty(Object object) {
        return Array.getLength(object) == 0;
    }

    @Override
    boolean equals(Object expected, Object actual) {
        var len = Array.getLength(actual);
        if (len != Array.getLength(expected)) {
            return false;
        }

        for (var i = 0; i < len; i++) {
            Object actualArrayResult = ArrayElements.get(actual, i);
            Object expectedArrayResult = ArrayElements.get(expected, i);

            if (!elementComparator.isEqual(expectedArrayResult, actualArrayResult)) {
                return false;
            }
        }

        return true;
    }
}
