package org.openl.engine;

import java.util.Map;
import java.util.Objects;

import org.openl.util.BooleanUtils;

public final class OpenLSystemProperties {

    public static final String DISPATCHING_VALIDATION = "dispatching.validation";

    private OpenLSystemProperties() {
    }

    public static boolean isDispatchingValidationEnabled(Map<String, Object> externalParameters) {
        var dispatchingValidation = externalParameters != null && externalParameters.containsKey(DISPATCHING_VALIDATION)
                ? Objects.toString(externalParameters.get(DISPATCHING_VALIDATION), null)
                : System.getProperty(DISPATCHING_VALIDATION);
        return BooleanUtils.toBoolean(dispatchingValidation);
    }
}
