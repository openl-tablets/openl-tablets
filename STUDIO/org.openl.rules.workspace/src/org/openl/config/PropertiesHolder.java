package org.openl.config;

import org.springframework.core.env.PropertyResolver;

public interface PropertiesHolder {
    void setProperty(String key, Object value);

    String getProperty(String key);

    void revertProperties(String... keys);

    PropertyResolver getPropertyResolver();
}
