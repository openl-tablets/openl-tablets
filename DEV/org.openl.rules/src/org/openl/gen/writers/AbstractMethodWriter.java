package org.openl.gen.writers;

import static org.objectweb.asm.Opcodes.ACC_ABSTRACT;
import static org.objectweb.asm.Opcodes.ACC_PUBLIC;

import java.lang.reflect.Array;
import java.util.Objects;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import org.openl.gen.AnnotationDescription;
import org.openl.gen.MethodDescription;
import org.openl.gen.TypeDescription;
import org.openl.util.ArrayElements;

/**
 * Writes abstract method with annotations (if presents) to the target {@code class} or {@code interface}
 *
 * @author Vladyslav Pikus
 */
public class AbstractMethodWriter implements BeanByteCodeWriter {

    private final MethodDescription description;

    /**
     * Initialize method writter with given parameters
     *
     * @param description method description
     */
    public AbstractMethodWriter(MethodDescription description) {
        this.description = Objects.requireNonNull(description, "Method description is null.");
    }

    /**
     * Writes method annotations
     *
     * @param mv target method visitor
     */
    private void visitMethodAnnotations(MethodVisitor mv) {
        for (AnnotationDescription annotation : description.getAnnotations()) {
            AnnotationVisitor av = mv.visitAnnotation(annotation.getAnnotationType().getTypeDescriptor(), true);
            visitAnnotationProperty(av, annotation);
            av.visitEnd();
        }
    }

    /**
     * Writes annotations of method parameters
     *
     * @param mv method visitor
     */
    private void visitMethodParametersAnnotations(MethodVisitor mv) {
        int i = 0;
        for (TypeDescription param : description.getArgsTypes()) {
            for (AnnotationDescription annotation : param.getAnnotations()) {
                AnnotationVisitor av = mv.visitParameterAnnotation(i,
                        annotation.getAnnotationType().getTypeDescriptor(),
                        true);
                visitAnnotationProperty(av, annotation);
                av.visitEnd();
            }
            i++;
        }
    }

    /**
     * Writes annotation property with value
     *
     * @param av         annotation visitor
     * @param annotation annotation description
     */
    private void visitAnnotationProperty(AnnotationVisitor av, AnnotationDescription annotation) {
        for (AnnotationDescription.AnnotationProperty property : annotation.getProperties()) {
            final Object value = property.getValue();
            if (property.isArray()) {
                AnnotationVisitor arrV = av.visitArray(property.getName());
                if (value.getClass().isArray()) {
                    for (int i = 0; i < Array.getLength(value); i++) {
                        Object elem = ArrayElements.get(value, i);
                        arrV.visit(null, toAnnotationValue(property, elem));
                    }
                } else {
                    arrV.visit(null, toAnnotationValue(property, value));
                }
                arrV.visitEnd();
            } else {
                av.visit(property.getName(), toAnnotationValue(property, value));
            }
        }
    }

    /**
     * Returns the value to write for the property: a class given by its type descriptor becomes an ASM type, other
     * values stay as they are.
     */
    private static Object toAnnotationValue(AnnotationDescription.AnnotationProperty property, Object value) {
        return property.isType() ? Type.getType((String) value) : value;
    }

    private void visitMethodParameters(MethodVisitor mv) {
        for (String param : description.getArgsNames()) {
            mv.visitParameter(param, Opcodes.ACC_FINAL);
        }
    }

    /**
     * Writes abstract method
     */
    @Override
    public void write(ClassWriter cw) {
        MethodVisitor mv = cw.visitMethod(ACC_PUBLIC + ACC_ABSTRACT,
                description.getName(),
                buildMethodDescriptor(),
                null,
                null);
        visitMethodAnnotations(mv);
        visitMethodParametersAnnotations(mv);
        visitMethodParameters(mv);
        mv.visitEnd();
    }

    /**
     * Creates method descriptor.<br/>
     * <p>
     * Examples:
     * <pre>
     *         ()V
     *         (Ljava/lang/Object;ILjava/util/Date;)I
     *     </pre>
     * </p>
     *
     * @return method descriptor
     */
    private String buildMethodDescriptor() {
        StringBuilder builder = new StringBuilder("(");
        for (TypeDescription arg : description.getArgsTypes()) {
            builder.append(arg.getTypeDescriptor());
        }
        builder.append(')').append(description.getReturnType().getTypeDescriptor());
        return builder.toString();
    }
}
