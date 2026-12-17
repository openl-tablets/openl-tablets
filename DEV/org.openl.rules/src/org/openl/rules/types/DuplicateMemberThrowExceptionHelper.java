package org.openl.rules.types;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.openl.base.INamedThing;
import org.openl.binding.MethodUtil;
import org.openl.binding.exception.DuplicatedMethodException;
import org.openl.rules.lang.xls.binding.wrapper.WrapperLogic;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.types.IModuleInfo;
import org.openl.types.IOpenMethod;

public final class DuplicateMemberThrowExceptionHelper {

    private DuplicateMemberThrowExceptionHelper() {
    }

    private static IOpenMethod extractOriginalMethod(IOpenMethod method) {
        if (method instanceof TestSuiteMethod suiteMethod) {
            method = suiteMethod.getOriginalTestSuiteMethod();
        }
        return WrapperLogic.unwrapOpenMethod(method);
    }

    /**
     * Throw the error with the right message for the case when the methods are equal
     */
    public static void throwDuplicateMethodExceptionIfMethodsAreNotTheSame(IOpenMethod newOpenMethod,
                                                                           IOpenMethod existedOpenMethod) {
        newOpenMethod = extractOriginalMethod(newOpenMethod);
        existedOpenMethod = extractOriginalMethod(existedOpenMethod);

        if (newOpenMethod.equals(existedOpenMethod)) {
            return;
        }
        var clashes = typeClashes(existedOpenMethod, newOpenMethod);
        // Modules to which methods belong to
        var modules = new HashSet<String>();
        if (extractModuleName(newOpenMethod) != null) {
            modules.add(extractModuleName(newOpenMethod));
        }
        if (extractModuleName(existedOpenMethod) != null) {
            modules.add(extractModuleName(existedOpenMethod));
        }

        var canBeDispatched = !(existedOpenMethod instanceof TestSuiteMethod) && !(newOpenMethod instanceof TestSuiteMethod);

        String message;
        if (clashes.isEmpty()) {
            // A method of several modules that cannot be dispatched is named without its parameters
            var method = modules.size() > 1 && !canBeDispatched
                    ? existedOpenMethod.getName()
                    : MethodUtil.printSignature(existedOpenMethod, INamedThing.REGULAR);
            message = "Method '%s' is already used%s%s.".formatted(method,
                    modulesPhrase(modules),
                    samePropertiesPhrase(canBeDispatched));
        } else {
            // Both methods are named, since their signatures differ
            message = "Method '%s' cannot be told apart from method '%s'%s%s: %s.".formatted(
                    MethodUtil.printSignature(newOpenMethod, INamedThing.REGULAR),
                    MethodUtil.printSignature(existedOpenMethod, INamedThing.REGULAR),
                    modulesPhrase(modules),
                    samePropertiesPhrase(canBeDispatched),
                    String.join("; ", clashes));
        }
        throw new DuplicatedMethodException(message, newOpenMethod);
    }

    /**
     * The parameters declared with different types that are one Java type, such as an alias datatype and the type it
     * aliases, or two combinations of custom spreadsheet results: the generated Java interface cannot hold two methods
     * that differ only there.
     *
     * <p>Types of one name are no clash: a datatype each of two modules declares is one type to the reader, whom
     * naming it twice would not tell what the methods differ in.
     *
     * @throws IllegalStateException when the methods are not one Java method
     */
    private static List<String> typeClashes(IOpenMethod existedOpenMethod, IOpenMethod newOpenMethod) {
        var existed = existedOpenMethod.getSignature();
        var added = newOpenMethod.getSignature();
        if (existed.getNumberOfParameters() != added.getNumberOfParameters()) {
            throw new IllegalStateException("Method signatures are not the same");
        }
        var clashes = new ArrayList<String>();
        for (var i = 0; i < existed.getNumberOfParameters(); i++) {
            var existedType = existed.getParameterType(i);
            var addedType = added.getParameterType(i);
            if (!Objects.equals(existedType.getInstanceClass(), addedType.getInstanceClass())) {
                throw new IllegalStateException("Method signatures are not the same");
            }
            var addedName = addedType.getDisplayName(INamedThing.REGULAR);
            var existedName = existedType.getDisplayName(INamedThing.REGULAR);
            if (!addedName.equals(existedName)) {
                clashes.add("parameter '%s' is '%s' in one and '%s' in the other, both the Java type '%s'".formatted(
                        added.getParameterName(i),
                        addedName,
                        existedName,
                        addedType.getInstanceClass().getTypeName()));
            }
        }
        return clashes;
    }

    /**
     * Names the module of the methods, or the first two in alphabetical order. Empty when no module is known.
     */
    private static String modulesPhrase(Set<String> modules) {
        return switch (modules.size()) {
            case 0 -> "";
            case 1 -> " in module '%s'".formatted(modules.iterator().next());
            default -> {
                var moduleNames = modules.stream().sorted().toList();
                yield " in modules '%s' and '%s'".formatted(moduleNames.get(0), moduleNames.get(1));
            }
        };
    }

    /**
     * Tells that the methods share the properties a dispatch tells methods apart by. Empty when they cannot be
     * dispatched.
     */
    private static String samePropertiesPhrase(boolean canBeDispatched) {
        return canBeDispatched ? " with the same version, active status, properties set" : "";
    }

    private static String extractModuleName(IOpenMethod openMethod) {
        if (openMethod instanceof IModuleInfo info) {
            // Get the name of the module for the newOpenMethod
            return info.getModuleName();
        }
        return null;
    }

}
