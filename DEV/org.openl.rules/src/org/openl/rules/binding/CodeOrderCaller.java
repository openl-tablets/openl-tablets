package org.openl.rules.binding;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.syntax.impl.ISyntaxConstants;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.impl.MethodCallerDelegator;
import org.openl.vm.IRuntimeEnv;

/**
 * Compares two codes of a list of values of a project by their place in the list.
 *
 * <p>A list of a project is a text limited to its codes, so {@code <}, {@code <=}, {@code >} and {@code >=} would
 * compare two codes as texts. The order of a list is the order of its file: a later code is greater. It is the
 * order a period, a range and a priority rule of the dimension go by.
 *
 * <p>A value that is not a code of the list, and an empty value, are compared as the texts they are.
 *
 * @author Yury Molchan
 */
@NullMarked
final class CodeOrderCaller extends MethodCallerDelegator {

    private static final Set<String> COMPARISONS = Set.of("lt", "le", "gt", "ge");

    private final String comparison;
    private final List<String> codes;

    private CodeOrderCaller(IMethodCaller texts, String comparison, List<String> codes) {
        super(texts);
        this.comparison = comparison;
        this.codes = codes;
    }

    /**
     * Gives the comparison of two values of one list of the project in the order of the list.
     *
     * @param texts the comparison the operator was found as, or {@code null} when none was found
     * @return the comparison by the order of the list, or {@code texts} for any other operator and any other types
     */
    static @Nullable IMethodCaller of(@Nullable IMethodCaller texts,
                                      String namespace,
                                      String methodName,
                                      IOpenClass[] types,
                                      PropertyDefinitions definitions) {
        if (texts == null || !ISyntaxConstants.OPERATORS_NAMESPACE.equals(namespace)
                || !COMPARISONS.contains(methodName)
                || types.length != 2) {
            return texts;
        }
        var list = definitions.valueType(types[0].getName());
        var codes = list == null || list.getInstanceClass().isEnum() ? null : DomainOpenClass.vocabularyValues(list);
        if (codes == null || !isList(types[0], codes) || !isList(types[1], codes)) {
            return texts;
        }
        return new CodeOrderCaller(texts, methodName, List.of(codes));
    }

    /** Whether the type is the list: an element of an array holds a copy of the type of the list. */
    private static boolean isList(IOpenClass type, String[] codes) {
        return !type.getInstanceClass().isEnum() && Arrays.equals(codes, DomainOpenClass.vocabularyValues(type));
    }

    @Override
    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        var first = codes.indexOf(params[0]);
        var second = codes.indexOf(params[1]);
        if (first < 0 || second < 0) {
            return super.invoke(target, params, env);
        }
        return switch (comparison) {
            case "lt" -> first < second;
            case "le" -> first <= second;
            case "gt" -> first > second;
            default -> first >= second;
        };
    }
}
