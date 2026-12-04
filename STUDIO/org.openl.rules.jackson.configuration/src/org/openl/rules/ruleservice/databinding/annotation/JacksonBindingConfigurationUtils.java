package org.openl.rules.ruleservice.databinding.annotation;

public final class JacksonBindingConfigurationUtils {

    private JacksonBindingConfigurationUtils() {
    }

    public static boolean isConfiguration(Class<?> clazz) {
        return clazz != null && clazz.isAnnotationPresent(MixInClass.class);
    }
}
