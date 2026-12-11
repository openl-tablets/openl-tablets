package org.openl.rules.project.validation.openapi;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.databind.introspect.AnnotatedField;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import com.fasterxml.jackson.databind.type.TypeFactory;
import org.jspecify.annotations.Nullable;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.util.ClassUtils;
import org.openl.util.StringUtils;

/**
 * Finds the field of a type that a JSON property of the type is written from.
 *
 * <p>Each type is looked into once: the fields of all its properties are found together.
 */
class OpenClassPropertiesResolver {
    private final Context context;
    private final Map<IOpenClass, Map<String, IOpenField>> cache = new HashMap<>();

    public OpenClassPropertiesResolver(Context context) {
        this.context = Objects.requireNonNull(context, "context cannot be null");
    }

    private Map<String, IOpenField> fieldsByPropertyName(IOpenClass openClass) {
        var beanDesc = context.getObjectMapper()
                .getSerializationConfig()
                .introspect(TypeFactory.defaultInstance().constructType(openClass.getInstanceClass()));
        var fields = new HashMap<String, IOpenField>();
        for (BeanPropertyDefinition beanPropertyDefinition : beanDesc.findProperties()) {
            var openField = resolveOpenField(openClass, beanPropertyDefinition);
            if (openField != null) {
                fields.put(beanPropertyDefinition.getName(), openField);
            }
        }
        return fields;
    }

    private static @Nullable IOpenField resolveOpenField(IOpenClass openClass,
                                                         BeanPropertyDefinition beanPropertyDefinition) {
        var accessor = beanPropertyDefinition.getAccessor();
        if (accessor == null) {
            // Not written, as it has no getter and no field
            return null;
        }
        var fieldName = accessor instanceof AnnotatedField ? accessor.getName()
                : ClassUtils.toFieldName(accessor.getName());
        //Fail safe lines if class is not handled by openl (imported)
        var openField = openClass.getField(fieldName);
        if (openField != null) {
            return openField;
        }
        openField = openClass.getField(ClassUtils.capitalize(fieldName));
        if (openField != null) {
            return openField;
        }
        return openClass.getField(StringUtils.uncapitalize(fieldName));
    }

    public @Nullable IOpenField findFieldByPropertyName(IOpenClass openClass, String propertyName) {
        return cache.computeIfAbsent(openClass, this::fieldsByPropertyName).get(propertyName);
    }
}
