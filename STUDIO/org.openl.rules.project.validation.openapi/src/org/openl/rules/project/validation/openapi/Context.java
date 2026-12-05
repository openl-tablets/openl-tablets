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

@Setter
@Getter
class Context {
    private ValidatedCompiledOpenClass validatedCompiledOpenClass;
    private RulesDeploy rulesDeploy;
    private OpenAPI expectedOpenAPI;
    private OpenAPI actualOpenAPI;
    private IOpenClass openClass;
    private Class<?> serviceClass;
    private ClassLoader serviceClassLoader;
    private Map<Method, Method> methodMap;
    private boolean provideRuntimeContext;

    private String actualPath;
    private String expectedPath;
    private String operationType;
    private PathItem expectedPathItem;
    private PathItem actualPathItem;
    private Operation expectedOperation;
    private Operation actualOperation;
    private MediaType expectedMediaType;
    private MediaType actualMediaType;
    private String mediaType;

    private IOpenClass type;
    private Object targetService;
    private IOpenField field;
    private Method method;
    private IOpenMethod openMethod;
    private ObjectMapper objectMapper;
    private BiPredicate<Schema, IOpenField> isIncompatibleTypesPredicate;

    private final OpenClassPropertiesResolver openClassPropertiesResolver = new OpenClassPropertiesResolver(this);
    private OpenAPIResolver actualOpenAPIResolver;
    private OpenAPIResolver expectedOpenAPIResolver;
    private final SpreadsheetMethodResolver spreadsheetMethodResolver = new SpreadsheetMethodResolver(this);

    private boolean yaml;

    private boolean typeValidationInProgress;

    /**
     * Whether the response is validated. A response type may extend the declared one.
     */
    private boolean responseValidation;
}
