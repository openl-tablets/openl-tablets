package org.openl.conf;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.binding.ICastFactory;
import org.openl.binding.IMethodFactory;
import org.openl.binding.INameSpacedMethodFactory;
import org.openl.binding.INameSpacedVarFactory;
import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.binding.exception.AmbiguousMethodException;
import org.openl.binding.impl.method.MethodSearch;
import org.openl.rules.annotations.Operator;
import org.openl.rules.dt.algorithm.evaluator.CtrUtils;
import org.openl.rules.helpers.CharRange;
import org.openl.rules.helpers.DateRange;
import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;
import org.openl.rules.helpers.RulesUtils;
import org.openl.rules.helpers.StringRange;
import org.openl.rules.operator.CastOperators;
import org.openl.rules.operator.Comparison;
import org.openl.rules.operator.Operators;
import org.openl.rules.util.Avg;
import org.openl.rules.util.Booleans;
import org.openl.rules.util.Correl;
import org.openl.rules.util.Covar;
import org.openl.rules.util.Dates;
import org.openl.rules.util.FloorDiv;
import org.openl.rules.util.Forecast;
import org.openl.rules.util.Intercept;
import org.openl.rules.util.Maths;
import org.openl.rules.util.Miscs;
import org.openl.rules.util.Modular;
import org.openl.rules.util.Numbers;
import org.openl.rules.util.Product;
import org.openl.rules.util.Quotient;
import org.openl.rules.util.Remainder;
import org.openl.rules.util.Round;
import org.openl.rules.util.Slope;
import org.openl.rules.util.Statistics;
import org.openl.rules.util.StdDev;
import org.openl.rules.util.Strings;
import org.openl.rules.util.Sum;
import org.openl.rules.util.Var;
import org.openl.syntax.impl.ISyntaxConstants;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMember;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.MethodKey;
import org.openl.types.java.JavaOpenClass;
import org.openl.types.java.JavaOpenMethod;

/**
 * @author Yury Molchan
 */
@RequiredArgsConstructor
public class LibrariesRegistry {

    private static final LibrariesRegistry DEFAULT = new LibrariesRegistry();
    static {
        DEFAULT.addJavalib(Round.class);
        DEFAULT.addJavalib(Booleans.class);
        DEFAULT.addJavalib(Strings.class);
        DEFAULT.addJavalib(Dates.class);
        DEFAULT.addJavalib(org.openl.rules.util.Arrays.class);
        DEFAULT.addJavalib(Statistics.class);
        DEFAULT.addJavalib(Sum.class);
        DEFAULT.addJavalib(Product.class);
        DEFAULT.addJavalib(Quotient.class);
        DEFAULT.addJavalib(Remainder.class);
        DEFAULT.addJavalib(FloorDiv.class);
        DEFAULT.addJavalib(Avg.class);
        DEFAULT.addJavalib(Miscs.class);
        DEFAULT.addJavalib(Modular.class);
        DEFAULT.addJavalib(Numbers.class);
        DEFAULT.addJavalib(Maths.class);
        DEFAULT.addJavalib(Var.class);
        DEFAULT.addJavalib(Covar.class);
        DEFAULT.addJavalib(Correl.class);
        DEFAULT.addJavalib(Forecast.class);
        DEFAULT.addJavalib(Intercept.class);
        DEFAULT.addJavalib(Slope.class);
        DEFAULT.addJavalib(StdDev.class);

        DEFAULT.addJavalib(RulesUtils.class);
        DEFAULT.addJavalib(CtrUtils.class);

        DEFAULT.addJavalib(Operators.class);
        DEFAULT.addJavalib(Comparison.class);
        DEFAULT.addJavalib(CastOperators.class);

        DEFAULT.addJavalib(IntRange.class);
        DEFAULT.addJavalib(DoubleRange.class);
        DEFAULT.addJavalib(CharRange.class);
        DEFAULT.addJavalib(StringRange.class);
        DEFAULT.addJavalib(DateRange.class);
    }

    private final HashMap<String, List<IOpenMethod>> utils = new HashMap<>();
    private final HashMap<String, List<IOpenMethod>> operators = new HashMap<>();
    private final HashMap<String, List<IOpenField>> constants = new HashMap<>();

    /** The classes whose static methods and fields the registry holds. */
    private final Set<Class<?>> libraries = new HashSet<>();

    /**
     * Takes the class of each method or field that a lookup by name finds among the classes added to this registry.
     * The classes that OpenL gives by default do not count. It is {@code null} when nothing keeps a record.
     */
    private final @Nullable Consumer<ImportTarget> used;

    public LibrariesRegistry() {
        this(null);
    }

    /** Whether OpenL gives the static methods and fields of the class to every module, with no import. */
    public static boolean isDefault(Class<?> library) {
        return DEFAULT.libraries.contains(library);
    }

    public void addJavalib(Class<?> cls) {
        libraries.add(cls);
        var isOperator = cls.isAnnotationPresent(Operator.class);
        JavaOpenClass openClass = JavaOpenClass.getOpenClass(cls);
        for (var method : cls.getDeclaredMethods()) {
            var modifiers = method.getModifiers();
            if (Modifier.isStatic(modifiers) && Modifier.isPublic(modifiers)) {
                var openMethod = new JavaOpenMethod(method);
                if (isOperator || method.isAnnotationPresent(Operator.class)) {
                    operators.computeIfAbsent(method.getName(), x -> new ArrayList<>()).add(openMethod);
                } else {
                    utils.computeIfAbsent(method.getName(), x -> new ArrayList<>()).add(openMethod);
                }
            }
        }
        for (var field : openClass.getDeclaredFields()) {
            if (field.isStatic()) {
                constants.computeIfAbsent(field.getName(), x -> new ArrayList<>()).add(field);
            }
        }
    }


    public IMethodCaller getMethodCaller(String name,
                                         IOpenClass[] params,
                                         ICastFactory casts,
                                         boolean isOperator) throws AmbiguousMethodException {

        var methods = getMethods(name, isOperator);
        return MethodSearch.findMethod(name, params, casts, methods, !isOperator);
    }

    public IOpenField getField(String name) throws AmbiguousFieldException {
        if (name.equals("class")) {
            return null;
        }
        var fields = constants.get(name);
        if (fields == null || fields.isEmpty()) {
            fields = DEFAULT.constants.get(name);
        } else {
            use(fields);
        }
        if (fields == null || fields.isEmpty()) {
            return null;
        }
        if (fields.size() == 1) {
            return fields.getFirst();
        }
        throw new AmbiguousFieldException(name, fields);
    }

    public INameSpacedMethodFactory asMethodFactory2() {
        return (namespace, name, params, casts) -> {
            var isOperator = ISyntaxConstants.OPERATORS_NAMESPACE.equals(namespace);
            return this.getMethodCaller(name, params, casts, isOperator);
        };
    }

    public INameSpacedVarFactory asVarFactory() {
        return (namespace, name, strictMatch) -> getField(name);
    }

    public IMethodFactory asMethodFactory() {
        return new IMethodFactory() {
            /**
             * The methods of each name asked for, by their parameter types. A cast between two types is looked up
             * among the hundreds of methods of one name, for every pair of types a module uses.
             */
            private final Map<String, Map<List<IOpenClass>, List<IOpenMethod>>> bySignature = new ConcurrentHashMap<>();

            @Override
            public IOpenMethod getMethod(String name, IOpenClass[] params) throws AmbiguousMethodException {
                var candidates = bySignature.computeIfAbsent(name, this::groupBySignature).get(Arrays.asList(params));
                if (candidates == null) {
                    return null;
                } else if (candidates.size() == 1) {
                    return candidates.getFirst();
                }
                throw new AmbiguousMethodException(name, params, candidates);
            }

            private Map<List<IOpenClass>, List<IOpenMethod>> groupBySignature(String name) {
                var methods = getMethods(name, true);
                return methods == null ? Map.of()
                        : methods.stream()
                                .collect(Collectors
                                        .groupingBy(method -> Arrays.asList(method.getSignature().getParameterTypes())));
            }

            @Override
            public IOpenMethod getConstructor(IOpenClass[] params) throws AmbiguousMethodException {
                throw new UnsupportedOperationException("Should be never called");
            }

            @Override
            public Iterable<IOpenMethod> methods(String name) {
                return getMethods(name, true);
            }

            @Override
            public Iterable<IOpenMethod> constructors() {
                throw new UnsupportedOperationException("Should be never called");
            }
        };
    }

    /** Tells that a lookup found methods or fields of the classes that declare them. */
    private void use(List<? extends IOpenMember> members) {
        if (used != null) {
            members.forEach(member -> used
                    .accept(new ImportTarget.Library(member.getDeclaringClass().getInstanceClass())));
        }
    }

    private List<IOpenMethod> getMethods(String name, boolean isOperator) {
        var methods = isOperator ? operators.get(name) : utils.get(name);
        if (methods != null) {
            use(methods);
        }
        var defaultMethods = isOperator ? DEFAULT.operators.get(name) : DEFAULT.utils.get(name);
        if (defaultMethods == null) {
            return methods;
        }
        // exists in defaults only, so just replace
        return methods == null ? defaultMethods : override(defaultMethods, methods);
    }

    /** The default methods, with the methods of the same signature replaced by the given ones. */
    private static List<IOpenMethod> override(List<IOpenMethod> defaultMethods, List<IOpenMethod> methods) {
        var uniques = new HashMap<MethodKey, ArrayList<IOpenMethod>>();
        for (var method : defaultMethods) {
            // the equal methods are collected to detect ambiguous definition from the different classes
            uniques.computeIfAbsent(new MethodKey(method), k -> new ArrayList<>()).add(method);
        }

        var overrides = new HashMap<MethodKey, ArrayList<IOpenMethod>>();
        for (var method : methods) {
            // the equal methods are collected to detect ambiguous definition from the different classes
            overrides.computeIfAbsent(new MethodKey(method), k -> new ArrayList<>()).add(method);
        }

        // Overriding of the parent methods if they exist.
        uniques.putAll(overrides);

        var result = new ArrayList<IOpenMethod>();
        for (var m : uniques.values()) {
            result.addAll(m);
        }
        return result;
    }
}
