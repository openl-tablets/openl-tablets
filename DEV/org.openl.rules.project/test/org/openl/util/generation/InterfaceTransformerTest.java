package org.openl.util.generation;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.PARAMETER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Annotation;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.stream.Collectors;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlTransient;
import jakarta.xml.bind.annotation.XmlType;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;

import org.openl.classloader.ClassLoaderUtils;

class InterfaceTransformerTest {
    private Class<?> getGeneratedClass() throws Exception {
        var className = "org.openl.rules.GeneratedInterface";
        var classLoader = Thread.currentThread().getContextClassLoader();
        try {
            return Class.forName(className, true, classLoader);
        } catch (ClassNotFoundException e) {
            var classWriter = new ClassWriter(0);

            var transformer = new InterfaceTransformer(getGeneratedClass1(), className);
            transformer.accept(classWriter);
            classWriter.visitEnd();

            return ClassLoaderUtils.defineClass(className, classWriter.toByteArray(), classLoader);
        }
    }

    // This functionality check that recursive transformation works well too
    private Class<?> getGeneratedClass1() throws Exception {
        var className = "org.openl.rules.GeneratedInterface1";
        var classLoader = Thread.currentThread().getContextClassLoader();
        try {
            return Class.forName(className, true, classLoader);
        } catch (ClassNotFoundException e) {
            var classWriter = new ClassWriter(0);

            var transformer = new InterfaceTransformer(TestInterface.class, className);
            transformer.accept(classWriter);
            classWriter.visitEnd();

            return ClassLoaderUtils.defineClass(className, classWriter.toByteArray(), classLoader);
        }
    }

    @Test
    void testMethodsReading() throws Exception {
        Class<?> generated = getGeneratedClass();

        for (Method method : TestInterface.class.getMethods()) {
            var methodInGenerated = generated.getMethod(method.getName(), method.getParameterTypes());
            assertNotNull(methodInGenerated);
            assertEquals(method.getReturnType(), methodInGenerated.getReturnType());
            assertEquals(method.getModifiers(), methodInGenerated.getModifiers());
        }
    }

    @Test
    void testAnnotationsReading() throws Exception {
        Class<?> generated = getGeneratedClass();

        checkAnnotations(TestInterface.class, generated);

        for (Method method : TestInterface.class.getMethods()) {
            var methodInGenerated = generated.getMethod(method.getName(), method.getParameterTypes());
            assertNotNull(methodInGenerated);
            checkAnnotations(method, methodInGenerated);
        }
        for (Field field : TestInterface.class.getFields()) {
            var fieldGenerated = generated.getField(field.getName());
            assertNotNull(fieldGenerated);
            checkAnnotations(field, fieldGenerated);
        }
    }

    @Test
    void testFieldsReading() throws Exception {
        Class<?> generated = getGeneratedClass();

        for (Field field : TestInterface.class.getFields()) {
            var fieldGenerated = generated.getField(field.getName());
            assertNotNull(fieldGenerated);
            assertEquals(field.getType(), fieldGenerated.getType());
            assertEquals(field.getModifiers(), fieldGenerated.getModifiers());
            assertEquals(field.get(null), fieldGenerated.get(null));
        }
    }

    private static void checkAnnotations(AnnotatedElement original, AnnotatedElement generated) {
        for (Annotation annotation : original.getAnnotations()) {
            var annotationGenerated = generated.getAnnotation(annotation.annotationType());
            assertNotNull(annotationGenerated);
            var keys = new HashSet<String>();
            keys.addAll(Arrays.stream(annotation.annotationType().getDeclaredMethods())
                    .map(Method::getName)
                    .collect(Collectors.toSet()));
            keys.addAll(Arrays.stream(annotationGenerated.annotationType().getDeclaredMethods())
                    .map(Method::getName)
                    .collect(Collectors.toSet()));
            for (String key : keys) {
                Object valueOriginal;
                try {
                    valueOriginal = annotation.annotationType().getMethod(key).invoke(annotation);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                Object valueGenerated;
                try {
                    valueGenerated = annotationGenerated.annotationType().getMethod(key).invoke(annotationGenerated);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                assertTrue(Objects.deepEquals(valueOriginal, valueGenerated), key);
            }
        }
    }

    @XmlType(name = "TestInterface", propOrder = {"CONST2", "CONST1"})
    public interface TestInterface {
        @XmlAttribute(name = "int_const")
        int CONST1 = 0;
        @XmlTransient
        String CONST2 = "test";

        @TestAnnotation(value = "test", ids = {1, 2}, style = Style.FORM)
        String testMethod1();

        @Deprecated
        void testMethod1(String arg0);

        void testMethod1(String arg0, int arg1);

        @XmlTransient
        int testMethod2(double arg0);
    }

    @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
    public enum ParameterIn {
        DEFAULT(""),
        HEADER("header");

        private final String value;

        @Override
        public String toString() {
            return String.valueOf(value);
        }
    }

    public enum Style {
        SIMPLE,
        FORM {
            @Override
            public String toString() {
                return "form";
            }
        }
    }

    @Target({PARAMETER, METHOD, FIELD, ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @Inherited
    public @interface TestAnnotation {
        ParameterIn in() default ParameterIn.DEFAULT;

        String value();

        int[] ids() default {};

        Style style() default Style.SIMPLE;
    }
}
