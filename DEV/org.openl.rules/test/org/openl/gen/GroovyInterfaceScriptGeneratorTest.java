package org.openl.gen;

import java.util.List;

import groovy.lang.GroovyClassLoader;

import org.openl.gen.groovy.GroovyInterfaceScriptGenerator;

class GroovyInterfaceScriptGeneratorTest extends InterfaceGeneratorTestBase {

    @Override
    Class<?> define(String name, List<MethodDescription> methods) {
        return defineClass(new GroovyInterfaceScriptGenerator(name, methods).generatedText());
    }

    @Override
    Class<?> define(String name, InterfaceByteCodeBuilder builder) {
        return defineClass(builder.buildGroovy().generatedText());
    }

    // The class loader must stay open: the classes it defines are used after the method returns.
    @SuppressWarnings("java:S2093")
    private static Class<?> defineClass(String text) {
        final ClassLoader oldClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            GroovyClassLoader newClassLoader = new GroovyClassLoader(oldClassLoader);
            Thread.currentThread().setContextClassLoader(newClassLoader);
            return newClassLoader.parseClass(text);
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }
}
