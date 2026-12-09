package org.openl.studio.settings.converter;


import java.io.IOException;
import java.util.Optional;
import java.util.function.Function;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.ContextualSerializer;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.webstudio.web.Props;
import org.openl.rules.webstudio.web.admin.ConfigPrefixSettingsHolder;
import org.openl.studio.settings.model.SettingValueWrapper;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public class SettingValueWrapperSerializer extends JsonSerializer<Object> implements ContextualSerializer {

    private final @Nullable Function<@Nullable Object, Boolean> readOnlyLookup;
    private final boolean secret;

    public SettingValueWrapperSerializer() {
        // Default constructor must be present for Jackson
        this.readOnlyLookup = null;
        secret = false;
    }

    @Override
    public void serialize(Object value, JsonGenerator generator, SerializerProvider serializer) throws IOException {
        var isDisabled = Optional.ofNullable(readOnlyLookup)
                .map(f -> f.apply(generator.currentValue()))
                .orElse(Boolean.FALSE);
        // A comparison of a request with the settings reads the secret values, which are never answered.
        var revealed = Boolean.TRUE.equals(serializer.getAttribute(ReadOnlySettings.SECRETS_REVEALED));
        var isSecret = secret && !revealed && isNotEmpty(value);
        var wrapped = isDisabled || isSecret;
        if (wrapped) {
            var wrapper = SettingValueWrapper.builder()
                    .secret(isSecret)
                    .readOnly(isDisabled)
                    .value(value);
            generator.writeObject(wrapper.build());
        } else {
            generator.writeObject(value);
        }
    }

    private static boolean isNotEmpty(@Nullable Object value) {
        if (value instanceof String str) {
            return !str.isEmpty();
        }
        return value != null;
    }

    @Override
    public JsonSerializer<Object> createContextual(SerializerProvider prov, @Nullable BeanProperty property) {
        var annotationDef = Optional.ofNullable(property)
                .map(p -> p.getAnnotation(SettingPropertyName.class));
        if (annotationDef.isPresent()) {
            var annotation = annotationDef.get();
            var systemPropertyName = annotation.value();
            Function<@Nullable Object, Boolean> propertyReadOnlyLookup;
            if (systemPropertyName.isBlank()) {
                var systemPropertySuffix = annotation.suffix();
                propertyReadOnlyLookup = object -> {
                    if (object instanceof ConfigPrefixSettingsHolder holder) {
                        return Props.isDisabled(holder.getConfigPropertyKey(systemPropertySuffix));
                    }
                    return false;
                };
            } else {
                // Asked anew each time: a value saved in the settings file takes the place of one a $ref gives.
                propertyReadOnlyLookup = object -> Props.isDisabled(systemPropertyName);
            }
            return new SettingValueWrapperSerializer(propertyReadOnlyLookup, annotation.secret());
        }
        return this;
    }
}
