package org.openl.rules.calc;

import java.util.Comparator;
import java.util.Set;
import java.util.TreeSet;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import org.openl.gen.ByteCodeUtils;

final class SwaggerSchemaSprBeanByteCodeDecorator {

    private static final String SCHEMA_TYPE = "Lio/swagger/v3/oas/annotations/media/Schema;";

    private final boolean allOf;
    private final Set<CustomSpreadsheetResultOpenClass> targetClasses;

    public SwaggerSchemaSprBeanByteCodeDecorator(boolean allOf, Set<CustomSpreadsheetResultOpenClass> targetClasses) {
        this.targetClasses = new TreeSet<>(Comparator.comparing(CustomSpreadsheetResultOpenClass::getBeanClassName));
        this.targetClasses.addAll(targetClasses);
        this.allOf = allOf;
    }

    /**
     * Names the schemas of the target classes as the schema of the bean class.
     */
    private void visitSchemas(ClassVisitor beanClass) {
        var av = beanClass.visitAnnotation(SCHEMA_TYPE, true);

        var allOfVisitor = av.visitArray(allOf ? "allOf" : "oneOf");
        for (var combinedOpenClass : targetClasses) {
            allOfVisitor.visit(null, Type.getType(ByteCodeUtils.toTypeDescriptor(combinedOpenClass.getBeanClassName())));
        }
        allOfVisitor.visitEnd();

        av.visitEnd();
    }

    public byte[] decorate(byte[] classBytes) {
        var classReader = new ClassReader(classBytes);
        var classWriter = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);

        var classVisitor = new ClassVisitor(Opcodes.ASM5, classWriter) {
            private boolean beanClass;

            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                // An interface declares a part of the properties of a large bean: the bean class names the schemas
                beanClass = (access & Opcodes.ACC_INTERFACE) == 0;
                super.visit(version, access, name, signature, superName, interfaces);
            }

            @Override
            public void visitEnd() {
                if (beanClass) {
                    visitSchemas(cv);
                }
                super.visitEnd();
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                var mv = super.visitMethod(access, name, descriptor, signature, exceptions);

                // hide getter from swagger as they duplicate properties from allOf and oneOf classes
                var isPublic = (access & Opcodes.ACC_PUBLIC) != 0;
                var isGetter = (name.startsWith("get") || name.startsWith("is"))
                        && descriptor.startsWith("()") // no parameters
                        && !Type.getReturnType(descriptor).equals(Type.VOID_TYPE);
                if (!isPublic || !isGetter) {
                    return mv;
                }

                return new MethodVisitor(Opcodes.ASM5, mv) {

                    @Override
                    public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                        if (SCHEMA_TYPE.equals(desc)) {
                            // swallow existing to replace
                            return new AnnotationVisitor(api) { };
                        }
                        return super.visitAnnotation(desc, visible);
                    }

                    @Override
                    public void visitEnd() {
                        // Add (or rewrite) single @Schema(hidden = true)
                        var av = super.visitAnnotation(SCHEMA_TYPE, true);
                        av.visit("hidden", true);
                        av.visitEnd();
                        super.visitEnd();
                    }
                };
            }
        };

        classReader.accept(classVisitor, ClassReader.EXPAND_FRAMES);
        return classWriter.toByteArray();
    }
}
