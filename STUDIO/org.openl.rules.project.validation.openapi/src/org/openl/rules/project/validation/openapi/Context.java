package org.openl.rules.project.validation.openapi;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.BiPredicate;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import lombok.Getter;
import lombok.Setter;

import org.openl.rules.project.model.RulesDeploy;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;
import org.openl.validation.ValidatedCompiledOpenClass;

@Getter
class Context {
    @Setter
    private ValidatedCompiledOpenClass validatedCompiledOpenClass;
    @Setter
    private RulesDeploy rulesDeploy;
    @Setter
    private OpenAPI expectedOpenAPI;
    @Setter
    private OpenAPI actualOpenAPI;
    @Setter
    private IOpenClass openClass;
    @Setter
    private Class<?> serviceClass;
    @Setter
    private ClassLoader serviceClassLoader;
    @Setter
    private Map<Method, Method> methodMap;
    @Setter
    private boolean provideRuntimeContext;

    @Setter
    private String actualPath;
    @Setter
    private String expectedPath;
    @Setter
    private String operationType;
    @Setter
    private PathItem expectedPathItem;
    @Setter
    private PathItem actualPathItem;
    @Setter
    private Operation expectedOperation;
    @Setter
    private Operation actualOperation;
    @Setter
    private MediaType expectedMediaType;
    @Setter
    private MediaType actualMediaType;
    @Setter
    private String mediaType;

    @Setter
    private IOpenClass type;
    @Setter
    private Object targetService;
    @Setter
    private IOpenField field;
    @Setter
    private Method method;
    @Setter
    private IOpenMethod openMethod;
    @Setter
    private ObjectMapper objectMapper;
    @Setter
    private BiPredicate<Schema, IOpenField> isIncompatibleTypesPredicate;

    private final OpenClassPropertiesResolver openClassPropertiesResolver = new OpenClassPropertiesResolver(this);
    @Setter
    private OpenAPIResolver actualOpenAPIResolver;
    @Setter
    private OpenAPIResolver expectedOpenAPIResolver;
    private final SpreadsheetMethodResolver spreadsheetMethodResolver = new SpreadsheetMethodResolver(this);

    @Setter
    private boolean yaml;

    @Setter
    private boolean typeValidationInProgress;

    /**
     * Whether the response is validated. A response type may extend the declared one.
     */
    @Setter
    private boolean responseValidation;
}
