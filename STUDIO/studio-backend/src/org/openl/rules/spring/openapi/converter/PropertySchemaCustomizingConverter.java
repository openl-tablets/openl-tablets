package org.openl.rules.spring.openapi.converter;

import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.stream.Stream;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.util.ObjectMapperFactory;
import io.swagger.v3.core.util.RefUtils;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import org.openl.rules.spring.openapi.service.OpenApiPropertyResolver;
import org.openl.util.StringUtils;

/**
 * Schema customizer. The purpose of this class is to support {@link Deprecated}, {@link Parameter} annotations when
 * they are defined on class properties. Original v3 implementation doesn't support this case. Also, it's used for
 * schema description localization.
 * <p>
 * Unions containing non-object alternatives are emitted without an inferred object type.
 *
 * @author Vladyslav Pikus
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PropertySchemaCustomizingConverter implements ModelConverter {

    private static final String OBJECT_TYPE = "object";

    private final OpenApiPropertyResolver apiPropertyResolver;
    private final ObjectMapper objectMapper;

    public PropertySchemaCustomizingConverter(OpenApiPropertyResolver apiPropertyResolver) {
        this.apiPropertyResolver = apiPropertyResolver;
        this.objectMapper = ObjectMapperFactory.createJson();
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Schema resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        if (chain.hasNext()) {
            var resolvedSchema = chain.next().resolve(type, context, chain);
            if (resolvedSchema == null) {
                return null;
            }
            removeInferredObjectTypeFromUnion(resolvedSchema);
            removeInferredObjectTypeFromUnion(resolvedSchema.getItems());
            if (resolvedSchema.get$ref() != null || (resolvedSchema.getName() != null && OBJECT_TYPE.equals(resolvedSchema.getType()))) {
                customizeProperties(type, context, resolvedSchema);
            }
            if (StringUtils.isNotBlank(resolvedSchema.getDescription())) {
                resolvedSchema.setDescription(apiPropertyResolver.resolve(resolvedSchema.getDescription()));
            }
            return resolvedSchema;
        }
        return null;
    }

    @SuppressWarnings("rawtypes")
    private void customizeProperties(AnnotatedType type, ModelConverterContext context, Schema resolvedSchema) {
        JavaType javaType;
        if (type.getType() instanceof JavaType jacksonType) {
            javaType = jacksonType;
        } else {
            javaType = objectMapper.constructType(type.getType());
        }
        var definition = objectMapper.getSerializationConfig().introspect(javaType);
        BeanDescription deserializationBeanDesc = null;
        Schema definedSchema;
        if (resolvedSchema.get$ref() != null) {
            definedSchema = context.getDefinedModels().get(resolvedSchema.get$ref().substring(Components.COMPONENTS_SCHEMAS_REF.length()));
        } else {
            definedSchema = resolvedSchema;
        }
        for (final var originalProperty : definition.findProperties()) {
            var propSchema = findProperty(definedSchema, originalProperty);
            if (propSchema == null) {
                continue;
            }
            var property = originalProperty;
            if (originalProperty.getPrimaryMember() == null) {
                if (deserializationBeanDesc == null) {
                    deserializationBeanDesc = objectMapper.getDeserializationConfig().introspect(javaType);
                }
                property = deserializationBeanDesc.findProperties().stream()
                        .filter(p -> p.getName().equals(originalProperty.getName()))
                        .findFirst()
                        .orElse(originalProperty);
            }
            customizeProperty(property, propSchema, definedSchema);
        }
        applyDiscriminatorMapping(javaType, definedSchema, context);
    }

    @SuppressWarnings("rawtypes")
    private void customizeProperty(BeanPropertyDefinition property, Schema propSchema, Schema definedSchema) {
        var deprecated = findAnnotation(property, Deprecated.class);
        if (deprecated != null) {
            propSchema.setDeprecated(Boolean.TRUE);
        }
        var paramApi = findAnnotation(property, Parameter.class);
        if (paramApi != null) {
            if (StringUtils.isNotBlank(paramApi.description())) {
                propSchema.setDescription(apiPropertyResolver.resolve(paramApi.description()));
            }
            if (StringUtils.isNotBlank(paramApi.example())) {
                propSchema.setExample(paramApi.example());
            }
            var schemaApi = paramApi.schema();
            if (schemaApi != null && schemaApi.allowableValues().length > 0) {
                propSchema.setEnum(Arrays.asList(schemaApi.allowableValues()));
            }
            if (paramApi.required()
                    && !CollectionUtils.containsInstance(definedSchema.getRequired(), property.getName())) {
                definedSchema.addRequiredItem(property.getName());
            }
        }
        expandEnumKeyedMap(property, propSchema);
    }

    private static void removeInferredObjectTypeFromUnion(Schema<?> schema) {
        if (schema == null || !OBJECT_TYPE.equals(schema.getType()) || CollectionUtils.isEmpty(schema.getOneOf())) {
            return;
        }
        if (schema.getOneOf().stream().anyMatch(PropertySchemaCustomizingConverter::isNonObjectSchema)) {
            schema.setType(null);
        }
    }

    private static boolean isNonObjectSchema(Schema<?> schema) {
        return schema.get$ref() == null && schema.getType() != null && !OBJECT_TYPE.equals(schema.getType());
    }

    @SuppressWarnings("rawtypes")
    private Schema findProperty(Schema definedSchema, BeanPropertyDefinition propertyDefinition) {
        Schema propSchema = null;
        if (definedSchema.getProperties() != null) {
            propSchema = (Schema) definedSchema.getProperties().get(propertyDefinition.getName());
        }
        if (propSchema == null && definedSchema.getAllOf() != null) {
            for (var allOf : definedSchema.getAllOf()) {
                propSchema = findProperty((Schema) allOf, propertyDefinition);
                if (propSchema != null) {
                    break;
                }
            }
        }
        return propSchema;
    }

    /**
     * Generates discriminator with mapping and oneOf from Jackson's {@link JsonTypeInfo} and
     * {@link JsonSubTypes} annotations.
     */
    private void applyDiscriminatorMapping(JavaType javaType, Schema definedSchema, ModelConverterContext context) {
        Class<?> rawClass = javaType.getRawClass();
        var typeInfo = rawClass.getAnnotation(JsonTypeInfo.class);
        var subTypes = rawClass.getAnnotation(JsonSubTypes.class);
        if (typeInfo == null || subTypes == null || typeInfo.use() != JsonTypeInfo.Id.NAME) {
            return;
        }
        var discriminator = getOrCreateDiscriminator(definedSchema, typeInfo);
        var needsMapping = CollectionUtils.isEmpty(discriminator.getMapping());
        var needsOneOf = CollectionUtils.isEmpty(definedSchema.getOneOf());
        if (!needsMapping && !needsOneOf) {
            return;
        }
        var mapping = needsMapping ? new LinkedHashMap<String, String>() : null;
        for (var subType : subTypes.value()) {
            var ref = resolveSubTypeRef(subType, context);
            if (ref == null) {
                continue;
            }
            if (mapping != null) {
                collectSubTypeNames(subType, ref, mapping);
            }
            if (needsOneOf) {
                definedSchema.addOneOfItem(new Schema<>().$ref(ref));
            }
        }
        if (mapping != null) {
            discriminator.setMapping(mapping);
        }
    }

    @SuppressWarnings("rawtypes")
    private static Discriminator getOrCreateDiscriminator(Schema definedSchema, JsonTypeInfo typeInfo) {
        var discriminator = definedSchema.getDiscriminator();
        if (discriminator == null) {
            discriminator = new Discriminator().propertyName(typeInfo.property());
            definedSchema.setDiscriminator(discriminator);
        }
        return discriminator;
    }

    private String resolveSubTypeRef(JsonSubTypes.Type subType, ModelConverterContext context) {
        var subSchema = context.resolve(new AnnotatedType(subType.value()));
        if (subSchema != null && subSchema.getName() != null) {
            return RefUtils.constructRef(subSchema.getName());
        }
        return null;
    }

    private void collectSubTypeNames(JsonSubTypes.Type subType, String ref, LinkedHashMap<String, String> mapping) {
        for (String name : subType.names()) {
            mapping.put(name, ref);
        }
        if (!subType.name().isEmpty()) {
            mapping.put(subType.name(), ref);
        }
    }

    private  <A extends Annotation> A findAnnotation(BeanPropertyDefinition propertyDefinition, Class<A> annotation) {
        return Stream.of(propertyDefinition.getField(), propertyDefinition.getGetter(), propertyDefinition.getSetter())
                .filter(Objects::nonNull)
                .map(member -> member.getAnnotation(annotation))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    /**
     * When a property is a {@code Map} keyed by an enum, the chain produces a generic
     * {@code object} schema with {@code additionalProperties} carrying the value type
     * (e.g. {@code messages: { "[any-key]": [MessageDescription] }}). This rewrites such a
     * schema into one with an explicit property per enum constant so consumers see the
     * actual set of allowed keys (e.g. {@code messages: { INFO: ..., WARN: ..., ERROR: ... }}).
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void expandEnumKeyedMap(BeanPropertyDefinition property, Schema propSchema) {
        var propType = property.getPrimaryType();
        if (propType == null || !propType.isMapLikeType()) {
            return;
        }
        var keyType = propType.getKeyType();
        if (keyType == null || !keyType.isEnumType()) {
            return;
        }
        if (!(propSchema.getAdditionalProperties() instanceof Schema valueSchema)) {
            return;
        }
        var enumClass = keyType.getRawClass();
        var expanded = new LinkedHashMap<String, Schema>();
        for (var constant : enumClass.getEnumConstants()) {
            expanded.put(enumJsonName(enumClass, constant), valueSchema);
        }
        propSchema.setProperties(expanded);
        propSchema.setAdditionalProperties(Boolean.FALSE);
    }

    private static String enumJsonName(Class<?> enumClass, Object constant) {
        var name = ((Enum<?>) constant).name();
        try {
            var jsonProp = enumClass.getField(name).getAnnotation(JsonProperty.class);
            if (jsonProp != null && !jsonProp.value().isEmpty()) {
                return jsonProp.value();
            }
        } catch (NoSuchFieldException ignored) {
            // fall through to the default name
        }
        return name;
    }
}
