package org.openl.rules.testmethod.result;

import java.util.Collection;
import java.util.Iterator;

import org.jspecify.annotations.Nullable;

/**
 * Compares the elements of two collections in their order, within the precision of the test when it has one.
 *
 * @author Yury Molchan
 */
final class CollectionComparator extends GenericComparator<Collection<?>> {

    static final TestResultComparator INSTANCE = new CollectionComparator(null);

    private final TestResultComparator comparator;

    CollectionComparator(@Nullable Tolerance tolerance) {
        comparator = TestResultComparatorFactory.getComparator(Object.class, tolerance);
    }

    @Override
    boolean fit(Object expected, Object actual) {
        return (expected == null || expected instanceof Collection) && (actual == null || actual instanceof Collection);
    }

    @Override
    boolean isEmpty(Collection<?> object) {
        return object.isEmpty();
    }

    @Override
    boolean equals(Collection<?> expected, Collection<?> actual) {
        var size = expected.size();
        if (size != actual.size()) {
            return false;
        }
        Iterator<?> expectedItr = expected.iterator();
        Iterator<?> actualItr = actual.iterator();
        while (expectedItr.hasNext() && actualItr.hasNext()) {
            var expectedVal = expectedItr.next();
            var actualVal = actualItr.next();
            if (!comparator.isEqual(expectedVal, actualVal)) {
                return false;
            }
        }
        return !expectedItr.hasNext() && !actualItr.hasNext();
    }
}
