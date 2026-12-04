package org.openl.rules.testmethod.result;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.rules.testmethod.TestStatus;

@RequiredArgsConstructor
@Getter
public class ComparedResult {

    private final String fieldName;
    private final Object expectedValue;
    private final Object actualValue;
    private final TestStatus status;
}
