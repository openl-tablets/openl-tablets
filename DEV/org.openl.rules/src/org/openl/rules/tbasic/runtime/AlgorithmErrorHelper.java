package org.openl.rules.tbasic.runtime;

import java.lang.reflect.InvocationTargetException;

import org.openl.exception.OpenLRuntimeException;
import org.openl.rules.tbasic.runtime.operations.RuntimeOperation;
import org.openl.types.IOpenClass;
import org.openl.util.RuntimeExceptionWrapper;

/**
 * The <code>AlgorithmErrorHelper</code> class is the utility class which works with errors(handling and creation).
 */
final class AlgorithmErrorHelper {

    private AlgorithmErrorHelper() {
    }

    /**
     * Create exception with specified message and makes reference to source of error.
     *
     * @param message   The message to display.
     * @param operation The operation which is source of error.
     * @return <code>OpenLAlgorithmExecutionException</code> with wanted error message.
     */
    public static OpenLAlgorithmExecutionException createExecutionException(String message,
                                                                            RuntimeOperation operation) {
        var sourceOperationUrl = operation.getSourceCode().getSourceUri();
        String errorMessage = """
                Unexpected error appeared while executing TBasic component logic. \
                It's unusal situation and the most propably something is wrong in component's internal logic, \
                please contact developers. Error: %s at %s""".formatted(
                message,
                sourceOperationUrl);

        return new OpenLAlgorithmExecutionException(errorMessage);
    }

    /**
     * Try to process specified error occurred within environment.<br>
     * Function "ON ERROR" must be specified to handle error by user.
     *
     * @return Result of the execution "ON ERROR" method(if specified).
     */
    public static Object processError(Throwable error, TBasicContextHolderEnv environment) {
        var algorithmType = environment.getTbasicTarget().getType();
        var errorMethod = algorithmType.getMethod("ON ERROR", IOpenClass.EMPTY);

        if (errorMethod != null) {
            var errorField = algorithmType.getField("ERROR");
            if (errorField != null) {
                var err = originalError(error);
                errorField.set(environment.getTbasicTarget(), err, environment);
                var errorMessageField = algorithmType.getField("Error Message");
                errorMessageField.set(environment.getTbasicTarget(), err.getMessage(), environment);
            }
            return errorMethod.invoke(environment.getTbasicTarget(), null, environment);
        }

        throw RuntimeExceptionWrapper.wrap(error);

    }

    /**
     * Returns the error the failed operation raised, without the exceptions that only wrap it while it is passed to the
     * Algorithm.
     */
    private static Throwable originalError(Throwable error) {
        var err = error;
        while (isWrapper(err) && err.getCause() != null) {
            err = err.getCause();
        }
        return err;
    }

    private static boolean isWrapper(Throwable error) {
        return error.getClass() == OpenLRuntimeException.class || error instanceof InvocationTargetException;
    }

}
