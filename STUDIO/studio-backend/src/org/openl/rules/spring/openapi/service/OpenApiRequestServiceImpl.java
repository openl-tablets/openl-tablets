package org.openl.rules.spring.openapi.service;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import io.swagger.v3.core.util.AnnotationsUtils;
import io.swagger.v3.core.util.ParameterProcessor;
import io.swagger.v3.core.util.ReflectionUtils;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Encoding;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpEntity;
import org.springframework.http.RequestEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ValueConstants;

import org.openl.rules.spring.openapi.model.MethodInfo;
import org.openl.rules.spring.openapi.model.ParameterInfo;
import org.openl.util.CollectionUtils;
import org.openl.util.StringUtils;

/**
 * OpenAPI RequestBody service helps to parse and build OpenAPI request bodies from API annotation and Spring
 * declaration
 *
 * @author Vladyslav Pikus
 */
@Service
@RequiredArgsConstructor
public class OpenApiRequestServiceImpl {

    private final OpenApiParameterServiceImpl apiParameterService;
    private final OpenApiPropertyResolver propertyResolver;

    /**
     * Generates RequestBody from request body parameter or creates request body if requested media type is form
     *
     * @param apiContext       curren OpenAPI context
     * @param methodInfo       controller method info
     * @param formParameters   the list of form parameters
     * @param requestBodyParam request body or empty
     * @return resolved request body or empty
     */
    RequestBody generateRequestBody(OpenApiContext apiContext,
                                           MethodInfo methodInfo,
                                           List<ParameterInfo> formParameters,
                                           ParameterInfo requestBodyParam) {

        RequestBody requestBody = null;
        if (methodInfo.getOperationAnnotation() != null) {
            requestBody = parseRequestBody(methodInfo.getOperationAnnotation().requestBody(),
                    methodInfo,
                    apiContext.getComponents());
        }
        if (requestBody == null) {
            var apiRequestBody = ReflectionUtils.getAnnotation(methodInfo.getMethod(),
                    io.swagger.v3.oas.annotations.parameters.RequestBody.class);
            requestBody = parseRequestBody(apiRequestBody, methodInfo, apiContext.getComponents());
        }

        RequestBody springRequestBody = requestBodyParam != null ? parseSpringRequestBody(requestBodyParam,
                apiContext.getComponents()) : parseFormRequestBody(formParameters, methodInfo, apiContext.getComponents());

        return merge(requestBody, springRequestBody);
    }

    private RequestBody merge(RequestBody first, RequestBody second) {
        if (first == null) {
            return second;
        } else if (second == null) {
            return first;
        }
        if (first.getContent() == null) {
            first.setContent(second.getContent());
        } else if (second.getContent() != null) {
            var currentContent = first.getContent();
            for (var entry : second.getContent().entrySet()) {
                var currentMediaType = currentContent.get(entry.getKey());
                if (currentMediaType == null) {
                    currentContent.addMediaType(entry.getKey(), entry.getValue());
                } else if (currentMediaType.getSchema() == null) {
                    currentMediaType.setSchema(entry.getValue().getSchema());
                }
            }
        }
        return first;
    }

    private RequestBody parseFormRequestBody(List<ParameterInfo> formParamInfos,
                                             MethodInfo methodInfo,
                                             Components components) {
        var objectSchema = new ObjectSchema();
        var encodingMap = new LinkedHashMap<String, Encoding>();

        for (var paramInfo : formParamInfos) {
            // Check if this is a ModelAttribute - if so, expand its fields
            var modelAttribute = paramInfo.getParameterAnnotation(ModelAttribute.class);
            if (modelAttribute != null) {
                expandModelAttributeFields(paramInfo, objectSchema, components);
                continue;
            }
            addFormParameter(paramInfo, objectSchema, encodingMap, components);
        }

        if (CollectionUtils.isNotEmpty(objectSchema.getProperties())) {
            var content = new Content();
            for (String consume : methodInfo.getConsumes()) {
                var mediaType = new MediaType().schema(objectSchema);
                if (!encodingMap.isEmpty()) {
                    mediaType.encoding(encodingMap);
                }
                content.addMediaType(consume, mediaType);
            }
            return new RequestBody().content(content);
        }
        return null;
    }

    private void addFormParameter(ParameterInfo paramInfo,
                                  ObjectSchema objectSchema,
                                  Map<String, Encoding> encodingMap,
                                  Components components) {
        var requestParam = paramInfo.getParameterAnnotation(RequestParam.class);
        var requestPart = paramInfo.getParameterAnnotation(RequestPart.class);
        String name = null;
        boolean required;
        if (requestParam != null) {
            if (StringUtils.isNotBlank(requestParam.name())) {
                name = requestParam.name();
            }
            // A binding default makes the parameter optional, whatever its required attribute says
            required = requestParam.required() && ValueConstants.DEFAULT_NONE.equals(requestParam.defaultValue());
        } else {
            if (StringUtils.isNotBlank(requestPart.name())) {
                name = requestPart.name();
            }
            required = requestPart.required();
        }
        var apiParameter = paramInfo.getParameter();
        if (apiParameter != null) {
            if (StringUtils.isNotBlank(apiParameter.name())) {
                name = apiParameter.name();
            }
            // @Parameter only adds required: its attribute defaults to false, which must not drop the binding's one
            required |= apiParameter.required();
        }
        if (name == null) {
            name = "arg" + paramInfo.getIndex();
        }
        if (required) {
            addRequiredItemIfAbsent(objectSchema, name);
        }

        var parameterType = ParameterProcessor.getParameterType(paramInfo.getParameter(), true);
        if (parameterType == null) {
            parameterType = paramInfo.getType();
        }
        var schema = apiParameterService.resolveSchema(parameterType, components, paramInfo.getJsonView());
        if (apiParameter != null) {
            applyFormParameterAnnotation(schema, apiParameter, name, encodingMap);
        }
        // The binding default (a @RequestParam defaultValue) applies unless the @Parameter/@Schema
        // already set one — form-data properties otherwise dropped it, unlike query parameters.
        applyBindingDefault(schema, requestParam);
        apiParameterService.applyValidationAnnotations(paramInfo, schema);
        objectSchema.addProperty(name, schema);
    }

    private void applyFormParameterAnnotation(io.swagger.v3.oas.models.media.Schema<?> schema,
                                              Parameter apiParameter,
                                              String name,
                                              Map<String, Encoding> encodingMap) {
        if (StringUtils.isNotBlank(apiParameter.description())) {
            schema.setDescription(propertyResolver.resolve(apiParameter.description()));
        }
        applyParameterSchema(schema, apiParameter.schema());
        for (var content : apiParameter.content()) {
            Stream.of(content.encoding())
                    .map(OpenApiRequestServiceImpl::toEncoding)
                    .forEach(encoding -> encodingMap.put(name, encoding));
        }
    }

    private static Encoding toEncoding(io.swagger.v3.oas.annotations.media.Encoding apiEncoding) {
        var encoding = new Encoding();
        if (StringUtils.isNotBlank(apiEncoding.contentType())) {
            encoding.contentType(apiEncoding.contentType());
        }
        if (StringUtils.isNotBlank(apiEncoding.style())) {
            encoding.style(Encoding.StyleEnum.valueOf(apiEncoding.style()));
        }
        if (apiEncoding.explode()) {
            encoding.setExplode(Boolean.TRUE);
        }
        if (apiEncoding.allowReserved()) {
            encoding.setAllowReserved(Boolean.TRUE);
        }
        AnnotationsUtils.getHeaders(apiEncoding.headers(), null).ifPresent(encoding::setHeaders);
        encoding.setExtensions(AnnotationsUtils.getExtensions(apiEncoding.extensions()));
        return encoding;
    }

    private static void applyBindingDefault(io.swagger.v3.oas.models.media.Schema<?> schema,
                                            RequestParam requestParam) {
        if (schema.getDefault() == null && requestParam != null
                && StringUtils.isNotBlank(requestParam.defaultValue())
                && !ValueConstants.DEFAULT_NONE.equals(requestParam.defaultValue())) {
            schema.setDefault(requestParam.defaultValue());
        }
    }

    private RequestBody parseSpringRequestBody(ParameterInfo requestBodyParam, Components components) {
        var methodInfo = requestBodyParam.getMethodInfo();
        var requestBodyAnno = requestBodyParam
                .getParameterAnnotation(org.springframework.web.bind.annotation.RequestBody.class);
        var apiParameter = requestBodyParam.getParameter();
        var requestBody = new RequestBody();
        if (requestBodyAnno != null && requestBodyAnno.required()) {
            requestBody.setRequired(Boolean.TRUE);
        }
        if (apiParameter != null) {
            applyRequestBodyParameter(requestBody, apiParameter);
        }
        var parameterType = ParameterProcessor.getParameterType(requestBodyParam.getParameter(), true);
        if (parameterType == null) {
            parameterType = requestBodyParam.getType();
            if (isRequestBodyType(parameterType)) {
                parameterType = ((ParameterizedType) parameterType).getActualTypeArguments()[0];
            }
        }
        var consumes = resolveConsumes(methodInfo,
                (Class<?>) (parameterType instanceof ParameterizedType pt ? pt.getRawType()
                        : parameterType));
        var parameter = ParameterProcessor.applyAnnotations(null,
                parameterType,
                apiParameter != null ? List.of(apiParameter) : List.of(),
                components,
                new String[0],
                consumes,
                requestBodyParam.getJsonView());
        if (parameter.getContent() != null && !parameter.getContent().isEmpty()) {
            requestBody.setContent(parameter.getContent());
        } else if (parameter.getSchema() != null) {
            var content = new Content();
            Stream.of(consumes).forEach(consume -> {
                var mediaTypeObject = new MediaType();
                mediaTypeObject.setSchema(parameter.getSchema());
                content.addMediaType(consume, mediaTypeObject);
            });
            requestBody.setContent(content);
        }
        return requestBody;
    }

    private void applyRequestBodyParameter(RequestBody requestBody, Parameter apiParameter) {
        if (StringUtils.isNotBlank(apiParameter.ref())) {
            requestBody.set$ref(apiParameter.ref());
        }
        if (StringUtils.isNotBlank(apiParameter.description())) {
            requestBody.setDescription(propertyResolver.resolve(apiParameter.description()));
        }
        if (apiParameter.required()) {
            requestBody.setRequired(Boolean.TRUE);
        }
        if (apiParameter.extensions().length > 0) {
            AnnotationsUtils.getExtensions(apiParameter.extensions()).forEach(requestBody::addExtension);
        }
    }

    private String[] resolveConsumes(MethodInfo methodInfo, Class<?> cl) {
        if (methodInfo.consumesAnyMediaType()) {
            var possibleConsumes = apiParameterService.getMediaTypesForType(cl);
            if (possibleConsumes.length > 0) {
                return possibleConsumes;
            }
        }
        return methodInfo.getConsumes();
    }

    private RequestBody parseRequestBody(io.swagger.v3.oas.annotations.parameters.RequestBody apiRequestBody,
                                         MethodInfo methodInfo,
                                         Components components) {
        if (apiRequestBody == null) {
            return null;
        }
        var requestBody = new RequestBody();
        var empty = true;

        if (StringUtils.isNotBlank(apiRequestBody.ref())) {
            requestBody.set$ref(apiRequestBody.ref());
            empty = false;
        }
        if (StringUtils.isNotBlank(apiRequestBody.description())) {
            requestBody.setDescription(apiRequestBody.description());
            empty = false;
        }
        if (apiRequestBody.required()) {
            requestBody.setRequired(true);
            empty = false;
        }
        if (apiRequestBody.extensions().length > 0) {
            AnnotationsUtils.getExtensions(apiRequestBody.extensions()).forEach(requestBody::addExtension);
            empty = false;
        }

        if (apiRequestBody.content().length > 0) {
            empty = false;
        }

        if (empty) {
            return null;
        }
        AnnotationsUtils
                .getContent(apiRequestBody
                        .content(), new String[0], methodInfo.getConsumes(), null, components, methodInfo.getJsonView())
                .ifPresent(requestBody::setContent);
        return requestBody;
    }

    /**
     * Merges source RequestBody to target
     *
     * @param target target request body
     * @param source source request body
     */
    void mergeRequestBody(RequestBody source, RequestBody target) {
        var targetContent = target.getContent();
        if (targetContent == null) {
            target.setContent(source.getContent());
        } else if (source.getContent() != null) {
            for (var entry : source.getContent().entrySet()) {
                targetContent.addMediaType(entry.getKey(), entry.getValue());
            }
        }
        if (StringUtils.isNotBlank(source.getDescription())) {
            target.description(source.getDescription());
        }
    }

    /**
     * Check if current parameter is RequestBody
     *
     * @param paramInfo method parameter
     * @return is request body or not
     */
    boolean isRequestBody(ParameterInfo paramInfo) {
        return paramInfo.hasAnnotation(org.springframework.web.bind.annotation.RequestBody.class) || isRequestBodyType(
                paramInfo.getType());
    }

    private boolean isRequestBodyType(Type type) {
        if (type instanceof ParameterizedType parameterizedType) {
            var rawType = parameterizedType.getRawType();
            return rawType == HttpEntity.class || rawType == RequestEntity.class;
        }
        return false;
    }

    /**
     * Expands @ModelAttribute parameter fields into form parameters.
     * <p>
     * This method introspects the model attribute class and creates a form parameter for each field it declares.
     * Static fields, such as constants, and inherited fields are left out.
     * It supports:
     * <ul>
     *   <li>Simple types (String, Integer, etc.)</li>
     *   <li>Complex types and nested objects (resolved via schema resolution)</li>
     *   <li>Collections (List, Set, etc.) including complex element types</li>
     *   <li>File uploads (MultipartFile fields)</li>
     *   <li>@Schema annotations on fields for documentation</li>
     *   <li>@Parameter annotations on fields (takes precedence over @Schema)</li>
     *   <li>Jakarta validation annotations (@NotNull, @Size, @Min, @Max, @Pattern, etc.)</li>
     * </ul>
     *
     * @param paramInfo    model attribute parameter info
     * @param objectSchema schema to add properties to
     * @param components   OpenAPI components for schema resolution
     */
    private void expandModelAttributeFields(ParameterInfo paramInfo,
                                            ObjectSchema objectSchema,
                                            Components components) {
        Class<?> modelClass = switch (paramInfo.getType()) {
            case Class<?> c -> c;
            case ParameterizedType pt -> (Class<?>) pt.getRawType();
            case null, default -> null;
        };

        if (modelClass == null) {
            return;
        }

        // The fields the class declares; a constant or a synthetic field is no form field
        for (Field field : modelClass.getDeclaredFields()) {
            if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) {
                continue;
            }

            var fieldName = field.getName();
            var fieldType = field.getGenericType();

            // Check for @Schema annotation on field
            var schemaAnnotation = field.getAnnotation(Schema.class);

            // Check for @Parameter annotation on field (for additional metadata)
            var parameterAnnotation = field.getAnnotation(Parameter.class);

            // Resolve schema for the field
            var schema = apiParameterService.resolveSchema(fieldType, components, paramInfo.getJsonView());

            // Apply @Parameter annotation if present (takes precedence)
            if (parameterAnnotation != null) {
                applyFieldParameterAnnotation(schema, parameterAnnotation, objectSchema, fieldName);
            }
            // Apply @Schema annotation properties if present (if @Parameter wasn't used)
            else if (schemaAnnotation != null) {
                applyFieldSchemaAnnotation(schema, schemaAnnotation, objectSchema, fieldName);
            }

            // Apply validation annotations from field
            applyFieldValidationAnnotations(field, schema, objectSchema, fieldName);

            // Add the field as a property
            objectSchema.addProperty(fieldName, schema);
        }
    }

    private void applyFieldParameterAnnotation(io.swagger.v3.oas.models.media.Schema<?> schema,
                                               Parameter parameterAnnotation,
                                               ObjectSchema objectSchema,
                                               String fieldName) {
        if (StringUtils.isNotBlank(parameterAnnotation.description())) {
            schema.setDescription(propertyResolver.resolve(parameterAnnotation.description()));
        }
        if (parameterAnnotation.required()) {
            addRequiredItemIfAbsent(objectSchema, fieldName);
        }
        // Apply parameter schema properties
        applyParameterSchema(schema, parameterAnnotation.schema());
    }

    private void applyFieldSchemaAnnotation(io.swagger.v3.oas.models.media.Schema<?> schema,
                                            Schema schemaAnnotation,
                                            ObjectSchema objectSchema,
                                            String fieldName) {
        if (StringUtils.isNotBlank(schemaAnnotation.description())) {
            schema.setDescription(propertyResolver.resolve(schemaAnnotation.description()));
        }
        applyParameterSchema(schema, schemaAnnotation);

        // Handle required mode
        if (schemaAnnotation.requiredMode() == Schema.RequiredMode.REQUIRED) {
            addRequiredItemIfAbsent(objectSchema, fieldName);
        }
    }

    private void addRequiredItemIfAbsent(ObjectSchema objectSchema, String fieldName) {
        List<String> required = objectSchema.getRequired();
        if (required == null || !required.contains(fieldName)) {
            objectSchema.addRequiredItem(fieldName);
        }
    }

    /**
     * Applies the swagger {@code @Schema} attributes a form-data property supports onto its resolved
     * schema: the allowable values, a default and an example. Allowable values replace the ones derived
     * from the Java type, so a wire vocabulary that differs from the enum constants — for example a
     * request parameter converted from its wire code — is documented as it is sent, not as it is stored.
     */
    @SuppressWarnings("unchecked")
    private static void applyParameterSchema(io.swagger.v3.oas.models.media.Schema<?> schema, Schema annotation) {
        if (annotation == null) {
            return;
        }
        if (annotation.allowableValues().length > 0) {
            ((io.swagger.v3.oas.models.media.Schema<Object>) schema)
                    .setEnum(new ArrayList<>(List.of(annotation.allowableValues())));
        }
        if (StringUtils.isNotBlank(annotation.defaultValue())) {
            schema.setDefault(annotation.defaultValue());
        }
        if (StringUtils.isNotBlank(annotation.example())) {
            schema.setExample(annotation.example());
        }
    }

    /**
     * Applies validation annotations from a field to the schema
     *
     * @param field        field to extract annotations from
     * @param schema       schema to apply validations to
     * @param objectSchema parent schema for required fields
     * @param fieldName    name of the field
     */
    private void applyFieldValidationAnnotations(Field field,
                                                 io.swagger.v3.oas.models.media.Schema<?> schema,
                                                 ObjectSchema objectSchema,
                                                 String fieldName) {
        // Check for @NotNull, @NotBlank, @NotEmpty
        if (field.isAnnotationPresent(NotNull.class) ||
                field.isAnnotationPresent(NotBlank.class) ||
                field.isAnnotationPresent(NotEmpty.class)) {
            addRequiredItemIfAbsent(objectSchema, fieldName);
        }

        // Check for @Size — apply the facet that matches the constrained type (length facets are for strings only)
        var sizeAnnotation = field.getAnnotation(Size.class);
        if (sizeAnnotation != null) {
            applySizeConstraints(field.getType(), schema, sizeAnnotation.min(), sizeAnnotation.max());
        }

        // Check for @Min / @Max
        var minAnnotation = field.getAnnotation(Min.class);
        if (minAnnotation != null) {
            schema.setMinimum(java.math.BigDecimal.valueOf(minAnnotation.value()));
        }

        var maxAnnotation = field.getAnnotation(Max.class);
        if (maxAnnotation != null) {
            schema.setMaximum(java.math.BigDecimal.valueOf(maxAnnotation.value()));
        }

        // Check for @Pattern
        var patternAnnotation = field.getAnnotation(Pattern.class);
        if (patternAnnotation != null) {
            schema.setPattern(patternAnnotation.regexp());
        }
    }

    /**
     * Applies a {@link Size} constraint using the facet that matches the constrained type. Collections and arrays use
     * item bounds, maps use property bounds, and other types use string length bounds. A length facet has no effect on
     * array or object schemas, so the facet must follow the type.
     *
     * <p>An unset bound (a zero minimum or an unbounded maximum) leaves the corresponding facet empty.
     *
     * @param type   constrained Java type
     * @param schema schema to constrain
     * @param min    minimum size from the constraint
     * @param max    maximum size from the constraint
     */
    private static void applySizeConstraints(Class<?> type,
                                             io.swagger.v3.oas.models.media.Schema<?> schema,
                                             int min,
                                             int max) {
        Integer minValue = min > 0 ? min : null;
        Integer maxValue = max < Integer.MAX_VALUE ? max : null;
        if (Collection.class.isAssignableFrom(type) || type.isArray()) {
            schema.setMinItems(minValue);
            schema.setMaxItems(maxValue);
        } else if (Map.class.isAssignableFrom(type)) {
            schema.setMinProperties(minValue);
            schema.setMaxProperties(maxValue);
        } else {
            schema.setMinLength(minValue);
            schema.setMaxLength(maxValue);
        }
    }

    /**
     * Check if current parameter is ModelAttribute
     *
     * @param paramInfo method parameter
     * @return is model attribute or not
     */
    boolean isModelAttribute(ParameterInfo paramInfo) {
        return paramInfo.hasAnnotation(ModelAttribute.class);
    }
}
