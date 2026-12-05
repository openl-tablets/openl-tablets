package org.openl.config;

import org.jspecify.annotations.Nullable;
import org.springframework.core.env.PropertyResolver;

public interface PropertiesHolder {
    void setProperty(String key, Object value);

    String getProperty(String key);

    void revertProperties(String... keys);

    PropertyResolver getPropertyResolver();

    /**
     * Returns a property as a number, or {@code null} when it is not set.
     */
    static @Nullable Integer integerOf(PropertiesHolder properties, String key) {
        var value = properties.getProperty(key);
        return value == null ? null : Integer.valueOf(value);
    }

    /**
     * Returns a property as a flag, or {@code null} when it is not set.
     */
    static @Nullable Boolean booleanOf(PropertiesHolder properties, String key) {
        var value = properties.getProperty(key);
        return value == null ? null : Boolean.valueOf(value);
    }
}
