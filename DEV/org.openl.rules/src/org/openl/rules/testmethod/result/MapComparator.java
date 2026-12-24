package org.openl.rules.testmethod.result;

import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * Compares two maps of the same keys by their values, within the precision of the test when it has one.
 *
 * @author Yury Molchan
 */
final class MapComparator extends GenericComparator<Map<?, ?>> {

    static final TestResultComparator INSTANCE = new MapComparator(null);

    private final TestResultComparator comparator;

    MapComparator(@Nullable Tolerance tolerance) {
        comparator = TestResultComparatorFactory.getComparator(Object.class, tolerance);
    }

    @Override
    boolean fit(Object expected, Object actual) {
        return (expected == null || expected instanceof Map) && (actual == null || actual instanceof Map);
    }

    @Override
    boolean isEmpty(Map<?, ?> object) {
        return object.isEmpty();
    }

    @Override
    boolean equals(Map<?, ?> expected, Map<?, ?> actual) {
        return expected.keySet().equals(actual.keySet()) && expected.entrySet()
                .stream()
                .allMatch(entry -> comparator.isEqual(entry.getValue(), actual.get(entry.getKey())));
    }
}
