package org.openl.engine;

import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import org.openl.util.BooleanUtils;

public final class OpenLSystemProperties {

    public static final String DISPATCHING_VALIDATION = "dispatching.validation";

    /**
     * The external parameter that makes the types of a project keep the bytecode of the classes generated for them.
     * Only a tool that writes these classes to files asks for it.
     */
    public static final String GENERATED_BYTECODE_KEPT = "generated.bytecode.kept";

    private OpenLSystemProperties() {
    }

    public static boolean isDispatchingValidationEnabled(Map<String, Object> externalParameters) {
        var dispatchingValidation = externalParameters != null && externalParameters.containsKey(DISPATCHING_VALIDATION)
                ? Objects.toString(externalParameters.get(DISPATCHING_VALIDATION), null)
                : System.getProperty(DISPATCHING_VALIDATION);
        return BooleanUtils.toBoolean(dispatchingValidation);
    }

    /**
     * Whether the types keep the bytecode of their generated classes, as {@link #GENERATED_BYTECODE_KEPT} asks. They
     * do not by default: a loaded class needs its bytecode no more.
     */
    public static boolean isGeneratedBytecodeKept(@Nullable Map<String, Object> externalParameters) {
        return externalParameters != null
                && BooleanUtils.toBoolean(Objects.toString(externalParameters.get(GENERATED_BYTECODE_KEPT), null));
    }
}
