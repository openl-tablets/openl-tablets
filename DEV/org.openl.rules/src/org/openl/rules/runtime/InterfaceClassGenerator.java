package org.openl.rules.runtime;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import lombok.AccessLevel;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.binding.impl.component.ComponentOpenClass;
import org.openl.classloader.ClassLoaderUtils;
import org.openl.gen.InterfaceByteCodeBuilder;
import org.openl.gen.MethodDescriptionBuilder;
import org.openl.gen.TypeDescription;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.data.DataOpenField;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.types.DatatypeOpenClass;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMember;
import org.openl.types.IOpenMethod;
import org.openl.types.NullOpenClass;
import org.openl.types.impl.MethodKey;
import org.openl.types.java.JavaOpenConstructor;
import org.openl.util.ClassUtils;
import org.openl.util.FileUtils;
import org.openl.util.StringUtils;

public class InterfaceClassGenerator {

    private final String[] includes;
    private final String[] excludes;
    // the first call of exposedMembers() compiles the patterns, and only once
    @Getter(value = AccessLevel.PRIVATE, lazy = true)
    private final List<Pattern> includePatterns = compile(includes);
    @Getter(value = AccessLevel.PRIVATE, lazy = true)
    private final List<Pattern> excludePatterns = compile(excludes);
    private final @Nullable Collection<String> nameIncludes;
    private final @Nullable Collection<String> nameExcludes;
    private final boolean provideRuntimeContext;

    public InterfaceClassGenerator() {
        this(StringUtils.EMPTY_STRING_ARRAY, StringUtils.EMPTY_STRING_ARRAY, null, null, false);
    }

    public InterfaceClassGenerator(String[] includes,
                                   String[] excludes,
                                   @Nullable Collection<String> nameIncludes,
                                   @Nullable Collection<String> nameExcludes,
                                   boolean provideRuntimeContext) {
        this.includes = Objects.requireNonNull(includes, "includes cannot be null");
        this.excludes = Objects.requireNonNull(excludes, "excludes cannot be null");
        this.nameIncludes = nameIncludes;
        this.nameExcludes = nameExcludes;
        this.provideRuntimeContext = provideRuntimeContext;
    }

    public Class<?> generateInterface(String className,
                                      @Nullable IOpenClass openClass,
                                      ClassLoader classLoader) throws ClassNotFoundException {
        if (!className.contains(".")) {
            className = "org.openl.generated.interfaces." + className;
        }

        var classBuilder = InterfaceByteCodeBuilder.create(className);
        if (openClass == null) {
            return generateAndLoad(className, classLoader, classBuilder);
        }

        var methodsInClass = new HashSet<MethodKey>();
        var exposed = exposedMembers();

        final Collection<IOpenMethod> methods = openClass.getMethods();
        for (IOpenMethod method : methods) {
            if (exposed.test(method)) {
                addMethod(classBuilder, method, methodsInClass);
            }
        }

        for (IOpenField field : openClass.getFields()) {
            if (exposed.test(field)) {
                addFieldGetter(classBuilder, field, methodsInClass);
            }
        }

        return generateAndLoad(className, classLoader, classBuilder);
    }

    private void addMethod(InterfaceByteCodeBuilder classBuilder,
                           IOpenMethod method,
                           Set<MethodKey> methodsInClass) {
        var signature = method.getSignature();
        var name = method.getName();
        Class<?> returnType = method.getType().getInstanceClass();
        var methodBuilder = MethodDescriptionBuilder.create(name, returnType);
        if (provideRuntimeContext) {
            methodBuilder.addParameterName("runtimeContext");
            methodBuilder.addParameter(new TypeDescription(IRulesRuntimeContext.class.getName()));
        }
        var pNum = signature.getNumberOfParameters();
        for (var i = 0; i < pNum; i++) {
            var paramName = signature.getParameterName(i);
            var paramType = signature.getParameterType(i).getInstanceClass().getName();
            methodBuilder.addParameterName(paramName);
            methodBuilder.addParameter(new TypeDescription(paramType));
        }
        classBuilder.addAbstractMethod(methodBuilder.build());
        methodsInClass.add(new MethodKey(method));
    }

    private void addFieldGetter(InterfaceByteCodeBuilder classBuilder,
                                IOpenField field,
                                Set<MethodKey> methodsInClass) {
        String name = ClassUtils.getter(field.getName());
        Class<?> returnType = field.getType().getInstanceClass();
        var key = new MethodKey(name, IOpenClass.EMPTY);
        // Skip getter for field if method is defined with the same signature.
        if (!methodsInClass.contains(key)) {
            var methodBuilder = MethodDescriptionBuilder.create(name, returnType);
            if (provideRuntimeContext) {
                methodBuilder.addParameterName("runtimeContext");
                methodBuilder.addParameter(new TypeDescription(IRulesRuntimeContext.class.getName()));
            }
            classBuilder.addAbstractMethod(methodBuilder.build());
            methodsInClass.add(key);
        }
    }

    /**
     * Tells which members of a module the generated interface exposes.
     *
     * <p>The interface exposes a method under its name. It exposes a readable field, such as a Data table, as the
     * getter of the field. It does not expose a member that the filters of the project leave out. It also does not
     * expose a Test table, a Run table, or a member with a type that the interface cannot use.
     *
     * <p>The answer for a version of a rule is the answer for the rule: the versions share the name and the types.
     *
     * @return a check for the members of one compilation. Do not share it between threads.
     * @throws PatternSyntaxException when a filter of method signatures is not a regular expression
     */
    public Predicate<IOpenMember> exposedMembers() {
        // a wrong pattern fails here, before the first member, and not somewhere among the members
        getIncludePatterns();
        getExcludePatterns();
        var validationMap = new HashMap<IOpenClass, Boolean>();
        return member -> !isIgnoredMember(member, validationMap) && switch (member) {
            case IOpenMethod method -> isMember(method.getName(),
                    method.getType().getInstanceClass(),
                    method.getSignature().getParameterTypes());
            case IOpenField field -> field.isReadable()
                    && isMember(ClassUtils.getter(field.getName()), field.getType().getInstanceClass(), IOpenClass.EMPTY);
            default -> false;
        };
    }

    private static Class<?> generateAndLoad(String className, ClassLoader classLoader, InterfaceByteCodeBuilder builder) throws ClassNotFoundException {
        var bytecode = builder.buildJava().byteCode();

        // Create class object.
        //
        return ClassLoaderUtils.defineClass(className, bytecode, classLoader);
    }

    /**
     * Checks that given member is ignored.
     *
     * @param member member (method or field)
     * @return <code>true</code> - if member should be ignored (will be skipped due interface generation phase),
     * <code>false</code> - otherwise
     */
    private static boolean isIgnoredMember(IOpenMember member, Map<IOpenClass, Boolean> validationMap) {
        if (member instanceof DataOpenField dataOpenField
                && (XlsNodeTypes.XLS_RUN_METHOD == dataOpenField.getNodeType()
                || XlsNodeTypes.XLS_TEST_METHOD == dataOpenField.getNodeType())) {
            return true;
        }
        if (isInvalidType(member.getType(), validationMap)) {
            return true;
        }
        if (member instanceof IOpenMethod openMethod) {
            for (IOpenClass parameterType : openMethod.getSignature().getParameterTypes()) {
                if (isInvalidType(parameterType, validationMap)) {
                    return true;
                }
            }
        }
        return member instanceof JavaOpenConstructor || member instanceof ComponentOpenClass.ThisField || member instanceof ComponentOpenClass.GetOpenClass || member instanceof TestSuiteMethod;
    }

    // The check is recursive and marks the type before it descends, which computeIfAbsent cannot do.
    @SuppressWarnings("java:S3824")
    private static boolean isInvalidType(IOpenClass openClass, Map<IOpenClass, Boolean> invalidTypeMap) {
        var v = invalidTypeMap.get(openClass);
        if (v != null) {
            return v;
        }
        invalidTypeMap.put(openClass, Boolean.FALSE);
        if (openClass.isArray()) {
            var isInvalidComponentType = isInvalidType(openClass.getComponentClass(), invalidTypeMap);
            invalidTypeMap.put(openClass, isInvalidComponentType);
            return isInvalidComponentType;
        }
        if (openClass instanceof DatatypeOpenClass) {
            if (openClass.getInstanceClass() == null) {
                invalidTypeMap.put(openClass, Boolean.TRUE);
                return true;
            }
            for (IOpenField openField : openClass.getFields()) {
                if (isInvalidType(openField.getType(), invalidTypeMap)) {
                    invalidTypeMap.put(openClass, Boolean.TRUE);
                    return true;
                }
            }
        }
        if (NullOpenClass.isAnyNull(openClass)) {
            invalidTypeMap.put(openClass, Boolean.TRUE);
            return true;
        }
        return false;
    }

    private boolean isMember(String name, Class<?> returnType, IOpenClass[] parameterTypes) {
        // Check project-level name-based filter first (glob on method name only)
        if (!isNameIncluded(name)) {
            return false;
        }

        if (includes.length == 0 && excludes.length == 0) {
            return true;
        }
        // Then check module-level signature-based filter (regex on full method signature)
        var methodSignature = getMethodSignature(name, returnType, parameterTypes);

        return (includes.length == 0 || matchesAny(getIncludePatterns(), methodSignature))
                && (excludes.length == 0 || !matchesAny(getExcludePatterns(), methodSignature));
    }

    private static List<Pattern> compile(String[] patterns) {
        return Arrays.stream(patterns).map(Pattern::compile).toList();
    }

    private static boolean matchesAny(List<Pattern> patterns, String signature) {
        return patterns.stream().anyMatch(pattern -> pattern.matcher(signature).matches());
    }

    private static String getMethodSignature(String name, Class<?> returnType, IOpenClass[] parameterTypes) {
        var sb = new StringBuilder();
        sb.append(returnType.getCanonicalName());
        sb.append(' ').append(name).append('(');
        var first = true;
        for (IOpenClass paramType : parameterTypes) {
            if (first) {
                first = false;
            } else {
                sb.append(", ");
            }
            sb.append(paramType.getInstanceClass().getCanonicalName());
        }
        sb.append(')');
        return sb.toString();
    }

    private boolean isNameIncluded(String name) {
        var included = true;
        if (nameIncludes != null && !nameIncludes.isEmpty()) {
            included = false;
            for (var pattern : nameIncludes) {
                if (FileUtils.pathMatches(pattern, name)) {
                    included = true;
                    break;
                }
            }
        }
        if (nameExcludes != null && included) {
            for (var pattern : nameExcludes) {
                if (FileUtils.pathMatches(pattern, name)) {
                    included = false;
                    break;
                }
            }
        }
        return included;
    }
}
