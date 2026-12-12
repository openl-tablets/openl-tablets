package org.openl.rules.ruleservice.storelogdata;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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

    /** The advices of each method of a service interface, read once: reading them copies the annotations. */
    private static final ClassValue<Map<Method, PrepareStoreLogData[]>> ADVICES = new ClassValue<>() {
        @Override
        protected Map<Method, PrepareStoreLogData[]> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };
    /** What each annotation injects into an advice class, read once: reading it copies the fields and methods. */
    private static final ClassValue<Map<Class<? extends Annotation>, Injections>> INJECTIONS = new ClassValue<>() {
        @Override
        protected Map<Class<? extends Annotation>, Injections> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };

    private final StoreLogDataManager storeLogDataManager;

    public void process(Method interfaceMethod,
                        Object[] args,
                        Object result,
                        Exception lastOccurredException,
                        Instantiator postProcessAdvice,
                        Predicate<PrepareStoreLogData> predicate) {

        var annotations = ADVICES.get(interfaceMethod.getDeclaringClass())
                .computeIfAbsent(interfaceMethod, method -> method.getAnnotationsByType(PrepareStoreLogData.class));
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
        for (var field : injections(target, annotationClass).fields()) {
            var resource = lazyResource.get(field.getAnnotation(annotationClass));
            if (resource == null) {
                return false;
            }
            ClassUtils.set(target, field.getName(), resource);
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
        for (var method : injections(target, annotationClass).methods()) {
            var resource = lazyResource.get(method.getAnnotation(annotationClass));
            if (resource == null) {
                return false;
            }
            method.invoke(target, resource);
        }
        return true;
    }

    private static Injections injections(Object target, Class<? extends Annotation> annotationClass) {
        var type = target.getClass();
        return INJECTIONS.get(type).computeIfAbsent(annotationClass, annotation -> Injections.of(type, annotation));
    }

    /**
     * The fields and the single-parameter methods of a class that an annotation marks to take a resource: the
     * fields of the class and of its super classes, and the public methods.
     */
    private record Injections(List<Field> fields, List<Method> methods) {

        static Injections of(Class<?> type, Class<? extends Annotation> annotationClass) {
            var fields = new ArrayList<Field>();
            for (var cls = type; cls != Object.class; cls = cls.getSuperclass()) {
                for (var field : cls.getDeclaredFields()) {
                    if (field.isAnnotationPresent(annotationClass)) {
                        fields.add(field);
                    }
                }
            }
            var methods = new ArrayList<Method>();
            for (var method : type.getMethods()) {
                if (method.getParameterCount() == 1 && method.isAnnotationPresent(annotationClass)) {
                    methods.add(method);
                }
            }
            return new Injections(List.copyOf(fields), List.copyOf(methods));
        }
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
