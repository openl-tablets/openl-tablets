package org.openl.rules.ruleservice;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.io.JsonStringEncoder;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.support.ClassPathXmlApplicationContext;

import org.openl.binding.MethodUtil;
import org.openl.rules.ruleservice.core.ExceptionType;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;
import org.openl.rules.ruleservice.core.RuleServiceWrapperException;
import org.openl.rules.ruleservice.core.ServiceInvocationAdvice;
import org.openl.rules.ruleservice.simple.RulesFrontend;
import org.openl.runtime.ASMProxyFactory;
import org.openl.spring.env.PropertySourcesLoader;

/**
 * A utility invoker of the OpenL rules. It is easy to use with AWS lambdas or within Apache Spark jobs.
 * OpenL RuleService is lazily initialized by the first call of the {@linkplain #call(String, String, Object...)}
 * and it can be reset for reinitialization by {@linkplain  #reset()} method.
 */
public final class OpenLService {

    private static final String SERVICE_NOT_FOUND = "Service '%s' is not found.";
    /** The public methods of a service class by name, kept with the class to find a called rule at once. */
    private static final ClassValue<Map<String, List<Method>>> METHODS_BY_NAME = new ClassValue<>() {
        @Override
        protected Map<String, List<Method>> computeValue(Class<?> type) {
            return Arrays.stream(type.getMethods())
                    .collect(Collectors.groupingBy(Method::getName, Collectors.toUnmodifiableList()));
        }
    };

    private OpenLService() {
        // Utility class
    }

    static final AtomicReference<RulesFrontend> rulesFrontend = new AtomicReference<>(); // non-private for tests
    private static ClassPathXmlApplicationContext context;

    /**
     * Invokes an OpenL method of a deployed service with specified parameters.
     *
     * @param serviceName Name of deployed service.
     * @param ruleName    Method name to execute, a-ka rule name.
     * @param params      Parameters for method execution.
     * @return Result of execution
     */
    public static Object call(String serviceName, String ruleName, Object... params)
            throws RuleServiceInstantiationException, ReflectiveOperationException {
        if (params == null) {
            params = new Object[0];
        }
        var types = Arrays.stream(params).map(x -> x != null ? x.getClass() : null).toArray(Class[]::new);
        return execute(serviceName, ruleName, types, params);
    }

    /**
     * Invokes an OpenL method of a deployed service with parameters are presented as a JSON string. If the method has
     * only one argument, then the JSON will be parsed as is into this argument.
     *
     * @param serviceName Name of deployed service.
     * @param ruleName    Method name to execute, a-ka rule name.
     * @param json        Parameters for method execution in a JSON object, where first level keys are argument names.
     * @return Result of execution as a JSON string
     * @throws Exception any exception
     * @see #tryJSON(String, String, String)
     */
    public static String callJSON(String serviceName, String ruleName, String json) throws Exception {
        Invoker invoker = getInvoker(serviceName, ruleName, json);
        var result = invoker.invoke();
        return result == null || result instanceof String ? (String) result : invoker.mapper.writeValueAsString(result);

    }

    /**
     * Invokes an OpenL method of a deployed service with parameters are presented as a JSON string. If the method has
     * only one argument, then the JSON will be parsed as is into this argument.
     *
     * @param serviceName Name of deployed service.
     * @param ruleName    Method name to execute, a-ka rule name.
     * @param json        Parameters for method execution in a JSON object, where first level keys are argument names.
     * @return Result of execution or an exception as a JSON string.
     * @see #callJSON(String, String, String)
     */
    public static String tryJSON(String serviceName, String ruleName, String json) {
        try {
            Invoker invoker = getInvoker(serviceName, ruleName, json);
            return resultJSON(invoker);
        } catch (Exception ex) {
            return errorJSON(null, ex);
        }
    }

    private static String resultJSON(Invoker invoker) {
        try {
            var result = invoker.invoke();
            var x = invoker.mapper.createObjectNode();
            x.putPOJO("result", result);
            x.putNull("error");
            return invoker.mapper.writeValueAsString(x);
        } catch (Exception ex) {
            return errorJSON(invoker.mapper, ex);
        }
    }

    private static List<Method> methodsNamed(Object instance, String name) {
        return METHODS_BY_NAME.get(instance.getClass()).getOrDefault(name, List.of());
    }

    private static Invoker getInvoker(String serviceName, String ruleName, String json) throws Exception {
        var service = getDeployedService(serviceName);
        var instance = service.getServiceBean();

        var methods = methodsNamed(instance, ruleName);
        if (methods.isEmpty()) {
            throw new IllegalArgumentException("Method '%s' is not found in service '%s'.".formatted(ruleName, serviceName));
        }

        if (methods.size() > 1) {
            throw new IllegalArgumentException("Non-unique '%s' method name in service '%s'. There are %d methods with the same name.".formatted(ruleName, serviceName, methods.size()));
        }

        var caller = methods.getFirst();

        var mapper = service.getServiceContext().getBean(ServiceInvocationAdvice.OBJECT_MAPPER_ID, ObjectMapper.class);
        var args = readArguments(caller, json, mapper);
        return new Invoker(instance, caller, args, mapper);
    }

    /**
     * Reads the arguments of the method from JSON: the whole JSON is the only argument of a single-parameter method,
     * otherwise each argument is the JSON property named as the parameter.
     *
     * <p>An argument that is absent, as all are without JSON, is read from JSON {@code null}: {@code null}, and zero or
     * {@code false} for a primitive.
     */
    private static Object[] readArguments(Method caller,
                                          @Nullable String json,
                                          ObjectMapper mapper) throws JsonProcessingException {
        var parameters = caller.getParameters();
        var args = new Object[parameters.length];
        if (json != null && parameters.length == 1) {
            Class<?> type = parameters[0].getType();
            args[0] = type.isAssignableFrom(String.class) ? json : mapper.readValue(json, type);
        } else {
            var tree = json != null ? mapper.readTree(json) : NullNode.getInstance();
            for (var i = 0; i < parameters.length; i++) {
                var node = tree.get(parameters[i].getName());
                args[i] = mapper.treeToValue(node != null ? node : NullNode.getInstance(), parameters[i].getType());
            }
        }
        return args;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Invoker {
        private final Object instance;
        private final Method caller;
        private final Object[] args;
        private final ObjectMapper mapper;

        Object invoke() throws IllegalAccessException, InvocationTargetException {
            return caller.invoke(instance, args);
        }
    }

    private static String errorJSON(ObjectMapper mapper, Throwable ex) {
        if (ex instanceof InvocationTargetException exception) {
            ex = exception.getTargetException();
        }
        var message = ex.getMessage();
        var type = ex instanceof JsonParseException ? ExceptionType.BAD_REQUEST : ExceptionType.SYSTEM;
        Object body = null;
        if (ex instanceof RuleServiceWrapperException e) {
            type = e.getType();
            body = e.getBody();
        }
        if (body == null) {
            var b = new LinkedHashMap<String, String>();
            b.put("message", message);
            b.put("type", type.name());
            body = b;
        }

        if (mapper != null) try {
            var x = mapper.createObjectNode();
            x.putNull("result");
            x.putPOJO("error", body);
            return mapper.writeValueAsString(x);
        } catch (Exception ignore) {
            // JSON serialization failed; fall back to a manually built JSON string below
        }
        // {"result":null,"error":{"message":@,"type":"$"}} with the message as a JSON string as @ and the type as $
        var jsonMessage = message == null ? "null"
                : '"' + new String(JsonStringEncoder.getInstance().quoteAsString(message)) + '"';
        return "{\"result\":null,\"error\":{\"message\":" + jsonMessage + ",\"type\":\"" + type + "\"}}";
    }

    /**
     * Invokes an OpenL method of a deployed service with parameters are presented as an array of JSON strings. It
     * finds the method by the count of the arguments, so the names of arguments does not have matter.
     *
     * @param serviceName Name of deployed service.
     * @param ruleName    Method name to execute, a-ka rule name.
     * @param json        Parameters for method execution as JSON elements.
     * @return Result of execution
     */
    public static String callJSONArgs(String serviceName, String ruleName, String... json) throws Exception {
        var service = getDeployedService(serviceName);
        var instance = service.getServiceBean();

        int argsCount = json == null ? 0 : json.length;
        var methods = methodsNamed(instance, ruleName).stream()
                .filter(method -> method.getParameterCount() == argsCount)
                .toList();
        if (methods.isEmpty()) {
            throw new IllegalArgumentException("Method '%s' with %d input arguments is not found in service '%s'.".formatted(ruleName, argsCount, serviceName));
        }

        if (methods.size() > 1) {
            throw new IllegalArgumentException("Non-unique '%s' method name with %d input arguments in service '%s'. There are %d methods with the same name and count of arguments.".formatted(ruleName, argsCount, serviceName, methods.size()));
        }

        var caller = methods.getFirst();

        var args = new Object[argsCount];

        var mapper = service.getServiceContext().getBean(ServiceInvocationAdvice.OBJECT_MAPPER_ID, ObjectMapper.class);
        for (var i = 0; i < argsCount; i++) {
            Class<?> type = caller.getParameterTypes()[i];
            if (json[i] == null) {
                // null, and zero or false for a primitive
                args[i] = mapper.treeToValue(NullNode.getInstance(), type);
            } else {
                args[i] = String.class.isAssignableFrom(type) ? json[i] : mapper.readValue(json[i], type);
            }
        }
        var result = caller.invoke(instance, args);
        return result == null || result instanceof String ? (String) result : mapper.writeValueAsString(result);

    }

    /**
     * Returns the proxied instance of the OpenL rules is decorated by interface.
     *
     * @param serviceName Name of deployed service.
     * @return the OpenL rules proxy instance
     */
    public static <T> T proxy(String serviceName, Class<T> proxyInterface) {
        var cl = Thread.currentThread().getContextClassLoader();
        return ASMProxyFactory.newProxyInstance(cl,
                (method, args) -> execute(serviceName, method.getName(), method.getParameterTypes(), args),
                proxyInterface
        );
    }

    /**
     * Returns the object instance of the OpenL rules.
     *
     * @param serviceName Name of deployed service.
     * @return the OpenL rules object instance
     */
    public static <T> T get(String serviceName) throws RuleServiceInstantiationException {
        var service = getService(serviceName);
        return service != null ? (T) service.getServiceBean() : null;
    }

    private static org.openl.rules.ruleservice.core.OpenLService getService(String serviceName) {
        var frontend = rulesFrontend.get();
        if (frontend == null) {
            synchronized (OpenLService.class) {
                frontend = rulesFrontend.get();
                if (frontend == null) {
                    var springContext = new ClassPathXmlApplicationContext();
                    springContext.setConfigLocations("classpath:openl-ruleservice-beans.xml");
                    new PropertySourcesLoader().initialize(springContext);
                    springContext.refresh();
                    context = springContext;
                    frontend = springContext.getBean(RulesFrontend.class);
                    rulesFrontend.set(frontend);
                }
            }
        }
        return frontend.findServiceByName(serviceName);
    }

    /**
     * Returns the service of the given name that can be called.
     *
     * @throws IllegalArgumentException if there is no such service
     * @throws IllegalStateException    if the service has failed to initialize, with the failure as the cause
     */
    private static org.openl.rules.ruleservice.core.OpenLService getDeployedService(String serviceName)
            throws RuleServiceInstantiationException {
        var service = getService(serviceName);
        if (service == null) {
            throw new IllegalArgumentException(SERVICE_NOT_FOUND.formatted(serviceName));
        }
        if (service.getServiceBean() == null) {
            throw new IllegalStateException("Service '%s' has failed to initialize.".formatted(serviceName),
                    service.getException());
        }
        return service;
    }

    /**
     * Reset the previous initialized Rules Frontend instance.
     */
    public static void reset() {
        if (rulesFrontend.get() != null) {
            synchronized (OpenLService.class) {
                if (rulesFrontend.get() != null) {
                    context.close();
                    context = null;
                    rulesFrontend.set(null);
                }
            }
        }
    }


    private static Object execute(String serviceName,
                                  String ruleName,
                                  Class<?>[] inputParamsTypes,
                                  Object[] params) throws RuleServiceInstantiationException,
            ReflectiveOperationException {
        var instance = getDeployedService(serviceName).getServiceBean();
        var method = MethodUtil.getMatchingAccessibleMethod(instance.getClass(), ruleName, inputParamsTypes);
        if (method == null) {
            var types = Arrays.stream(inputParamsTypes).map(x -> x == null ? "null-class" : x.getTypeName()).collect(Collectors.joining(", "));
            throw new IllegalArgumentException("Method '%s(%s)' is not found in service '%s'.".formatted(ruleName, types, serviceName));
        }
        return method.invoke(instance, params);
    }

}
