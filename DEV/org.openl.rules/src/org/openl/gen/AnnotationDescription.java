package org.openl.gen;

import java.util.Objects;
import java.util.Optional;

import lombok.Getter;

/**
 * Annotation description.
 *
 * @author Vladyslav Pikus
 */
public class AnnotationDescription {

    static final AnnotationProperty[] EMPTY_PROPS = new AnnotationProperty[0];
    static final AnnotationDescription[] EMPTY_ANNOTATIONS = new AnnotationDescription[0];

    /**
     * Annotation type description.
     */
    @Getter
    private final TypeDescription annotationType;

    /**
     * Annotation properties.
     */
    @Getter
    private final AnnotationProperty[] properties;

    /**
     * Initialize annotation description with given parameters.
     *
     * @param annotationType annotation class
     * @param properties     annotation properties
     * @throws NullPointerException if {@code annotationType} is {@code null}
     */
    public AnnotationDescription(Class<?> annotationType, AnnotationProperty[] properties) {
        this(annotationType.getName(), properties);
    }

    public AnnotationDescription(String annotationType, AnnotationProperty[] properties) {
        Objects.requireNonNull(annotationType, "Annotation type is null.");
        this.annotationType = new TypeDescription(annotationType);
        this.properties = Optional.ofNullable(properties).orElse(EMPTY_PROPS);
    }

    /**
     * Annotation property description.
     *
     * @author Vladyslav Pikus
     */
    public static class AnnotationProperty {

        /**
         * Annotation property name.
         */
        @Getter
        private final String name;

        /**
         * Annotation property value.
         */
        @Getter
        private final Object value;

        /**
         * An array identificator.
         */
        @Getter
        private final boolean array;

        /**
         * Java class type identificator.
         */
        @Getter
        private final boolean type;

        /**
         * Initialize annotation property with given parameters.
         *
         * @param name  property name
         * @param value property value
         * @throws NullPointerException if any argument is {@code null}
         */
        public AnnotationProperty(String name, Object value) {
            this(name,
                    value,
                    Optional.ofNullable(value).map(Object::getClass).map(Class::isArray).orElse(false),
                    false);
        }

        /**
         * Initialize annotation property with given parameters.
         *
         * @param name            property name
         * @param typeDescription java type description (when we need to write {@code Object.class} as value)
         * @throws NullPointerException if any argument is {@code null}
         */
        public AnnotationProperty(String name, TypeDescription typeDescription) {
            this(name, typeDescription.getTypeDescriptor(), false, true);
        }

        /**
         * Initialize annotation property with given parameters.
         *
         * @param name  property name
         * @param value property value
         * @param array determines if this property is array or not
         * @param type  determines if this property is java class type or not
         * @throws NullPointerException if any argument is {@code null}
         */
        public AnnotationProperty(String name, Object value, boolean array, boolean type) {
            this.name = Objects.requireNonNull(name, "Annotation property name is null.");
            this.value = Objects.requireNonNull(value, "Annotation property value is null.");
            this.array = array;
            this.type = type;
        }
    }
}
