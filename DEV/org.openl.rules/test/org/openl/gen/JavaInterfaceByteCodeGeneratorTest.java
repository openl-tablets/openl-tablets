package org.openl.gen;

import java.util.List;

import org.openl.classloader.ClassLoaderUtils;
import org.openl.classloader.OpenLClassLoader;

class JavaInterfaceByteCodeGeneratorTest extends InterfaceGeneratorTestBase {

    @Override
    Class<?> define(String name, List<MethodDescription> methods) throws Exception {
        return defineClass(name, new JavaInterfaceByteCodeGenerator(name, methods).byteCode());
    }

    @Override
    Class<?> define(String name, InterfaceByteCodeBuilder builder) throws Exception {
        return defineClass(name, builder.buildJava().byteCode());
    }

    // The class loader must stay open: the classes it defines are used after the method returns.
    @SuppressWarnings("java:S2093")
    private static Class<?> defineClass(String name, byte[] bytes) throws ClassNotFoundException {
        final ClassLoader oldClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            ClassLoader newClassLoader = new OpenLClassLoader(oldClassLoader);
            Thread.currentThread().setContextClassLoader(newClassLoader);
            return ClassLoaderUtils.defineClass(name, bytes, newClassLoader);
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }
}
