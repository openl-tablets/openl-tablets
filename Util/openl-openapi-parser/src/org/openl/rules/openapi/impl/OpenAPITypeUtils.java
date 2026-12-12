package org.openl.rules.openapi.impl;

import static org.openl.rules.openapi.impl.OpenAPIScaffoldingConverter.SPREADSHEET_RESULT;
import static org.openl.rules.openapi.impl.OpenAPIScaffoldingConverter.SPREADSHEET_RESULT_CLASS_NAME;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Schema;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.model.scaffolding.TypeInfo;
import org.openl.rules.openapi.OpenAPIRefResolver;
import org.openl.util.CollectionUtils;
import org.openl.util.StringUtils;

@Slf4j
public final class OpenAPITypeUtils {


    private static final Map<String, Class<?>> PRIMITIVE_CLASSES = initPrimitiveMap();
    private static final Map<String, Class<?>> WRAPPER_CLASSES = initWrapperMap();

    static final String SCHEMAS_LINK = "#/components/schemas/";

    static final String DEFAULT_RUNTIME_CONTEXT = "DefaultRulesRuntimeContext";
    static final String LINK_TO_DEFAULT_RUNTIME_CONTEXT = SCHEMAS_LINK + DEFAULT_RUNTIME_CONTEXT;

    static final String OBJECT = "Object";
    static final String DATE = "Date";
    static final String BOOLEAN = "Boolean";
    static final String STRING = "String";
    static final String INTEGER = "Integer";
    static final String LONG = "Long";
    static final String FLOAT = "Float";
    static final String DOUBLE = "Double";

    private static final String DOUBLE_PRIMITIVE = "double";
    private static final String FLOAT_PRIMITIVE = "float";
    private static final String BOOLEAN_PRIMITIVE = "boolean";
    private static final String INTEGER_PRIMITIVE = "int";
    private static final String LONG_PRIMITIVE = "long";

    private static final Pattern ARRAY_MATCHER = Pattern.compile("[\\[\\]]");

    private OpenAPITypeUtils() {
    }

    private static Map<String, Class<?>> initPrimitiveMap() {
        return Map.of(float.class.getSimpleName(),
                float.class,
                double.class.getSimpleName(),
                double.class,
                long.class.getSimpleName(),
                long.class,
                int.class.getSimpleName(),
                int.class,
                boolean.class.getSimpleName(),
                boolean.class);
    }

    private static Map<String, Class<?>> initWrapperMap() {
        return Map.of(Date.class.getSimpleName(),
                Date.class,
                String.class.getSimpleName(),
                String.class,
                float.class.getSimpleName(),
                Float.class,
                double.class.getSimpleName(),
                Double.class,
                long.class.getSimpleName(),
                Long.class,
                int.class.getSimpleName(),
                Integer.class,
                boolean.class.getSimpleName(),
                Boolean.class,
                Object.class.getSimpleName(),
                Object.class);
    }

    /**
     * The type of the runtime context. Each call gives a new object: a conversion changes the types it reads.
     */
    static TypeInfo runtimeContextType() {
        return new TypeInfo(IRulesRuntimeContext.class, TypeInfo.Type.RUNTIMECONTEXT);
    }

    private static TypeInfo primitiveType(String name) {
        return new TypeInfo(PRIMITIVE_CLASSES.get(name));
    }

    private static TypeInfo wrapperType(String name) {
        return new TypeInfo(WRAPPER_CLASSES.get(name));
    }

    public static TypeInfo extractType(OpenAPIRefResolver openAPIRefResolver,
                                       Schema<?> schema,
                                       boolean allowPrimitiveTypes) {
        return extractType(openAPIRefResolver, schema, allowPrimitiveTypes, new HashSet<>());
    }

    /**
     * Extracts the type of a schema, following the references in {@code refsOnPath} no more.
     *
     * <p>A reference met again inside itself, as an array whose items are the array, is an {@code Object}.
     */
    private static TypeInfo extractType(OpenAPIRefResolver openAPIRefResolver,
                                        Schema<?> schema,
                                        boolean allowPrimitiveTypes,
                                        Set<String> refsOnPath) {
        var ref = schema.get$ref();
        if (ref == null) {
            return extractResolvedType(openAPIRefResolver, schema, null, allowPrimitiveTypes, refsOnPath);
        }
        if (!refsOnPath.add(ref)) {
            return wrapperType(OBJECT);
        }
        try {
            var foundSchema = OpenLOpenAPIUtils.resolve(openAPIRefResolver, schema, Schema::get$ref);
            return extractResolvedType(openAPIRefResolver, schema, foundSchema, allowPrimitiveTypes, refsOnPath);
        } finally {
            refsOnPath.remove(ref);
        }
    }

    private static TypeInfo extractResolvedType(OpenAPIRefResolver openAPIRefResolver,
                                                Schema<?> schema,
                                                @Nullable Schema<?> foundSchema,
                                                boolean allowPrimitiveTypes,
                                                Set<String> refsOnPath) {
        var isRefToComplexType = foundSchema != null && isComplexSchema(openAPIRefResolver, foundSchema, refsOnPath);

        if (isRefToComplexType) {
            String simpleName = getSimpleName(schema.get$ref());
            if (DEFAULT_RUNTIME_CONTEXT.equals(simpleName)) {
                return runtimeContextType();
            }
            if (SPREADSHEET_RESULT.equals(simpleName)) {
                return new TypeInfo(SpreadsheetResult.class, TypeInfo.Type.SPREADSHEET);
            }
            return new TypeInfo(simpleName, simpleName, true, 0);
        }
        var target = foundSchema != null ? foundSchema : schema;
        if (OpenAPIVocabularies.isVocabulary(target) && StringUtils.isNotBlank(target.getTitle())) {
            // A vocabulary datatype: the rules see it by its name, the Java side by its base type.
            return new TypeInfo(OpenAPIVocabularies.baseClass(target).getName(),
                    target.getTitle(),
                    TypeInfo.Type.VOCABULARY);
        }
        var result = extractValueType(openAPIRefResolver, target, allowPrimitiveTypes, refsOnPath);
        if (result == null) {
            result = wrapperType(OBJECT);
        }
        return result;
    }

    /**
     * Extracts the type of a string, number, integer, boolean or array schema.
     *
     * @return the type, or {@code null} for a schema of any other type
     */
    private static @Nullable TypeInfo extractValueType(OpenAPIRefResolver openAPIRefResolver,
                                                       Schema<?> schema,
                                                       boolean allowPrimitiveTypes,
                                                       Set<String> refsOnPath) {
        var schemaType = schema.getType();
        var format = schema.getFormat();
        if ("string".equals(schemaType)) {
            return wrapperType("date".equals(format) || "date-time".equals(format) ? DATE : STRING);
        } else if ("number".equals(schemaType)) {
            return extractNumberType(format, allowPrimitiveTypes);
        } else if ("integer".equals(schemaType)) {
            return extractIntegerType(format, allowPrimitiveTypes);
        } else if (BOOLEAN_PRIMITIVE.equals(schemaType)) {
            return allowPrimitiveTypes ? primitiveType(schemaType) : wrapperType(schemaType);
        } else if (schema instanceof ArraySchema arraySchema) {
            TypeInfo type = extractType(openAPIRefResolver, arraySchema.getItems(), false, refsOnPath);
            var name = type.getSimpleName() + "[]";
            var dim = type.getDimension() + 1;
            var className = type.isReference() ? name : getArrayClassName(type.getJavaName(), dim);
            return new TypeInfo(className, name, arrayTypeOf(type), dim, type.isReference());
        }
        return null;
    }

    private static TypeInfo extractNumberType(@Nullable String format, boolean allowPrimitiveTypes) {
        if (FLOAT_PRIMITIVE.equals(format) || DOUBLE_PRIMITIVE.equals(format)) {
            return allowPrimitiveTypes ? primitiveType(format) : wrapperType(format);
        }
        return wrapperType(DOUBLE_PRIMITIVE);
    }

    private static TypeInfo extractIntegerType(@Nullable String format, boolean allowPrimitiveTypes) {
        if ("int64".equals(format)) {
            return allowPrimitiveTypes ? primitiveType(LONG_PRIMITIVE)
                    : wrapperType(LONG_PRIMITIVE);
        } else if ("int32".equals(format)) {
            return allowPrimitiveTypes ? primitiveType(INTEGER_PRIMITIVE)
                    : wrapperType(INTEGER_PRIMITIVE);
        }
        return wrapperType(INTEGER_PRIMITIVE);
    }

    /** What an array is by its elements: an array of spreadsheet results, of a vocabulary, or nothing special. */
    private static TypeInfo.Type arrayTypeOf(TypeInfo elementType) {
        return switch (elementType.getType()) {
            case SPREADSHEET, SPREADSHEET_ARRAY -> TypeInfo.Type.SPREADSHEET_ARRAY;
            case VOCABULARY -> TypeInfo.Type.VOCABULARY;
            case null, default -> null;
        };
    }

    /**
     * Tells whether a schema describes a type of its own: an object, a composition or an array of such types.
     *
     * <p>A reference to a schema the file does not declare resolves to nothing, which is not a complex type.
     */
    static boolean isComplexSchema(OpenAPIRefResolver openAPIRefResolver, @Nullable Schema<?> foundSchema) {
        return foundSchema != null && isComplexSchema(openAPIRefResolver, foundSchema, new HashSet<>());
    }

    private static boolean isComplexSchema(OpenAPIRefResolver openAPIRefResolver,
                                           Schema<?> foundSchema,
                                           Set<String> refsOnPath) {
        if (foundSchema instanceof ComposedSchema) {
            return true;
        } else if (foundSchema instanceof ArraySchema) {
            return extractType(openAPIRefResolver, foundSchema, false, refsOnPath).isReference();
        }
        return OBJECT.equalsIgnoreCase(foundSchema.getType());
    }

    private static String getArrayClassName(String javaName, int dim) {
        return switch (dim) {
            case 0 -> javaName;
            case 1 -> "[L" + javaName + ";";
            default -> "[" + javaName;
        };
    }

    static String getSpreadsheetArrayClassName(int dim) {
        return switch (dim) {
            case 0 -> SPREADSHEET_RESULT_CLASS_NAME;
            case 1 -> "[L" + SPREADSHEET_RESULT_CLASS_NAME + ";";
            default -> "[" + getSpreadsheetArrayClassName(dim - 1);
        };
    }

    static String getSimpleName(String ref) {
        if (ref.startsWith("#/components/")) {
            ref = ref.substring(ref.lastIndexOf('/') + 1);
        } else {
            throw new IllegalStateException("Invalid ref %s".formatted(ref));
        }
        return ref;
    }

    static boolean isSimpleType(String type) {
        return STRING.equals(type) || FLOAT.equals(type) || DOUBLE.equals(type) || INTEGER.equals(type) || LONG
                .equals(type) || BOOLEAN.equals(type) || DATE.equals(type) || OBJECT.equals(type) || isPrimitiveType(type);
    }

    static boolean isPrimitiveType(String type) {
        return FLOAT_PRIMITIVE.equals(type) || BOOLEAN_PRIMITIVE.equals(type) || INTEGER_PRIMITIVE
                .equals(type) || LONG_PRIMITIVE.equals(type) || DOUBLE_PRIMITIVE.equals(type);
    }

    static String getSimpleValue(String type) {
        return switch (type) {
            case INTEGER, INTEGER_PRIMITIVE -> "= 0";
            case LONG, LONG_PRIMITIVE -> "= 0L";
            case DOUBLE, DOUBLE_PRIMITIVE -> "= 0.0";
            case FLOAT, FLOAT_PRIMITIVE -> "= 0.0f";
            case STRING -> "= \"\"";
            case DATE -> "= new Date()";
            case BOOLEAN, BOOLEAN_PRIMITIVE -> "= false";
            default -> "= new Object()";
        };
    }

    static String getJavaDefaultValue(TypeInfo type) {
        return switch (type.getJavaName()) {
            case INTEGER_PRIMITIVE -> "0";
            case LONG_PRIMITIVE -> "0L";
            case DOUBLE_PRIMITIVE -> "0.0";
            case FLOAT_PRIMITIVE -> "0.0f";
            case BOOLEAN_PRIMITIVE -> "false";
            default -> "null";
        };
    }

    /**
     * Returns the name of the schema a composed schema extends: the first referenced schema that names or inherits a
     * discriminator, otherwise the only referenced schema.
     *
     * <p>A reference to a schema the file does not declare is left out.
     *
     * @return the name of the parent, or {@code null} when there is none
     */
    static @Nullable String getParentName(ComposedSchema composedSchema, OpenAPI openAPI) {
        var allSchemas = OpenLOpenAPIUtils.getSchemas(openAPI);
        var interfaces = OpenLOpenAPIUtils.getInterfaces(composedSchema);
        var refedWithoutDiscriminator = new ArrayList<String>();

        if (CollectionUtils.isNotEmpty(interfaces)) {
            for (Schema<?> schema : interfaces) {
                // get the actual schema
                if (StringUtils.isNotEmpty(schema.get$ref())) {
                    String parentName = OpenAPITypeUtils.getSimpleName(schema.get$ref());
                    Schema<?> s = allSchemas.get(parentName);
                    if (s == null) {
                        // A schema the file does not declare is no parent.
                        log.error("Failed to obtain schema from {}", parentName);
                    } else if (hasOrInheritsDiscriminator(s, allSchemas, new HashSet<>(Set.of(parentName)))) {
                        // discriminator.propertyName is used
                        return parentName;
                    } else {
                        // not a parent since discriminator.propertyName is not set
                        refedWithoutDiscriminator.add(parentName);
                    }
                }
            }
        }

        // parent name only makes sense when there is a single obvious parent
        if (refedWithoutDiscriminator.size() == 1) {
            return refedWithoutDiscriminator.getFirst();
        }

        return null;
    }

    /**
     * Tells whether a schema or one of its parents names the property that tells the subtypes apart.
     *
     * <p>A parent met again on the way up, as in a cyclic inheritance, tells nothing more.
     */
    private static boolean hasOrInheritsDiscriminator(Schema<?> schema,
                                                      Map<String, Schema> allSchemas,
                                                      Set<String> visitedParents) {
        if (schema.getDiscriminator() != null && StringUtils.isNotEmpty(schema.getDiscriminator().getPropertyName())) {
            return true;
        } else if (StringUtils.isNotEmpty(schema.get$ref())) {
            String parentName = OpenAPITypeUtils.getSimpleName(schema.get$ref());
            Schema<?> s = allSchemas.get(parentName);
            if (s == null) {
                log.error("Failed to obtain schema from {}", parentName);
                return false;
            }
            return visitedParents.add(parentName) && hasOrInheritsDiscriminator(s, allSchemas, visitedParents);
        } else if (schema instanceof ComposedSchema composed) {
            return OpenLOpenAPIUtils.getInterfaces(composed)
                    .stream()
                    .anyMatch(i -> hasOrInheritsDiscriminator(i, allSchemas, visitedParents));
        }
        return false;
    }

    static Map<String, List<String>> getChildrenMap(OpenAPI openAPI) {
        var childrenByParent = new HashMap<String, List<String>>();
        OpenLOpenAPIUtils.getSchemas(openAPI).forEach((name, schema) -> {
            if (schema instanceof ComposedSchema composed) {
                var parentName = getParentName(composed, openAPI);
                if (parentName != null) {
                    childrenByParent.computeIfAbsent(SCHEMAS_LINK + parentName, k -> new ArrayList<>())
                            .add(SCHEMAS_LINK + name);
                }
            }
        });
        return childrenByParent;
    }

    /** Collects the properties the schema declares in its composition, in the order they are declared. */
    static Map<String, Schema> getFieldsOfChild(ComposedSchema cs) {
        var propMap = new LinkedHashMap<String, Schema>();
        var interfaces = OpenLOpenAPIUtils.getInterfaces(cs);
        if (CollectionUtils.isNotEmpty(interfaces)) {
            for (Schema<?> sc : interfaces) {
                if (StringUtils.isEmpty(sc.get$ref()) && CollectionUtils.isNotEmpty(sc.getProperties())) {
                    sc.getProperties().forEach(propMap::putIfAbsent);
                }
            }
        }
        return propMap;
    }

    /**
     * Collects the properties of a schema and of its parents: its own ones first, each in the order it is declared.
     *
     * <p>A parent met again on the way up, as in a cyclic inheritance, adds nothing more.
     */
    static Map<String, Schema> getAllProperties(ComposedSchema cs, OpenAPI openAPI) {
        return getAllProperties(cs, openAPI, new HashSet<>());
    }

    private static Map<String, Schema> getAllProperties(ComposedSchema cs,
                                                        OpenAPI openAPI,
                                                        Set<String> visitedParents) {
        var allProperties = getFieldsOfChild(cs);
        String parentName = getParentName(cs, openAPI);
        Schema<?> parentSchema = parentName != null && visitedParents.add(parentName)
                ? OpenLOpenAPIUtils.getSchemas(openAPI).get(parentName)
                : null;
        if (parentSchema != null) {
            Map<String, Schema> properties = parentSchema.getProperties();
            if (CollectionUtils.isNotEmpty(properties)) {
                properties.forEach(allProperties::putIfAbsent);
            }
            if (parentSchema instanceof ComposedSchema schema) {
                getAllProperties(schema, openAPI, visitedParents).forEach(allProperties::putIfAbsent);
            }
        }
        Map<String, Schema> properties = cs.getProperties();
        if (CollectionUtils.isNotEmpty(properties)) {
            properties.forEach(allProperties::putIfAbsent);
        }
        return allProperties;
    }

    static String removeArrayBrackets(String type) {
        return ARRAY_MATCHER.matcher(type).replaceAll("");
    }

}
