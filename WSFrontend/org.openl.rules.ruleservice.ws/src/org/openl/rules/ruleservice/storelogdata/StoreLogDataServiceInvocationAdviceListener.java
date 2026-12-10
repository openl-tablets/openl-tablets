package org.openl.rules.ruleservice.storelogdata;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import org.openl.binding.MethodUtil;
import org.openl.rules.ruleservice.core.interceptors.ServiceInvocationAdviceListener;
import org.openl.rules.ruleservice.core.interceptors.ServiceMethodAdvice;
import org.openl.rules.ruleservice.storelogdata.advice.ObjectSerializerAware;
import org.openl.rules.ruleservice.storelogdata.advice.StoreLogDataAdvice;
import org.openl.rules.ruleservice.storelogdata.annotation.InjectObjectSerializer;
import org.openl.rules.ruleservice.storelogdata.annotation.PrepareStoreLogData;
import org.openl.util.ClassUtils;

@Component
@Slf4j
@RequiredArgsConstructor
public class StoreLogDataServiceInvocationAdviceListener implements ServiceInvocationAdviceListener {

    private final StoreLogDataManager storeLogDataManager;

    public void process(Method interfaceMethod,
                        Object[] args,
                        Object result,
                        Exception lastOccurredException,
                        Instantiator postProcessAdvice,
                        Predicate<PrepareStoreLogData> predicate) {

        var annotations = interfaceMethod.getAnnotationsByType(PrepareStoreLogData.class);
        if (annotations.length == 0) {
            // Nothing to collect: a call outside a logged request leaves no record on its thread
            return;
        }
        var destroyFunctions = new ArrayList<Runnable>();
        try {
            StoreLogData storeLogData = StoreLogDataHolder.get();
            var cache = new IdentityHashMap<Inject<?>, Object>();
            for (PrepareStoreLogData storeLogging : annotations) {
                if (predicate.test(storeLogging)) {
                    StoreLogDataAdvice storeLogDataAdvice = null;
                    Class<? extends StoreLogDataAdvice> clazz = storeLogging.value();
                    try {
                        storeLogDataAdvice = postProcessAdvice.instantiate(clazz);
                        injectObjectSerializer(storeLogData.getObjectSerializer(), storeLogDataAdvice);
                        processAwareInterfaces(interfaceMethod, storeLogDataAdvice, cache, destroyFunctions);
                    } catch (Exception e) {
                        var msg = "Failed to instantiate store log data advice for method '%s'. Please, check that class '%s' is not abstract and has a default constructor.".formatted(
                                MethodUtil.printQualifiedMethodName(interfaceMethod),
                                clazz.getTypeName());
                        log.error(msg, e);
                    }
                    if (storeLogDataAdvice != null) {
                        prepare(storeLogDataAdvice, storeLogData, args, result, lastOccurredException);
                    }
                }
            }
        } finally {
            destroyFunctions.forEach(Runnable::run);
        }
    }

    /**
     * Lets the advice put its values into the record.
     *
     * <p>While the call fails, an advice that throws a runtime exception is logged, and the next advices still run.
     * While the call passes, the exception fails the call.
     */
    private static void prepare(StoreLogDataAdvice advice,
                                StoreLogData storeLogData,
                                Object[] args,
                                @Nullable Object result,
                                @Nullable Exception callFailure) {
        if (callFailure == null) {
            advice.prepare(storeLogData.getCustomValues(), args, result, null);
            return;
        }
        try {
            advice.prepare(storeLogData.getCustomValues(), args, result, callFailure);
        } catch (RuntimeException e) {
            log.error("A store log data advice failed on a failed service call.", e);
        }
    }

    private void processAwareInterfaces(Method interfaceMethod,
                                        StoreLogDataAdvice storeLogDataAdvice,
                                        IdentityHashMap<Inject<?>, Object> cache,
                                        Collection<Runnable> destroyFunctions) {
        for (var storeLogDataService : storeLogDataManager.getServices()) {
            for (var inject : storeLogDataService.additionalInjects()) {
                var annotationClass = inject.getAnnotationClass();
                try {
                    var resource = cache.get(inject);
                    if (resource == null) {
                        var resource1 = inject(storeLogDataAdvice, annotationClass,
                                e -> inject.getResource(interfaceMethod, e));
                        cache.put(inject, resource1);
                        if (resource1 != null) {
                            destroyFunctions.add(() -> inject.destroy(resource1));
                        }
                    } else {
                        inject(storeLogDataAdvice, annotationClass, e -> resource);
                    }
                } catch (Exception e) {
                    log.error("Failed to inject a resource through annotation '{}'", annotationClass.getTypeName(), e);
                }
            }
        }
    }

    private void injectObjectSerializer(ObjectSerializer objectSerializer, StoreLogDataAdvice storeLogDataAdvice) {
        if (storeLogDataAdvice instanceof ObjectSerializerAware aware) {
            aware.setObjectSerializer(objectSerializer);
        }
        try {
            inject(storeLogDataAdvice, InjectObjectSerializer.class, e -> objectSerializer);
        } catch (Exception e) {
            log.error("Failed to inject a resource through @InjectObjectSerializer annotation.", e);
        }
    }

    private Object inject(Object target,
                          Class<? extends Annotation> annotationClass,
                          Function<Annotation, Object> supplier) throws Exception {
        if (annotationClass != null) {
            var lazyResource = new LazyResource(supplier);
            if (injectFields(target, annotationClass, lazyResource)
                    && injectMethods(target, annotationClass, lazyResource)) {
                return lazyResource.resource;
            }
        }
        return null;
    }

    /**
     * Injects the resource into the annotated fields of the target class and its super classes. Returns
     * {@code false} when no resource is created.
     */
    private static boolean injectFields(Object target,
                                        Class<? extends Annotation> annotationClass,
                                        LazyResource lazyResource) throws Exception {
        Class<?> cls = target.getClass();
        while (cls != Object.class) {
            for (Field field : cls.getDeclaredFields()) {
                var annotation = field.getAnnotation(annotationClass);
                if (annotation != null) {
                    var resource = lazyResource.get(annotation);
                    if (resource == null) {
                        return false;
                    }
                    ClassUtils.set(target, field.getName(), resource);
                }
            }
            cls = cls.getSuperclass();
        }
        return true;
    }

    /**
     * Injects the resource through the annotated single-parameter methods of the target. Returns {@code false} when
     * no resource is created.
     */
    private static boolean injectMethods(Object target,
                                         Class<? extends Annotation> annotationClass,
                                         LazyResource lazyResource)
            throws IllegalAccessException, InvocationTargetException {
        for (Method method : target.getClass().getMethods()) {
            if (method.getParameterCount() == 1) {
                var annotation = method.getAnnotation(annotationClass);
                if (annotation != null) {
                    var resource = lazyResource.get(annotation);
                    if (resource == null) {
                        return false;
                    }
                    method.invoke(target, resource);
                }
            }
        }
        return true;
    }

    /**
     * The resource that the supplier creates from the first annotation it is asked for.
     */
    @RequiredArgsConstructor
    private static final class LazyResource {
        private final Function<Annotation, Object> supplier;
        private boolean created;
        private @Nullable Object resource;

        private @Nullable Object get(Annotation annotation) {
            if (!created) {
                resource = supplier.apply(annotation);
                created = true;
            }
            return resource;
        }
    }

    /**
     * Tells whether the annotation is bound to the advice.
     *
     * <p>An advice that Spring proxies, for a transaction or another aspect, is an instance of a generated
     * subclass. The annotation names the class the author wrote, so that class is compared.
     */
    static boolean isBoundTo(PrepareStoreLogData prepare, ServiceMethodAdvice serviceMethodAdvice) {
        return prepare.bindToServiceMethodAdvice()
                .equals(org.springframework.util.ClassUtils.getUserClass(serviceMethodAdvice));
    }

    @Override
    public void beforeServiceMethodAdvice(ServiceMethodAdvice serviceMethodAdvice,
                                          Method interfaceMethod,
                                          Object[] args,
                                          Object result,
                                          Exception lastOccurredException,
                                          Instantiator postProcessAdvice) {
        if (storeLogDataManager.isEnabled()) {
            process(interfaceMethod,
                    args,
                    result,
                    lastOccurredException,
                    postProcessAdvice,
                    e -> e.before() && isBoundTo(e, serviceMethodAdvice));
        }
    }

    @Override
    public void afterServiceMethodAdvice(ServiceMethodAdvice serviceMethodAdvice,
                                         Method interfaceMethod,
                                         Object[] args,
                                         Object result,
                                         Exception lastOccurredException,
                                         Instantiator postProcessAdvice) {
        if (storeLogDataManager.isEnabled()) {
            process(interfaceMethod,
                    args,
                    result,
                    lastOccurredException,
                    postProcessAdvice,
                    e -> !e.before() && isBoundTo(e, serviceMethodAdvice));
        }
    }

    @Override
    public void beforeMethodInvocation(Method interfaceMethod,
                                       Object[] args,
                                       Object result,
                                       Exception ex,
                                       Instantiator postProcessAdvice) {
        if (storeLogDataManager.isEnabled()) {
            process(interfaceMethod,
                    args,
                    result,
                    ex,
                    postProcessAdvice,
                    e -> e.before() && e.bindToServiceMethodAdvice().equals(PrepareStoreLogData.Default.class));
        }
    }

    @Override
    public void afterMethodInvocation(Method interfaceMethod,
                                      Object[] args,
                                      Object result,
                                      Exception lastOccurredException,
                                      Instantiator postProcessAdvice) {
        if (storeLogDataManager.isEnabled()) {
            process(interfaceMethod,
                    args,
                    result,
                    lastOccurredException,
                    postProcessAdvice,
                    e -> !e.before() && e.bindToServiceMethodAdvice().equals(PrepareStoreLogData.Default.class));
        }
    }

}
