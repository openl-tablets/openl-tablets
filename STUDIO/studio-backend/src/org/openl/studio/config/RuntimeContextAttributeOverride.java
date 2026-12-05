package org.openl.studio.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.victools.jsonschema.generator.SchemaGenerationContext;
import com.github.victools.jsonschema.generator.SchemaKeyword;
import com.github.victools.jsonschema.generator.TypeAttributeOverrideV2;
import com.github.victools.jsonschema.generator.TypeScope;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.serialization.RuntimeContextModule;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.ValueType;

/**
 * Describes the attributes of the runtime context a project declares in its folder {@code business-properties}.
 *
 * <p>The schema of the runtime context is read from its Java class, which knows the built-in attributes only. An
 * attribute of the project is added to it with the type of its dimension, the codes of its list of values and its
 * pattern. A built-in attribute the project gave a list of its own, such as {@code country}, takes the codes of
 * that list in place of the constants of the enum.
 *
 * <p>The display names of the codes are given beside them, under {@value #LABELS}, so a form shows them and sends
 * the code. Every attribute with a list of values has them, a built-in one too, so a form keeps no names of its
 * own. A label and a disabled dimension are no attributes of the context and are left out.
 *
 * @author Yury Molchan
 */
@RequiredArgsConstructor
class RuntimeContextAttributeOverride implements TypeAttributeOverrideV2 {

    /** The keyword the display names of the codes of an attribute are listed under, by their codes. */
    static final String LABELS = "x-labels";

    private final PropertyModel model;

    @Override
    public void overrideTypeAttributes(ObjectNode node, TypeScope scope, SchemaGenerationContext context) {
        if (scope.getType().getErasedType() != DefaultRulesRuntimeContext.class) {
            return;
        }
        var properties = node.withObjectProperty(context.getKeyword(SchemaKeyword.TAG_PROPERTIES));
        var redefined = RuntimeContextModule.redefined(model);
        model.dimensions()
                .stream()
                .filter(RuntimeContextModule::isAttribute)
                .filter(dimension -> redefined.contains(dimension.name())
                        || PropertyModel.builtIn().dimension(dimension.name()) == null)
                .forEach(dimension -> describe(properties.putObject(dimension.name()), dimension, context));
        model.dimensions().forEach(dimension -> name(properties.get(dimension.name()), dimension));
    }

    /** Names the codes of a built-in attribute the class describes, when the attribute has a list of values. */
    private static void name(@Nullable JsonNode attribute, Dimension dimension) {
        if (attribute instanceof ObjectNode described && !described.has(LABELS) && !dimension.values().isEmpty()) {
            var labels = described.putObject(LABELS);
            dimension.values().forEach(value -> labels.put(value.code(), value.displayName()));
        }
    }

    private static void describe(ObjectNode attribute, Dimension dimension, SchemaGenerationContext context) {
        var integer = dimension.type() == ValueType.INTEGER;
        attribute.put(context.getKeyword(SchemaKeyword.TAG_TYPE),
                context.getKeyword(integer ? SchemaKeyword.TAG_TYPE_INTEGER : SchemaKeyword.TAG_TYPE_STRING));
        attribute.put(context.getKeyword(SchemaKeyword.TAG_TITLE), dimension.displayName());
        if (dimension.type() == ValueType.DATE) {
            attribute.put(context.getKeyword(SchemaKeyword.TAG_FORMAT), "date-time");
        }
        if (dimension.pattern() != null) {
            attribute.put(context.getKeyword(SchemaKeyword.TAG_PATTERN), dimension.pattern().pattern());
        }
        if (!dimension.values().isEmpty()) {
            var codes = attribute.putArray(context.getKeyword(SchemaKeyword.TAG_ENUM));
            var labels = attribute.putObject(LABELS);
            dimension.values().forEach(value -> {
                codes.add(value.code());
                labels.put(value.code(), value.displayName());
            });
        }
    }
}
