package org.openl.rules.serialization;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicLong;
import jakarta.xml.bind.annotation.XmlSeeAlso;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.AnnotationIntrospector;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.introspect.AnnotationIntrospectorPair;
import com.fasterxml.jackson.databind.introspect.JacksonAnnotationIntrospector;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.type.TypeFactory;
import com.fasterxml.jackson.databind.util.StdDateFormat;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.module.jakarta.xmlbind.JakartaXmlBindAnnotationIntrospector;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import groovy.lang.GroovyObject;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;

import org.openl.classloader.ClassLoaderUtils;
import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.ruleservice.databinding.annotation.JacksonBindingConfigurationUtils;
import org.openl.rules.ruleservice.databinding.annotation.MixInClass;
import org.openl.rules.serialization.jackson.SubtypeMixin;
import org.openl.rules.serialization.spr.SpreadsheetResultBeanSerializer;
import org.openl.util.StringUtils;
import org.openl.util.generation.InterfaceTransformer;

@Slf4j
public class JacksonObjectMapperFactoryBean {

    private static final AtomicLong incrementer = new AtomicLong();

    private static final DefaultTypingMode DEFAULT_VALUE_FOR_DEFAULT_TYPING_MODE = DefaultTypingMode.JAVA_LANG_OBJECT;


    @Getter
    private DefaultTypingMode defaultTypingMode = DEFAULT_VALUE_FOR_DEFAULT_TYPING_MODE;

    @Getter
    @Setter
    private DateFormat defaultDateFormat = new StdDateFormat();

    @Setter
    private JsonInclude.Include serializationInclusion;

    @Getter
    @Setter
    private Set<String> overrideTypes;

    @Getter
    @Setter
    private Set<Class<?>> overrideClasses;

    @Getter
    @Setter
    private boolean failOnUnknownProperties;

    @Getter
    @Setter
    private boolean failOnEmptyBeans = SerializationFeature.FAIL_ON_EMPTY_BEANS.enabledByDefault();

    @Getter
    @Setter
    private boolean polymorphicTypeValidation;

    @Getter
    @Setter
    private boolean caseInsensitiveProperties = MapperFeature.ACCEPT_CASE_INSENSITIVE_PROPERTIES.enabledByDefault();

    @Setter
    private ClassLoader classLoader;

    @Getter
    private JsonTypeInfo.Id jsonTypeInfoId = JsonTypeInfo.Id.CLASS;

    @Getter
    @Setter
    private String typingPropertyName = JsonTypeInfo.Id.CLASS.getDefaultPropertyName();

    private Class<?> enhanceMixInClassWithSubTypes(Class<?> classFor,
                                                   Class<?> originalMixInClass,
                                                   Set<Class<?>> classes,
                                                   ClassLoader classLoader) {
        Class<?> originalClass = originalMixInClass;
        if (originalClass == null) {
            originalClass = SubtypeMixin.class;
        }
        List<Class<?>> subTypeClasses = new ArrayList<>();
        Class<?> parentTypeClass = null;
        for (Class<?> x : classes) {
            if (x.getSuperclass() == classFor) {
                subTypeClasses.add(x);
            }
            if (x == classFor.getSuperclass()) {
                parentTypeClass = x;
            }
        }
        var resolvedTypingPropertyName = DefaultTypingMode.DISABLED.equals(getDefaultTypingMode())
                ? null
                : resolveTypingPropertyName();
        var key = new SubtypeMixInKey(classFor.getName(),
                originalClass.getName(),
                parentTypeClass == null ? null : parentTypeClass.getName(),
                subTypeClasses.stream().map(Class::getName).sorted().toList(),
                getJsonTypeInfoId(),
                resolvedTypingPropertyName);
        var mixInClass = originalClass;
        var parentClass = parentTypeClass;
        return GeneratedMixIns.get(classLoader, key, () -> generateMixInClassWithSubTypes(classFor,
                mixInClass,
                parentClass,
                subTypeClasses,
                resolvedTypingPropertyName,
                classLoader));
    }

    /** What a mix-in class with the subtypes of a type is generated from, by names. */
    private record SubtypeMixInKey(String type,
                                   String mixIn,
                                   String parentType,
                                   List<String> subTypes,
                                   JsonTypeInfo.Id jsonTypeInfoId,
                                   String typingPropertyName) {
    }

    private Class<?> generateMixInClassWithSubTypes(Class<?> classFor,
                                                    Class<?> originalClass,
                                                    Class<?> parentTypeClass,
                                                    List<Class<?>> subTypeClasses,
                                                    String typingPropertyName,
                                                    ClassLoader classLoader) {
        String className = classFor.getName() + "$EnhancedMixInClassWithSubTypes$" + incrementer.getAndIncrement();
        ClassWriter classWriter = new ClassWriter(0);
        ClassVisitor classVisitor = new SubtypeMixInClassWriter(classWriter,
                originalClass,
                parentTypeClass,
                subTypeClasses.toArray(new Class<?>[0]),
                getJsonTypeInfoId(),
                typingPropertyName);
        InterfaceTransformer transformer = new InterfaceTransformer(originalClass, className);
        transformer.accept(classVisitor);
        classWriter.visitEnd();
        try {
            return ClassLoaderUtils.defineClass(className, classWriter.toByteArray(), classLoader);
        } catch (Exception e1) {
            throw new IllegalStateException(e1);
        }
    }

    public ObjectMapper createJacksonObjectMapper() throws ClassNotFoundException {
        ObjectMapper mapper = JsonMapper.builder()
                .enable(MapperFeature.IGNORE_DUPLICATE_MODULE_REGISTRATIONS)
                .configure(MapperFeature.ACCEPT_CASE_INSENSITIVE_PROPERTIES, isCaseInsensitiveProperties())
                .enable(MapperFeature.ALLOW_EXPLICIT_PROPERTY_RENAMING)
                .build();
        mapper.setTimeZone(TimeZone.getDefault());

        TypeFactory typeFactory = TypeFactory.defaultInstance().withClassLoader(getClassLoader());
        mapper.setTypeFactory(typeFactory);

        mapper.registerModule(new ParameterNamesModule())
                .registerModule(new Jdk8Module())
                .registerModule(new JavaTimeModule());

        mapper.registerModule(new SimpleModule()
                .addSerializer(Double.class, new PlainDoubleSerializer(Double.class))
                .addSerializer(Double.TYPE, new PlainDoubleSerializer(Double.TYPE))
                .addSerializer(Float.class, new PlainFloatSerializer())
                .addSerializer(Float.TYPE, new PlainFloatSerializer())
                .addDeserializer(Comparable.class, new ComparableDeserializer())
                .setSerializerModifier(SpreadsheetResultBeanSerializer.modifier()));

        AnnotationIntrospector primaryIntrospector = new JacksonAnnotationIntrospector();
        var secondaryIntrospector = new JakartaXmlBindAnnotationIntrospector(
                TypeFactory.defaultInstance());

        if (serializationInclusion != null) {
            mapper.setDefaultPropertyInclusion(serializationInclusion);
            secondaryIntrospector.setNonNillableInclusion(serializationInclusion);
        }

        AnnotationIntrospector introspector = new AnnotationIntrospectorPair(primaryIntrospector,
                secondaryIntrospector);

        mapper.setAnnotationIntrospector(introspector);

        BasicPolymorphicTypeValidator.Builder basicPolymorphicTypeValidatorBuilder = null;
        final boolean validatePolymorphicTypes = isPolymorphicTypeValidation();
        if (validatePolymorphicTypes) {
            basicPolymorphicTypeValidatorBuilder = BasicPolymorphicTypeValidator.builder();
            basicPolymorphicTypeValidatorBuilder.allowIfSubTypeIsArray();
            basicPolymorphicTypeValidatorBuilder.allowIfBaseType(IRulesRuntimeContext.class);
            basicPolymorphicTypeValidatorBuilder.allowIfSubType(IRulesRuntimeContext.class);
            basicPolymorphicTypeValidatorBuilder.allowIfBaseType(DefaultRulesRuntimeContext.class);
            basicPolymorphicTypeValidatorBuilder.allowIfSubType(DefaultRulesRuntimeContext.class);
        }

        var loadedOverrideClasses = loadOverrideClasses();
        Set<Class<?>> allOverrideClasses = extractOverrideClasses(loadedOverrideClasses,
                basicPolymorphicTypeValidatorBuilder,
                validatePolymorphicTypes);

        addConfigurationMixIns(mapper, loadedOverrideClasses);

        if (!DefaultTypingMode.DISABLED.equals(getDefaultTypingMode())) {
            ObjectMapper.DefaultTyping defaultTyping = switch (getDefaultTypingMode()) {
                case NON_FINAL -> ObjectMapper.DefaultTyping.NON_FINAL;
                case NON_FINAL_AND_ENUMS -> ObjectMapper.DefaultTyping.NON_FINAL_AND_ENUMS;
                case OBJECT_AND_NON_CONCRETE -> ObjectMapper.DefaultTyping.OBJECT_AND_NON_CONCRETE;
                case NON_CONCRETE_AND_ARRAYS -> ObjectMapper.DefaultTyping.NON_CONCRETE_AND_ARRAYS;
                case JAVA_LANG_OBJECT -> ObjectMapper.DefaultTyping.JAVA_LANG_OBJECT;
                default -> null;
            };
            mapper.activateDefaultTypingAsProperty(
                    validatePolymorphicTypes ? basicPolymorphicTypeValidatorBuilder.build()
                            : LaissezFaireSubTypeValidator.instance,
                    defaultTyping,
                    resolveTypingPropertyName());
        } else {
            mapper.deactivateDefaultTyping();
        }

        mapper.addMixIn(GroovyObject.class, org.openl.rules.serialization.jackson.groovy.lang.GroovyObject.class);

        for (Class<?> clazz : allOverrideClasses) {
            Class<?> subtypeMixInClass = enhanceMixInClassWithSubTypes(clazz,
                    mapper.findMixInClassFor(clazz),
                    allOverrideClasses,
                    getClassLoader());
            mapper.addMixIn(clazz, subtypeMixInClass);
        }

        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, isFailOnUnknownProperties());
        mapper.configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, isFailOnEmptyBeans());
        mapper.configure(SerializationFeature.WRITE_ENUMS_USING_TO_STRING, false); // OpenL uses ENUMs names
        mapper.disable(SerializationFeature.FAIL_ON_UNWRAPPED_TYPE_IDENTIFIERS);
        mapper.configure(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN, true);
        mapper.disable(SerializationFeature.WRITE_DATES_WITH_CONTEXT_TIME_ZONE);
        mapper.disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE);

        if (getDefaultDateFormat() != null) {
            mapper.setDateFormat(getDefaultDateFormat());
        }

        return mapper;
    }

    /**
     * Registers the configuration classes annotated with {@link MixInClass} as mix-ins of the types they name. A type
     * named by a class name that cannot be loaded is skipped.
     */
    private void addConfigurationMixIns(ObjectMapper mapper, List<Class<?>> loadedOverrideClasses) {
        for (Class<?> clazz : loadedOverrideClasses) {
            MixInClass mixInRulesClass = JacksonBindingConfigurationUtils.isConfiguration(clazz)
                    ? clazz.getAnnotation(MixInClass.class)
                    : null;
            if (mixInRulesClass != null) {
                Arrays.stream(mixInRulesClass.types()).forEach(forClass -> mapper.addMixIn(forClass, clazz));
                for (String className : mixInRulesClass.value()) {
                    try {
                        Class<?> useForClass = loadClass(className);
                        mapper.addMixIn(useForClass, clazz);
                    } catch (ClassNotFoundException e) {
                        log.warn("Class '{}' is not found.", className, e);
                    }
                }
            }
        }
    }

    private String resolveTypingPropertyName() {
        return StringUtils.isNotBlank(getTypingPropertyName()) ? getTypingPropertyName()
                : JsonTypeInfo.Id.CLASS.getDefaultPropertyName();
    }

    /**
     * Loads the override types, then adds the override classes.
     */
    private List<Class<?>> loadOverrideClasses() throws ClassNotFoundException {
        List<Class<?>> classes = new ArrayList<>();
        if (getOverrideTypes() != null) {
            for (String className : getOverrideTypes()) {
                classes.add(loadClass(className));
            }
        }
        if (getOverrideClasses() != null) {
            classes.addAll(getOverrideClasses());
        }
        return classes;
    }

    private Set<Class<?>> extractOverrideClasses(List<Class<?>> loadedOverrideClasses,
                                                 BasicPolymorphicTypeValidator.Builder basicPolymorphicTypeValidatorBuilder,
                                                 boolean polymorphicTypeValidation) {
        Set<Class<?>> classes = new HashSet<>();
        for (Class<?> clazz : loadedOverrideClasses) {
            registerOverrideClass(basicPolymorphicTypeValidatorBuilder, polymorphicTypeValidation, classes, clazz);
        }
        return classes;
    }

    private void registerOverrideClass(BasicPolymorphicTypeValidator.Builder basicPolymorphicTypeValidatorBuilder,
                                       boolean polymorphicTypeValidation,
                                       Set<Class<?>> classes,
                                       Class<?> clazz) {
        if (clazz == null || classes.contains(clazz) || JacksonBindingConfigurationUtils.isConfiguration(clazz)) {
            return;
        }
        classes.add(clazz);
        if (polymorphicTypeValidation) {
            basicPolymorphicTypeValidatorBuilder.allowIfBaseType(clazz);
            basicPolymorphicTypeValidatorBuilder.allowIfSubType(clazz);
        }
        XmlSeeAlso xmlSeeAlso = clazz.getAnnotation(XmlSeeAlso.class);
        if (xmlSeeAlso != null) {
            for (Class<?> cls : xmlSeeAlso.value()) {
                registerOverrideClass(basicPolymorphicTypeValidatorBuilder, polymorphicTypeValidation, classes, cls);
            }
        }
    }

    private Class<?> loadClass(String className) throws ClassNotFoundException {
        return getClassLoader().loadClass(className);
    }

    public void setDefaultTypingMode(DefaultTypingMode defaultTypingMode) {
        this.defaultTypingMode = Objects.requireNonNullElse(defaultTypingMode, DEFAULT_VALUE_FOR_DEFAULT_TYPING_MODE);
    }

    public ClassLoader getClassLoader() {
        if (classLoader == null) {
            return Thread.currentThread().getContextClassLoader();
        }
        return classLoader;
    }

    public void setJsonTypeInfoId(JsonTypeInfo.Id jsonTypeInfoId) {
        if (jsonTypeInfoId == null) {
            throw new IllegalArgumentException("jsonTypeInfoId cannot be null");
        }
        this.jsonTypeInfoId = jsonTypeInfoId;
    }
}
