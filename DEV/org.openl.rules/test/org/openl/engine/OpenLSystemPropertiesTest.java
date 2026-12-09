package org.openl.engine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class OpenLSystemPropertiesTest {

    @Test
    void enabledByTheParameter() {
        assertTrue(OpenLSystemProperties.isDispatchingValidationEnabled(
                Map.of(OpenLSystemProperties.DISPATCHING_VALIDATION, "true")));
        assertTrue(OpenLSystemProperties.isDispatchingValidationEnabled(
                Map.of(OpenLSystemProperties.DISPATCHING_VALIDATION, Boolean.TRUE)));
    }

    @Test
    void disabledByTheParameter() {
        assertFalse(OpenLSystemProperties.isDispatchingValidationEnabled(
                Map.of(OpenLSystemProperties.DISPATCHING_VALIDATION, "false")));
    }

    @Test
    void disabledByAParameterWithoutValue() {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put(OpenLSystemProperties.DISPATCHING_VALIDATION, null);
        assertFalse(OpenLSystemProperties.isDispatchingValidationEnabled(parameters));
    }
}
