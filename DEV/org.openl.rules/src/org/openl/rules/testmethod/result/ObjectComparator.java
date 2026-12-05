package org.openl.rules.testmethod.result;

import java.util.Objects;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.convertor.String2DataConvertorFactory;

/**
 * @author Yury Molchan
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class ObjectComparator extends GenericComparator<Object> {

    static final TestResultComparator INSTANCE = new ObjectComparator();

    private final @Nullable Tolerance tolerance;

    /**
     * Use {@link #INSTANCE} instead.
     */
    private ObjectComparator() {
        this(null);
    }

    @Override
    boolean equals(Object expectedValue, Object actualValue) {
        Class<?> expectedClass = expectedValue.getClass();
        Class<?> actualClass = actualValue.getClass();
        if (expectedClass != actualClass && String.class == expectedClass) {
            try {
                var convertor = String2DataConvertorFactory.getConvertor(actualClass);
                expectedValue = convertor.parse((String) expectedValue, null);
            } catch (Exception ignored) {
                // a text that cannot be converted to the actual type is compared as it is
            }
        }
        var comparator = TestResultComparatorFactory.getComparator(expectedValue.getClass(), tolerance);
        if (comparator.getClass() != this.getClass()) {
            return comparator.isEqual(expectedValue, actualValue);
        }
        return Objects.equals(expectedValue, actualValue);
    }
}
