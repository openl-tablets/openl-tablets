package org.openl.rules.binding;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.ArrayInitializerNode;
import org.openl.binding.impl.ConstantBoundNode;
import org.openl.binding.impl.LiteralBoundNode;
import org.openl.binding.impl.method.VarArgsOpenMethod;
import org.openl.engine.OpenLManager;
import org.openl.exception.OpenLRuntimeException;
import org.openl.rules.annotations.CompiledValue;
import org.openl.rules.util.DatePattern;
import org.openl.rules.util.LikePattern;
import org.openl.rules.util.MessagePattern;
import org.openl.rules.util.NumberPattern;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.java.JavaOpenClass;
import org.openl.types.java.JavaOpenMethod;

/**
 * Checks the values that functions take built, such as the patterns rules pass as text: one written in the call is
 * built when the rules compile, an invalid one is a compilation error, and one from a variable is built when the call
 * runs.
 *
 * @author Yury Molchan
 */
class CompiledArgumentsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            like("B1010", "[A-D]####")                         | true
            like("E1010", "[A-D]####")                         | false
            like(null, "")                                     | true
            like("", null)                                     | true
            like("a", "")                                      | false
            String p = "@#"; like("a1", p)                     | true
            String p = null; like("", p)                       | true
            format("Hello, {0}!", "John")                      | Hello, John!
            format("{0}, {1}!", "Good evening", "John")        | Good evening, John!
            format("")                                         |
            format("No arguments")                             | No arguments
            String p = "{0} and {1}"; format(p, 1, 2)          | 1 and 2
            format(1234.5)                                     | 1,234.50
            format(1234.5, "0.000")                            | 1234.500
            toString(1234.5, "#,##0.0")                        | 1,234.5
            String p = "0000"; toString(42, p)                 | 0042
            toString(toDate("2026-12-12"), "dd.MM.yyyy")       | 12.12.2026
            format(toDate("2026-12-12"), "yyyy/MM/dd")         | 2026/12/12
            format(toDate("2026-12-12"), "")                   | 12/12/2026
            format(toDate("12.12.2026", "dd.MM.yyyy"))         | 12/12/2026
            format(toDate("12/12/2026", ""))                   | 12/12/2026
            String p = "dd.MM.yyyy"; format(toDate("12.12.2026", p), p) | 12.12.2026
            """)
    void takesAPatternAsText(String expression, String expected) {
        var result = run(expression);
        assertEquals(expected == null ? "" : expected, String.valueOf(result));
    }

    @Test
    void givesNothingForNoPattern() {
        assertNull(run("String p = null; format(p)"));
        assertNull(run("String p = null; toString(1234.5, p)"));
    }

    @Test
    void givesNothingForAnInvalidNumberPatternOfAVariable() {
        assertNull(run("String p = \"#.#.#\"; toString(1.5, p)"));
        assertNull(run("String p = \"#.#.#\"; format(1.5, p)"));
    }

    @Test
    void matchesEveryTextOfAnArray() {
        assertArrayEquals(new boolean[]{true, false},
                (boolean[]) run("String[] codes = {\"A1\", \"1A\"}; like(codes, \"@#\")"));
    }

    @Test
    void parsesAPatternWrittenAsTextOnce() {
        assertInstanceOf(LikePattern.class, patternOf("like(\"B1010\", \"[A-D]####\")"));
        assertInstanceOf(MessagePattern.class, patternOf("format(\"Hello, {0}!\", \"John\")"));
        assertInstanceOf(NumberPattern.class, patternOf("toString(1234.5, \"#,##0.0\")"));
        assertInstanceOf(NumberPattern.class, patternOf("format(1234.5, \"#,##0.0\")"));
        assertInstanceOf(DatePattern.class, patternOf("toDate(\"12.12.2026\", \"dd.MM.yyyy\")"));
        assertInstanceOf(DatePattern.class, patternOf("String day = \"12.12.2026\"; toDate(day, \"dd.MM.yyyy\")"));
        assertInstanceOf(LikePattern.class, patternOf("String[] codes = {\"A1\", \"1A\"}; like(codes, \"@#\")"));
    }

    @Test
    void parsesAPatternBuiltOfTextsOnce() {
        assertInstanceOf(LikePattern.class, patternOf("like(\"B1010\", \"[A-D]\" + \"####\")"));
        assertEquals(true, run("like(\"B1010\", \"[A-D]\" + \"####\")"));
        assertEquals(List.of("Pattern '[a-A]*' of the function 'like' is not valid: Illegal character range."),
                compile("like(\"a\", \"[a-A]\" + \"*\")").errors());
    }

    @Test
    void keepsAPatternOfAVariableAsText() {
        assertNull(patternOf("String p = \"@#\"; like(\"a1\", p)"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            like("a", "[a-A]")                 | Pattern '[a-A]' of the function 'like' is not valid: Illegal character range.
            format("Hello, {name}!")           | Pattern 'Hello, {name}!' of the function 'format' is not valid: can't parse argument number: name.
            format("Hello, {0!", "John")       | Pattern 'Hello, {0!' of the function 'format' is not valid: Unmatched braces in the pattern.
            toString(1.5, "#.#.#")             | Pattern '#.#.#' of the function 'toString' is not valid: Multiple decimal separators in pattern "#.#.#".
            format(1.5, "#.#.#")               | Pattern '#.#.#' of the function 'format' is not valid: Multiple decimal separators in pattern "#.#.#".
            toDate("2026-12-12", "yyyy-bb")    | Pattern 'yyyy-bb' of the function 'toDate' is not valid: Illegal pattern character 'b'.
            format(toDate("2026-12-12"), "b")  | Pattern 'b' of the function 'format' is not valid: Illegal pattern character 'b'.
            """)
    void reportsAnInvalidPatternWrittenAsText(String expression, String expected) {
        assertEquals(List.of(expected), compile(expression).errors());
    }

    @Test
    void failsOnAnInvalidPatternOfAVariableWhenTheCallRuns() {
        for (var expression : new String[]{"String p = \"[a-A]\"; like(\"a\", p)",
                "String p = \"yyyy-bb\"; toDate(\"2026-12-12\", p)",
                "String p = \"Hello, {name}!\"; format(p)"}) {
            var compiled = compile(expression);
            assertEquals(List.of(), compiled.errors(), expression);
            assertThrows(OpenLRuntimeException.class, compiled::run, expression);
        }
    }

    @Test
    void leavesOtherTextArgumentsAsTheyAre() {
        assertEquals(true, run("contains(\"[a-A]\", \"a-A\")"));
        assertEquals("[A-A]", run("upperCase(\"[a-A]\")"));
        assertFalse((Boolean) run("like(\"[a-A]\", \"@#\")"));
    }

    @Test
    void buildsAValueFromAConstantOfAnyDeclaredType() throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var scale = new JavaOpenMethod(CompiledArgumentsTest.class.getMethod("scale", int.class, Factor.class));
        IBoundNode[] arguments = {new LiteralBoundNode(null, 200, JavaOpenClass.INT),
                new LiteralBoundNode(null, 50, JavaOpenClass.INT)};

        var built = CompiledArguments.build(scale, arguments, bindingContext);

        assertSame(arguments[0], built[0]);
        assertEquals(new Factor(50), ConstantBoundNode.valueOf(built[1]));
        assertEquals(Factor.class, built[1].getType().getInstanceClass());
        assertEquals(0, bindingContext.getErrors().length);
    }

    @Test
    void reportsAConstantTheTypeRefusesByTheNameOfTheValue() throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var scale = new JavaOpenMethod(CompiledArgumentsTest.class.getMethod("scale", int.class, Factor.class));
        IBoundNode[] arguments = {new LiteralBoundNode(null, 200, JavaOpenClass.INT),
                new LiteralBoundNode(null, -1, JavaOpenClass.INT)};

        assertSame(arguments, CompiledArguments.build(scale, arguments, bindingContext));

        assertEquals(List.of("Factor '-1' of the function 'scale' is not valid: A factor is not negative."),
                Stream.of(bindingContext.getErrors()).map(Throwable::getMessage).toList());
    }

    /** Each of the last arguments of a call with a variable number of them is built, and checked, on its own. */
    @Test
    void buildsEveryConstantOfAVariableNumberOfArguments() throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var scaleAll = new JavaOpenMethod(CompiledArgumentsTest.class.getMethod("scaleAll", int.class, Factor[].class));
        var call = new VarArgsOpenMethod(scaleAll, Factor.class, 1, null);
        IBoundNode[] arguments = {new LiteralBoundNode(null, 200, JavaOpenClass.INT),
                new LiteralBoundNode(null, 50, JavaOpenClass.INT),
                new LiteralBoundNode(null, -1, JavaOpenClass.INT)};

        var built = CompiledArguments.build(call, arguments, bindingContext);

        assertSame(arguments[0], built[0]);
        assertEquals(new Factor(50), ConstantBoundNode.valueOf(built[1]));
        assertSame(arguments[2], built[2]);
        assertEquals(List.of("Factor '-1' of the function 'scaleAll' is not valid: A factor is not negative."),
                Stream.of(bindingContext.getErrors()).map(Throwable::getMessage).toList());
    }

    /** A rules function of the test, which takes any number of compiled values. */
    public static int scaleAll(int amount, Factor... factors) {
        var scaled = amount;
        for (var factor : factors) {
            scaled = scale(scaled, factor);
        }
        return scaled;
    }

    @Test
    void buildsNoValueFromATypeWithoutItsOwnFactory() {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var factor = JavaOpenClass.getOpenClass(Factor.class);

        assertEquals(new Factor(7), bindingContext.getCast(JavaOpenClass.INT, factor).convert(7));
        assertNull(bindingContext.getCast(JavaOpenClass.INT, factor).convert(null));
        assertNull(bindingContext.getCast(JavaOpenClass.STRING, factor));
        assertNull(bindingContext.getCast(JavaOpenClass.DOUBLE, factor));
    }

    @ParameterizedTest
    @CsvSource(delimiterString = " | ", textBlock = """
            new int[] {10, 20 + 5, -7}          | 28
            new int[][] {{1, 2}, {3}, {}}       | 6
            new int[] {}                        | 0
            """)
    void buildsAValueFromAnArrayOfConstants(String array, int total) throws NoSuchMethodException {
        var compiled = compile(array);
        var function = new JavaOpenMethod(CompiledArgumentsTest.class.getMethod("total", Weights.class));
        IBoundNode[] arguments = {arrayIn(compiled.method().getMethodBodyBoundNode())};

        var built = CompiledArguments.build(function, arguments, compiled.bindingContext());

        assertEquals(new Weights(total), ConstantBoundNode.valueOf(built[0]));
        assertEquals(List.of(), compiled.errors());
    }

    @ParameterizedTest
    @CsvSource(delimiterString = " | ", textBlock = """
            int x = 1; new int[] {x, 2}
            int x = 1; new int[][] {{1}, {x}}
            int x = -1; new int[] {abs(x), 2}
            """)
    void buildsNoValueFromAnArrayWithAnElementKnownAtRuntime(String array) throws NoSuchMethodException {
        var compiled = compile(array);
        var total = new JavaOpenMethod(CompiledArgumentsTest.class.getMethod("total", Weights.class));
        IBoundNode[] arguments = {arrayIn(compiled.method().getMethodBodyBoundNode())};

        assertSame(arguments, CompiledArguments.build(total, arguments, compiled.bindingContext()));
        assertEquals(List.of(), compiled.errors());
    }

    @Test
    void reportsAnArrayOfConstantsTheTypeRefuses() throws NoSuchMethodException {
        var compiled = compile("new int[][] {{1, -2}, {3}}");
        var total = new JavaOpenMethod(CompiledArgumentsTest.class.getMethod("total", Weights.class));
        IBoundNode[] arguments = {arrayIn(compiled.method().getMethodBodyBoundNode())};

        assertSame(arguments, CompiledArguments.build(total, arguments, compiled.bindingContext()));

        assertEquals(
                List.of("Weights '{{1, -2}, {3}}' of the function 'total' is not valid: A weight is not negative."),
                compiled.errors());
    }

    /** A rules function of the test, which takes a compiled value built from an array. */
    public static int total(Weights weights) {
        return weights.total();
    }

    /** A compiled value of the test, built from an array or from a matrix. It keeps nothing of them. */
    @CompiledValue("Weights")
    public record Weights(int total) {

        public static Weights of(int[] weights) {
            return new Weights(java.util.Arrays.stream(weights).sum());
        }

        public static Weights of(int[][] weights) {
            var total = 0;
            for (var row : weights) {
                for (var weight : row) {
                    if (weight < 0) {
                        throw new IllegalArgumentException("A weight is not negative.");
                    }
                    total += weight;
                }
            }
            return new Weights(total);
        }
    }

    /** The outermost array written in the expression. */
    private static IBoundNode arrayIn(IBoundNode node) {
        if (node instanceof ArrayInitializerNode) {
            return node;
        }
        IBoundNode array = null;
        var children = node.getChildren();
        for (var i = 0; children != null && i < children.length && array == null; i++) {
            array = children[i] == null ? null : arrayIn(children[i]);
        }
        return array;
    }

    /** A rules function of the test, which takes a compiled value. */
    public static int scale(int amount, Factor factor) {
        return amount * factor.percent() / 100;
    }

    /** A compiled value of the test, built from a whole number. */
    @CompiledValue("Factor")
    public record Factor(int percent) {

        public static Factor of(int percent) {
            if (percent < 0) {
                throw new IllegalArgumentException("A factor is not negative.");
            }
            return new Factor(percent);
        }
    }

    private static Object run(String expression) {
        var compiled = compile(expression);
        assertEquals(List.of(), compiled.errors(), expression);
        assertTrue(compiled.bindingContext().getMessages().isEmpty(),
                () -> expression + ": " + compiled.bindingContext().getMessages());
        return compiled.run();
    }

    /** The pattern a call keeps parsed among its arguments, or {@code null} when it keeps none. */
    private static Object patternOf(String expression) {
        return patternIn(compile(expression).method().getMethodBodyBoundNode());
    }

    private static Object patternIn(IBoundNode node) {
        var value = ConstantBoundNode.isConstant(node) ? ConstantBoundNode.valueOf(node) : null;
        if (value != null && value.getClass().getPackageName().equals("org.openl.rules.util")) {
            return value;
        }
        Object pattern = null;
        var children = node.getChildren();
        for (var i = 0; children != null && i < children.length && pattern == null; i++) {
            pattern = children[i] == null ? null : patternIn(children[i]);
        }
        return pattern;
    }

    private static Compiled compile(String expression) {
        var openl = OpenL.getInstance();
        var bindingContext = openl.getBinder().makeBindingContext();
        var header = OpenLManager
                .makeMethodHeader(openl, new StringSourceCodeModule("Object main()", null), bindingContext);
        var method = OpenLManager
                .makeMethod(openl, new StringSourceCodeModule(expression, null), header, bindingContext);
        return new Compiled(openl, method, bindingContext);
    }

    private record Compiled(OpenL openl, CompositeMethod method, IBindingContext bindingContext) {

        List<String> errors() {
            return Stream.of(bindingContext.getErrors()).map(Throwable::getMessage).toList();
        }

        Object run() {
            return method.invoke(null, new Object[0], openl.getVm().getRuntimeEnv());
        }
    }
}
