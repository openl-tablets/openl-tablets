package org.openl.gen;

import java.util.Collection;
import java.util.function.Consumer;

import lombok.Getter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;

import org.openl.gen.writers.DefaultValue;
import org.openl.util.StringUtils;

public class FieldDescription {

    private final TypeDescription typeDescription;
    @Getter
    private String defaultValueAsString;
    @Getter
    private Object defaultValue;
    @Getter
    private String contextPropertyName;
    @Getter
    private String xmlName;
    @Getter
    private boolean isTransient;
    @Getter
    private String description;
    @Getter
    private String[] allowableValues;
    @Getter
    private String example;
    @Getter
    private boolean mandatory;
    @Getter
    private final Collection<Consumer<FieldVisitor>> fieldVisitorWriters;
    @Getter
    private final Collection<Consumer<MethodVisitor>> getterVisitorWriters;

    public FieldDescription(String typeName) {
        this.typeDescription = new TypeDescription(typeName);
        this.fieldVisitorWriters = null;
        this.getterVisitorWriters = null;
    }

    public FieldDescription(String typeName, Collection<Consumer<FieldVisitor>> fieldVisitorWriters, Collection<Consumer<MethodVisitor>> getterVisitorWriters) {
        this.typeDescription = new TypeDescription(typeName);
        this.fieldVisitorWriters = fieldVisitorWriters;
        this.getterVisitorWriters = getterVisitorWriters;
    }

    // The constructor takes the properties of the generated datatype field.
    @SuppressWarnings("java:S107")
    public FieldDescription(String typeName, Object defaultValue, String defaultValueAsString, String contextPropertyName, String xmlName, String description, String[] allowableValues, String example, boolean mandatory, boolean isTransient) {
        this(typeName, defaultValue, defaultValueAsString, contextPropertyName, xmlName, description, allowableValues, example, mandatory, isTransient, null, null);
    }

    // The constructor takes the properties of the generated datatype field.
    @SuppressWarnings("java:S107")
    public FieldDescription(String typeName, Object defaultValue, String defaultValueAsString, String contextPropertyName, String xmlName, String description, String[] allowableValues, String example, boolean mandatory, boolean isTransient, Collection<Consumer<FieldVisitor>> fieldVisitorWriters, Collection<Consumer<MethodVisitor>> getterVisitorWriters) {
        this(typeName, fieldVisitorWriters, getterVisitorWriters);
        this.description = description;
        this.defaultValueAsString = defaultValueAsString;
        this.defaultValue = defaultValue;
        this.contextPropertyName = contextPropertyName;
        this.xmlName = xmlName;
        this.isTransient = isTransient;
        this.allowableValues = allowableValues;
        this.example = example;
        this.mandatory = mandatory;
    }

    public String getTypeName() {
        return typeDescription.getTypeName();
    }

    public String getTypeDescriptor() {
        return typeDescription.getTypeDescriptor();
    }

    public boolean isContextProperty() {
        return contextPropertyName != null;
    }

    @Override
    public String toString() {
        return typeDescription.toString();
    }

    public boolean hasDefaultValue() {
        return StringUtils.isNotBlank(defaultValueAsString) && getDefaultValue() != null;
    }

    public boolean hasDefaultKeyWord() {
        return hasDefaultValue() && DefaultValue.DEFAULT.equals(getDefaultValue());
    }
}
