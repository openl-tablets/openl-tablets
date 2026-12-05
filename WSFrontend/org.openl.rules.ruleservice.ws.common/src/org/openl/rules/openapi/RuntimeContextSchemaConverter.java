package org.openl.rules.openapi;

import java.util.Iterator;
import java.util.List;

import com.fasterxml.jackson.databind.JavaType;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.oas.models.media.DateTimeSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.serialization.RuntimeContextModule;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.Value;

/**
 * Makes the schema of the runtime context list the attributes of the business properties of a project.
 *
 * <p>An attribute the project declares becomes a property of the schema, of the type of its dimension: a date and
 * time, a whole number or a text. A list of values is the enumeration of its codes, and a pattern is the pattern of
 * the text.
 *
 * <p>A built-in attribute whose list the project redefined enumerates the codes of that list in place of the
 * constants of its Java enum.
 *
 * @author Yury Molchan
 */
@NullMarked
@RequiredArgsConstructor
final class RuntimeContextSchemaConverter implements ModelConverter {

    private static final String NAME = DefaultRulesRuntimeContext.class.getSimpleName();

    private final PropertyModel model;

    @Override
    public @Nullable Schema<?> resolve(AnnotatedType annotatedType,
                                       ModelConverterContext context,
                                       Iterator<ModelConverter> chain) {
        var isContext = rawClass(annotatedType) == DefaultRulesRuntimeContext.class;
        var schema = chain.hasNext() ? chain.next().resolve(annotatedType, context, chain) : null;
        if (isContext && schema != null) {
            var defined = context.getDefinedModels().get(NAME);
            addAttributes(defined != null ? defined : schema);
        }
        return schema;
    }

    private static @Nullable Class<?> rawClass(AnnotatedType annotatedType) {
        return switch (annotatedType.getType()) {
            case JavaType javaType -> javaType.getRawClass();
            case Class<?> type -> type;
            case null, default -> null;
        };
    }

    private void addAttributes(Schema<?> schema) {
        var redefined = RuntimeContextModule.redefined(model);
        var builtIn = PropertyModel.builtIn();
        for (var dimension : model.dimensions()) {
            var name = dimension.name();
            if (RuntimeContextModule.isAttribute(dimension)
                    && (redefined.contains(name) || builtIn.dimension(name) == null)) {
                schema.addProperty(name, schemaOf(dimension));
            }
        }
    }

    private static Schema<?> schemaOf(Dimension dimension) {
        return switch (dimension.type()) {
            case DATE -> new DateTimeSchema();
            case INTEGER -> new IntegerSchema();
            case STRING, ENUM -> {
                var text = new StringSchema();
                if (dimension.pattern() != null) {
                    text.setPattern(dimension.pattern().pattern());
                }
                List<String> codes = dimension.values().stream().map(Value::code).toList();
                if (!codes.isEmpty()) {
                    text.setEnum(codes);
                }
                yield text;
            }
        };
    }
}
