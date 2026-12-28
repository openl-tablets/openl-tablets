package org.openl.rules.ruleservice.publish.jaxrs;

import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.SequencedMap;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

import org.openl.gen.FieldDescription;
import org.openl.rules.datatype.gen.JavaBeanClassBuilder;

class WrapperBeanClassBuilder extends JavaBeanClassBuilder {

    private final String methodName;
    private final @Nullable String description;

    private final LinkedHashMap<String, FieldDescription> originalMethodTypeFields = LinkedHashMap.newLinkedHashMap(0);

    /**
     * @param description what the request holds, or {@code null}
     */
    public WrapperBeanClassBuilder(String beanName, String methodName, @Nullable String description) {
        super(beanName);
        this.methodName = Objects.requireNonNull(methodName);
        this.description = description;
        if (StringUtils.isEmpty(this.methodName)) {
            throw new IllegalArgumentException("Method name cannot be empty.");
        }
    }

    public JavaBeanClassBuilder setOriginalMethodTypeFields(
            SequencedMap<String, FieldDescription> originalMethodTypeFields) {
        if (originalMethodTypeFields != null) {
            this.originalMethodTypeFields.clear();
            this.originalMethodTypeFields.putAll(originalMethodTypeFields);
        }
        return this;
    }

    @Override
    public byte[] byteCode() {
        return new WrapperBeanClassGenerator(beanName,
                fields,
                parentType,
                parentFields,
                originalMethodTypeFields,
                methodName,
                description).byteCode();
    }
}
