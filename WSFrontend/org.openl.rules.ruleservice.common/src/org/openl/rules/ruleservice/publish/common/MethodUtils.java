package org.openl.rules.ruleservice.publish.common;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.HashSet;
import java.util.function.BiFunction;

import lombok.extern.slf4j.Slf4j;

import org.openl.binding.MethodUtil;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.ruleservice.core.annotations.ExternalParam;
import org.openl.rules.ruleservice.core.annotations.Name;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMember;
import org.openl.types.IOpenMethod;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ClassUtils;
import org.openl.util.JavaKeywordUtils;

@Slf4j
public final class MethodUtils {
    private static final JavaOpenClass JAVA_OPEN_CLASS_RUNTIME_CONTEXT = JavaOpenClass.getOpenClass(IRulesRuntimeContext.class);

    private MethodUtils() {
    }

    private static void validateAndUpdateParameterNames(String[] parameterNames) {
        var allNames = new HashSet<>(Arrays.asList(parameterNames));
        var usedNames = new HashSet<String>();
        for (var i = 0; i < parameterNames.length; i++) {
            if (allNames.contains(parameterNames[i])) {
                allNames.remove(parameterNames[i]);
                usedNames.add(parameterNames[i]);
            } else {
                var j = 0;
                while (allNames.contains("arg" + j) || usedNames.contains("arg" + j)) {
                    j++;
                }
                parameterNames[i] = "arg" + j;
                usedNames.add(parameterNames[i]);
            }
        }
    }

    /** Writes what the rule declares for each parameter of the method, the runtime context first when provided. */
    private static <T> void fill(T[] target,
                                 IOpenMember openMember,
                                 Method method,
                                 boolean provideRuntimeContext,
                                 T runtimeContext,
                                 BiFunction<IMethodSignature, Integer, T> declared) {
        var contextFirst = provideRuntimeContext && method.getParameterCount() > 0
                && IRulesRuntimeContext.class.isAssignableFrom(method.getParameterTypes()[0]);
        if (openMember instanceof IOpenMethod openMethod) {
            var i = 0;
            var j = 0;
            var methodSignature = openMethod.getSignature();
            for (Parameter parameter : method.getParameters()) {
                if (i == 0 && contextFirst) {
                    target[i] = runtimeContext;
                } else if (!parameter.isAnnotationPresent(ExternalParam.class)) {
                    target[i] = declared.apply(methodSignature, j++);
                }
                i++;
            }
        } else if (openMember instanceof IOpenField openField
                && ClassUtils.getter(openField.getName()).equals(method.getName()) && contextFirst) {
            target[0] = runtimeContext;
        }
    }

    public static IOpenClass[] getParameterTypes(IOpenMember openMember,
                                                 Method method,
                                                 boolean provideRuntimeContext) {
        IOpenClass[] parameterTypes = new IOpenClass[method.getParameterCount()];
        fill(parameterTypes,
                openMember,
                method,
                provideRuntimeContext,
                JAVA_OPEN_CLASS_RUNTIME_CONTEXT,
                IMethodSignature::getParameterType);
        return parameterTypes;
    }

    public static String[] getParameterNames(IOpenMember openMember,
                                             Method method,
                                             boolean provideRuntimeContext) {
        String[] parameterNames = new String[method.getParameterCount()];
        fill(parameterNames,
                openMember,
                method,
                provideRuntimeContext,
                "runtimeContext",
                IMethodSignature::getParameterName);
        var j = 0;
        for (var i = 0; i < parameterNames.length; i++) {
            if (parameterNames[i] == null) {
                parameterNames[i] = "arg" + j;
                j++;
            }
        }
        fixJavaKeyWords(parameterNames);
        applyNameAnnotations(method, parameterNames);
        validateAndUpdateParameterNames(parameterNames);
        return parameterNames;
    }

    private static void applyNameAnnotations(Method method, String[] parameterNames) {
        var i = 0;
        for (Parameter parameter : method.getParameters()) {
            var name = parameter.getAnnotation(Name.class);
            if (name != null) {
                if (!name.value().isEmpty() && !JavaKeywordUtils.isJavaKeyword(name.value())) {
                    parameterNames[i] = name.value();
                } else {
                    if (log.isWarnEnabled()) {
                        log.warn("Invalid parameter name '{}' is used in @Name annotation for the method '{}.{}'.",
                                name.value(),
                                method.getDeclaringClass().getTypeName(),
                                MethodUtil.printMethod(method.getName(), method.getParameterTypes()));
                    }
                }
            }
            i++;
        }
    }

    private static void fixJavaKeyWords(String[] parameterNames) {
        for (var i = 0; i < parameterNames.length; i++) {
            if (JavaKeywordUtils.isJavaKeyword(parameterNames[i])) {
                var k = 0;
                var f = false;
                while (!f) {
                    k++;
                    var s = parameterNames[i] + k;
                    if (!isNameOfOtherParameter(parameterNames, i, s)) {
                        f = true;
                    }
                }
                parameterNames[i] += k;
            }
        }
    }

    private static boolean isNameOfOtherParameter(String[] parameterNames, int index, String name) {
        for (var j = 0; j < parameterNames.length; j++) {
            if (j != index && name.equals(parameterNames[j])) {
                return true;
            }
        }
        return false;
    }
}
