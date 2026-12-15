package org.openl.rules.validation.properties.dimentional;

import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;

/**
 * This class is used to build dispatcher table by dimensional properties for the group of overloaded tables. In this
 * table in return column there are calls for original table from the group for every rule.
 *
 * @author DLiauchuk
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class DispatcherTableReturnColumn {

    private static final String RESULT_VAR = "result";
    /**
     * Return type of the member of overloaded tables group.
     */
    private final IOpenClass originalReturnType;
    /**
     * Name of method in overloaded tables group.
     */
    private final String methodName;
    /**
     * Signature of the member of overloaded tables group.
     */
    @Getter(AccessLevel.PACKAGE)
    private final IMethodSignature originalSignature;
    /**
     * The arguments every rule passes to its member of the group, such as {@code (arg_a,arg_b)}.
     */
    // Lombok runs a lazy initializer on the first call of its getter, after the constructor has set the signature.
    @SuppressWarnings("javabugs:S2259")
    @Getter(value = AccessLevel.PRIVATE, lazy = true)
    private final String arguments = IntStream.range(0, originalSignature.getNumberOfParameters())
            .mapToObj(originalSignature::getParameterName)
            .map(TableSyntaxNodeDispatcherBuilder::getDispatcherParameterNameForOriginalParameter)
            .collect(Collectors.joining(",", "(", ")"));

    public String getParameterDeclaration() {
        return "%s %s".formatted(getReturnType().getDisplayName(0), getCodeExpression());
    }

    public String getCodeExpression() {
        return RESULT_VAR;
    }

    public String getTitle() {
        return getCodeExpression().toUpperCase(Locale.ROOT);
    }

    public String getRuleValue(int ruleIndex) {
        return "=" + methodName + TableSyntaxNodeDispatcherBuilder.AUXILIARY_METHOD_DELIMETER + ruleIndex
                + getArguments();
    }

    public IOpenClass getReturnType() {
        return originalReturnType;
    }
}
