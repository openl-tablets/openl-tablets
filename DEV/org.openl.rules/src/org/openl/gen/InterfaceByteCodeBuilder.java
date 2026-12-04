package org.openl.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.openl.gen.groovy.GroovyInterfaceScriptGenerator;
import org.openl.util.StringUtils;

/**
 * Java Interface builder
 *
 * @author Vladyslav Pikus
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public class InterfaceByteCodeBuilder {

    private final String nameWithPackage;
    private final List<MethodDescription> methods = new ArrayList<>();

    /**
     * Build {@link JavaInterfaceByteCodeGenerator} object
     *
     * @return instance of {@link JavaInterfaceByteCodeGenerator}
     */
    public JavaInterfaceByteCodeGenerator buildJava() {
        return new JavaInterfaceByteCodeGenerator(nameWithPackage, methods);
    }

    public GroovyInterfaceScriptGenerator buildGroovy() {
        return new GroovyInterfaceScriptGenerator(nameWithPackage, methods);
    }

    /**
     * Add new interface method
     *
     * @param method method description
     * @return {@code this}
     */
    public InterfaceByteCodeBuilder addAbstractMethod(MethodDescription method) {
        methods.add(Objects.requireNonNull(method, "Method description is null"));
        return this;
    }

    /**
     * Check if methods were added
     *
     * @return {@code true} if methods are defined
     */
    public boolean isEmpty() {
        return methods.isEmpty();
    }

    /**
     * Create Java Interface Builder with custom class name.
     *
     * @param interfaceName java interface name with package
     * @return Java Interface Builder
     */
    public static InterfaceByteCodeBuilder create(String interfaceName) {
        return new InterfaceByteCodeBuilder(requireNonBlank(interfaceName, "Interface name is null or blank."));
    }

    static String requireNonBlank(String str, String message) {
        if (StringUtils.isBlank(str)) {
            throw new IllegalArgumentException(message);
        }
        return str;
    }
}
