package org.openl.gen;

import java.util.Objects;
import java.util.Optional;

import lombok.Getter;
import org.objectweb.asm.Type;

/**
 * Type description.
 *
 * @author Vladyslav Pikus
 */
public class TypeDescription {

    /**
     * Original type name.
     */
    @Getter
    private final String typeName;
    @Getter
    private final String canonicalName;

    /**
     * Type descriptor.
     */
    @Getter
    private final String typeDescriptor;

    /**
     * Type annotations.
     */
    @Getter
    private final AnnotationDescription[] annotations;

    /**
     * Initialize type description with given parameters
     *
     * @param typeName type name
     * @throws NullPointerException if type name is null
     */
    public TypeDescription(String typeName) {
        this(typeName, AnnotationDescription.EMPTY_ANNOTATIONS);
    }

    /**
     * Initialize type description with given parameters
     *
     * @param typeName    type name
     * @param annotations type annotations
     * @throws NullPointerException if type name is null
     */
    TypeDescription(String typeName, AnnotationDescription[] annotations) {
        this.typeName = Objects.requireNonNull(typeName, "Type name is null.");
        this.canonicalName = Type.getObjectType(typeName).getClassName();
        this.typeDescriptor = ByteCodeUtils.toTypeDescriptor(typeName);
        this.annotations = Optional.ofNullable(annotations).orElse(AnnotationDescription.EMPTY_ANNOTATIONS);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        TypeDescription that = (TypeDescription) o;
        return Objects.equals(typeName, that.typeName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(typeName);
    }

    @Override
    public String toString() {
        return typeName;
    }
}
