package org.openl.rules.ruleservice.storelogdata;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.header.Headers;
import org.jspecify.annotations.Nullable;

import org.openl.binding.MethodUtil;
import org.openl.rules.project.model.RulesDeploy.PublisherType;
import org.openl.rules.ruleservice.core.RuleServiceRuntimeException;
import org.openl.rules.ruleservice.storelogdata.annotation.IncomingTime;
import org.openl.rules.ruleservice.storelogdata.annotation.KafkaMessageHeader;
import org.openl.rules.ruleservice.storelogdata.annotation.MethodName;
import org.openl.rules.ruleservice.storelogdata.annotation.NoConverter;
import org.openl.rules.ruleservice.storelogdata.annotation.NoDateConverter;
import org.openl.rules.ruleservice.storelogdata.annotation.NoStringConverter;
import org.openl.rules.ruleservice.storelogdata.annotation.OutcomingTime;
import org.openl.rules.ruleservice.storelogdata.annotation.Publisher;
import org.openl.rules.ruleservice.storelogdata.annotation.QualifyPublisherType;
import org.openl.rules.ruleservice.storelogdata.annotation.Request;
import org.openl.rules.ruleservice.storelogdata.annotation.Response;
import org.openl.rules.ruleservice.storelogdata.annotation.ServiceName;
import org.openl.rules.ruleservice.storelogdata.annotation.Url;
import org.openl.rules.ruleservice.storelogdata.annotation.Value;
import org.openl.util.ClassUtils;

@Slf4j
public class StoreLogDataMapper {

    private static final Set<Class<? extends Annotation>> CUSTOM_ANNOTATIONS = Set.of(Value.class);
    private static final Set<Class<? extends Annotation>> MAPPING_ANNOTATIONS = Set.of(Publisher.class,
            IncomingTime.class,
            OutcomingTime.class,
            MethodName.class,
            Url.class,
            Request.class,
            Response.class,
            ServiceName.class,
            KafkaMessageHeader.class);

    /** The annotated fields and methods of each entity class, read once per class. */
    private static final ClassValue<List<Mapping>> MAPPINGS = new ClassValue<>() {
        @Override
        protected List<Mapping> computeValue(Class<?> type) {
            return findMappings(type);
        }
    };

    /** The constructors of each converter class that create its instances, found once per class. */
    private static final ClassValue<ConverterConstructors> CONVERTER_CONSTRUCTORS = new ClassValue<>() {
        @Override
        protected ConverterConstructors computeValue(Class<?> type) {
            var constructors = type.getDeclaredConstructors();
            return new ConverterConstructors(findConstructor(constructors, StoreLogData.class),
                    findConstructor(constructors));
        }
    };

    /** The constructor of a converter that takes the log data, and the one without parameters. */
    private record ConverterConstructors(@Nullable Constructor<?> withLogData, @Nullable Constructor<?> plain) {
    }

    /**
     * An annotated field or method of an entity class, with what its annotations tell and how a value is written.
     */
    private record Mapping(Annotation annotation,
                           AnnotatedElement element,
                           Class<? extends Converter<?, ?>> converterClass,
                           @Nullable QualifyPublisherType qualifyPublisherType,
                           Writer writer) {
    }

    /** Writes a value into an entity. */
    @FunctionalInterface
    private interface Writer {
        // A setter of the entity may throw anything, which the caller logs.
        @SuppressWarnings("java:S112")
        void write(Object target, @Nullable Object value) throws Exception;
    }

    public void map(StoreLogData storeLogData, Object target) {
        if (target == null) {
            return;
        }
        for (var mapping : MAPPINGS.get(target.getClass())) {
            if (mapping.annotation() instanceof Value) {
                injectCustomValue(storeLogData, target, mapping);
            } else {
                injectMappedValue(storeLogData, target, mapping);
            }
        }
    }

    /**
     * Returns the annotated fields and methods of the class and its super classes: the mapped ones first, then the
     * custom ones.
     */
    private static List<Mapping> findMappings(Class<?> type) {
        var customMappings = new ArrayList<Mapping>();
        var mappings = new ArrayList<Mapping>();
        for (Class<?> clazz = type; clazz != Object.class; clazz = clazz.getSuperclass()) {
            for (final Method method : clazz.getDeclaredMethods()) {
                processAnnotatedElement(type, customMappings, mappings, method);
            }
            for (final Field field : clazz.getDeclaredFields()) {
                processAnnotatedElement(type, customMappings, mappings, field);
            }
        }
        mappings.addAll(customMappings);
        return List.copyOf(mappings);
    }

    private void injectMappedValue(StoreLogData storeLogData, Object target, Mapping mapping) {
        var annotation = mapping.annotation();
        if (annotation instanceof IncomingTime) {
            injectValue(storeLogData, target, mapping, storeLogData.getIncomingMessageTime());
        } else if (annotation instanceof OutcomingTime) {
            injectValue(storeLogData, target, mapping, storeLogData.getOutcomingMessageTime());
        } else if (annotation instanceof MethodName && storeLogData.getServiceMethod() != null) {
            injectValue(storeLogData, target, mapping, storeLogData.getServiceMethod().getName());
        } else if (annotation instanceof ServiceName) {
            injectValue(storeLogData, target, mapping, storeLogData.getServiceName());
        } else if (annotation instanceof Publisher) {
            injectValue(storeLogData, target, mapping, storeLogData.getPublisherType().toString());
        } else if (annotation instanceof Url) {
            if (storeLogData.getRequestMessage() != null && storeLogData.getRequestMessage().getAddress() != null) {
                injectValue(storeLogData,
                        target,
                        mapping,
                        storeLogData.getRequestMessage().getAddress().toString());
            }
        } else if (annotation instanceof Request) {
            injectValue(storeLogData, target, mapping, getRequest(storeLogData));
        } else if (annotation instanceof Response) {
            injectValue(storeLogData, target, mapping, getResponse(storeLogData));
        } else if (annotation instanceof KafkaMessageHeader kafkaMessageHeader) {
            injectKafkaMessageHeader(storeLogData, target, kafkaMessageHeader, mapping);
        }
    }

    // A when guard is allowed only on a pattern label, not on the constant labels this switch dispatches on.
    @SuppressWarnings("java:S6916")
    private static @Nullable String getRequest(StoreLogData storeLogData) {
        String request = null;
        switch (storeLogData.getPublisherType()) {
            case KAFKA -> {
                // A record without a value, such as a tombstone, has no request
                var consumerRecord = storeLogData.getConsumerRecord();
                if (consumerRecord != null && consumerRecord.value() != null) {
                    request = consumerRecord.value().asText();
                }
            }
            case RESTFUL -> {
                if (storeLogData.getRequestMessage() != null && storeLogData.getRequestMessage()
                        .getPayload() != null) {
                    request = storeLogData.getRequestMessage().getPayload().toString();
                }
            }
            default -> { /* unsupported publisher type */ }
        }
        return request;
    }

    // A when guard is allowed only on a pattern label, not on the constant labels this switch dispatches on.
    @SuppressWarnings("java:S6916")
    private static @Nullable String getResponse(StoreLogData storeLogData) {
        String response = null;
        switch (storeLogData.getPublisherType()) {
            case KAFKA -> {
                if (storeLogData.getDltRecord() != null) {
                    final var bytes = storeLogData.getDltRecord().value();
                    response = new String(bytes, StandardCharsets.UTF_8);
                } else if (storeLogData.getProducerRecord() != null) {
                    try {
                        response = storeLogData.getObjectSerializer()
                                .writeValueAsString(storeLogData.getProducerRecord().value());
                    } catch (ProcessingException e) {
                        throw new RuleServiceRuntimeException(e);
                    }
                }
            }
            case RESTFUL -> {
                if (storeLogData.getResponseMessage() != null && storeLogData.getResponseMessage()
                        .getPayload() != null) {
                    response = storeLogData.getResponseMessage().getPayload().toString();
                }
            }
            default -> { /* unsupported publisher type */ }
        }
        return response;
    }

    private void injectKafkaMessageHeader(StoreLogData storeLogData,
                                          Object target,
                                          KafkaMessageHeader kafkaMessageHeader,
                                          Mapping mapping) {
        if (KafkaMessageHeader.Type.CONSUMER_RECORD.equals(kafkaMessageHeader.type())) {
            if (storeLogData.getConsumerRecord() != null) {
                injectHeaderValue(storeLogData,
                        target,
                        kafkaMessageHeader,
                        mapping,
                        storeLogData.getConsumerRecord().headers());
            }
        } else {
            if (storeLogData.getProducerRecord() != null) {
                injectHeaderValue(storeLogData,
                        target,
                        kafkaMessageHeader,
                        mapping,
                        storeLogData.getProducerRecord().headers());
            } else if (storeLogData.getDltRecord() != null) {
                injectHeaderValue(storeLogData,
                        target,
                        kafkaMessageHeader,
                        mapping,
                        storeLogData.getDltRecord().headers());
            }
        }
    }

    private void injectHeaderValue(StoreLogData storeLogData,
                                   Object target,
                                   KafkaMessageHeader kafkaMessageHeader,
                                   Mapping mapping,
                                   Headers headers) {
        var header = headers.lastHeader(kafkaMessageHeader.value());
        if (header != null) {
            injectValue(storeLogData, target, mapping, header.value());
        }
    }

    private void injectCustomValue(StoreLogData storeLogData, Object target, Mapping mapping) {
        var valueAnnotation = (Value) mapping.annotation();
        if (StoreLogDataConverter.class.isAssignableFrom(valueAnnotation.converter())) {
            injectValue(storeLogData, target, mapping, storeLogData);
        } else {
            injectValue(storeLogData, target, mapping, storeLogData.getCustomValues().get(valueAnnotation.value()));
        }
    }

    private static void processAnnotatedElement(Class<?> type,
                                                List<Mapping> customMappings,
                                                List<Mapping> mappings,
                                                final AnnotatedElement annotatedElement) {
        for (Class<? extends Annotation> annotationClass : CUSTOM_ANNOTATIONS) {
            var annotation = annotatedElement.getAnnotation(annotationClass);
            if (annotation != null) {
                customMappings.add(toMapping(type, annotation, annotatedElement));
            }
        }
        for (Class<? extends Annotation> annotationClass : MAPPING_ANNOTATIONS) {
            var annotation = annotatedElement.getAnnotation(annotationClass);
            if (annotation != null) {
                mappings.add(toMapping(type, annotation, annotatedElement));
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Mapping toMapping(Class<?> type, Annotation annotation, AnnotatedElement annotatedElement) {
        Class<? extends Converter<?, ?>> converterClass;
        try {
            var converterMethod = annotation.annotationType().getMethod("converter");
            converterClass = (Class<? extends Converter<?, ?>>) converterMethod.invoke(annotation);
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException e) {
            throw new IllegalStateException(
                    "Invalid annotation is used! Property 'converter' is not found in '%s'.".formatted(
                            annotation.getClass().getTypeName()));
        }
        var qualifyPublisherType = annotatedElement.getAnnotation(QualifyPublisherType.class);
        var writer = annotatedElement instanceof Method method ? methodWriter(method)
                : fieldWriter(type, ((Field) annotatedElement).getName());
        return new Mapping(annotation, annotatedElement, converterClass, qualifyPublisherType, writer);
    }

    /**
     * Writes through the setter of an annotated getter, which a {@code null} does not call for a primitive, or else
     * through the annotated method itself.
     *
     * <p>A getter is named {@code getX}, or {@code isX} when it returns a {@code boolean}.
     */
    private static Writer methodWriter(Method method) {
        var property = getterProperty(method);
        if (property != null) {
            try {
                var setter = method.getDeclaringClass().getMethod("set" + property, method.getReturnType());
                var primitive = setter.getParameterTypes()[0].isPrimitive();
                return (target, value) -> {
                    if (value != null || !primitive) {
                        setter.invoke(target, value);
                    }
                };
            } catch (NoSuchMethodException ignored) {
                // no corresponding setter; the method itself is invoked
            }
        }
        return method::invoke;
    }

    /** Returns the capitalized property name of a getter, or {@code null} when the method is no getter. */
    private static @Nullable String getterProperty(Method method) {
        if (method.getParameterCount() > 0) {
            return null;
        }
        var name = method.getName();
        if (name.startsWith("get")) {
            return name.substring(3);
        }
        return name.startsWith("is") && method.getReturnType() == boolean.class ? name.substring(2) : null;
    }

    /**
     * Writes an annotated field as {@link ClassUtils#set(Object, String, Object)} does: into the public field of the
     * name, or through its setter. The setter is looked up for each value only when several setters of the name take
     * one argument, since the type of the value then picks the setter.
     */
    private static Writer fieldWriter(Class<?> type, String fieldName) {
        try {
            var publicField = type.getField(fieldName);
            return publicField::set;
        } catch (NoSuchFieldException ignored) {
            // no public field; written through the setter
        }
        var setterName = ClassUtils.setter(fieldName);
        var setters = Arrays.stream(type.getMethods())
                .filter(method -> method.getName().equals(setterName) && method.getParameterCount() == 1)
                .toList();
        if (setters.size() != 1) {
            return (target, value) -> ClassUtils.set(target, fieldName, value);
        }
        var setter = setters.getFirst();
        return (target, value) -> {
            try {
                setter.invoke(target, value);
            } catch (InvocationTargetException e) {
                if (e.getTargetException() instanceof Exception exception) {
                    throw exception;
                }
                throw e;
            }
        };
    }

    private void injectValue(StoreLogData storeLogData, Object target, Mapping mapping, Object value) {
        var qualifyPublisherType = mapping.qualifyPublisherType();
        if (qualifyPublisherType != null && !matchPublisherType(qualifyPublisherType.value(),
                storeLogData.getPublisherType())) {
            return;
        }

        var converterClass = mapping.converterClass();
        Object convertedValue = value;
        if (!(NoConverter.class == converterClass || NoStringConverter.class == converterClass || NoDateConverter.class == converterClass)) {
            convertedValue = convertValue(storeLogData, converterClass, mapping.element(), value);
        }
        try {
            mapping.writer().write(target, convertedValue);
        } catch (Exception e) {
            if (log.isErrorEnabled()) {
                log.error("Failed on set a value! Please, check that the element '{}' is annotated correctly.",
                        getAnnotatedElementRef(mapping.element()),
                        e);
            }
        }

    }

    /**
     * Converts the value with a new instance of the converter class. Returns {@code null} when the converter cannot
     * be created or fails.
     */
    private @Nullable Object convertValue(StoreLogData storeLogData,
                                          Class<? extends Converter<?, ?>> converterClass,
                                          AnnotatedElement annotatedElement,
                                          Object value) {
        var converter = newConverter(storeLogData, converterClass);
        if (converter == null) {
            return null;
        }
        try {
            return converter.apply(value);
        } catch (Exception e) {
            if (log.isErrorEnabled()) {
                log.error(
                        "Failed on type conversion for annotated element '{}'! Null value is used as a result.",
                        getAnnotatedElementRef(annotatedElement), e);
            }
            return null;
        }
    }

    /**
     * Creates a converter with its constructor that takes the log data, or with the one without parameters when it
     * has none or it fails. Returns {@code null} when the converter cannot be created.
     */
    @SuppressWarnings("unchecked")
    private static @Nullable Converter<Object, Object> newConverter(StoreLogData storeLogData,
                                                                    Class<? extends Converter<?, ?>> converterClass) {
        var constructors = CONVERTER_CONSTRUCTORS.get(converterClass);
        if (constructors.withLogData() != null) {
            try {
                return (Converter<Object, Object>) constructors.withLogData().newInstance(storeLogData);
            } catch (Exception ignored) {
                // The constructor without parameters is tried next
            }
        }
        try {
            if (constructors.plain() == null) {
                throw new NoSuchMethodException(converterClass.getTypeName() + ".<init>()");
            }
            return (Converter<Object, Object>) constructors.plain().newInstance();
        } catch (Exception e) {
            if (log.isErrorEnabled()) {
                log.error(
                        "Converter class instantiation is failed. Please, check that class '{}' is not abstract and has a default constructor.",
                        converterClass.getTypeName(), e);
            }
            return null;
        }
    }

    private static @Nullable Constructor<?> findConstructor(Constructor<?>[] constructors,
                                                            Class<?>... parameterTypes) {
        return Arrays.stream(constructors)
                .filter(constructor -> Arrays.equals(constructor.getParameterTypes(), parameterTypes))
                .findFirst()
                .orElse(null);
    }

    private String getAnnotatedElementRef(AnnotatedElement annotatedElement) {
        if (annotatedElement instanceof Method method) {
            return MethodUtil.printQualifiedMethodName(method);
        } else if (annotatedElement instanceof Field field) {
            return field.getDeclaringClass().getTypeName() + "." + field.getName();
        }
        throw new IllegalStateException("Wrong type of annotated element! Only methods and fields are supported.");
    }

    private boolean matchPublisherType(org.openl.rules.ruleservice.storelogdata.annotation.PublisherType[] value,
                                       PublisherType publisherType) {
        return switch (publisherType) {
            case KAFKA -> Arrays.asList(value)
                        .contains(org.openl.rules.ruleservice.storelogdata.annotation.PublisherType.KAFKA);
            case RESTFUL -> Arrays.asList(value)
                        .contains(org.openl.rules.ruleservice.storelogdata.annotation.PublisherType.RESTFUL);
        };
    }
}
