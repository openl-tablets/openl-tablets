package org.openl.rules.serialization;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.DeserializationConfig;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyName;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.deser.BeanDeserializerBuilder;
import com.fasterxml.jackson.databind.deser.BeanDeserializerModifier;
import com.fasterxml.jackson.databind.deser.std.DelegatingDeserializer;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.context.RulesRuntimeContextFactory;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.Status;

/**
 * Reads and writes the attributes of the runtime context a project declares in its business properties.
 *
 * <p>An attribute is a key of the JSON object of the context, as a built-in attribute is. Its value is read by the
 * type of its dimension: a date, a whole number or a text.
 *
 * <p>A text that is no code of the list of values of the dimension, or that does not match its pattern, is refused,
 * and so is a value of another type. The message of a pattern is given in the language of the request. A key the
 * project does not declare is dropped, or refused when the mapper fails on unknown properties.
 *
 * @author Yury Molchan
 */
// Sonar reads the annotation of the class as one of its nested classes too.
@SuppressWarnings("java:S6665")
@NullMarked
public final class RuntimeContextModule extends SimpleModule {

    private static final Set<String> ENUM_ATTRIBUTES = DefaultRulesRuntimeContext.CONTEXT_PROPERTIES.entrySet()
        .stream()
        .filter(attribute -> attribute.getValue().isEnum())
        .map(Map.Entry::getKey)
        .collect(Collectors.toUnmodifiableSet());

    /** Makes the mapper read and write the context attributes of the model, and remember the model. */
    public static void register(ObjectMapper mapper, PropertyModel model) {
        mapper.registerModule(new RuntimeContextModule(model));
        mapper.setConfig(mapper.getSerializationConfig().withAttribute(PropertyModel.class, model));
    }

    /** The model of the business properties the mapper reads the runtime context by. */
    public static PropertyModel modelOf(ObjectMapper mapper) {
        return mapper.getSerializationConfig().getAttributes().getAttribute(PropertyModel.class) instanceof PropertyModel model
                ? model
                : PropertyModel.builtIn();
    }

    /**
     * Whether the dimension is a built-in attribute of an enum a project gave a list of its own. Its values are codes
     * of that list, which the enum may not have.
     */
    private static boolean isRedefined(Dimension dimension) {
        return dimension.ownList() && ENUM_ATTRIBUTES.contains(dimension.name());
    }

    /**
     * Whether the dimension is a built-in attribute whose text a project limits: a list it gave codes of its own, or
     * a free text, such as {@code lob}, it gave a list of values or a pattern. A text of a request is checked
     * against it.
     */
    private static boolean isLimited(Dimension dimension) {
        return isRedefined(dimension)
                || DefaultRulesRuntimeContext.CONTEXT_PROPERTIES.get(dimension.name()) == String.class
                        && isAttribute(dimension)
                        && (!dimension.values().isEmpty() || dimension.pattern() != null);
    }

    /**
     * The attributes a project adds to the built-in ones of the context: the dimensions it declares itself, the
     * built-in lists it gave codes of its own and the built-in texts it gave a list or a pattern. A schema of the
     * context describes them beside the built-in ones.
     */
    public static List<Dimension> declaredAttributes(PropertyModel model) {
        var builtIn = PropertyModel.builtIn();
        return model.dimensions()
            .stream()
            .filter(dimension -> isAttribute(dimension)
                    && (isLimited(dimension) || builtIn.dimension(dimension.name()) == null))
            .toList();
    }

    /** Whether a request may give the dimension a value: a label and a disabled dimension take none. */
    private static boolean isAttribute(@Nullable Dimension dimension) {
        return dimension != null && !dimension.isLabel() && dimension.status() != Status.DISABLED;
    }

    RuntimeContextModule(PropertyModel model) {
        super("openl-runtime-context");
        setMixInAnnotation(DefaultRulesRuntimeContext.class, Attributes.class);
        var limited = model.dimensions().stream().filter(RuntimeContextModule::isLimited).toList();
        var redefined = limited.stream()
            .filter(RuntimeContextModule::isRedefined)
            .map(Dimension::name)
            .collect(Collectors.toSet());
        setDeserializerModifier(new BeanDeserializerModifier() {
            @Override
            public JsonDeserializer<?> modifyDeserializer(DeserializationConfig config,
                                                          BeanDescription beanDesc,
                                                          JsonDeserializer<?> deserializer) {
                return beanDesc.getBeanClass() == DefaultRulesRuntimeContext.class
                        ? new Reader(deserializer, model, limited)
                        : deserializer;
            }

            @Override
            public BeanDeserializerBuilder updateBuilder(DeserializationConfig config,
                                                         BeanDescription beanDesc,
                                                         BeanDeserializerBuilder builder) {
                if (beanDesc.getBeanClass() == DefaultRulesRuntimeContext.class) {
                    redefined.forEach(name -> builder.removeProperty(PropertyName.construct(name)));
                }
                return builder;
            }
        });
        setSerializerModifier(new BeanSerializerModifier() {
            @Override
            public List<BeanPropertyWriter> changeProperties(SerializationConfig config,
                                                             BeanDescription beanDesc,
                                                             List<BeanPropertyWriter> beanProperties) {
                if (beanDesc.getBeanClass() == DefaultRulesRuntimeContext.class) {
                    beanProperties.replaceAll(writer -> redefined.contains(writer.getName()) ? new CodeWriter(writer)
                            : writer);
                }
                return beanProperties;
            }
        });
    }

    /** Writes the code of a redefined built-in attribute, which its typed getter may have no constant for. */
    private static final class CodeWriter extends BeanPropertyWriter {

        CodeWriter(BeanPropertyWriter base) {
            super(base);
        }

        @Override
        public void serializeAsField(Object bean, JsonGenerator generator, SerializerProvider provider)
                throws Exception {
            if (((DefaultRulesRuntimeContext) bean).getValue(getName()) instanceof String code) {
                generator.writeStringField(getName(), code);
            } else {
                super.serializeAsField(bean, generator, provider);
            }
        }
    }

    /** Tells Jackson where the context keeps the attributes of a project. */
    private abstract static class Attributes {

        @JsonAnySetter
        abstract void setValue(String name, Object value);

        @JsonAnyGetter
        abstract Map<String, Object> customValues();
    }

    /** Reads the context as a bean, then gives every attribute of a project the type of its dimension. */
    private static final class Reader extends DelegatingDeserializer {

        private final transient PropertyModel model;
        private final transient List<Dimension> limited;

        Reader(JsonDeserializer<?> delegate, PropertyModel model, List<Dimension> limited) {
            super(delegate);
            this.model = model;
            this.limited = limited;
        }

        @Override
        protected JsonDeserializer<?> newDelegatingInstance(JsonDeserializer<?> delegate) {
            return new Reader(delegate, model, limited);
        }

        @Override
        public Object deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            var runtimeContext = (DefaultRulesRuntimeContext) super.deserialize(parser, context);
            for (var attribute : runtimeContext.customValues().entrySet()) {
                runtimeContext.setValue(attribute.getKey(),
                    typed(parser, context, attribute.getKey(), attribute.getValue()));
            }
            for (var dimension : limited) {
                if (runtimeContext.getValue(dimension.name()) instanceof String code) {
                    checked(parser, dimension, code);
                }
            }
            return runtimeContext;
        }

        /** The value in the type of its dimension, or {@code null} for a key the project does not declare. */
        private @Nullable Object typed(JsonParser parser,
                                       DeserializationContext context,
                                       String name,
                                       Object value) throws IOException {
            var dimension = model.dimension(name);
            if (!isAttribute(dimension)) {
                if (context.isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)) {
                    throw UnrecognizedPropertyException
                        .from(parser, DefaultRulesRuntimeContext.class, name, List.of());
                }
                return null;
            }
            return switch (dimension.type()) {
                case DATE -> switch (value) {
                    case String text -> date(parser, context, name, text);
                    case Number millis -> new Date(millis.longValue());
                    default -> throw refused(parser, name, value, "A date is expected.", Date.class);
                };
                case INTEGER -> {
                    if (value instanceof Integer || value instanceof Long number && number.intValue() == number) {
                        yield ((Number) value).intValue();
                    }
                    throw refused(parser, name, value, "A whole number is expected.", Integer.class);
                }
                case STRING, ENUM -> {
                    if (value instanceof String text) {
                        yield checked(parser, dimension, text);
                    }
                    throw refused(parser, name, value, "A text is expected.", String.class);
                }
            };
        }

        private static Date date(JsonParser parser, DeserializationContext context, String name, String text)
                throws IOException {
            try {
                return context.parseDate(text);
            } catch (IllegalArgumentException e) {
                throw refused(parser, name, text, "A date is expected.", Date.class);
            }
        }

        /** The text when the dimension takes it; a refusal tells the reason in the language of the request. */
        private String checked(JsonParser parser, Dimension dimension, String text) throws IOException {
            var hint = dimension.mismatch(text);
            if (hint != null) {
                var localized = model.dimension(dimension.name(), RulesRuntimeContextFactory.getLocale());
                var told = localized == null ? null : localized.mismatch(text);
                throw refused(parser, dimension.name(), text, told == null ? hint : told, String.class);
            }
            return text;
        }

        private static InvalidFormatException refused(JsonParser parser,
                                                      String name,
                                                      Object value,
                                                      String reason,
                                                      Class<?> type) {
            return new InvalidContextAttributeException(parser,
                "Value '%s' of the attribute '%s' of the runtime context is not valid. %s".formatted(value,
                    name,
                    reason),
                value,
                type);
        }
    }
}
