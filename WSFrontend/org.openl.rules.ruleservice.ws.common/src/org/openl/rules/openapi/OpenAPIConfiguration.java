package org.openl.rules.openapi;

import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeMap;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.annotation.JsonView;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.type.TypeFactory;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.jackson.mixin.OpenAPIMixin;
import io.swagger.v3.core.jackson.mixin.SchemaMixin;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.core.util.PrimitiveType;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.jaxrs2.Reader;
import io.swagger.v3.jaxrs2.ResolvedParameter;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.XML;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.cxf.jaxrs.ext.multipart.Multipart;

import org.openl.rules.serialization.RuntimeContextModule;
import org.openl.rules.table.properties.model.PropertyModel;

/**
 * Customization of the OpenAPI schema generation with the converters of common types.
 *
 * @apiNote Yury Molchan
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OpenAPIConfiguration {

    /**
     * Names an operationId must not take. An operation named so gets the name with an index.
     *
     * <p>They are the members of a JavaScript object. swagger-js, which Swagger UI and RapiDoc use, finds an
     * operation by its operationId in a plain object, so any of these names fails the whole schema to load.
     */
    public static final Set<String> RESERVED_OPERATION_IDS = Set.of("constructor",
            "hasOwnProperty",
            "isPrototypeOf",
            "propertyIsEnumerable",
            "toLocaleString",
            "toString",
            "valueOf",
            "__defineGetter__",
            "__defineSetter__",
            "__lookupGetter__",
            "__lookupSetter__",
            "__proto__");

    public static void configure() {
        // Stub method to trigger static initialization
    }

    static {
        PrimitiveType.customClasses().put("java.util.Locale", PrimitiveType.STRING);


        Json.mapper().addMixIn(Schema.class, OpenApiXmlIgnoreMixIn.class);
        Yaml.mapper().addMixIn(Schema.class, OpenApiXmlIgnoreMixIn.class);
        Json.mapper().addMixIn(OpenAPI.class, SortedOpenAPIMixin.class);
        Yaml.mapper().addMixIn(OpenAPI.class, SortedOpenAPIMixin.class);

        sortPropertiesAlphabetically(Json.mapper());
        Json.mapper().setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
        Json.mapper().enable(SerializationFeature.INDENT_OUTPUT);
        Json.mapper().setTimeZone(TimeZone.getDefault());

        sortPropertiesAlphabetically(Yaml.mapper());
        Yaml.mapper().setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
        Yaml.mapper().enable(SerializationFeature.INDENT_OUTPUT);
        Yaml.mapper().setTimeZone(TimeZone.getDefault());

        ModelConverters.getInstance().addConverter(BinarySchemaConverter.INSTANCE);
    }

    private static void sortPropertiesAlphabetically(ObjectMapper mapper) {
        mapper.setConfig(mapper.getSerializationConfig().with(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY));
        mapper.setConfig(mapper.getDeserializationConfig().with(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY));
    }

    @JsonPropertyOrder(value = {"openapi", "info", "externalDocs", "servers", "security", "tags", "paths", "components"}, alphabetic = true)
    abstract static class SortedOpenAPIMixin extends OpenAPIMixin {

        @JsonPropertyOrder(alphabetic = true)
        @Override
        public abstract Map<String, Object> getExtensions();

    }

    @JsonPropertyOrder(value = {"type", "format"}, alphabetic = true)
    abstract static class OpenApiXmlIgnoreMixIn extends SchemaMixin {

        @JsonPropertyOrder(alphabetic = true)
        @Override
        public abstract Map<String, Object> getExtensions();

        @JsonIgnore
        public abstract XML getXml();  // Remove needless xml namespace attribute from the generated OpenAPI schema
    }

    public static OpenAPI generateOpenAPI(Class<?> clazz, ObjectMapper objectMapper) {
        return generateOpenAPI(new OpenAPI(), clazz, objectMapper);
    }

    public static synchronized OpenAPI generateOpenAPI(OpenAPI openAPI, Class<?> clazz, ObjectMapper objectMapper) {
        var singleton = ModelConverters.getInstance();
        var converters = clearConverters(singleton);

        try {
            // Configure converters in the needed order
            var modelResolver = new ObjectMapperSupportModelResolver(objectMapper);
            singleton.addConverter(getConverters(modelResolver));

            var result = new OperationIdReader(openAPI).read(clazz);
            SubtypeReferences.toSubtypes(result,
                    modelResolver.getSubtypeNames(),
                    modelResolver.getNamesReadAsDeclared());

            // Order alphabetically
            if (result.getComponents() != null) {
                var schemas = result.getComponents().getSchemas();
                if (schemas != null) {
                    result.getComponents().setSchemas(new TreeMap<>(schemas));
                }
            }

            // Order paths alphabetically
            var paths = result.getPaths();
            if (paths != null) {
                for (var pathItem : paths.values()) {
                    for (var operation : pathItem.readOperations()) {
                        // Order response codes alphabetically
                        var responses = operation.getResponses();
                        if (responses != null) {
                            var ordered = new TreeMap<>(responses);
                            responses.clear();
                            responses.putAll(ordered);
                        }
                    }
                }
                var ordered = new TreeMap<>(paths);
                paths.clear();
                paths.putAll(ordered);
            }

            return result;
        } finally {
            // Restore the previous converters
            clearConverters(singleton);
            var itr = converters.listIterator(converters.size());
            while (itr.hasPrevious()) {
                var converter = itr.previous();
                // Restore in the revers order due addConverter put the element in the beginning of the list.
                singleton.addConverter(converter);
            }
            forgetTypes();
        }
    }

    /**
     * Forgets the types that Jackson has met in the JVM-wide type cache, so the classes of a service no longer keep
     * the service in memory once it is undeployed or compiled again. Swagger reads the classes through that cache.
     */
    public static void forgetTypes() {
        TypeFactory.defaultInstance().clearCache();
    }

    /**
     * Reads the OpenAPI schema of a class. An operationId never takes a reserved name, whether it is declared or
     * taken from the method name.
     */
    private static final class OperationIdReader extends Reader {

        private OperationIdReader(OpenAPI openAPI) {
            super(openAPI);
        }

        @Override
        protected String getOperationId(String operationId) {
            var id = operationId;
            for (var c = 1; RESERVED_OPERATION_IDS.contains(id) || !id.equals(super.getOperationId(id)); c++) {
                id = operationId + "_" + c;
            }
            return id;
        }

        /**
         * Reads a part of a multipart request, a parameter annotated with {@link Multipart}, as a property of the
         * request body named after the part, the way a {@link FormParam} is read. A part is required unless the
         * annotation says otherwise.
         */
        @Override
        protected ResolvedParameter getParameters(Type type,
                                                  List<Annotation> annotations,
                                                  Operation operation,
                                                  Consumes classConsumes,
                                                  Consumes methodConsumes,
                                                  JsonView jsonViewAnnotation) {
            var part = annotations.stream()
                    .filter(Multipart.class::isInstance)
                    .map(Multipart.class::cast)
                    .findFirst()
                    .orElse(null);
            if (part == null) {
                return super.getParameters(type, annotations, operation, classConsumes, methodConsumes,
                        jsonViewAnnotation);
            }
            if (part.value().isBlank()) {
                // a part without a name gives no field to name: it is left out, so the named parts make up the body
                return new ResolvedParameter();
            }
            var asFormField = annotations.stream().map(a -> a == part ? formParam(part.value()) : a).toList();
            var resolved = super.getParameters(type, asFormField, operation, classConsumes, methodConsumes,
                    jsonViewAnnotation);
            if (part.required()) {
                resolved.formParameters.forEach(parameter -> parameter.setRequired(true));
            }
            return resolved;
        }

        private static FormParam formParam(String name) {
            return new FormParam() {
                @Override
                public String value() {
                    return name;
                }

                @Override
                public Class<? extends Annotation> annotationType() {
                    return FormParam.class;
                }
            };
        }
    }

    public static ModelConverter getConverters(ObjectMapper objectMapper) {
        return getConverters(new ObjectMapperSupportModelResolver(objectMapper));
    }

    private static ModelConverter getConverters(ObjectMapperSupportModelResolver modelResolver) {
        var hackedConverters = new ArrayList<ModelConverter>();
        hackedConverters.add(OpenApiSupportConverter.INSTANCE);
        hackedConverters.add(BinarySchemaConverter.INSTANCE);
        var model = RuntimeContextModule.modelOf(modelResolver.objectMapper());
        if (model != PropertyModel.builtIn()) {
            hackedConverters.add(new RuntimeContextSchemaConverter(model));
        }
        hackedConverters.add(modelResolver);
        return new InheritanceFixConverter(hackedConverters);
    }

    private static List<ModelConverter> clearConverters(ModelConverters singleton) {
        // Copy converters in the separate instance
        var converters = new ArrayList<>(singleton.getConverters());

        // Clean up the converters stored in the singleton.
        for (var converter : converters) {
            singleton.removeConverter(converter);
        }
        return converters;
    }

}
