package org.openl.rules.spring.openapi.service;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import com.fasterxml.jackson.annotation.JsonView;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.util.ParameterProcessor;
import io.swagger.v3.core.util.ReflectionUtils;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ValueConstants;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

import org.openl.rules.spring.openapi.model.MethodInfo;
import org.openl.rules.spring.openapi.model.ParameterInfo;
import org.openl.util.CollectionUtils;
import org.openl.util.StringUtils;

/**
 * OpenAPI Parameter service helps to parse and build OpenAPI parameters from API annotation and Spring declaration
 *
 * @author Vladyslav Pikus
 */
@Service
public class OpenApiParameterServiceImpl implements DisposableBean {

    /**
     * Header parameters with these (case-insensitive) names are ignored by the OpenAPI specification; their values are
     * conveyed by the request/response media types and the security schemes.
     */
    private static final Set<String> IGNORED_HEADERS = Set.of("accept", "content-type", "authorization");

    private final OpenApiPropertyResolver apiPropertyResolver;
    private final RequestMappingHandlerAdapter mappingHandlerAdapter;
    private final List<ModelConverter> registeredModelConverters;

    @Autowired
    public OpenApiParameterServiceImpl(Optional<List<ModelConverter>> modelConverters,
                                       OpenApiPropertyResolver apiPropertyResolver,
                                       RequestMappingHandlerAdapter mappingHandlerAdapter) {
        this.apiPropertyResolver = apiPropertyResolver;
        this.mappingHandlerAdapter = mappingHandlerAdapter;
        this.registeredModelConverters = modelConverters.orElseGet(List::of)
                .stream()
                .map(OpenApiParameterServiceImpl::serviceOwnedConverter)
                .toList();
        // iter from last to the first element because ModelConverters::addConverter always add to the first place.
        // But we need to keep original priority order
        for (var i = registeredModelConverters.size() - 1; i > -1; i--) {
            ModelConverters.getInstance().addConverter(registeredModelConverters.get(i));
        }
    }

    @Override
    public void destroy() {
        registeredModelConverters.forEach(ModelConverters.getInstance()::removeConverter);
    }

    private static ModelConverter serviceOwnedConverter(ModelConverter delegate) {
        return new ModelConverter() {
            @Override
            public Schema resolve(AnnotatedType type,
                                  ModelConverterContext context,
                                  Iterator<ModelConverter> chain) {
                return delegate.resolve(type, context, chain);
            }

            @Override
            public boolean isOpenapi31() {
                return delegate.isOpenapi31();
            }
        };
    }

    /**
     * Parses {@link Parameter} from all places in the method e.g. {@link io.swagger.v3.oas.models.Operation},
     * {@link io.swagger.v3.oas.annotations.Parameter}, and method parameters
     *
     * @param apiContext current OpenAPI context
     * @param paramInfos the list of query, cookie, path and header method parameters
     * @return collection of parsed parameters
     */
    Collection<Parameter> generateParameters(OpenApiContext apiContext,
                                             MethodInfo methodInfo,
                                             List<ParameterInfo> paramInfos,
                                             Set<io.swagger.v3.oas.annotations.Parameter> ignore) {
        var parameters = new LinkedHashMap<PKey, Parameter>();

        // process Parameters from Open API Operation annotation
        if (methodInfo.getOperationAnnotation() != null) {
            putApiParameters(parameters,
                    Arrays.asList(methodInfo.getOperationAnnotation().parameters()),
                    ignore,
                    apiContext,
                    methodInfo);
        }

        // process API Parameters from method
        var apiParameters = ReflectionUtils.getRepeatableAnnotations(methodInfo.getMethod(),
                io.swagger.v3.oas.annotations.Parameter.class);
        if (apiParameters != null) {
            putApiParameters(parameters, apiParameters, ignore, apiContext, methodInfo);
        }

        // process method parameters
        for (var paramInfo : paramInfos) {
            var wrappedParam = parseParameter(paramInfo, methodInfo, apiContext.getComponents());
            if (wrappedParam.isPresent()) {
                var param = wrappedParam.get();
                var key = PKey.of(param);
                var duplicatedParam = parameters.get(key);
                if (duplicatedParam == null) {
                    parameters.put(key, param);
                } else {
                    mergeParameters(duplicatedParam, param);
                }
            } else {
                var parametersAnno = AnnotatedElementUtils.findMergedAnnotation(paramInfo.getMethodParameter().getParameter(),
                        io.swagger.v3.oas.annotations.Parameters.class);
                if (parametersAnno != null) {
                    putApiParameters(parameters, Arrays.asList(parametersAnno.value()), ignore, apiContext, methodInfo);
                }
            }
        }
        // Drop the Accept, Content-Type and Authorization header parameters that the OpenAPI specification ignores,
        // regardless of whether they came from a method argument or a swagger @Parameter / @Operation annotation.
        return parameters.values().stream()
                .filter(parameter -> !isReservedHeader(parameter))
                .toList();
    }

    /**
     * Parses the swagger {@code @Parameter} annotations that are not ignored and adds each one unless a parameter with
     * the same name and location is already present.
     */
    private void putApiParameters(Map<PKey, Parameter> parameters,
                                  Iterable<io.swagger.v3.oas.annotations.Parameter> apiParameters,
                                  Set<io.swagger.v3.oas.annotations.Parameter> ignore,
                                  OpenApiContext apiContext,
                                  MethodInfo methodInfo) {
        for (var apiParameter : apiParameters) {
            if (ignore.contains(apiParameter)) {
                continue;
            }
            var parameter = parseParameter(methodInfo, apiParameter, apiContext.getComponents());
            parameters.putIfAbsent(PKey.of(parameter), parameter);
        }
    }

    private void mergeParameters(Parameter firstParam, Parameter secondParam) {
        if (firstParam.getRequired() == null && Boolean.TRUE.equals(secondParam.getRequired())) {
            firstParam.setRequired(Boolean.TRUE);
        }
        if (firstParam.get$ref() != null) {
            return;
        }
        if (secondParam.get$ref() != null) {
            firstParam.set$ref(secondParam.get$ref());
            return;
        }
        if (firstParam.getContent() == null && secondParam.getContent() != null) {
            firstParam.setContent(secondParam.getContent());
        }
        if (firstParam.getSchema() == null && secondParam.getSchema() != null) {
            firstParam.setSchema(secondParam.getSchema());
        }
    }

    private Parameter parseParameter(MethodInfo methodInfo,
                                     io.swagger.v3.oas.annotations.Parameter apiParameter,
                                     Components components) {
        var parameter = new Parameter();

        if (StringUtils.isNotBlank(apiParameter.ref())) {
            parameter.set$ref(apiParameter.ref());
            return parameter;
        }

        var type = ParameterProcessor.getParameterType(apiParameter);
        ParameterProcessor.applyAnnotations(parameter,
                type,
                List.of(apiParameter),
                components,
                new String[0],
                methodInfo.getConsumes(),
                methodInfo.getJsonView());

        if (StringUtils.isNotBlank(parameter.getDescription())) {
            parameter.description(apiPropertyResolver.resolve(parameter.getDescription()));
        }

        return parameter;
    }

    private Optional<Parameter> parseParameter(ParameterInfo paramInfo, MethodInfo methodInfo, Components components) {
        var requestParam = paramInfo.getParameterAnnotation(RequestParam.class);
        var pathVar = paramInfo.getParameterAnnotation(PathVariable.class);
        var requestHeader = paramInfo.getParameterAnnotation(RequestHeader.class);
        var cookieValue = paramInfo.getParameterAnnotation(CookieValue.class);

        var parameter = new Parameter();
        var empty = true;
        String defaultValue = null;
        if (pathVar != null) {
            if (isMissingPathVariable(paramInfo, methodInfo, pathVar)) {
                return Optional.empty();
            }
            setNameIfNotBlank(parameter, pathVar.value());
            parameter.in(ParameterIn.PATH.toString()).required(true);
            empty = false;
        } else if (requestHeader != null) {
            setNameIfNotBlank(parameter, requestHeader.value());
            defaultValue = requestHeader.defaultValue();
            parameter.in(ParameterIn.HEADER.toString()).required(requestHeader.required());
            empty = false;
        } else if (cookieValue != null) {
            setNameIfNotBlank(parameter, cookieValue.value());
            defaultValue = cookieValue.defaultValue();
            parameter.in(ParameterIn.COOKIE.toString()).required(cookieValue.required());
            empty = false;
        } else if (requestParam != null) {
            setNameIfNotBlank(parameter, requestParam.value());
            defaultValue = requestParam.defaultValue();
            parameter.in(ParameterIn.QUERY.toString()).required(requestParam.required());
            empty = false;
        }
        if (empty && paramInfo.getParameter() == null) {
            return Optional.empty();
        }
        if (StringUtils.isBlank(parameter.getName())) {
            parameter.setName(methodParameterName(paramInfo));
        }

        if (Boolean.FALSE.equals(parameter.getRequired())) {
            // false to null. Because null means is not required
            parameter.setRequired(null);
        }
        var parameterType = ParameterProcessor.getParameterType(paramInfo.getParameter(), true);
        if (parameterType == null) {
            parameterType = paramInfo.getType();
        }
        ParameterProcessor.applyAnnotations(parameter,
                parameterType,
                paramInfo.getParameter() != null ? List.of(paramInfo.getParameter()) : List.of(),
                components,
                new String[0],
                methodInfo.getConsumes(),
                paramInfo.getJsonView());

        if (StringUtils.isNotBlank(parameter.getDescription())) {
            parameter.description(apiPropertyResolver.resolve(parameter.getDescription()));
        }

        applySchemaConstraints(paramInfo, parameter, defaultValue);

        return Optional.of(parameter);
    }

    /**
     * Checks whether an optional path variable is absent from the path pattern of the method.
     */
    private static boolean isMissingPathVariable(ParameterInfo paramInfo, MethodInfo methodInfo, PathVariable pathVar) {
        var optional = false;
        if (paramInfo.getType() instanceof ParameterizedType parameterizedType) {
            optional = parameterizedType.getRawType() == Optional.class;
        }
        return (optional || !pathVar.required()) && !methodInfo.getPathPattern().contains("{" + pathVar.value() + "}");
    }

    private static void setNameIfNotBlank(Parameter parameter, String name) {
        if (StringUtils.isNotBlank(name)) {
            parameter.setName(name);
        }
    }

    private static String methodParameterName(ParameterInfo paramInfo) {
        // Try to get actual parameter name from method signature (requires -parameters compiler flag)
        var reflectParam = paramInfo.getMethodParameter().getParameter();
        if (reflectParam.isNamePresent()) {
            return reflectParam.getName();
        }
        // Fallback to arg0, arg1, etc. if parameter name is not available
        return "arg" + paramInfo.getIndex();
    }

    /**
     * Applies the binding default and the validation annotations to the schema of the parameter, if it has one.
     */
    private void applySchemaConstraints(ParameterInfo paramInfo, Parameter parameter, String defaultValue) {
        if (parameter.getSchema() != null) {
            if (StringUtils.isNotBlank(defaultValue) && !ValueConstants.DEFAULT_NONE.equals(defaultValue)) {
                parameter.getSchema().setDefault(defaultValue);
                // Supplying a default value implicitly sets required to false.
                parameter.setRequired(null);
            }
            applyValidationAnnotations(paramInfo, parameter.getSchema());
        }
    }

    private static boolean isReservedHeader(Parameter parameter) {
        return ParameterIn.HEADER.toString().equals(parameter.getIn()) && isIgnoredHeader(parameter.getName());
    }

    private static boolean isIgnoredHeader(String name) {
        return name != null && IGNORED_HEADERS.contains(name.toLowerCase(Locale.ROOT));
    }

    /**
     * Applies jakarta validation annotations from method parameter to provided schema
     *
     * @param paramInfo method parameter
     * @param schema    schema to apply validation annotations
     */
    void applyValidationAnnotations(ParameterInfo paramInfo, Schema<?> schema) {
        if (schema == null) {
            return;
        }
        var min = paramInfo.getParameterAnnotation(Min.class);
        if (min != null) {
            schema.setMinimum(BigDecimal.valueOf(min.value()));
        }
        var max = paramInfo.getParameterAnnotation(Max.class);
        if (max != null) {
            schema.setMaximum(BigDecimal.valueOf(max.value()));
        }
        var decimalMin = paramInfo.getParameterAnnotation(DecimalMin.class);
        if (decimalMin != null) {
            schema.setMinimum(new BigDecimal(decimalMin.value()));
        }
        var decimalMax = paramInfo.getParameterAnnotation(DecimalMax.class);
        if (decimalMax != null) {
            schema.setMaximum(new BigDecimal(decimalMax.value()));
        }
        var pattern = paramInfo.getParameterAnnotation(Pattern.class);
        if (pattern != null) {
            schema.setPattern(pattern.regexp());
        }
    }

    /**
     * Resolves OpenAPI schema from requested type
     *
     * @param type       type to resolve
     * @param components schema container
     * @param jsonView   json view annotation for requested type
     * @return resolved schema or null
     */
    @SuppressWarnings("rawtypes")
    public Schema resolveSchema(Type type, Components components, JsonView jsonView) {
        var resolvedSchema = ModelConverters.getInstance()
                .resolveAsResolvedSchema(new AnnotatedType(type).resolveAsRef(true).jsonViewAnnotation(jsonView));
        if (resolvedSchema.schema == null) {
            return null;
        }
        if (CollectionUtils.isNotEmpty(resolvedSchema.referencedSchemas)) {
            var schemas = components.getSchemas();
            if (schemas == null) {
                components.setSchemas(new LinkedHashMap<>(resolvedSchema.referencedSchemas));
            } else {
                for (var entry : resolvedSchema.referencedSchemas.entrySet()) {
                    schemas.putIfAbsent(entry.getKey(), entry.getValue());
                }
            }
        }
        return resolvedSchema.schema;
    }

    /**
     * Find suitable media types from defined Spring Message Converters
     *
     * @param cl class to resolve media types
     * @return found media types
     */
    public String[] getMediaTypesForType(Class<?> cl) {
        if (cl == null) {
            cl = Object.class;
        }
        var possibleMediaTypes = new TreeSet<>(OpenApiParameterServiceImpl::compareMediaTypes);
        for (var converter : mappingHandlerAdapter.getMessageConverters()) {
            possibleMediaTypes.addAll(converter.getSupportedMediaTypes(cl));
        }
        if (possibleMediaTypes.contains(MediaType.ALL)) {
            return new String[]{MediaType.ALL_VALUE};
        }
        return possibleMediaTypes.stream().map(Object::toString).toArray(String[]::new);
    }

    /**
     * Orders media types from the most specific to the least, then by quality.
     *
     * <p>Media types the order cannot tell apart count as one, so the published OpenAPI lists one of them only: two
     * types such as {@code application/json} and {@code text/plain}, or two subtypes of one type. This is the order
     * of the specificity and the quality comparators that Spring removes.
     */
    static int compareMediaTypes(MediaType first, MediaType second) {
        var bySpecificity = compareSpecificity(first, second);
        return bySpecificity == 0
                ? Double.compare(second.getQualityValue(), first.getQualityValue())
                : bySpecificity;
    }

    private static int compareSpecificity(MediaType first, MediaType second) {
        if (first.isWildcardType() != second.isWildcardType()) {
            return first.isWildcardType() ? 1 : -1;
        }
        if (!first.getType().equals(second.getType())) {
            return 0;
        }
        if (first.isWildcardSubtype() != second.isWildcardSubtype()) {
            return first.isWildcardSubtype() ? 1 : -1;
        }
        if (!first.getSubtype().equals(second.getSubtype())) {
            return 0;
        }
        var byQuality = Double.compare(second.getQualityValue(), first.getQualityValue());
        return byQuality == 0
                ? Integer.compare(second.getParameters().size(), first.getParameters().size())
                : byQuality;
    }

    /**
     * Identifies a parameter of an operation: a reference by itself, any other parameter by its name and location.
     * <p>
     * A reference carries no name or location, so distinct references would otherwise be taken for one parameter.
     */
    record PKey(@Nullable String name, @Nullable String in) {
        static PKey of(Parameter p) {
            return p.get$ref() != null ? new PKey(p.get$ref(), null) : new PKey(p.getName(), p.getIn());
        }
    }

}
