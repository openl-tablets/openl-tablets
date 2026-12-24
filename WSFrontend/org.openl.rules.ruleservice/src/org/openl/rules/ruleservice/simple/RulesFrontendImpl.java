package org.openl.rules.ruleservice.simple;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import org.openl.binding.MethodUtil;
import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;
import org.openl.rules.ruleservice.core.RuleServiceRedeployLock;
import org.openl.rules.ruleservice.core.RuleServiceWrapperException;
import org.openl.util.ClassUtils;

/**
 * Simple implementation of IRulesFrontend interface.
 *
 * @author Marat Kamalov
 */
@Slf4j
public class RulesFrontendImpl implements RulesFrontend {

    private static final String SERVICE_NAME_REQUIRED = "serviceName cannot be null";

    private final Map<String, OpenLService> runningServices = new ConcurrentHashMap<>();

    @Override
    public void registerService(OpenLService service) {
        Objects.requireNonNull(service, "service cannot be null");
        var replacedService = runningServices.put(service.getName(), service);
        if (replacedService != null) {
            log.warn("Service '{}' is already registered. Replaced with new service bean.", service.getName());
        }
    }

    @Override
    public void unregisterService(String serviceName) {
        Objects.requireNonNull(serviceName, SERVICE_NAME_REQUIRED);
        runningServices.remove(serviceName);
    }

    @Override
    public Collection<String> getServiceNames() {
        return new ArrayList<>(runningServices.keySet());
    }

    @Override
    public Collection<OpenLService> getServices() {
        return runningServices.values();
    }

    @Override
    public OpenLService findServiceByName(String serviceName) {
        Objects.requireNonNull(serviceName, SERVICE_NAME_REQUIRED);
        return getService(serviceName);
    }

    /**
     * Invokes the method of the service. The service is not undeployed while the method runs: a redeployment waits for
     * the call to end, as it does for a REST call.
     */
    @Override
    public Object execute(String serviceName,
                          String ruleName,
                          Class<?>[] inputParamsTypes,
                          Object[] params) throws MethodInvocationException {
        Objects.requireNonNull(serviceName, SERVICE_NAME_REQUIRED);
        Objects.requireNonNull(ruleName, "ruleName cannot be null");
        return underReadLock(() -> executeLocked(serviceName, ruleName, inputParamsTypes, params));
    }

    private Object executeLocked(String serviceName,
                                 String ruleName,
                                 Class<?>[] inputParamsTypes,
                                 Object[] params) throws MethodInvocationException {
        var service = runningServices.get(serviceName);
        if (service == null) {
            throw new MethodInvocationException("Service '%s' is not found.".formatted(serviceName));
        }
        try {
            if (service.getServiceBean() != null) {
                Method serviceMethod = MethodUtil
                        .getMatchingAccessibleMethod(service.getServiceBean().getClass(), ruleName, inputParamsTypes);
                if (serviceMethod == null) {
                    throw new MethodInvocationException("Method '%s(%s)' is not found in service '%s'."
                            .formatted(ruleName, printTypes(inputParamsTypes), serviceName));
                }
                return invoke(serviceMethod, service.getServiceBean(), params);
            }
            throw new MethodInvocationException(
                    "Service initialization '%s' has been failed.".formatted(serviceName), service.getException());
        } catch (RuleServiceInstantiationException e) {
            throw new MethodInvocationException(
                    "Service initialization '%s' has been failed.".formatted(serviceName),
                    e);
        }
    }

    private static String printTypes(Class<?>[] inputParamsTypes) {
        return Arrays.stream(inputParamsTypes)
                .map(param -> param != null ? param.getTypeName() : "null-class")
                .collect(Collectors.joining(","));
    }

    private static Object invoke(Method serviceMethod,
                                 Object serviceBean,
                                 Object[] params) throws MethodInvocationException {
        try {
            return serviceMethod.invoke(serviceBean, params);
        } catch (IllegalAccessException e) {
            throw new InternalError(e.toString(), e);
        } catch (InvocationTargetException e) {
            var t = e.getCause();
            throw new MethodInvocationException(t.toString(), t);
        }
    }

    /**
     * A call of a service that runs while no service is redeployed.
     */
    private interface ServiceCall {
        Object call() throws MethodInvocationException;
    }

    private static Object underReadLock(ServiceCall call) throws MethodInvocationException {
        var lock = RuleServiceRedeployLock.getInstance().getReadLock();
        lock.lock();
        try {
            return call.call();
        } finally {
            lock.unlock();
        }
    }

    private OpenLService getService(String serviceName) {
        var lock = RuleServiceRedeployLock.getInstance().getReadLock();
        lock.lock();
        try {
            return runningServices.get(serviceName);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Object execute(String serviceName, String ruleName, Object... params) throws MethodInvocationException {
        Objects.requireNonNull(serviceName, SERVICE_NAME_REQUIRED);
        Objects.requireNonNull(ruleName, "ruleName cannot be null");

        log.debug("Executing rule from service with name='{}', ruleName='{}'.", serviceName, ruleName);

        Class<?>[] paramTypes = new Class<?>[params.length];
        for (var i = 0; i < params.length; i++) {
            paramTypes[i] = params[i] != null ? params[i].getClass() : null;
        }
        return execute(serviceName, ruleName, paramTypes, params);
    }

    @Override
    public Object getValue(String serviceName, String fieldName) throws MethodInvocationException {
        Objects.requireNonNull(serviceName, SERVICE_NAME_REQUIRED);
        Objects.requireNonNull(fieldName, "fieldName cannot be null");

        log.debug("Getting value from service with name='{}', fieldName='{}'.", serviceName, fieldName);

        return underReadLock(() -> getValueLocked(serviceName, fieldName));
    }

    private Object getValueLocked(String serviceName, String fieldName) throws MethodInvocationException {
        Object result = null;

        var service = runningServices.get(serviceName);
        if (service != null) {
            try {
                var serviceMethod = service.getServiceBean().getClass().getMethod(ClassUtils.getter(fieldName));
                result = serviceMethod.invoke(service.getServiceBean());
            } catch (Exception e) {
                if (e.getCause() instanceof RuleServiceWrapperException) {
                    throw new MethodInvocationException(e.getCause());
                }
                log.warn("Error on reading field '{}' from the service '{}'.", fieldName, serviceName, e);
            }
        } else {
            throw new MethodInvocationException("Service '%s' is not found.".formatted(serviceName));
        }

        return result;
    }

}
