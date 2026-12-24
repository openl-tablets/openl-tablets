package org.openl.rules.project.validation.openapi;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.MatrixParam;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.util.RefUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.base.INamedThing;
import org.openl.classloader.OpenLClassLoader;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.calc.SpreadsheetResultOpenClass;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.openapi.OpenAPIConfiguration;
import org.openl.rules.openapi.OpenApiReferenceGuard;
import org.openl.rules.openapi.RefusedReferenceException;
import org.openl.rules.openapi.SubtypeReferences;
import org.openl.rules.project.instantiation.RulesInstantiationException;
import org.openl.rules.project.instantiation.RulesInstantiationStrategy;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.project.resolving.ProjectResource;
import org.openl.rules.project.resolving.ProjectResourceLoader;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationFactoryHelper;
import org.openl.rules.ruleservice.core.RuleServiceOpenLServiceInstantiationHelper;
import org.openl.rules.ruleservice.core.interceptors.DynamicInterfaceAnnotationEnhancerHelper;
import org.openl.rules.ruleservice.core.interceptors.RulesType;
import org.openl.rules.ruleservice.core.interceptors.annotations.ServiceCallAfterInterceptor;
import org.openl.rules.ruleservice.core.interceptors.annotations.ServiceCallAroundInterceptor;
import org.openl.rules.ruleservice.publish.jaxrs.JAXRSOpenLServiceEnhancerHelper;
import org.openl.rules.ruleservice.publish.jaxrs.ParameterIndex;
import org.openl.rules.serialization.ProjectJacksonObjectMapperFactoryBean;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMember;
import org.openl.types.IOpenMethod;
import org.openl.types.java.JavaOpenClass;
import org.openl.types.java.JavaOpenEnum;
import org.openl.types.java.JavaOpenField;
import org.openl.types.java.JavaOpenMethod;
import org.openl.util.ClassUtils;
import org.openl.util.CollectionUtils;
import org.openl.util.StringUtils;
import org.openl.validation.ValidatedCompiledOpenClass;

@Slf4j
public class OpenApiProjectValidator {

    private static final Pattern PATH_PARAMETER = Pattern.compile("\\{[^}]*}");
    private static final String SCHEMA = "schema";
    private static final String BIG_INTEGER = "BigInteger";
    private static final String BIG_DECIMAL = "BigDecimal";
    private static final String INTEGER = "Integer";
    private static final String DOUBLE = "Double";
    private static final String FLOAT = "Float";
    private static final String OBJECT_TYPE = "object";

    private static final String OPENAPI_JSON = "openapi.json";
    private static final String OPENAPI_YAML = "openapi.yaml";
    private static final String OPENAPI_YML = "openapi.yml";
    private static final String OPEN_API_VALIDATION_MSG_PREFIX = "OpenAPI Reconciliation: ";

    private OpenAPI loadOpenAPI(Context context,
                                ProjectDescriptor projectDescriptor,
                                ValidatedCompiledOpenClass validatedCompiledOpenClass) {
        var projectResourceLoader = new ProjectResourceLoader(projectDescriptor, validatedCompiledOpenClass);
        String openApiFile;
        ProjectResource projectResource;
        if (projectDescriptor.getOpenapi() != null && StringUtils
                .isNotBlank(projectDescriptor.getOpenapi().getPath())) {
            openApiFile = projectDescriptor.getOpenapi().getPath();
            projectResource = loadProjectResource(projectResourceLoader,
                    projectDescriptor.getOpenapi().getPath(), false);
            if (projectResource == null) {
                validatedCompiledOpenClass.addMessage(OpenLMessagesUtils
                        .newErrorMessage((OPEN_API_VALIDATION_MSG_PREFIX + "File '%s' is not found.").formatted(
                        projectDescriptor.getOpenapi().getPath())));
            }
        } else {
            openApiFile = OPENAPI_JSON;
            projectResource = loadProjectResource(projectResourceLoader, OPENAPI_JSON, false);
            if (projectResource == null) {
                openApiFile = OPENAPI_YAML;
                projectResource = loadProjectResource(projectResourceLoader, OPENAPI_YAML, false);
            }
            if (projectResource == null) {
                openApiFile = OPENAPI_YML;
                projectResource = loadProjectResource(projectResourceLoader, OPENAPI_YML, false);
            }
        }
        if (projectResource != null) {
            if (projectResource.getFile().endsWith(".yaml") || projectResource.getFile().endsWith(".yml")) {
                context.setYaml(true);
            }
            var location = projectResource.getUrl().toString();
            ParseOptions options;
            try {
                options = OpenApiReferenceGuard.parseOptions(location, projectDescriptor.getProjectFolder());
            } catch (RefusedReferenceException e) {
                validatedCompiledOpenClass.addMessage(
                        OpenLMessagesUtils.newErrorMessage(OPEN_API_VALIDATION_MSG_PREFIX + e.getMessage()));
                return null;
            }
            var openAPI = new OpenAPIParser().readLocation(location, null, options).getOpenAPI();
            if (openAPI == null) {
                validatedCompiledOpenClass.addMessage(OpenLMessagesUtils.newErrorMessage(
                        (OPEN_API_VALIDATION_MSG_PREFIX + "Failed to read file '%s'.").formatted(openApiFile)));
            }
            return openAPI;
        }
        return null;
    }

    /**
     * Checks that the project serves the OpenAPI schema it declares.
     *
     * <p>Nothing kept in the JVM refers to the classes of the project once it is validated, so the project can be
     * unloaded later.
     */
    public CompiledOpenClass validate(ProjectDescriptor projectDescriptor,
                                      RulesInstantiationStrategy rulesInstantiationStrategy) throws RulesInstantiationException {
        try {
            return doValidate(projectDescriptor, rulesInstantiationStrategy);
        } finally {
            OpenAPIConfiguration.forgetTypes();
        }
    }

    private CompiledOpenClass doValidate(ProjectDescriptor projectDescriptor,
                                         RulesInstantiationStrategy rulesInstantiationStrategy) throws RulesInstantiationException {
        final var compiledOpenClass = rulesInstantiationStrategy.compile();
        final ValidatedCompiledOpenClass validatedCompiledOpenClass = ValidatedCompiledOpenClass
                .instanceOf(compiledOpenClass);
        final var context = new Context();
        var expectedOpenAPI = loadOpenAPI(context, projectDescriptor, validatedCompiledOpenClass);
        if (expectedOpenAPI == null) {
            return validatedCompiledOpenClass;
        }
        // A type is validated by its declared schema, whatever subtypes a value of it may be
        SubtypeReferences.toDeclaredTypes(expectedOpenAPI);
        context.setExpectedOpenAPI(expectedOpenAPI);
        context.setExpectedOpenAPIResolver(new OpenAPIResolver(context, expectedOpenAPI));
        context.setValidatedCompiledOpenClass(validatedCompiledOpenClass);
        context.setOpenClass(validatedCompiledOpenClass.getOpenClassWithErrors());
        var serviceClassLoader = resolveServiceClassLoader(rulesInstantiationStrategy, context.getOpenClass());
        context.setServiceClassLoader(serviceClassLoader);

        var projectRulesDeploy = loadRulesDeploy(projectDescriptor, compiledOpenClass);
        context.setRulesDeploy(projectRulesDeploy);

        final var provideRuntimeContext = projectRulesDeploy != null
                && Boolean.TRUE.equals(projectRulesDeploy.isProvideRuntimeContext());
        context.setProvideRuntimeContext(provideRuntimeContext);

        try {
            var targetService = rulesInstantiationStrategy.instantiate(true);
            context.setTargetService(targetService);
        } catch (Exception e) {
            validatedCompiledOpenClass.addMessage(OpenLMessagesUtils.newErrorMessage(
                    OPEN_API_VALIDATION_MSG_PREFIX + "Failed to instantiate the project.%s".formatted(
                            StringUtils.isNotBlank(e.getMessage()) ? " " + e.getMessage() : StringUtils.EMPTY)));
            return validatedCompiledOpenClass;
        }

        ObjectMapper objectMapper;
        try {
            objectMapper = createObjectMapper(context);
        } catch (ClassNotFoundException e) {
            // A class the data binding settings name is missing
            validatedCompiledOpenClass.addMessage(OpenLMessagesUtils.newErrorMessage(
                    (OPEN_API_VALIDATION_MSG_PREFIX + "Class '%s' is not found.").formatted(e.getMessage())));
            return validatedCompiledOpenClass;
        }
        context.setObjectMapper(objectMapper);

        var oldClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(serviceClassLoader);
            Class<?> serviceClass;
            try {
                serviceClass = resolveInterface(projectRulesDeploy,
                        rulesInstantiationStrategy,
                        validatedCompiledOpenClass,
                        serviceClassLoader,
                        provideRuntimeContext);
            } catch (Exception e) {
                validatedCompiledOpenClass.addMessage(OpenLMessagesUtils.newErrorMessage(
                        OPEN_API_VALIDATION_MSG_PREFIX + "Failed to build an interface for the project.%s".formatted(
                                StringUtils.isNotBlank(e.getMessage()) ? " " + e.getMessage() : StringUtils.EMPTY)));
                return validatedCompiledOpenClass;
            }
            Class<?> enhancedServiceClass;
            try {
                enhancedServiceClass = enhanceWithJAXRS(context, serviceClass, serviceClassLoader);
            } catch (Exception e) {
                validatedCompiledOpenClass.addMessage(OpenLMessagesUtils.newErrorMessage(
                        OPEN_API_VALIDATION_MSG_PREFIX + "Failed to build an interface for the project.%s".formatted(
                                StringUtils.isNotBlank(e.getMessage()) ? " " + e.getMessage() : StringUtils.EMPTY)));
                return validatedCompiledOpenClass;
            }
            context.setServiceClass(enhancedServiceClass);
            try {
                var methodMap = JAXRSOpenLServiceEnhancerHelper.buildMethodMap(serviceClass,
                        enhancedServiceClass);
                context.setMethodMap(methodMap);

                if (methodMap.isEmpty()) {
                    validatedCompiledOpenClass.addMessage(OpenLMessagesUtils.newWarnMessage(
                            OPEN_API_VALIDATION_MSG_PREFIX + "There are no suitable methods to check. Check the provided rules, annotation template class, and included/excluded methods in module settings."));
                }
            } catch (Exception e) {
                validatedCompiledOpenClass.addMessage(OpenLMessagesUtils
                        .newErrorMessage(OPEN_API_VALIDATION_MSG_PREFIX + "Failed to build an interface for the project."));
                return validatedCompiledOpenClass;
            }
            var actualOpenAPI = OpenAPIConfiguration.generateOpenAPI(enhancedServiceClass, objectMapper);
            SubtypeReferences.toDeclaredTypes(actualOpenAPI);
            context.setActualOpenAPI(actualOpenAPI);
            context.setActualOpenAPIResolver(new OpenAPIResolver(context, actualOpenAPI));
            validateOpenAPI(context);
            return validatedCompiledOpenClass;
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }

    private ObjectMapper createObjectMapper(Context context) throws ClassNotFoundException {
        var objectMapperFactoryBean = new ProjectJacksonObjectMapperFactoryBean();
        objectMapperFactoryBean.setRulesDeploy(context.getRulesDeploy());
        objectMapperFactoryBean.setXlsModuleOpenClass((XlsModuleOpenClass) context.getOpenClass());
        objectMapperFactoryBean.setClassLoader(context.getServiceClassLoader());
        return objectMapperFactoryBean.createJacksonObjectMapper();
    }

    private Class<?> enhanceWithJAXRS(Context context,
                                      Class<?> originalClass,
                                      ClassLoader classLoader) throws ClassNotFoundException {
        return JAXRSOpenLServiceEnhancerHelper.enhanceInterface(originalClass,
                context.getTargetService(),
                classLoader,
                null,
                context.isProvideRuntimeContext());
    }

    /**
     * The path items by their paths with the names of the path parameters left out. Of the paths that differ in those
     * names only, the first one is listed.
     */
    private static Map<String, Pair<String, PathItem>> byPathPattern(@Nullable Paths paths) {
        var pathItems = new HashMap<String, Pair<String, PathItem>>();
        if (paths != null) {
            paths.forEach((path, pathItem) -> pathItems.putIfAbsent(PATH_PARAMETER.matcher(path).replaceAll("{}"),
                    Pair.of(path, pathItem)));
        }
        return pathItems;
    }

    private static @Nullable Pair<String, PathItem> findPathItem(Map<String, Pair<String, PathItem>> pathItems,
                                                                 String path) {
        return pathItems.get(PATH_PARAMETER.matcher(path).replaceAll("{}"));
    }

    private void validateOpenAPI(Context context) {
        context.setExpectedPathItems(byPathPattern(context.getExpectedOpenAPI().getPaths()));
        context.setActualPathItems(byPathPattern(context.getActualOpenAPI().getPaths()));
        context.setMethodsByPath(methodsByPath(context.getServiceClass()));
        if (context.getActualOpenAPI().getPaths() != null) {
            for (Map.Entry<String, PathItem> entry : context.getActualOpenAPI().getPaths().entrySet()) {
                validateActualPath(context, entry);
            }
        }
        if (context.getExpectedOpenAPI().getPaths() != null) {
            for (Map.Entry<String, PathItem> entry : context.getExpectedOpenAPI().getPaths().entrySet()) {
                validateExpectedPath(context, entry);
            }
        }
    }

    private void validateActualPath(Context context, Map.Entry<String, PathItem> entry) {
        try {
            context.setActualPath(entry.getKey());
            context.setActualPathItem(entry.getValue());
            var expectedPath = findPathItem(context.getExpectedPathItems(), entry.getKey());
            if (expectedPath != null && expectedPath.getRight() != null) {
                context.setExpectedPath(expectedPath.getKey());
                context.setExpectedPathItem(expectedPath.getValue());
            } else {
                context.setExpectedPath(null);
                context.setExpectedPathItem(null);
            }
            validatePathItem(context);
        } finally {
            context.setOpenMethod(null);
            context.setMethod(null);
            context.setActualPathItem(null);
            context.setExpectedPathItem(null);
            context.setExpectedPath(null);
            context.setActualPath(null);
        }
    }

    private void validateExpectedPath(Context context, Map.Entry<String, PathItem> entry) {
        var expectedPathItem = entry.getValue();
        try {
            context.setExpectedPath(entry.getKey());
            context.setExpectedPathItem(expectedPathItem);
            if (context.getActualOpenAPI().getPaths() != null) {
                var actualPath = findPathItem(context.getActualPathItems(), entry.getKey());
                if (actualPath == null) {
                    OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                            (
                                    OPEN_API_VALIDATION_MSG_PREFIX + "Expected method is not found for path '%s'.").formatted(
                                    context.getExpectedPath()));
                }
            }
        } finally {
            context.setExpectedPath(null);
            context.setExpectedPathItem(null);
        }
    }

    private IOpenMethod getRulesMethod(Context context, Method method) {
        IOpenMember openMember = RuleServiceOpenLServiceInstantiationHelper
                .getOpenMember(context.getMethodMap().get(method), context.getTargetService());
        IOpenMethod openMethod = openMember instanceof IOpenMethod iom ? iom : null;
        if (openMethod != null) {
            return openMethod;
        }
        if (method.getParameterCount() == 0 && method.getName().startsWith("get")) {
            Optional<IOpenField> foundOpenField = context.getOpenClass()
                    .getFields()
                    .stream()
                    .filter(e -> method.getName().equals(ClassUtils.getter(e.getName())))
                    .findFirst();
            if (foundOpenField.isPresent()) {
                var openField = foundOpenField.get();
                return new JavaOpenMethod(method) {
                    @Override
                    public IOpenClass getType() {
                        return openField.getType();
                    }
                };
            }
        }
        return null;
    }

    private void getAndValidateOperation(Context context,
                                         Function<PathItem, Operation> func,
                                         Class<? extends Annotation> operationAnnotation) {
        var method = findMethodByPathAndMethod(context, context.getActualPath(), operationAnnotation);
        var expectedPathItem = context.getExpectedPathItem();
        var expectedPath = context.getExpectedPath();
        if (method == null) {
            if (expectedPath != null && expectedPathItem != null) {
                validateExpectedOperationIsFound(context, func, expectedPathItem, operationAnnotation);
            }
        } else {
            var openMethod = getRulesMethod(context, method);
            if (expectedPath == null || context.getExpectedPathItem() == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected method '%s' is found for path '%s'.").formatted(
                                openMethod != null ? openMethod.getName() : method.getName(),
                                context.getActualPath()));
            } else {
                context.setMethod(method);
                context.setOpenMethod(openMethod);
                validateOperations(context, func, expectedPathItem, operationAnnotation);
            }
        }
    }

    private void validateExpectedOperationIsFound(Context context,
                                                  Function<PathItem, Operation> func,
                                                  PathItem expectedPathItem,
                                                  Class<? extends Annotation> operationAnnotation) {
        var actualPathItem = context.getActualPathItem();
        var actualOperation = func.apply(actualPathItem);
        var expectedOperation = func.apply(expectedPathItem);
        if (expectedOperation != null && actualOperation == null) {
            OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                    (
                            OPEN_API_VALIDATION_MSG_PREFIX + "Expected operation '%s' is not found for path '%s'.").formatted(
                            operationAnnotation.getSimpleName(),
                            context.getActualPath()));
        }
    }

    private void validateOperations(Context context,
                                    Function<PathItem, Operation> func,
                                    PathItem expectedPathItem,
                                    Class<? extends Annotation> operationAnnotation) {
        var actualPathItem = context.getActualPathItem();

        var expectedOperation = func.apply(expectedPathItem);
        var actualOperation = func.apply(actualPathItem);

        if (expectedOperation != null || actualOperation != null) {
            if (expectedOperation == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected operation '%s' is found for path '%s'.").formatted(
                                operationAnnotation.getSimpleName(),
                                context.getActualPath()));
            } else {
                try {
                    context.setExpectedOperation(expectedOperation);
                    context.setActualOperation(actualOperation);
                    context.setOperationType(operationAnnotation.getSimpleName());
                    validateOperation(context);
                } finally {
                    context.setExpectedOperation(null);
                    context.setActualOperation(null);
                    context.setOperationType(null);
                }
            }
        }
    }

    private static String normalizePath(String path) {
        var s = path;
        if (s == null) {
            s = "/";
        }
        s = PATH_PARAMETER.matcher(s).replaceAll("{}");
        while (!Objects.equals(s, s.replace("//", "/"))) {
            s = s.replace("//", "/");
        }
        if (!s.startsWith("/")) {
            s = "/" + s;
        }
        if (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /** The methods of the service class published at a path, by the normalized path. */
    private static Map<String, List<Method>> methodsByPath(Class<?> serviceClass) {
        var classPathAnnotation = serviceClass.getAnnotation(Path.class);
        var classPath = classPathAnnotation != null ? classPathAnnotation.value() : "";
        var methods = new HashMap<String, List<Method>>();
        for (Method method : serviceClass.getMethods()) {
            var pathAnnotation = method.getAnnotation(Path.class);
            if (pathAnnotation != null) {
                methods.computeIfAbsent(normalizePath(classPath + pathAnnotation.value()), path -> new ArrayList<>())
                        .add(method);
            }
        }
        return methods;
    }

    private static @Nullable Method findMethodByPathAndMethod(Context context,
                                                              String path,
                                                              Class<?> operationAnnotation) {
        for (var method : context.getMethodsByPath().getOrDefault(normalizePath(path), List.of())) {
            if (hasDeclaredAnnotation(method, operationAnnotation)) {
                return method;
            }
        }
        return null;
    }

    private static boolean hasDeclaredAnnotation(Method method, Class<?> annotationType) {
        var declaredAnnotations = method.getDeclaredAnnotations();
        for (Annotation declaredAnnotation : declaredAnnotations) {
            if (declaredAnnotation.annotationType().equals(annotationType)) {
                return true;
            }
        }
        return false;
    }

    private void validateOperation(Context context) {
        var expectedOperation = context.getExpectedOperation();
        var actualOperation = context.getActualOperation();
        validateRequestBody(context, expectedOperation, actualOperation);

        validateParameters(context, expectedOperation, actualOperation);

        validateResponses(context, expectedOperation, actualOperation);
        if (expectedOperation.getCallbacks() != null && !expectedOperation.getCallbacks().isEmpty()) {
            OpenApiProjectValidatorMessagesUtils.addMethodWarning(context,
                    (
                            OPEN_API_VALIDATION_MSG_PREFIX + "Out-of band callback in operation '%s' for path '%s' is ignored. Callbacks are not supported.").formatted(
                            context.getOperationType(),
                            context.getActualPath()));
        }
    }

    private void validateRequestBody(Context context, Operation expectedOperation, Operation actualOperation) {
        var actualRequestBody = context.getActualOpenAPIResolver()
                .resolve(actualOperation.getRequestBody(), RequestBody::get$ref);
        var expectedRequestBody = context.getExpectedOpenAPIResolver()
                .resolve(expectedOperation.getRequestBody(), RequestBody::get$ref);

        if (actualRequestBody != null || expectedRequestBody != null) {
            if (actualRequestBody == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Expected request body is not found for operation '%s' and path '%s'.").formatted(
                                context.getOperationType(),
                                context.getActualPath()));
            } else if (expectedRequestBody == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected request body is found for operation '%s' and path '%s'.").formatted(
                                context.getOperationType(),
                                context.getActualPath()));
            } else {
                validateRequestBodyContent(context, actualRequestBody, expectedRequestBody);
            }
        }
    }

    private void validateRequestBodyContent(Context context,
                                            RequestBody actualRequestBody,
                                            RequestBody expectedRequestBody) {
        var actualRequestBodyContent = actualRequestBody.getContent();
        var expectedRequestBodyContent = expectedRequestBody.getContent();
        if (actualRequestBodyContent != null || expectedRequestBodyContent != null) {
            if (actualRequestBodyContent == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Expected request body content is not found for operation '%s' and path '%s'.").formatted(
                                context.getOperationType(),
                                context.getActualPath()));
            } else if (expectedRequestBodyContent == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected request body content is found for operation '%s' and path '%s'.").formatted(
                                context.getOperationType(),
                                context.getActualPath()));
            } else {
                validateRequestBodyMediaTypes(context, actualRequestBodyContent, expectedRequestBodyContent);
            }
        }
    }

    private void validateRequestBodyMediaTypes(Context context,
                                               Content actualRequestBodyContent,
                                               Content expectedRequestBodyContent) {
        for (Map.Entry<String, MediaType> entry : expectedRequestBodyContent.entrySet()) {
            var expectedMediaType = entry.getValue();
            var actualMediaType = findMediaType(actualRequestBodyContent, entry.getKey());
            if (expectedMediaType != null || actualMediaType != null) {
                if (expectedMediaType == null) {
                    OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                            (
                                    OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected operation '%s' with media type '%s' is found for path '%s'.").formatted(
                                    context.getOperationType(),
                                    entry.getKey(),
                                    context.getActualPath()));
                } else if (actualMediaType == null) {
                    OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                            (
                                    OPEN_API_VALIDATION_MSG_PREFIX + "Expected operation '%s' with media type '%s' is not found for path '%s'.").formatted(
                                    context.getOperationType(),
                                    entry.getKey(),
                                    context.getActualPath()));
                } else {
                    try {
                        context.setActualMediaType(actualMediaType);
                        context.setExpectedMediaType(expectedMediaType);
                        context.setMediaType(entry.getKey());
                        validateRequestBodyInput(context);
                    } finally {
                        context.setActualMediaType(null);
                        context.setExpectedMediaType(null);
                        context.setMediaType(null);
                    }
                }
            }
        }
        for (Map.Entry<String, MediaType> entry : actualRequestBodyContent.entrySet()) {
            var expectedMediaType = findMediaType(expectedRequestBodyContent, entry.getKey());
            if (expectedMediaType == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected operation '%s' with media type '%s' is found for path '%s'.").formatted(
                                context.getOperationType(),
                                entry.getKey(),
                                context.getActualPath()));
            }
        }
    }

    private void validateParameters(Context context, Operation expectedOperation, Operation actualOperation) {
        if (actualOperation.getParameters() == null) {
            return;
        }
        var openMethod = context.getOpenMethod();
        var method = context.getMethodMap().get(context.getMethod());
        final String methodName = openMethod != null ? openMethod.getName() : method.getName();
        for (Parameter parameter : actualOperation.getParameters()) {
            var actualParameter = context.getActualOpenAPIResolver().resolve(parameter, Parameter::get$ref);
            if ("header".equalsIgnoreCase(actualParameter.getIn()) && !Boolean.TRUE.equals(actualParameter.getRequired())) {
                continue;
            }
            if (!validateMatchingExpectedParameter(context,
                    expectedOperation,
                    openMethod,
                    methodName,
                    actualParameter)) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected %s parameter '%s' is found in method '%s'%s.").formatted(
                                actualParameter.getIn(),
                                actualParameter.getName(),
                                methodName,
                                getMethodRelatedPathStringPart(methodName, context.getActualPath())));
            }
        }
        if (expectedOperation.getParameters() != null) {
            for (Parameter parameter : expectedOperation.getParameters()) {
                var expectedParameter = context.getExpectedOpenAPIResolver()
                        .resolve(parameter, Parameter::get$ref);
                // An unresolvable $ref is already reported by the resolver
                if (expectedParameter != null && !hasMatchingActualParameter(context,
                        actualOperation,
                        expectedParameter)) {
                    OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                            (
                                    OPEN_API_VALIDATION_MSG_PREFIX + "Expected %s parameter '%s' is not found in method '%s'%s.").formatted(
                                    expectedParameter.getIn(),
                                    expectedParameter.getName(),
                                    methodName,
                                    getMethodRelatedPathStringPart(methodName, context.getActualPath())));
                }
            }
        }
    }

    /**
     * Finds the expected parameter matching the actual one and validates the method parameter against it.
     *
     * @return {@code true} if the matching expected parameter is found
     */
    private boolean validateMatchingExpectedParameter(Context context,
                                                      Operation expectedOperation,
                                                      IOpenMethod openMethod,
                                                      String methodName,
                                                      Parameter actualParameter) {
        if (CollectionUtils.isEmpty(expectedOperation.getParameters())) {
            return false;
        }
        for (Parameter p : expectedOperation.getParameters()) {
            var expectedParameter = context.getExpectedOpenAPIResolver()
                    .resolve(p, Parameter::get$ref);
            if (expectedParameter != null && isSameParameter(context, actualParameter, expectedParameter)) {
                var index = findParameterIndex(context.getMethod(),
                        actualParameter.getIn(),
                        actualParameter.getName());
                validateParameter(context, openMethod, methodName, actualParameter, expectedParameter, index);
                return true;
            }
        }
        return false;
    }

    private boolean hasMatchingActualParameter(Context context,
                                               Operation actualOperation,
                                               Parameter expectedParameter) {
        if (CollectionUtils.isEmpty(actualOperation.getParameters())) {
            return false;
        }
        for (Parameter p : actualOperation.getParameters()) {
            var actualParameter = context.getActualOpenAPIResolver().resolve(p, Parameter::get$ref);
            if (isSameParameter(context, actualParameter, expectedParameter)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tells whether the expected parameter describes the actual one.
     *
     * <p>A path parameter is told by its place in the path, since the expected path may name it otherwise. Any other
     * parameter is told by its name.
     */
    private boolean isSameParameter(Context context, Parameter actualParameter, Parameter expectedParameter) {
        if (!Objects.equals(actualParameter.getIn(), expectedParameter.getIn())) {
            return false;
        }
        if ("path".equalsIgnoreCase(actualParameter.getIn())) {
            var actualNames = pathParameterNames(context.getActualPath());
            var expectedNames = pathParameterNames(context.getExpectedPath());
            var position = actualNames.indexOf(actualParameter.getName());
            return position >= 0 && position < expectedNames.size()
                    && expectedNames.get(position).equals(expectedParameter.getName());
        }
        return Objects.equals(actualParameter.getName(), expectedParameter.getName());
    }

    /**
     * Returns the names of the parameters of the path, in the order the path gives them.
     */
    private static List<String> pathParameterNames(String path) {
        return PATH_PARAMETER.matcher(path)
                .results()
                .map(MatchResult::group)
                .map(parameter -> parameter.substring(1, parameter.length() - 1))
                .toList();
    }

    private void validateResponses(Context context, Operation expectedOperation, Operation actualOperation) {
        if (expectedOperation.getResponses() != null || actualOperation.getResponses() != null) {
            if (expectedOperation.getResponses() == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected response is found in operation '%s' for path '%s'.").formatted(
                                context.getOperationType(),
                                context.getActualPath()));
            } else if (actualOperation.getResponses() == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Expected response is not found in operation '%s' for path '%s'.").formatted(
                                context.getOperationType(),
                                context.getActualPath()));
            } else {
                validateSuccessResponse(context, expectedOperation.getResponses(), actualOperation.getResponses());
            }
        }
    }

    /**
     * Compares the successful responses of the operations: the response with code 200, or the default one.
     */
    private void validateSuccessResponse(Context context, ApiResponses expectedResponses, ApiResponses actualResponses) {
        var expectedApiResponse = expectedResponses.get("200");
        if (expectedApiResponse == null) {
            expectedApiResponse = expectedResponses.get(ApiResponses.DEFAULT);
        }
        var actualApiResponse = actualResponses.get("200");
        if (actualApiResponse == null) {
            actualApiResponse = actualResponses.get(ApiResponses.DEFAULT);
        }
        expectedApiResponse = context.getExpectedOpenAPIResolver()
                .resolve(expectedApiResponse, ApiResponse::get$ref);
        actualApiResponse = context.getActualOpenAPIResolver().resolve(actualApiResponse, ApiResponse::get$ref);
        if (expectedApiResponse != null || actualApiResponse != null) {
            if (expectedApiResponse == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected response is found in operation '%s' for path '%s'.").formatted(
                                context.getOperationType(),
                                context.getActualPath()));
            } else if (actualApiResponse == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Expected response is not found in operation '%s' for path '%s'.").formatted(
                                context.getOperationType(),
                                context.getActualPath()));

            } else {
                validateResponseMediaTypes(context, expectedApiResponse, actualApiResponse);
            }
        }
    }

    private void validateResponseMediaTypes(Context context,
                                            ApiResponse expectedApiResponse,
                                            ApiResponse actualApiResponse) {
        if (expectedApiResponse.getContent() != null) {
            for (Map.Entry<String, MediaType> entry : expectedApiResponse.getContent().entrySet()) {
                var actualMediaType = findMediaType(actualApiResponse.getContent(), entry.getKey());
                validateResponseMediaType(context, entry, actualMediaType);
            }
        }
        if (actualApiResponse.getContent() != null) {
            for (Map.Entry<String, MediaType> entry : actualApiResponse.getContent().entrySet()) {
                var expectedMediaType = findMediaType(expectedApiResponse.getContent(), entry.getKey());
                if (expectedMediaType == null) {
                    OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                            (
                                    OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected response is found in operation '%s' with media type '%s' for path '%s'.").formatted(
                                    context.getOperationType(),
                                    entry.getKey(),
                                    context.getActualPath()));
                }
            }
        }
    }

    /**
     * Finds the description of a media type in the content of a request body or of a response.
     *
     * <p>A media type written with parameters, such as {@code text/plain;charset=UTF-8}, matches the same type written
     * without them, such as {@code text/plain}, when the content has no exact match.
     *
     * @return the description, or {@code null} when the content has no such media type
     */
    private static @Nullable MediaType findMediaType(@Nullable Map<String, MediaType> content, String mediaType) {
        if (content == null) {
            return null;
        }
        var exact = content.get(mediaType);
        if (exact != null) {
            return exact;
        }
        var type = withoutParameters(mediaType);
        return content.entrySet()
                .stream()
                .filter(e -> type.equalsIgnoreCase(withoutParameters(e.getKey())))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    private static String withoutParameters(String mediaType) {
        var parameters = mediaType.indexOf(';');
        return (parameters < 0 ? mediaType : mediaType.substring(0, parameters)).trim();
    }

    private void validateResponseMediaType(Context context,
                                           Map.Entry<String, MediaType> entry,
                                           MediaType actualMediaType) {
        var expectedMediaType = entry.getValue();
        if (expectedMediaType != null || actualMediaType != null) {
            if (actualMediaType == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Expected response is not found in operation '%s' with media type '%s' for path '%s'.").formatted(
                                context.getOperationType(),
                                entry.getKey(),
                                context.getActualPath()));
            } else if (expectedMediaType == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected response is found in operation '%s' with media type '%s' for path '%s'.").formatted(
                                context.getOperationType(),
                                entry.getKey(),
                                context.getActualPath()));
            } else {
                try {
                    context.setActualMediaType(actualMediaType);
                    context.setExpectedMediaType(expectedMediaType);
                    context.setMediaType(entry.getKey());
                    validateResponse(context);
                } finally {
                    context.setActualMediaType(null);
                    context.setExpectedMediaType(null);
                    context.setMediaType(null);
                }
            }
        }
    }

    private void validateParameter(Context context,
                                   IOpenMethod openMethod,
                                   String methodName,
                                   Parameter actualParameter,
                                   Parameter expectedParameter,
                                   int index) {
        IOpenClass parameterType = JavaOpenClass.getOpenClass(context.getMethod().getParameterTypes()[index]);
        var parameterName = actualParameter.getName();
        if (openMethod != null) {
            var i = index;
            if (context.isProvideRuntimeContext()) {
                i -= 1;
            }
            if (i >= 0 && i < openMethod.getSignature().getNumberOfParameters()) {
                parameterType = openMethod.getSignature().getParameterType(i);
                parameterName = openMethod.getSignature().getParameterName(i);
            }
        }
        context.setTypeValidationInProgress(true);
        try {
            validateType(context,
                    actualParameter.getSchema(),
                    expectedParameter.getSchema(),
                    parameterType,
                    new HashSet<>(),
                    new HashSet<>());
        } catch (DifferentTypesException e) {
            OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                    (
                            OPEN_API_VALIDATION_MSG_PREFIX + "Type '%s' of parameter '%s' in method '%s'%s must be compatible with OpenAPI %s.").formatted(
                            parameterType.getDisplayName(INamedThing.REGULAR),
                            parameterName,
                            methodName,
                            getMethodRelatedPathStringPart(methodName, context.getActualPath()),
                            buildOpenApiTypeMessagePart(expectedParameter.getSchema())));
        } finally {
            context.setTypeValidationInProgress(false);
        }
    }

    private int findParameterIndex(Method method, String in, String name) {
        int index;
        if ("path".equalsIgnoreCase(in)) {
            index = getIndex(method, PathParam.class, PathParam::value, name);
        } else if ("query".equalsIgnoreCase(in)) {
            index = getIndex(method, QueryParam.class, QueryParam::value, name);
        } else if ("header".equalsIgnoreCase(in)) {
            index = getIndex(method, HeaderParam.class, HeaderParam::value, name);
        } else if ("cookie".equalsIgnoreCase(in)) {
            index = getIndex(method, CookieParam.class, CookieParam::value, name);
        } else {
            throw new IllegalStateException("Parameter type is not resolved");
        }
        if (index >= 0) {
            return index;
        }
        throw new IllegalStateException("Failed to resolve parameter index");
    }

    private <T extends Annotation> int getIndex(Method method,
                                                Class<T> annotationClass,
                                                Function<T, String> f,
                                                String name) {
        var index = 0;
        for (java.lang.reflect.Parameter parameter : method.getParameters()) {
            var annotation = parameter.getAnnotation(annotationClass);
            if (annotation != null && Objects.equals(f.apply(annotation), name)) {
                return index;
            }
            index++;
        }
        return -1;
    }

    private void validateResponse(Context context) {
        var expectedMediaType = context.getExpectedMediaType();
        var actualMediaType = context.getActualMediaType();
        var openMethod = context.getOpenMethod();
        if (expectedMediaType.getSchema() == null) {
            OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                    (
                            OPEN_API_VALIDATION_MSG_PREFIX + "Schema definition for the response in operation '%s' with media type '%s' for path '%s' is not found.").formatted(
                            context.getOperationType(),
                            context.getMediaType(),
                            context.getActualPath()));
            return;
        }
        var method = context.getMethodMap().get(context.getMethod());
        IOpenClass returnType = openMethod != null && method.getReturnType() == openMethod.getType()
                .getInstanceClass() ? openMethod.getType() : JavaOpenClass.getOpenClass(method.getReturnType());
        try {
            context.setTypeValidationInProgress(true);
            context.setResponseValidation(true);
            try {
                if (isResultTypeNotReturned(openMethod, method)) {
                    throw new DifferentTypesException();
                }
                validateType(context,
                        actualMediaType.getSchema(),
                        expectedMediaType.getSchema(),
                        returnType,
                        new HashSet<>(),
                        new HashSet<>());
            } catch (DifferentTypesException e) {
                String methodName = openMethod != null ? openMethod.getName() : method.getName();
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Return type of method '%s'%s must be compatible with OpenAPI %s.").formatted(
                                methodName,
                                getMethodForPathStringPart(methodName, context.getActualPath()),
                                buildOpenApiTypeMessagePart(expectedMediaType.getSchema())));
            }
        } finally {
            context.setTypeValidationInProgress(false);
            context.setResponseValidation(false);
        }
    }

    /**
     * Whether an annotation template names, with {@link RulesType}, a result type the rule never returns, such as a
     * datatype for a rule that returns a number. The response is described by the type the template names, so it
     * matches the expected response, while the rule answers with a value of another type.
     *
     * <p>A spreadsheet result is answered as the type the template names, and an interceptor answers with a result of
     * its own, so neither is such a case.
     */
    private static boolean isResultTypeNotReturned(@Nullable IOpenMethod openMethod, Method method) {
        if (openMethod == null || !method.isAnnotationPresent(RulesType.class)
                || method.isAnnotationPresent(ServiceCallAfterInterceptor.class)
                || method.isAnnotationPresent(ServiceCallAroundInterceptor.class)) {
            return false;
        }
        var result = openMethod.getType().getInstanceClass();
        var declared = method.getReturnType();
        while (result != null && result.isArray() && declared.isArray()) {
            result = result.getComponentType();
            declared = declared.getComponentType();
        }
        return result != null && !SpreadsheetResult.class.isAssignableFrom(result)
                && !ClassUtils.isAssignable(result, declared) && !ClassUtils.isAssignable(declared, result);
    }

    @SuppressWarnings("rawtypes")
    private String buildOpenApiTypeMessagePart(@Nullable Schema schema) {
        if (schema == null) {
            return SCHEMA;
        }
        var s = resolveSimplifiedName(schema);
        if (s == null) {
            return SCHEMA;
        }
        var dim = 0;
        var arraySuffix = new StringBuilder();
        while (s.endsWith("[]")) {
            s = s.substring(0, s.length() - 2);
            arraySuffix.append("[]");
            dim++;
            schema = ((ArraySchema) schema).getItems();
            if (schema == null) {
                return SCHEMA;
            }
        }
        var prefix = StringUtils.EMPTY;
        if (dim > 0) {
            prefix = "array%s of ".formatted(arraySuffix);
        }
        var type = resolveType(schema);
        var format = schema.getFormat();
        var values = CollectionUtils.isEmpty(schema.getEnum())
                ? StringUtils.EMPTY
                : " with the values " + schema.getEnum();
        return (dim == 0 && isSimpleJavaType(
                s) ? "type" : SCHEMA) + " '" + prefix + type + (format != null ? "(" + format + ")" : "") + "'" + values;
    }

    private String getMethodForPathStringPart(String methodName, String path) {
        return path.equals("/" + methodName) ? "" : " for path '%s'".formatted(path);
    }

    private String getMethodRelatedPathStringPart(String methodName, String path) {
        return path.equals("/" + methodName) ? "" : " related to path '%s'".formatted(path);
    }

    private void validateRequestBodyInput(Context context) {
        var expectedMediaType = context.getExpectedMediaType();
        var actualMediaType = context.getActualMediaType();
        var openMethod = context.getOpenMethod();
        var expectedSchema = context.getExpectedOpenAPIResolver()
                .resolve(expectedMediaType.getSchema(), Schema::get$ref);
        var actualSchema = context.getActualOpenAPIResolver()
                .resolve(actualMediaType.getSchema(), Schema::get$ref);
        if (expectedSchema == null) {
            OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                    (
                            OPEN_API_VALIDATION_MSG_PREFIX + "Failed to resolve a schema definition for operation '%s' with media type '%s' for path '%s'.").formatted(
                            context.getOperationType(),
                            context.getMediaType(),
                            context.getActualPath()));
            return;
        }
        var method = context.getMethodMap().get(context.getMethod());

        var allPropertiesOfActualSchema = context.getActualOpenAPIResolver()
                .resolveAllProperties(actualSchema);

        var allPropertiesOfExpectedSchema = context.getExpectedOpenAPIResolver()
                .resolveAllProperties(expectedSchema);

        final String methodName = openMethod != null ? openMethod.getName() : method.getName();

        if (method.getParameterCount() > 1 && context.getMethod().getParameterCount() == 1) {
            validateWrappedRequestBodyParameters(context,
                    methodName,
                    allPropertiesOfActualSchema,
                    allPropertiesOfExpectedSchema);
        } else if (method.getParameterCount() == 1 && method.getParameters()[0].isAnnotationPresent(BeanParam.class)) {
            validateMethodParameter(context,
                    methodName,
                    null,
                    openMethod != null ? openMethod.getSignature().getParameterName(0)
                            : method.getParameters()[0].getName(),
                    openMethod != null ? openMethod.getSignature().getParameterType(0)
                            : JavaOpenClass.getOpenClass(method.getParameterTypes()[0]),
                    actualSchema,
                    expectedSchema);
        } else if (method.getParameterCount() > 0) {
            if (validateRequestBodyParameter(context, method, methodName, actualSchema, expectedSchema)) {
                return;
            }
            validateFormParameters(context,
                    method,
                    methodName,
                    allPropertiesOfActualSchema,
                    allPropertiesOfExpectedSchema);
        }
    }

    /**
     * Validates the request body of a method whose parameters are wrapped into one object: each property of the
     * schema is matched with a method parameter.
     */
    @SuppressWarnings("rawtypes")
    private void validateWrappedRequestBodyParameters(Context context,
                                                      String methodName,
                                                      Map<String, Schema> allPropertiesOfActualSchema,
                                                      Map<String, Schema> allPropertiesOfExpectedSchema) {
        for (Map.Entry<String, Schema> entry : allPropertiesOfExpectedSchema.entrySet()) {
            Schema<?> actualParameterSchema = allPropertiesOfActualSchema.get(entry.getKey());
            if (actualParameterSchema != null) {
                // Use openl types instead of java types
                var parameter = findParameter(context, entry.getKey());
                validateMethodParameter(context,
                        methodName,
                        entry.getKey(),
                        parameter.getLeft(),
                        parameter.getRight(),
                        actualParameterSchema,
                        entry.getValue());
            } else {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Expected parameter for request body schema property '%s' is not found in method '%s'%s.").formatted(
                                entry.getKey(),
                                methodName,
                                getMethodRelatedPathStringPart(methodName, context.getActualPath())));
            }
        }
        for (Map.Entry<String, Schema> entry : allPropertiesOfActualSchema.entrySet()) {
            if (allPropertiesOfExpectedSchema.get(entry.getKey()) == null) {
                var parameter = findParameter(context, entry.getKey());
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected parameter '%s' is found in method '%s'%s.").formatted(
                                parameter.getLeft(),
                                methodName,
                                getMethodRelatedPathStringPart(methodName, context.getActualPath())));
            }
        }
    }

    /**
     * Validates the request body schema against the first method parameter without a JAX-RS parameter
     * annotation.
     *
     * @return {@code true} if the method has such a parameter
     */
    @SuppressWarnings("rawtypes")
    private boolean validateRequestBodyParameter(Context context,
                                                 Method method,
                                                 String methodName,
                                                 Schema actualSchema,
                                                 Schema expectedSchema) {
        var i = 0;
        for (java.lang.reflect.Parameter parameter1 : method.getParameters()) {
            if (!isJAXRSParameterAnnotationPresented(parameter1)) {
                var parameter = findParameter(context, method, i);
                validateMethodParameter(context,
                        methodName,
                        null,
                        parameter.getLeft(),
                        parameter.getRight(),
                        actualSchema,
                        expectedSchema);
                return true;
            }
            i++;
        }
        return false;
    }

    /**
     * Validates the method parameters bound to form fields against the properties of the request body schema.
     */
    @SuppressWarnings("rawtypes")
    private void validateFormParameters(Context context,
                                        Method method,
                                        String methodName,
                                        Map<String, Schema> allPropertiesOfActualSchema,
                                        Map<String, Schema> allPropertiesOfExpectedSchema) {
        for (var i = 0; i < method.getParameterCount(); i++) {
            var name = getJAXRSFormParamAnnotationValue(method.getParameters()[i]);
            if (name != null) {
                Schema<?> actualParameterSchema = allPropertiesOfActualSchema.get(name);
                Schema<?> expectedParameterSchema = allPropertiesOfExpectedSchema.get(name);
                if (expectedParameterSchema != null) {
                    var parameter = findParameter(context, method, i);
                    validateMethodParameter(context,
                            methodName,
                            name,
                            parameter.getLeft(),
                            parameter.getRight(),
                            actualParameterSchema,
                            expectedParameterSchema);
                } else {
                    OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                            (
                                    OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected parameter for request body schema property '%s' is found in method '%s'%s.").formatted(
                                    name,
                                    methodName,
                                    getMethodRelatedPathStringPart(methodName, context.getActualPath())));
                }
            }
        }
        for (Map.Entry<String, Schema> entry : allPropertiesOfExpectedSchema.entrySet()) {
            if (allPropertiesOfActualSchema.get(entry.getKey()) == null) {
                OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                        (
                                OPEN_API_VALIDATION_MSG_PREFIX + "Expected parameter for request body schema property '%s' is not found in method '%s'%s.").formatted(
                                entry.getKey(),
                                methodName,
                                getMethodRelatedPathStringPart(methodName, context.getActualPath())));
            }
        }
    }

    private Pair<String, IOpenClass> findParameter(Context context, Method method, int i) {
        var index = i;
        if (context.isProvideRuntimeContext()) {
            index -= 1;
        }
        var parameterName = method.getParameters()[i].getName();
        IOpenClass parameterType = JavaOpenClass.getOpenClass(method.getParameterTypes()[i]);
        if (context.getOpenMethod() != null && index >= 0 && index < context.getOpenMethod()
                .getSignature()
                .getNumberOfParameters()) {
            parameterName = context.getOpenMethod().getSignature().getParameterName(index);
            parameterType = context.getOpenMethod().getSignature().getParameterType(index);
        }
        return Pair.of(parameterName, parameterType);
    }

    private Pair<String, IOpenClass> findParameter(Context context, String propertyName) {
        var javaOpenField = (JavaOpenField) context.getOpenClassPropertiesResolver()
                .findFieldByPropertyName(JavaOpenClass.getOpenClass(context.getMethod().getParameterTypes()[0]),
                        propertyName);
        var parameterName = javaOpenField.getName();
        var parameterType = javaOpenField.getType();
        if (context.getOpenMethod() != null) {
            var parameterIndex = javaOpenField.getJavaField().getAnnotation(ParameterIndex.class);
            var index = parameterIndex.value();
            if (context.isProvideRuntimeContext()) {
                index -= 1;
            }
            if (index >= 0 && index < context.getOpenMethod().getSignature().getNumberOfParameters()) {
                parameterName = context.getOpenMethod().getSignature().getParameterName(index);
                parameterType = context.getOpenMethod().getSignature().getParameterType(index);
            }
        }
        return Pair.of(parameterName, parameterType);
    }

    private void validateMethodParameter(Context context,
                                         String methodName,
                                         String parameterPropertyName,
                                         String parameterName,
                                         IOpenClass parameterType,
                                         Schema<?> actualParameterSchema,
                                         Schema<?> expectedParameterSchema) {
        if (expectedParameterSchema == null) {
            OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                    (
                            OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected parameter for schema property%s is found in method '%s'%s.").formatted(
                            parameterPropertyName != null ? " '%s'".formatted(parameterPropertyName) : "",
                            methodName,
                            getMethodRelatedPathStringPart(methodName, context.getActualPath())));
        } else {
            try {
                context.setTypeValidationInProgress(true);
                try {
                    validateType(context,
                            actualParameterSchema,
                            expectedParameterSchema,
                            parameterType,
                            new HashSet<>(),
                            new HashSet<>());
                } catch (DifferentTypesException e) {
                    OpenApiProjectValidatorMessagesUtils.addMethodError(context,
                            (
                                    OPEN_API_VALIDATION_MSG_PREFIX + "Type '%s' of parameter '%s' in method '%s'%s must be compatible with OpenAPI %s.").formatted(
                                    parameterType.getDisplayName(INamedThing.REGULAR),
                                    parameterName,
                                    methodName,
                                    getMethodRelatedPathStringPart(methodName, context.getActualPath()),
                                    buildOpenApiTypeMessagePart(expectedParameterSchema)));
                }
            } finally {
                context.setTypeValidationInProgress(false);
            }
        }
    }

    private boolean isJAXRSParameterAnnotationPresented(java.lang.reflect.Parameter parameter) {
        return parameter.isAnnotationPresent(PathParam.class) || parameter
                .isAnnotationPresent(QueryParam.class) || parameter
                .isAnnotationPresent(CookieParam.class) || parameter.isAnnotationPresent(FormParam.class) ||

                parameter.isAnnotationPresent(BeanParam.class) || parameter
                .isAnnotationPresent(HeaderParam.class) || parameter.isAnnotationPresent(MatrixParam.class);

    }

    private String getJAXRSFormParamAnnotationValue(java.lang.reflect.Parameter parameter) {
        var formParam = parameter.getAnnotation(FormParam.class);
        return formParam != null ? formParam.value() : null;
    }

    private static final List<String> ORDER_TYPES1 = Arrays.asList(INTEGER, "Long", BIG_INTEGER, BIG_DECIMAL);
    private static final List<String> ORDER_TYPES2 = Arrays.asList(INTEGER, "Long", FLOAT, DOUBLE, BIG_DECIMAL);

    private boolean isCompatibleSimpleTypes(String actualType, String expectedType) {
        var actualIndex = ORDER_TYPES1.indexOf(actualType);
        var expectedIndex = ORDER_TYPES1.indexOf(expectedType);
        if (actualIndex >= 0 && expectedIndex >= 0 && actualIndex <= expectedIndex) {
            return true;
        }
        actualIndex = ORDER_TYPES2.indexOf(actualType);
        expectedIndex = ORDER_TYPES2.indexOf(expectedType);
        return actualIndex >= 0 && expectedIndex >= 0 && actualIndex <= expectedIndex
                || Objects.equals(actualType, expectedType);
    }

    /**
     * Whether the project allows exactly the values the OpenAPI declares.
     *
     * <p>An OpenAPI schema without an enum takes any value of its type, so the project may restrict them to a
     * vocabulary or not. A schema with an enum is matched by a vocabulary with the same values, no more and no
     * less; a type without a vocabulary would accept and return values the OpenAPI does not declare.
     *
     * <p>A Java enum is left alone: its values are fixed by the code that defines it, like the states and the
     * countries of the runtime context, and are not the project's to declare.
     */
    private static boolean hasTheValuesDeclared(IOpenClass openClass,
                                                Schema<?> actualSchema,
                                                Schema<?> expectedSchema) {
        var expectedValues = valuesOf(expectedSchema);
        return expectedValues.isEmpty()
                || openClass instanceof JavaOpenEnum
                || expectedValues.equals(valuesOf(actualSchema));
    }

    /**
     * The values a schema restricts a value to, written the same way on both sides: a number by its value, so
     * that {@code 1} and {@code 1.0} are the same value. A {@code null} value is not a value of a vocabulary.
     */
    private static Set<String> valuesOf(Schema<?> schema) {
        return schema.getEnum() == null
                ? Set.of()
                : schema.getEnum().stream().filter(Objects::nonNull).map(OpenApiProjectValidator::writtenValue).collect(Collectors.toSet());
    }

    private static String writtenValue(Object value) {
        return value instanceof Number number
                ? new BigDecimal(number.toString()).stripTrailingZeros().toPlainString()
                : String.valueOf(value);
    }

    private boolean isSimpleJavaType(String type) {
        return "String".equals(type) || FLOAT.equals(type) || DOUBLE.equals(type) || INTEGER
                .equals(type) || "Long".equals(type) || "Boolean"
                .equals(type) || "Date".equals(type) || BIG_DECIMAL.equals(type) || BIG_INTEGER.equals(type);
    }

    private String resolveType(Schema<?> schema) {
        if (schema.get$ref() != null) {
            return RefUtils.computeDefinitionName(schema.get$ref());
        }
        return schema.getType();
    }

    private String resolveSimplifiedName(Schema<?> schema) {
        if (schema == null) {
            return "void";
        }
        if (schema.get$ref() != null) {
            return RefUtils.computeDefinitionName(schema.get$ref());
        }
        if (OBJECT_TYPE.equals(schema.getType())) {
            return OBJECT_TYPE;
        } else if ("string".equals(schema.getType())) {
            if ("date".equals(schema.getFormat()) || "date-time".equals(schema.getFormat())) {
                return "Date";
            }
            return "String";
        } else if ("number".equals(schema.getType())) {
            return resolveSimplifiedNumberName(schema);
        } else if ("integer".equals(schema.getType())) {
            return resolveSimplifiedIntegerName(schema);
        } else if ("boolean".equals(schema.getType())) {
            return "Boolean";
        } else if (schema instanceof ArraySchema arraySchema) {
            var type = resolveSimplifiedName(arraySchema.getItems());
            return type != null ? type + "[]" : null;
        }
        return null;
    }

    private static String resolveSimplifiedNumberName(Schema<?> schema) {
        if ("float".equals(schema.getFormat())) {
            return FLOAT;
        } else if ("double".equals(schema.getFormat())) {
            return DOUBLE;
        }
        return BIG_DECIMAL;
    }

    private static String resolveSimplifiedIntegerName(Schema<?> schema) {
        if ("int32".equals(schema.getFormat())) {
            return INTEGER;
        } else if ("int64".equals(schema.getFormat())) {
            return "Long";
        }
        return BIG_INTEGER;
    }

    private IOpenClass getSuperClass(IOpenClass openClass) {
        for (IOpenClass superClass : openClass.superClasses()) {
            if (!superClass.isInterface()) {
                return superClass;
            }
        }
        return null;
    }

    private ProjectResource loadProjectResource(ProjectResourceLoader projectResourceLoader,
                                                  String name, boolean includeDependencies) {
        var projectResources = projectResourceLoader.loadResource(name, includeDependencies);
        return Arrays.stream(projectResources)
                .findFirst()
                .orElse(null);
    }

    private RulesDeploy loadRulesDeploy(ProjectDescriptor projectDescriptor, CompiledOpenClass compiledOpenClass) {
        var projectResourceLoader = new ProjectResourceLoader(projectDescriptor, compiledOpenClass);
        var projectResource = loadProjectResource(projectResourceLoader,
                RulesDeploy.FILE_NAME, false);
        if (projectResource != null) {
            try(var stream = projectResource.getUrl().openStream()) {
                return RulesDeploy.read(stream);
            } catch (IOException e) {
                log.debug("Ignored error: ", e);
                return null;
            }
        }
        return null;
    }

    private static ClassLoader resolveServiceClassLoader(RulesInstantiationStrategy instantiationStrategy,
                                                         IOpenClass moduleOpenClass) throws RulesInstantiationException {
        var openLClassLoader = new OpenLClassLoader(null);
        openLClassLoader.addClassLoader(((XlsModuleOpenClass) moduleOpenClass).getClassGenerationClassLoader());
        openLClassLoader.addClassLoader(instantiationStrategy.getClassLoader());
        return openLClassLoader;
    }

    private Class<?> resolveInterface(RulesDeploy rulesDeploy,
                                        RulesInstantiationStrategy rulesInstantiationStrategy,
                                        ValidatedCompiledOpenClass validatedCompiledOpenClass,
                                        ClassLoader serviceClassLoader,
                                        boolean provideRuntimeContext) throws RulesInstantiationException {
        if (rulesDeploy != null && rulesDeploy.getServiceClass() != null) {
            final var serviceClassName = rulesDeploy.getServiceClass().trim();
            if (!org.apache.commons.lang3.StringUtils.isEmpty(serviceClassName)) {
                return loadServiceClass(serviceClassName, validatedCompiledOpenClass);
            }
        }
        String annotationTemplateClassName = null;
        if (rulesDeploy != null) {
            // A blank annotation template leaves the legacy intercepting template in effect, as in OpenL Rule Services
            annotationTemplateClassName = StringUtils.trimToNull(rulesDeploy.getAnnotationTemplateClassName());
            if (annotationTemplateClassName == null) {
                annotationTemplateClassName = StringUtils.trimToNull(rulesDeploy.getInterceptingTemplateClassName());
            }
        }
        Class<?> serviceClass = rulesInstantiationStrategy.getInstanceClass();
        var moduleOpenClass = validatedCompiledOpenClass.getOpenClassWithErrors();
        if (!org.apache.commons.lang3.StringUtils.isEmpty(annotationTemplateClassName)) {
            serviceClass = applyAnnotationTemplate(serviceClass,
                    annotationTemplateClassName,
                    moduleOpenClass,
                    serviceClassLoader);
        }
        return RuleServiceInstantiationFactoryHelper.buildInterfaceForService(
                moduleOpenClass,
                serviceClass,
                serviceClassLoader,
                rulesInstantiationStrategy.instantiate(true),
                provideRuntimeContext);
    }

    private static Class<?> loadServiceClass(String serviceClassName,
                                             ValidatedCompiledOpenClass validatedCompiledOpenClass)
            throws RulesInstantiationException {
        try {
            var serviceClass = validatedCompiledOpenClass.getClassLoader().loadClass(serviceClassName);
            if (serviceClass.isInterface()) {
                return serviceClass;
            }
            throw new RulesInstantiationException(
                    "Interface is expected for service class '%s', but class is found.".formatted(
                            serviceClassName));
        } catch (ClassNotFoundException | NoClassDefFoundError e) {
            throw new RulesInstantiationException(
                    "An error is occurred during loading a service class '%s'.%s"
                            .formatted(
                                    serviceClassName,
                                    org.apache.commons.lang3.StringUtils
                                            .isNotBlank(e.getMessage()) ? " " + e.getMessage()
                                            : org.apache.commons.lang3.StringUtils.EMPTY));
        }
    }

    private static Class<?> applyAnnotationTemplate(Class<?> serviceClass,
                                                    String annotationTemplateClassName,
                                                    IOpenClass moduleOpenClass,
                                                    ClassLoader resolveServiceClassLoader)
            throws RulesInstantiationException {
        try {
            var annotationTemplateClass = resolveServiceClassLoader.loadClass(annotationTemplateClassName);
            if (annotationTemplateClass.isInterface() || Modifier
                    .isAbstract(annotationTemplateClass.getModifiers())) {
                return DynamicInterfaceAnnotationEnhancerHelper.decorate(serviceClass,
                        annotationTemplateClass,
                        moduleOpenClass,
                        resolveServiceClassLoader);
            }
            throw new RulesInstantiationException("Interface or abstract class is expected for annotation template class '%s', but class is found.".formatted(
                    annotationTemplateClassName));
        } catch (RulesInstantiationException e) {
            throw e;
        } catch (Exception | NoClassDefFoundError e) {
            throw new RulesInstantiationException(
                    "An error is occurred during loading or applying annotation template class '%s'.%s".formatted(
                            annotationTemplateClassName,
                            org.apache.commons.lang3.StringUtils.isNotBlank(
                                    e.getMessage()) ? " " + e.getMessage() : org.apache.commons.lang3.StringUtils.EMPTY));
        }
    }

    private record KeyBySchemasRef(IOpenClass openClass, String actualSchemaRef, String expectedSchemaRef) {
    }

    private record KeyByFieldType(IOpenClass openClass, IOpenClass openFieldType, String expectedSchemaRef) {
    }

    private void validateType(Context context,
                              Schema<?> actualSchema,
                              Schema<?> expectedSchema,
                              IOpenClass openClass,
                              Set<KeyBySchemasRef> validatedBySchemasRef,
                              Set<KeyByFieldType> validatedByFieldType) throws DifferentTypesException {
        if (actualSchema != null && Optional.ofNullable(expectedSchema)
                .filter(s -> s.getProperties() == null)
                .map(Schema::getType)
                .filter(OBJECT_TYPE::equals)
                .isPresent()) {
            return;
        }
        if (expectedSchema != null && actualSchema != null && expectedSchema.get$ref() != null && actualSchema
                .get$ref() != null) {
            var key = new KeyBySchemasRef(openClass, actualSchema.get$ref(), expectedSchema.get$ref());
            if (validatedBySchemasRef.contains(key)) {
                return;
            }
            validatedBySchemasRef.add(key);
        }
        var oldType = context.getType();
        try {
            var resolvedActualSchema = context.getActualOpenAPIResolver().resolve(actualSchema, Schema::get$ref);
            if (resolvedActualSchema != null) {
                var resolvedExpectedSchema = context.getExpectedOpenAPIResolver()
                        .resolve(expectedSchema, Schema::get$ref);
                // A response of a child of the declared type answers with the fields it declares, and more
                var childOfDeclared = context.isResponseValidation()
                        && extendsExpected(context, resolvedActualSchema, expectedSchema);
                if (validateArrayType(context,
                        resolvedActualSchema,
                        resolvedExpectedSchema,
                        openClass,
                        validatedBySchemasRef,
                        validatedByFieldType)) {
                    return;
                }
                validateSimpleType(openClass, resolvedActualSchema, resolvedExpectedSchema);

                context.setType(openClass);
                var properties = childOfDeclared
                        ? declaredProperties(context, resolvedActualSchema, resolvedExpectedSchema)
                        : resolveProperties(context,
                                resolvedActualSchema,
                                resolvedExpectedSchema,
                                openClass,
                                validatedBySchemasRef,
                                validatedByFieldType);
                validateProperties(context,
                        actualSchema,
                        expectedSchema,
                        openClass,
                        properties,
                        validatedBySchemasRef,
                        validatedByFieldType);
            }
        } finally {
            context.setType(oldType);
        }
    }

    /**
     * Validates the types of the items when the type is an array or a collection described by an array schema.
     *
     * @return {@code true} if the types of the items are validated, so nothing else is left to validate
     * @throws DifferentTypesException if only one of the schemas describes an array
     */
    private boolean validateArrayType(Context context,
                                      Schema<?> resolvedActualSchema,
                                      Schema<?> resolvedExpectedSchema,
                                      IOpenClass openClass,
                                      Set<KeyBySchemasRef> validatedBySchemasRef,
                                      Set<KeyByFieldType> validatedByFieldType) throws DifferentTypesException {
        if ((openClass.isArray() || ClassUtils.isAssignable(openClass.getInstanceClass(),
                Collection.class)) && resolvedActualSchema instanceof ArraySchema actualArraySchema) {
            if (resolvedExpectedSchema instanceof ArraySchema schema) {
                validateType(context,
                        actualArraySchema.getItems(),
                        schema.getItems(),
                        openClass.isArray() ? openClass.getComponentClass() : JavaOpenClass.OBJECT,
                        validatedBySchemasRef,
                        validatedByFieldType);
                return true;
            }
            throw new DifferentTypesException();
        }
        if (resolvedExpectedSchema instanceof ArraySchema && !(resolvedActualSchema instanceof ArraySchema)) {
            throw new DifferentTypesException();
        }
        return false;
    }

    private void validateSimpleType(IOpenClass openClass,
                                    Schema<?> resolvedActualSchema,
                                    Schema<?> resolvedExpectedSchema) throws DifferentTypesException {
        var resolvedActualSchemaSimplifiedName = resolveSimplifiedName(resolvedActualSchema);
        var resolvedExpectedSchemaSimplifiedName = resolveSimplifiedName(resolvedExpectedSchema);
        if (isSimpleJavaType(resolvedActualSchemaSimplifiedName) || isSimpleJavaType(
                resolvedExpectedSchemaSimplifiedName)) {
            if (isSimpleJavaType(resolvedActualSchemaSimplifiedName) && isSimpleJavaType(
                    resolvedExpectedSchemaSimplifiedName)) {
                if (!isCompatibleSimpleTypes(resolvedActualSchemaSimplifiedName,
                        resolvedExpectedSchemaSimplifiedName)
                        || !hasTheValuesDeclared(openClass, resolvedActualSchema, resolvedExpectedSchema)) {
                    throw new DifferentTypesException();
                }
            } else {
                throw new DifferentTypesException();
            }
        }
    }

    /**
     * Resolves the properties of the expected and actual schemas to compare with the fields of the type. When both
     * schemas extend a parent schema and the type has a super class, the parent schemas are validated against the
     * super class and only the own properties of the schemas are compared.
     *
     * @return the properties of the expected schema (left) and of the actual schema (right)
     */
    @SuppressWarnings("rawtypes")
    private Pair<Map<String, Schema>, Map<String, Schema>> resolveProperties(
            Context context,
            Schema<?> resolvedActualSchema,
            Schema<?> resolvedExpectedSchema,
            IOpenClass openClass,
            Set<KeyBySchemasRef> validatedBySchemasRef,
            Set<KeyByFieldType> validatedByFieldType) {
        if (resolvedExpectedSchema instanceof ComposedSchema expectedComposedSchema
                && resolvedActualSchema instanceof ComposedSchema actualComposedSchema
                && isParentPresented(actualComposedSchema) && isParentPresented(expectedComposedSchema)) {
            var properties = validateParentType(context,
                    actualComposedSchema,
                    expectedComposedSchema,
                    openClass,
                    validatedBySchemasRef,
                    validatedByFieldType);
            if (properties != null) {
                return properties;
            }
        }
        context.setType(openClass);
        var propertiesOfExpectedSchema = context.getExpectedOpenAPIResolver()
                .resolveAllProperties(resolvedExpectedSchema);
        var propertiesOfActualSchema = context.getActualOpenAPIResolver()
                .resolveAllProperties(resolvedActualSchema);
        return Pair.of(propertiesOfExpectedSchema, propertiesOfActualSchema);
    }

    /**
     * Validates the parent schemas of the composed schemas against the super class of the type.
     *
     * @return the own properties of the expected schema (left) and of the actual schema (right), or {@code null}
     *         if the type has no super class
     */
    @SuppressWarnings("rawtypes")
    private @Nullable Pair<Map<String, Schema>, Map<String, Schema>> validateParentType(
            Context context,
            ComposedSchema actualComposedSchema,
            ComposedSchema expectedComposedSchema,
            IOpenClass openClass,
            Set<KeyBySchemasRef> validatedBySchemasRef,
            Set<KeyByFieldType> validatedByFieldType) {
        var superClass = getSuperClass(openClass);
        if (superClass == null) {
            return null;
        }
        try {
            validateType(context,
                    extractParentSchema(actualComposedSchema),
                    extractParentSchema(expectedComposedSchema),
                    superClass,
                    validatedBySchemasRef,
                    validatedByFieldType);
        } catch (DifferentTypesException e) {
            var schemaToString = schemaToString(context,
                    extractParentSchema(expectedComposedSchema));
            OpenApiProjectValidatorMessagesUtils.addTypeError(context,
                    (
                            OPEN_API_VALIDATION_MSG_PREFIX + "Parent '%s' of type '%s' mismatches to declared schema%s").formatted(
                            superClass.getDisplayName(INamedThing.REGULAR),
                            openClass.getDisplayName(INamedThing.REGULAR),
                            schemaToString == null ? "." : ":\n" + schemaToString));
        }
        Map<String, Schema> propertiesOfExpectedSchema = extractObjectSchema(expectedComposedSchema).getProperties();
        Map<String, Schema> propertiesOfActualSchema = extractObjectSchema(actualComposedSchema).getProperties();
        if (propertiesOfActualSchema == null) {
            propertiesOfActualSchema = Map.of();
        }
        if (propertiesOfExpectedSchema == null) {
            propertiesOfExpectedSchema = Map.of();
        }
        return Pair.of(propertiesOfExpectedSchema, propertiesOfActualSchema);
    }

    /**
     * Compares the properties of the expected and actual schemas with the fields of the type. The mismatching
     * fields are reported, unless no field matches and the schemas are different definitions: then the types
     * differ.
     */
    @SuppressWarnings("rawtypes")
    private void validateProperties(Context context,
                                    Schema<?> actualSchema,
                                    Schema<?> expectedSchema,
                                    IOpenClass openClass,
                                    Pair<Map<String, Schema>, Map<String, Schema>> properties,
                                    Set<KeyBySchemasRef> validatedBySchemasRef,
                                    Set<KeyByFieldType> validatedByFieldType) throws DifferentTypesException {
        var propertiesOfExpectedSchema = properties.getLeft();
        var propertiesOfActualSchema = properties.getRight();
        var wrongFields = new ArrayList<Runnable>();
        var countOfValidFields = 0;
        for (Map.Entry<String, Schema> entry : propertiesOfExpectedSchema.entrySet()) {
            Schema<?> fieldActualSchema = propertiesOfActualSchema.get(entry.getKey());
            if (fieldActualSchema == null) {
                wrongFields.add(missingPropertyError(context, openClass, entry.getKey()));
                continue;
            }
            var openField = context.getOpenClassPropertiesResolver()
                    .findFieldByPropertyName(openClass, entry.getKey());
            if (openField != null) {
                var isIncompatibleTypesPredicate = incompatibleTypesPredicate(context,
                        openClass,
                        expectedSchema,
                        openField,
                        entry,
                        validatedBySchemasRef,
                        validatedByFieldType);
                if (isIncompatibleTypesPredicate.test(fieldActualSchema, openField)) {
                    wrongFields.add(incompatibleFieldError(context,
                            openClass,
                            openField,
                            isIncompatibleTypesPredicate,
                            fieldActualSchema,
                            entry));
                } else {
                    countOfValidFields++;
                }
            }
        }
        addUnexpectedFieldErrors(context,
                openClass,
                propertiesOfExpectedSchema,
                propertiesOfActualSchema,
                wrongFields);

        if (countOfValidFields == 0 && !wrongFields.isEmpty()
                && (expectedSchema.get$ref() == null || actualSchema.get$ref() == null || !Objects.equals(
                RefUtils.computeDefinitionName(expectedSchema.get$ref()),
                RefUtils.computeDefinitionName(actualSchema.get$ref())))) {
            throw new DifferentTypesException();
        }
        wrongFields.forEach(Runnable::run);
    }

    private Runnable missingPropertyError(Context context, IOpenClass openClass, String propertyName) {
        if (context.getSpreadsheetMethodResolver()
                .resolve(openClass) == null || openClass instanceof SpreadsheetResultOpenClass) {
            return () -> OpenApiProjectValidatorMessagesUtils.addTypeError(context,
                    (
                            OPEN_API_VALIDATION_MSG_PREFIX + "Expected non transient field for schema property '%s' is not found in type '%s'.").formatted(
                            propertyName,
                            openClass.getDisplayName(INamedThing.REGULAR)));
        }
        return () -> OpenApiProjectValidatorMessagesUtils.addTypeError(context,
                (
                        OPEN_API_VALIDATION_MSG_PREFIX + "Expected non transient cell for schema property '%s' is not found.").formatted(
                        propertyName));
    }

    /**
     * Creates the check whether a schema is incompatible with the type of a field for a schema property. A field
     * type is validated against a referenced schema only once along the current path, so recursive types end.
     */
    @SuppressWarnings("rawtypes")
    private BiPredicate<Schema, IOpenField> incompatibleTypesPredicate(Context context,
                                                                     IOpenClass openClass,
                                                                     Schema<?> expectedSchema,
                                                                     IOpenField openField,
                                                                     Map.Entry<String, Schema> entry,
                                                                     Set<KeyBySchemasRef> validatedBySchemasRef,
                                                                     Set<KeyByFieldType> validatedByFieldType) {
        return (e1, f) -> {
            try {
                if (expectedSchema != null && expectedSchema.get$ref() != null) {
                    var key = new KeyByFieldType(openClass,
                            openField.getType(),
                            expectedSchema.get$ref());
                    if (!validatedByFieldType.contains(key)) {
                        validatedByFieldType.add(key);
                        try {
                            validateType(context,
                                    e1,
                                    entry.getValue(),
                                    f.getType(),
                                    validatedBySchemasRef,
                                    validatedByFieldType);
                        } finally {
                            validatedByFieldType.remove(key);
                        }
                    }
                } else {
                    validateType(context,
                            e1,
                            entry.getValue(),
                            f.getType(),
                            validatedBySchemasRef,
                            validatedByFieldType);
                }
                return false;
            } catch (DifferentTypesException e2) {
                return true;
            }
        };
    }

    @SuppressWarnings("rawtypes")
    private Runnable incompatibleFieldError(Context context,
                                            IOpenClass openClass,
                                            IOpenField openField,
                                            BiPredicate<Schema, IOpenField> isIncompatibleTypesPredicate,
                                            Schema<?> fieldActualSchema,
                                            Map.Entry<String, Schema> entry) {
        final var stepName = context.getSpreadsheetMethodResolver()
                .resolveStepName(context.getType(), openField);
        return () -> {
            try {
                context.setField(openField);
                context.setIsIncompatibleTypesPredicate(isIncompatibleTypesPredicate);
                var actualSchemaMessagePartString = buildOpenApiTypeMessagePart(
                        fieldActualSchema);
                if (Objects.equals(SCHEMA, actualSchemaMessagePartString)) {
                    actualSchemaMessagePartString = StringUtils.EMPTY;
                } else {
                    actualSchemaMessagePartString = " that incompatible with actual %s".formatted(
                            actualSchemaMessagePartString);
                }
                if (stepName == null) {
                    OpenApiProjectValidatorMessagesUtils.addTypeError(context,
                            (
                                    OPEN_API_VALIDATION_MSG_PREFIX + "Type of field '%s' in type '%s' must be compatible with OpenAPI %s%s.").formatted(
                                    openField.getName(),
                                    openClass.getDisplayName(INamedThing.REGULAR),
                                    buildOpenApiTypeMessagePart(entry.getValue()),
                                    actualSchemaMessagePartString));
                } else {
                    OpenApiProjectValidatorMessagesUtils.addTypeError(context,
                            (
                                    OPEN_API_VALIDATION_MSG_PREFIX + "Type of cell '%s' must be compatible with OpenAPI %s%s.").formatted(
                                    stepName,
                                    buildOpenApiTypeMessagePart(entry.getValue()),
                                    actualSchemaMessagePartString));
                }
            } finally {
                context.setIsIncompatibleTypesPredicate(null);
                context.setField(null);
            }
        };
    }

    @SuppressWarnings("rawtypes")
    private void addUnexpectedFieldErrors(Context context,
                                          IOpenClass openClass,
                                          Map<String, Schema> propertiesOfExpectedSchema,
                                          Map<String, Schema> propertiesOfActualSchema,
                                          List<Runnable> wrongFields) {
        for (Map.Entry<String, Schema> entry : propertiesOfActualSchema.entrySet()) {
            Schema<?> fieldExpectedSchema = propertiesOfExpectedSchema.get(entry.getKey());
            if (fieldExpectedSchema == null) {
                var openField = context.getOpenClassPropertiesResolver()
                        .findFieldByPropertyName(openClass, entry.getKey());
                if (openField != null) {
                    final var stepName = context.getSpreadsheetMethodResolver()
                            .resolveStepName(context.getType(), openField);
                    wrongFields.add(() -> {
                        try {
                            context.setField(openField);
                            if (stepName == null) {
                                OpenApiProjectValidatorMessagesUtils.addTypeError(context,
                                        (
                                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected field '%s' is found in type '%s'.").formatted(
                                                openField.getName(),
                                                openClass.getDisplayName(INamedThing.REGULAR)));
                            } else {
                                OpenApiProjectValidatorMessagesUtils.addTypeError(context,
                                        (
                                                OPEN_API_VALIDATION_MSG_PREFIX + "Unexpected schema property '%s' related to cell '%s' is found.").formatted(
                                                entry.getKey(),
                                                stepName));
                            }
                        } finally {
                            context.setField(null);
                        }
                    });
                }
            }
        }
    }

    private String schemaToString(Context context, Schema<?> extractParentSchema) {
        if (extractParentSchema == null) {
            return null;
        }
        ObjectMapper objectMapper;
        if (context.isYaml()) {
            objectMapper = new ObjectMapper(new YAMLFactory().disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER));
        } else {
            objectMapper = new ObjectMapper();
        }
        objectMapper.deactivateDefaultTyping();
        objectMapper.setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
        objectMapper.enable(SerializationFeature.INDENT_OUTPUT);
        try {
            return objectMapper.writeValueAsString(extractParentSchema);
        } catch (JsonProcessingException ignore) {
            return null;
        }
    }

    /**
     * Checks whether the actual schema extends the schema the expected one refers to, directly or through other
     * parents. Then the type is a child of the declared one.
     *
     * <p>A declared schema that restricts additional properties accepts no child, as the child adds its own.
     */
    private boolean extendsExpected(Context context, Schema<?> resolvedActualSchema, @Nullable Schema<?> expectedSchema) {
        var expectedRef = expectedSchema == null ? null : expectedSchema.get$ref();
        if (expectedRef == null || isClosed(context, expectedSchema)) {
            return false;
        }
        var expectedName = RefUtils.computeDefinitionName(expectedRef);
        for (var ancestor = parentOf(resolvedActualSchema); ancestor != null && ancestor.get$ref() != null;
             ancestor = parentOf(context.getActualOpenAPIResolver().resolve(ancestor, Schema::get$ref))) {
            if (expectedName.equals(RefUtils.computeDefinitionName(ancestor.get$ref()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The properties of the declared schema (left) and the same properties of the child that answers for it (right),
     * whichever of its parents declares them. The other properties of the child are left out, as the declared schema
     * permits them.
     */
    @SuppressWarnings("rawtypes")
    private Pair<Map<String, Schema>, Map<String, Schema>> declaredProperties(Context context,
                                                                         Schema<?> resolvedActualSchema,
                                                                         Schema<?> resolvedExpectedSchema) {
        var declared = context.getExpectedOpenAPIResolver().resolveAllProperties(resolvedExpectedSchema);
        var actual = new HashMap<>(context.getActualOpenAPIResolver().resolveAllProperties(resolvedActualSchema));
        actual.keySet().retainAll(declared.keySet());
        return Pair.of(declared, actual);
    }

    /**
     * Whether the declared schema restricts the properties it does not list, so a child may not add its own: it sets
     * {@code additionalProperties} to {@code false} or to a schema, or extends a schema that does.
     *
     * <p>Schemas that extend each other in a cycle are each looked at once.
     */
    private boolean isClosed(Context context, Schema<?> expectedSchema) {
        return isClosed(context, expectedSchema, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    private boolean isClosed(Context context, Schema<?> expectedSchema, Set<Schema<?>> visited) {
        var resolved = context.getExpectedOpenAPIResolver().resolve(expectedSchema, Schema::get$ref);
        if (resolved == null || !visited.add(resolved)) {
            return false;
        }
        var additionalProperties = resolved.getAdditionalProperties();
        return (additionalProperties != null && !Boolean.TRUE.equals(additionalProperties))
                || (resolved instanceof ComposedSchema composedSchema && composedSchema.getAllOf() != null
                && composedSchema.getAllOf().stream().anyMatch(member -> isClosed(context, member, visited)));
    }

    /** The parent the schema extends, or {@code null} when it extends none. */
    private @Nullable Schema<?> parentOf(@Nullable Schema<?> schema) {
        return schema instanceof ComposedSchema composedSchema && isParentPresented(composedSchema)
                ? extractParentSchema(composedSchema)
                : null;
    }

    private boolean isParentPresented(ComposedSchema expectedComposedSchema) {
        if (expectedComposedSchema.getAllOf() != null) {
            var i = 0;
            for (Schema<?> schema : expectedComposedSchema.getAllOf()) {
                if (schema instanceof ObjectSchema) {
                    i++;
                }
            }
            return expectedComposedSchema.getAllOf().size() == 2 && i == 1;
        }
        return false;
    }

    private Schema<?> extractObjectSchema(ComposedSchema expectedComposedSchema) {
        if (expectedComposedSchema.getAllOf() != null) {
            for (Schema<?> schema : expectedComposedSchema.getAllOf()) {
                if (schema instanceof ObjectSchema) {
                    return schema;
                }
            }
        }
        throw new IllegalStateException("Object schema is not found");
    }

    private Schema<?> extractParentSchema(ComposedSchema expectedComposedSchema) {
        if (expectedComposedSchema.getAllOf() != null) {
            for (Schema<?> schema : expectedComposedSchema.getAllOf()) {
                if (!(schema instanceof ObjectSchema)) {
                    return schema;
                }
            }
        }
        throw new IllegalStateException("Parent schema is not found");
    }

    private void validatePathItem(Context context) {
        getAndValidateOperation(context, PathItem::getGet, GET.class);
        getAndValidateOperation(context, PathItem::getPost, POST.class);
        getAndValidateOperation(context, PathItem::getDelete, DELETE.class);
        getAndValidateOperation(context, PathItem::getPut, PUT.class);
        getAndValidateOperation(context, PathItem::getHead, HEAD.class);
        getAndValidateOperation(context, PathItem::getPatch, PATCH.class);
        getAndValidateOperation(context, PathItem::getOptions, OPTIONS.class);
    }
}
