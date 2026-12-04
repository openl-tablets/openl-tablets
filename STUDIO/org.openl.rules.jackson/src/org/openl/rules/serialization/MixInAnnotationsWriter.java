package org.openl.rules.serialization;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRootName;
import org.apache.commons.lang3.StringUtils;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Copies a mix-in class under a new name and adds the {@link JsonInclude} and {@link JsonRootName} annotations
 * the original class does not declare.
 */
class MixInAnnotationsWriter extends ClassVisitor {
    private final String className;
    private final Class<?> originalMixInClass;
    private final String rootName;
    private final JsonInclude.Include include;

    MixInAnnotationsWriter(ClassVisitor delegatedClassVisitor,
                           String className,
                           Class<?> originalMixInClass,
                           String rootName,
                           JsonInclude.Include include) {
        super(Opcodes.ASM5, delegatedClassVisitor);
        this.className = className;
        this.originalMixInClass = originalMixInClass;
        this.rootName = rootName;
        this.include = include;
    }

    @Override
    public void visit(final int version,
                      final int access,
                      final String name,
                      final String signature,
                      final String superName,
                      final String[] interfaces) {
        super.visit(version, access, className.replace('.', '/'), signature, superName, interfaces);
        if (!originalMixInClass.isAnnotationPresent(JsonInclude.class)) {
            var av = cv.visitAnnotation(Type.getDescriptor(JsonInclude.class), true);
            av.visitEnum("value", Type.getDescriptor(JsonInclude.Include.class), include.name());
            av.visitEnd();
        }
        if (StringUtils.isNotBlank(rootName) && !originalMixInClass.isAnnotationPresent(JsonRootName.class)) {
            var av = cv.visitAnnotation(Type.getDescriptor(JsonRootName.class), true);
            av.visit("value", rootName);
            av.visitEnd();
        }
    }
}
