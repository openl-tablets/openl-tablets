package org.openl.rules.ruleservice.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import org.openl.exception.OpenLUserRuntimeException;

class RuleServiceWrapperExceptionTest {

    @Test
    void keepsTheTypeOfAWrapperThrownOnPurpose() {
        var thrown = new RuleServiceWrapperException("Age is out of range", ExceptionType.VALIDATION);

        var error = RuleServiceWrapperException.create(new IllegalStateException("Interceptor failed", thrown), null);

        assertEquals(ExceptionType.VALIDATION, error.getType());
        assertEquals("Age is out of range", error.getMessage());
        assertNull(error.getBody());
    }

    @Test
    void takesTheTypeOfTheRuleErrorAWrapperIsMadeOf() {
        var wrapper = RuleServiceWrapperException.create(new OpenLUserRuntimeException("E-17", "Driver is too young"),
                null);

        var error = RuleServiceWrapperException.create(wrapper, null);

        assertEquals(ExceptionType.USER_ERROR, error.getType());
        assertEquals(wrapper.getBody(), error.getBody());
        assertEquals(wrapper.getMessage(), error.getMessage());
    }

    @Test
    void tellsAnUnknownFailureAsASystemError() {
        var error = RuleServiceWrapperException.create(new IllegalStateException("Broken"), null);

        assertEquals(ExceptionType.SYSTEM, error.getType());
        assertEquals("Broken", error.getMessage());
    }
}
