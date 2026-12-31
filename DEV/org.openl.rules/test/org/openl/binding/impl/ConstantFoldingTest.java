package org.openl.binding.impl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.domain.EnumDomain;
import org.openl.engine.OpenLManager;
import org.openl.exception.OpenLRuntimeException;
import org.openl.message.OpenLMessage;
import org.openl.rules.annotations.Pure;
import org.openl.rules.constants.ConstantOpenField;
import org.openl.rules.helpers.GetValuesMethodCallerWrapper;
import org.openl.rules.helpers.RulesUtils;
import org.openl.rules.util.Maths;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.types.IOpenClass;
import org.openl.types.impl.ArrayIndex;
import org.openl.types.impl.CastingMethodCaller;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.impl.StaticDomainOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.types.java.JavaOpenMethod;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * Checks that the constant parts of an expression are computed when the rules compile, with the result and the type
 * the same expression of variables gives at runtime, and that nothing else is computed.
 *
 * @author Yury Molchan
 */
class ConstantFoldingTest {

    /** A conversion as a project declares one: the engine knows nothing of what it reads or changes. */
    private static final IOpenCast PROJECT_CAST = new IOpenCast() {
        @Override
        public Object convert(Object from) {
            return from;
        }

        @Override
        public int getDistance() {
            return 1;
        }

        @Override
        public boolean isImplicit() {
            return true;
        }
    };

    private static final String HEADER = "Object main(int i, Integer n, long l, Long w, BigInteger g, BigDecimal d, "
            + "double x, Double y, String s, boolean b)";
    private static final Object[] ARGUMENTS = {7, 7, 7L, 7L, BigInteger.valueOf(7), new BigDecimal("7.5"), 7.5, 7.5,
            "seven", true};
    private static final Object[] EMPTY = {Integer.MAX_VALUE, null, Long.MAX_VALUE, null, null, null, 0.1, null, null,
            false};

    /** Every expression is a constant: the first is computed when compiled, the second by the operators at runtime. */
    @ParameterizedTest
    @CsvSource(delimiterString = " | ", textBlock = """
            1000 * 0.12                      | double a = 1000; double c = 0.12; a * c
            0.1 + 0.2                        | double a = 0.1; double c = 0.2; a + c
            1 / 3 * 3                        | int a = 1; int c = 3; a / c * c
            10 / 4                           | int a = 10; int c = 4; a / c
            10 % 4                           | int a = 10; int c = 4; a % c
            2 ** 10                          | int a = 2; int c = 10; a ** c
            2147483647 + 1                   | int a = 2147483647; int c = 1; a + c
            4000000000L * 4000000000L        | long a = 4000000000L; long c = 4000000000L; a * c
            1 + 5%                           | int a = 1; a + 5%
            -(3 + 4)                         | int a = 3; int c = 4; -(a + c)
            (1 + 2) * (3 + 4) - 5            | int a = 1; int c = 3; (a + 2) * (c + 4) - 5
            3 > 2                            | int a = 3; int c = 2; a > c
            3 == 3.0                         | int a = 3; double c = 3.0; a == c
            "a" < "b"                        | String a = "a"; String c = "b"; a < c
            1 < 2 && 2 < 3                   | int a = 1; a < 2 && 2 < 3
            true || false                    | boolean a = true; a || false
            !true                            | boolean a = true; !a
            "Policy" + " " + "number"        | String a = "Policy"; a + " " + "number"
            "No " + 1 + 2                    | String a = "No "; a + 1 + 2
            1 + 2 + " items"                 | int a = 1; a + 2 + " items"
            "is " + true                     | String a = "is "; a + true
            null + 3                         | Integer a = null; a + 3
            1.5 * 2 + "x"                    | double a = 1.5; a * 2 + "x"
            """)
    void computesAnExpressionOfConstantsAsTheOperatorsDo(String constant, String computed) {
        var compiled = compile(constant);
        assertEquals(List.of(), compiled.messages(), constant);
        var node = assertInstanceOf(ConstantBoundNode.class, compiled.expression(), constant);
        var expected = compile(computed).run(ARGUMENTS);
        assertEquals(expected, compiled.run(ARGUMENTS), constant);
        assertEquals(expected == null ? null : expected.getClass(),
                node.getValue() == null ? null : node.getValue().getClass(),
                constant);
    }

    /** The first expression becomes the second one, and gives the result the unjoined chain gives for any value. */
    @ParameterizedTest
    @CsvSource(delimiterString = " | ", textBlock = """
            i * 24 * 60            | i * 1440         | int c = 24; i * c * 60
            24 * i * 60            | 1440 * i         | int c = 24; c * i * 60
            60 * (i * 24)          | i * 1440         | int c = 24; 60 * (i * c)
            n * 24 * 60            | n * 1440         | int c = 24; n * c * 60
            l * 24L * 60L          | l * 1440L        | long c = 24L; l * c * 60L
            w * 24L * 60L          | w * 1440L        | long c = 24L; w * c * 60L
            i + 10 - 3             | i + 7            | int c = 10; i + c - 3
            i - 10 - 3             | i - 13           | int c = 10; i - c - 3
            i - 10 + 3             | i + -7           | int c = 10; i - c + 3
            10 + i + 3             | 13 + i           | int c = 10; c + i + 3
            10 - i + 3             | 13 - i           | int c = 10; c - i + 3
            10 - i - 3             | 7 - i            | int c = 10; c - i - 3
            3 - (i + 10)           | -7 - i           | int c = 10; 3 - (i + c)
            3 - (10 - i)           | -7 + i           | int c = 10; 3 - (c - i)
            3 + (i - 10)           | i + -7           | int c = 10; 3 + (i - c)
            n + 10 - 3             | n + 7            | int c = 10; n + c - 3
            n - 10 - 3             | n - 13           | int c = 10; n - c - 3
            10 - n + 3             | 13 - n           | int c = 10; c - n + 3
            w + 10L + 3L           | w + 13L          | long c = 10L; w + c + 3L
            i * 2 * 3 * 4          | i * 24           | int c = 2; i * c * 3 * 4
            i + 1 + 2 + 3 - 4      | i + 2            | int c = 1; i + c + 2 + 3 - 4
            """)
    void joinsTheConstantsOfAChainOfAnExactType(String chain, String joined, String unjoined) {
        var compiled = compile(chain);
        assertEquals(List.of(), compiled.messages(), chain);
        assertEquals(shape(compile(joined).expression()), shape(compiled.expression()), chain);
        for (var arguments : new Object[][]{ARGUMENTS, EMPTY}) {
            assertEquals(outcome(compile(unjoined), arguments), outcome(compiled, arguments), chain);
        }
    }

    @Test
    void joinsTheConstantsOfBigNumbers() {
        var ten = "BigDecimal c = new BigDecimal(\"10.50\"); BigDecimal e = new BigDecimal(\"3.25\"); ";
        var two = "BigInteger c = BigInteger.valueOf(24); BigInteger e = BigInteger.valueOf(60); ";
        assertEquals(new BigDecimal("21.25"), compile(ten + "d + c + e").run(ARGUMENTS));
        assertEquals(new BigDecimal("255.93750"), compile(ten + "d * c * e").run(ARGUMENTS));
        assertEquals(BigInteger.valueOf(10080), compile(two + "g * c * e").run(ARGUMENTS));
    }

    /** A chain that could give another result in another order of its operations is left as it is. */
    @ParameterizedTest
    @ValueSource(strings = {"x * 0.1 * 0.2", "x + 0.1 + 0.2", "y * 2.0 * 3.0", "i * 24 * 1.5", "i * 24L * 60",
            "i / 24 / 60", "i * 24 / 60", "i * 24 + 60", "i - 10 * 3", "i % 24 % 5", "i ** 2 ** 3", "s + 1 + 2",
            "n * 24 * 60L", "i * i * 60"})
    void leavesOtherChainsAsTheyAre(String chain) {
        var compiled = compile(chain);
        var constants = new ArrayList<Object>();
        collectConstants(compiled.expression(), constants);
        var written = new ArrayList<Object>();
        collectConstants(compile(chain.replace(" ", "  ")).expression(), written);
        assertEquals(written, constants, chain);
        assertEquals(2, constants.size() + (chain.equals("i * i * 60") || chain.equals("i - 10 * 3") ? 1 : 0), chain);
    }

    @ParameterizedTest
    @ValueSource(strings = {"i + 1", "x * 2", "s + \"a\"", "b && true", "-i", "random() + 1", "abs(i) + 1", "toDate(\"2026-01-15\")",
            "new Date(0) + 1"})
    void computesNothingThatDependsOnTheCall(String expression) {
        var compiled = compile(expression);
        assertEquals(List.of(), compiled.messages(), expression);
        assertEquals(false, compiled.expression() instanceof ConstantBoundNode, expression);
    }

    /** The constant is of the type the operator or the function takes, so the call converts nothing. */
    @ParameterizedTest
    @CsvSource(delimiterString = " | ", textBlock = """
            x * 2            | Double     | double c = 2; x * c
            2 * x            | Double     | double c = 2; c * x
            y + 1            | Double     | Double c = 1.0; y + c
            l - 5            | Long       | long c = 5; l - c
            d * 2            | BigDecimal | BigDecimal c = 2; d * c
            g + 1            | BigInteger | BigInteger c = 1; g + c
            x > 0            | Double     | double c = 0; x > c
            x * (1 + 1)      | Double     | double c = 2; x * c
            pow(y, 2)        | Integer    | Integer c = 2; pow(y, c)
            """)
    void convertsAConstantToTheTypeTheCallTakes(String expression, String type, String same) {
        var compiled = compile(expression);
        assertEquals(List.of(), compiled.messages(), expression);
        var call = assertInstanceOf(MethodBoundNode.class, callIn(compiled.method().getMethodBodyBoundNode()));
        assertEquals(false, call.getMethodCaller() instanceof CastingMethodCaller, expression);
        var constants = new ArrayList<Object>();
        collectConstants(call, constants);
        assertEquals(List.of(type), constants.stream().map(c -> c.getClass().getSimpleName()).toList(), expression);
        for (var arguments : new Object[][]{ARGUMENTS, EMPTY}) {
            assertEquals(outcome(compile(same), arguments), outcome(compiled, arguments), expression);
        }
    }

    /** A constant whose conversion is not one of the engine, or fails, is converted by the call as before. */
    @ParameterizedTest
    @ValueSource(strings = {"i * x", "s + 1", "x * i"})
    void convertsNothingElse(String expression) {
        var compiled = compile(expression);
        assertEquals(List.of(), compiled.messages(), expression);
        assertEquals(compile(expression.replace(" ", "  ")).run(ARGUMENTS), compiled.run(ARGUMENTS));
    }

    private static IBoundNode callIn(IBoundNode node) {
        if (node instanceof MethodBoundNode) {
            return node;
        }
        IBoundNode call = null;
        var children = node.getChildren();
        for (var i = 0; children != null && i < children.length && call == null; i++) {
            call = children[i] == null ? null : callIn(children[i]);
        }
        return call;
    }

    /** A call of a pure function with constants only is computed, with the result the call gives at runtime. */
    @ParameterizedTest
    @CsvSource(delimiterString = " | ", textBlock = """
            abs(-5)                       | int a = -5; abs(a)
            abs(-5) + 1                   | int a = -5; abs(a) + 1
            round(2.555, 2)               | double a = 2.555; round(a, 2)
            pow(2.0, 3)                   | double a = 2.0; pow(a, 3)
            max(3, 7)                     | int a = 3; max(a, 7)
            x * round(1.0 / 3, 4)         | double a = 1.0; x * round(a / 3, 4)
            toString(1234.5, "#,##0.00")  | double a = 1234.5; toString(a, "#,##0.00")
            like("B1010", "[A-D]####")    | String a = "B1010"; like(a, "[A-D]####")
            isEmpty("")                   | String a = ""; isEmpty(a)
            """)
    void computesACallOfAPureFunctionOnConstants(String constant, String computed) {
        var compiled = compile(constant);
        assertEquals(List.of(), compiled.messages(), constant);
        var calls = new ArrayList<IBoundNode>();
        collectCalls(compiled.method().getMethodBodyBoundNode(), calls);
        assertEquals(constant.startsWith("x") ? 1 : 0, calls.size(), constant);
        assertEquals(compile(computed).run(ARGUMENTS), compiled.run(ARGUMENTS), constant);
    }

    /** The array of a lookup is built once: every run of the rule passes the same array to the function. */
    @ParameterizedTest
    @ValueSource(strings = {"contains(new String[] {\"seven\", \"eight\"}, s)",
            "indexOf(new int[] {5, 6, 7}, i) >= 0", "contains(new Integer[] {5, 2 + 5}, n)"})
    void buildsTheArrayOfAPureLookupOnce(String expression) {
        var compiled = compile(expression);
        assertEquals(List.of(), compiled.messages(), expression);
        var arrays = new ArrayList<Object>();
        collectConstants(compiled.method().getMethodBodyBoundNode(), arrays);
        assertEquals(true, arrays.stream().anyMatch(value -> value.getClass().isArray()), expression);
        assertEquals(true, compiled.run(ARGUMENTS), expression);
        assertEquals(true, compiled.run(ARGUMENTS), expression);
    }

    @ParameterizedTest
    @ValueSource(strings = {"contains(new String[] {s, \"eight\"}, s)", "new int[] {5, 6, 7}",
            "add(new Integer[] {5, 6}, n)"})
    void buildsAnyOtherArrayOnEveryRun(String expression) {
        var compiled = compile(expression);
        assertEquals(List.of(), compiled.messages(), expression);
        var arrays = new ArrayList<Object>();
        collectConstants(compiled.method().getMethodBodyBoundNode(), arrays);
        assertEquals(false, arrays.stream().anyMatch(value -> value != null && value.getClass().isArray()), expression);
    }

    @Test
    void computesAPureLookupInAnArrayOfConstants() {
        assertInstanceOf(ConstantBoundNode.class, compile("contains(new int[] {5, 6, 7}, 6)").expression());
        assertEquals(true, compile("contains(new int[] {5, 6, 7}, 6)").run(ARGUMENTS));
        assertEquals(7, compile("max(new int[] {5, 7, 6})").run(ARGUMENTS));
    }

    /** Rules compiled only to be executed keep the branch a constant condition takes, and give the same result. */
    @ParameterizedTest
    @CsvSource(delimiterString = " | ", textBlock = """
            1 < 2 ? i + 1 : i - 1                | 8
            1 > 2 ? i + 1 : i - 1                | 6
            "a" == "a" ? s + "!" : "none"        | seven!
            1 > 2 ? 1 : 2.5                      | 2.5
            """)
    void keepsTheBranchAConstantConditionTakes(String expression, String result) {
        var executed = compile(expression, true);
        var read = compile(expression, false);
        assertEquals(0, count(executed.method().getMethodBodyBoundNode(), IfNode.class), expression);
        assertEquals(1, count(read.method().getMethodBodyBoundNode(), IfNode.class), expression);
        assertEquals(result, String.valueOf(executed.run(ARGUMENTS)), expression);
        assertEquals(result, String.valueOf(read.run(ARGUMENTS)), expression);
        assertEquals(1, count(compile("b ? i + 1 : i - 1", true).method().getMethodBodyBoundNode(), IfNode.class));
    }

    /** A variable can be assigned to and a condition cannot, so a variable never takes the place of its condition. */
    @Test
    void keepsAConditionThatGivesAVariable() {
        assertEquals(1, count(compile("1 < 2 ? s : s", true).method().getMethodBodyBoundNode(), IfNode.class));
        assertEquals("seven", compile("1 < 2 ? s : s", true).run(ARGUMENTS));
        for (var executionMode : new boolean[]{true, false}) {
            var assigned = bind("String a = s; (1 < 2 ? a : s) = \"eight\"; a", executionMode);
            assertEquals(1, assigned.bindingContext().getErrors().length, () -> "execution mode " + executionMode);
        }
    }

    private static int count(IBoundNode node, Class<?> type) {
        var count = type.isInstance(node) ? 1 : 0;
        var children = node.getChildren();
        for (var i = 0; children != null && i < children.length; i++) {
            count += children[i] == null ? 0 : count(children[i], type);
        }
        return count;
    }

    @Test
    void reportsACallOfAPureFunctionThatAlwaysFails() {
        var compiled = compile("round(2.5, 2, 99)");
        assertEquals(1, compiled.messages().size(), () -> compiled.messages().toString());
        assertEquals(true, compiled.messages().get(0).startsWith("The expression always fails: "));
        assertThrows(OpenLRuntimeException.class, () -> compiled.run(ARGUMENTS));
    }

    /** The calls left to runtime, a computed one not counted: it stays under its constant for the tools only. */
    private static void collectCalls(IBoundNode node, List<IBoundNode> calls) {
        if (node instanceof ConstantBoundNode) {
            return;
        }
        if (node instanceof MethodBoundNode) {
            calls.add(node);
        }
        var children = node.getChildren();
        for (var i = 0; children != null && i < children.length; i++) {
            if (children[i] != null) {
                collectCalls(children[i], calls);
            }
        }
    }

    /** The values of a vocabulary never change, so the call is computed once and every run copies its array. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void computesTheValuesOfAVocabularyOnce(boolean executionMode) {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        bindingContext.setExecutionMode(executionMode);
        var call = valuesOf(new String[]{"North", "South"}, bindingContext);

        var values = assertInstanceOf(ConstantArrayNode.class, ConstantFolding.fold(call, bindingContext));

        assertEquals(String[].class, values.getType().getInstanceClass());
        if (executionMode) {
            assertEquals(0, values.getChildren().length);
        } else {
            assertSame(call, values.getChildren()[0]);
        }
        var first = (String[]) values.evaluate(new SimpleRuntimeEnv());
        assertArrayEquals(new String[]{"North", "South"}, first);
        first[0] = "changed by the rule";
        assertArrayEquals(new String[]{"North", "South"}, (String[]) values.evaluate(new SimpleRuntimeEnv()));
    }

    @Test
    void copiesTheValuesOfAVocabularyOfAPrimitiveType() {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var call = valuesOf(new Integer[]{10, 20}, JavaOpenClass.INT, bindingContext);
        var values = assertInstanceOf(ConstantArrayNode.class, ConstantFolding.fold(call, bindingContext));

        var first = (int[]) values.evaluate(new SimpleRuntimeEnv());
        first[0] = -1;
        assertArrayEquals(new int[]{10, 20}, (int[]) values.evaluate(new SimpleRuntimeEnv()));
    }

    /** The code that reads an expression finds the call the author wrote. */
    @Test
    void leavesTheValuesOfAVocabularyAsWritten() {
        var bindingContext = new AsWrittenBindingContext(OpenL.getInstance().getBinder().makeBindingContext());
        var call = valuesOf(new String[]{"North", "South"}, bindingContext);

        assertSame(call, ConstantFolding.fold(call, bindingContext));
        assertArrayEquals(new String[]{"North", "South"}, (String[]) call.evaluate(new SimpleRuntimeEnv()));
    }

    /**
     * A rule could change an element that is an array, a date or an object of a class that extends a number, so such
     * an array is built on every run.
     */
    @ParameterizedTest
    @ValueSource(strings = {"nested", "dates", "extended"})
    void computesNoArrayOfElementsARuleCouldChange(String function) throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var call = callOf(function);

        assertSame(call, ConstantFolding.fold(call, bindingContext));
        assertEquals(0, bindingContext.getMessages().size());
    }

    /** A call that fails is left to fail when the rule runs, as its branch may never be taken. */
    @Test
    void leavesAnArrayThatAlwaysFailsToRuntime() throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var call = callOf("failing");

        assertSame(call, ConstantFolding.fold(call, bindingContext));
        var messages = List.copyOf(bindingContext.getMessages());
        assertEquals(1, messages.size());
        assertEquals("The expression always fails: no values", messages.get(0).getSummary());
    }

    /** A plain assignment calls no method. An operand or an argument can be an assignment. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"abs(i = -5); 5", "(i = 5) + 1; 6", "round(x = 2.5, 0); 3.0",
            "length(s = \"abc\"); 3", "!(b = false); true", "(b = true) && b; true"})
    void computesACallWithAnAssignmentInIt(String expression, String result) {
        for (var executionMode : new boolean[]{false, true}) {
            assertEquals(result, String.valueOf(compile(expression, executionMode).run(ARGUMENTS)), expression);
        }
    }

    /** A function that only reads an array changes no element of it, so every run can pass the same dates. */
    @Test
    void sharesAnArrayOfDatesWithAFunctionThatOnlyReadsIt() throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var arguments = new IBoundNode[]{callOf("dates")};

        var shared = ConstantFolding.share(reader("count"), arguments, bindingContext)[0];

        assertInstanceOf(ConstantBoundNode.class, shared);
        assertArrayEquals(new Date[]{new Date(0)}, (Date[]) shared.evaluate(new SimpleRuntimeEnv()));
        assertSame(shared.evaluate(new SimpleRuntimeEnv()), shared.evaluate(new SimpleRuntimeEnv()));
        assertSame(arguments, ConstantFolding.share(reader("first"), arguments, bindingContext));
    }

    private static FieldBoundNode datesField(Date... dates) {
        var type = JavaOpenClass.getOpenClass(Date[].class);
        return new FieldBoundNode(null, new ConstantOpenField("TERMS", dates, "", type, null, null));
    }

    @Test
    void onlyAReadOnlyLookupSharesTheDatesOfAConstant() throws NoSuchMethodException {
        var context = OpenL.getInstance().getBinder().makeBindingContext();
        var dates = datesField(new Date(1));
        var day = new LiteralBoundNode(null, new Date(1), JavaOpenClass.getOpenClass(Date.class));
        var arguments = new IBoundNode[]{dates, day};
        var contains = new JavaOpenMethod(RulesUtils.class.getMethod("contains", Date[].class, Date.class));
        var shared = ConstantFolding.share(contains, arguments, context)[0];
        var env = new SimpleRuntimeEnv();

        assertSame(shared.evaluate(env), shared.evaluate(env));
        assertNotSame(dates.evaluate(env), shared.evaluate(env));
        arguments = new IBoundNode[]{dates};
        assertSame(arguments, ConstantFolding.share(reader("first"), arguments, context));
    }

    @Test
    void anIndexCopiesOnlyTheSelectedDate() {
        var untouched = new Date(0) {
            @Override
            public Object clone() {
                throw new AssertionError("A lookup of another element copied this date");
            }
        };
        var dates = datesField(untouched, new Date(1));
        var index = new ArrayIndex(JavaOpenClass.getOpenClass(Date.class));
        var position = new LiteralBoundNode(null, 1, JavaOpenClass.INT);
        var read = new IndexNode(null, new IBoundNode[]{position}, dates, index);
        var env = new SimpleRuntimeEnv();

        ((Date) read.evaluate(env)).setTime(0);
        assertEquals(new Date(1), read.evaluate(env));
        var outside = new LiteralBoundNode(null, 2, JavaOpenClass.INT);
        assertNull(new IndexNode(null, new IBoundNode[]{outside}, dates, index).evaluate(env));
    }

    @Test
    void leavesAMissingArgumentForTheBinderToReport() throws NoSuchMethodException {
        var context = OpenL.getInstance().getBinder().makeBindingContext();
        var arguments = new IBoundNode[]{null};

        assertSame(arguments, ConstantFolding.share(reader("count"), arguments, context));
    }

    @Test
    void sharesNoArrayThatFails() throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var arguments = new IBoundNode[]{callOf("failing")};

        assertSame(arguments, ConstantFolding.share(reader("count"), arguments, bindingContext));
    }

    /** A rule can change a date, so every run computes a value that comes from the dates. */
    @Test
    void computesNoValueOfAnArrayOfDates() throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var dates = callOf("dates");
        var count = new MethodBoundNode(dates.getSyntaxNode(), reader("count"), dates);

        assertSame(count, ConstantFolding.fold(count, bindingContext));
    }

    /** An object and a conversion of a project can give another array on the next run. */
    @Test
    void sharesNoArrayThatDependsOnMoreThanTheType() throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var dates = callOf("dates");
        var written = dates.getSyntaxNode();
        var type = dates.getChildren()[0];
        var ofAnObject = new IBoundNode[]{new MethodBoundNode(written,
                new LiteralBoundNode(written, "owner", JavaOpenClass.STRING), dates.getMethodCaller(), type)};
        var converting = new IBoundNode[]{new MethodBoundNode(written,
                new CastingMethodCaller(dates.getMethodCaller().getMethod(), new IOpenCast[]{PROJECT_CAST}), type)};

        assertSame(ofAnObject, ConstantFolding.share(reader("count"), ofAnObject, bindingContext));
        assertSame(converting, ConstantFolding.share(reader("count"), converting, bindingContext));
    }

    /** The pure function of {@link ArraysOfTypes} that takes an array. */
    private static JavaOpenMethod reader(String function) throws NoSuchMethodException {
        return new JavaOpenMethod(ArraysOfTypes.class.getMethod(function, Object[].class));
    }

    /** The call of a pure function of {@link ArraysOfTypes} with a type alone. */
    private static MethodBoundNode callOf(String function) throws NoSuchMethodException {
        var method = new JavaOpenMethod(ArraysOfTypes.class.getMethod(function, IOpenClass.class));
        var written = compile("s").method().getMethodBodyBoundNode().getSyntaxNode();
        return new MethodBoundNode(written, method, new TypeBoundNode(written, JavaOpenClass.STRING));
    }

    /** Pure functions of the test. They give an array for a type alone, or they read an array. */
    // The type is what makes the call one of types alone: the functions give the same array for any type
    @SuppressWarnings("java:S1172")
    @Pure
    @NoArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class ArraysOfTypes {

        public static int[][] nested(IOpenClass type) {
            return new int[][]{{1, 2}};
        }

        public static Date[] dates(IOpenClass type) {
            return new Date[]{new Date(0)};
        }

        public static BigDecimal[] extended(IOpenClass type) {
            return new BigDecimal[]{BigDecimal.ONE, new BigDecimal("2") {
            }};
        }

        public static String[] failing(IOpenClass type) {
            throw new IllegalStateException("no values");
        }

        public static int count(Object[] array) {
            return array.length;
        }

        public static Object first(Object[] array) {
            return array[0];
        }
    }

    private static MethodBoundNode valuesOf(String[] values, IBindingContext bindingContext) {
        return valuesOf(values, JavaOpenClass.STRING, bindingContext);
    }

    /** The call {@code getValues(Vocabulary)} of a vocabulary of the given values, as the binder finds it. */
    private static <T> MethodBoundNode valuesOf(T[] values, IOpenClass baseType, IBindingContext bindingContext) {
        var vocabulary = new DomainOpenClass("Vocabulary", baseType, new EnumDomain<>(values), null, null)
                .toStaticClass();
        JavaOpenMethod getValues;
        try {
            getValues = new JavaOpenMethod(RulesUtils.class.getMethod("getValues", StaticDomainOpenClass.class));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
        var caller = new GetValuesMethodCallerWrapper()
                .handle(getValues, getValues, new IOpenClass[]{vocabulary}, bindingContext);
        return new MethodBoundNode(null, caller, new TypeBoundNode(null, vocabulary));
    }

    /** A conversion of a project could read what changes between the runs, so its call is computed on every run. */
    @Test
    void computesNoCallThatConvertsAnArgumentByAConversionOfAProject() throws NoSuchMethodException {
        var bindingContext = OpenL.getInstance().getBinder().makeBindingContext();
        var abs = new JavaOpenMethod(Maths.class.getMethod("abs", Integer.class));
        IBoundNode argument = new LiteralBoundNode(null, -21, JavaOpenClass.INT);

        var converting = new MethodBoundNode(null, new CastingMethodCaller(abs, new IOpenCast[]{PROJECT_CAST}), argument);
        assertSame(converting, ConstantFolding.fold(converting, bindingContext));

        var plain = new MethodBoundNode(null, new CastingMethodCaller(abs, new IOpenCast[1]), argument);
        assertEquals(21, ConstantBoundNode.valueOf(ConstantFolding.fold(plain, bindingContext)));
    }

    /** A conversion of a project could change the array it takes, so such an array is built on every run. */
    @Test
    void sharesNoArrayThatAConversionOfAProjectTakes() throws NoSuchMethodException {
        var compiled = compile("new int[] {1, 2}");
        var size = new JavaOpenMethod(ConstantFoldingTest.class.getMethod("size", int[].class));
        IBoundNode[] arguments = {arrayIn(compiled.method().getMethodBodyBoundNode())};

        var converting = new CastingMethodCaller(size, new IOpenCast[]{PROJECT_CAST});
        assertSame(arguments, ConstantFolding.share(converting, arguments, compiled.bindingContext()));

        var plain = new CastingMethodCaller(size, new IOpenCast[1]);
        assertNotSame(arguments, ConstantFolding.share(plain, arguments, compiled.bindingContext()));
    }

    /** A pure function of the test, which takes an array. */
    @Pure
    public static Integer size(int[] values) {
        return values.length;
    }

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

    /** The joined constants fail on their own, but the author wrote no such operation: nothing is reported. */
    @Test
    void warnsAboutNoOperationTheAuthorDidNotWrite() {
        assertEquals(List.of(), compile("d * 1e2147483647 * 1e2147483647").messages());
    }

    @Test
    void computesTheConstantPartOfAnExpression() {
        var compiled = compile("x * (1 + 5%) + 1000 * 0.12");
        assertEquals("((x * 1.05) + 120.0)", shape(compiled.expression()));
        assertEquals(compile("double a = 1; double c = 1000; x * (a + 5%) + c * 0.12").run(ARGUMENTS),
                compiled.run(ARGUMENTS));
    }

    @Test
    void leavesAnOperatorThatAlwaysFailsToRuntime() {
        var compiled = compile("1 % 0");
        assertEquals(List.of("The expression always fails: / by zero"), compiled.messages());
        assertInstanceOf(BinaryOpNode.class, compiled.expression());
        assertThrows(OpenLRuntimeException.class, () -> compiled.run(ARGUMENTS));
    }

    @Test
    void keepsTheComputedExpressionForTheTools() {
        var constant = assertInstanceOf(ConstantBoundNode.class, compile("1 + 2").expression());
        assertInstanceOf(BinaryOpNode.class, constant.getChildren()[0]);
        assertEquals(3, constant.getValue());
        assertEquals(int.class, constant.getType().getInstanceClass());
    }

    private static Object outcome(Compiled compiled, Object[] arguments) {
        try {
            return compiled.run(arguments);
        } catch (OpenLRuntimeException e) {
            return "fails";
        }
    }

    /** The expression with every constant written as its value, and every variable as itself. */
    private static String shape(IBoundNode node) {
        if (ConstantBoundNode.isConstant(node)) {
            return String.valueOf(ConstantBoundNode.valueOf(node));
        }
        if (node instanceof BinaryOpNode operator) {
            var name = operator.getMethodCaller().getMethod().getName();
            var sign = switch (name) {
                case "add" -> "+";
                case "subtract" -> "-";
                case "multiply" -> "*";
                default -> name;
            };
            var left = shape(operator.getChildren()[0]);
            var right = shape(operator.getChildren()[1]);
            return "(" + left + " " + sign + " " + right + ")";
        }
        return node.getSyntaxNode().getText();
    }

    private static void collectConstants(IBoundNode node, List<Object> constants) {
        if (ConstantBoundNode.isConstant(node)) {
            constants.add(ConstantBoundNode.valueOf(node));
            return;
        }
        var children = node.getChildren();
        for (var i = 0; children != null && i < children.length; i++) {
            if (children[i] != null) {
                collectConstants(children[i], constants);
            }
        }
    }

    private static Compiled compile(String expression) {
        return compile(expression, false);
    }

    private static Compiled compile(String expression, boolean executionMode) {
        var compiled = bind(expression, executionMode);
        assertEquals(0, compiled.bindingContext().getErrors().length, expression);
        return compiled;
    }

    private static Compiled bind(String expression, boolean executionMode) {
        var openl = OpenL.getInstance();
        var bindingContext = openl.getBinder().makeBindingContext();
        bindingContext.setExecutionMode(executionMode);
        var header = OpenLManager.makeMethodHeader(openl, new StringSourceCodeModule(HEADER, null), bindingContext);
        var method = OpenLManager
                .makeMethod(openl, new StringSourceCodeModule(expression, null), header, bindingContext);
        return new Compiled(openl, method, bindingContext);
    }

    private record Compiled(OpenL openl, CompositeMethod method, IBindingContext bindingContext) {

        /** The last expression of the method: the one whose value the method returns. */
        IBoundNode expression() {
            IBoundNode node = method.getMethodBodyBoundNode();
            while (!(node instanceof BinaryOpNode) && !ConstantBoundNode.isConstant(node)
                    && node.getChildren() != null && node.getChildren().length > 0) {
                node = node.getChildren()[node.getChildren().length - 1];
            }
            return node;
        }

        List<String> messages() {
            return bindingContext.getMessages().stream().map(OpenLMessage::getSummary).toList();
        }

        Object run(Object[] arguments) {
            return method.invoke(null, arguments, openl.getVm().getRuntimeEnv());
        }
    }
}
