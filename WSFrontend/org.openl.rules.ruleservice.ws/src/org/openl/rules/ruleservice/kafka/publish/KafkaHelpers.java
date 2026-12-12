package org.openl.rules.ruleservice.kafka.publish;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;

public final class KafkaHelpers {

    private KafkaHelpers() {
    }

    /**
     * Splits the comma-separated parameter types of a method. A blank list names a method without parameters.
     */
    public static String[] getMethodParameters(String methodParameters) {
        if (methodParameters.isBlank()) {
            return new String[0];
        }
        var parameterTypes = methodParameters.split(",");
        for (var i = 0; i < parameterTypes.length; i++) {
            parameterTypes[i] = parameterTypes[i].trim();
        }
        return parameterTypes;
    }

    public static Method findMethodInService(OpenLService service,
                                             String methodName,
                                             String methodParameters) throws RuleServiceInstantiationException {
        if (methodName == null) {
            throw new MethodNotFoundException("Method name is not found.");
        }
        var cnt = 0;
        Method method = null;
        for (Method m : service.getServiceClass().getMethods()) {
            if (m.getName().equals(methodName)) {
                method = m;
                cnt++;
            }
        }
        if (cnt == 0) {
            throw new MethodNotFoundException(
                    "Method with name '%s' is not found in the service class.".formatted(methodName));
        } else if (cnt == 1 && methodParameters == null) {
            return method;
        } else if (cnt > 1 && methodParameters == null) {
            throw new AmbiguousMethodException(
                    "Multiple methods with the same name '%s' is found in the service class.".formatted(methodName));
        }
        return findMethodByParameters(service, methodName, methodParameters);
    }

    private static Method findMethodByParameters(OpenLService service,
                                                 String methodName,
                                                 String methodParameters) throws RuleServiceInstantiationException {
        String[] methodParametersSplitted = KafkaHelpers.getMethodParameters(methodParameters);
        var methods = Arrays.stream(service.getServiceClass().getMethods())
                .filter(m -> m.getName().equals(methodName)
                        && isMethodParametersMatched(m.getParameterTypes(), methodParametersSplitted))
                .toList();
        if (methods.isEmpty()) {
            throw new MethodNotFoundException(
                    "Method with name '%s' and parameters '%s' is not found in the service class.".formatted(
                            methodName,
                            Arrays.stream(methodParametersSplitted).collect(Collectors.joining(",", "[", "]"))));
        }
        if (methods.size() == 1) {
            return methods.getFirst();
        }
        throw new AmbiguousMethodException("Multiple methods with the same name '%s' and parameters '%s' is found in the service class.".formatted(
                methodName,
                Arrays.stream(methodParametersSplitted).collect(Collectors.joining(",", "[", "]"))));
    }

    private static boolean isMethodParametersMatched(Class<?>[] classTypes, String[] types) {
        if (classTypes.length != types.length) {
            return false;
        }
        for (var i = 0; i < classTypes.length; i++) {
            if (!("*".equals(types[i]) || Objects.equals(classTypes[i].getSimpleName(), types[i]) || Objects
                    .equals(classTypes[i].getCanonicalName(), types[i]) || Objects.equals(classTypes[i].getName(),
                    types[i]) || Objects.equals(classTypes[i].getTypeName(), types[i]))) {
                return false;
            }
        }
        return true;
    }

}
