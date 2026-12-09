package org.openl.binding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import org.openl.OpenL;
import org.openl.engine.OpenLManager;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.exception.CompositeOpenlException;

class RunTest {
    private static Object runExpression(String expression) {
        OpenL openl = OpenL.getInstance();
        return OpenLManager.run(openl, new StringSourceCodeModule(expression, null));
    }

    private static <T> void assertToExpected(String expression, T expected) {
        Object res = runExpression(expression);
        assertTrue(Objects.deepEquals(expected, res));
    }

    private static void assertError(String expr, String expected) {
        try {
            runExpression(expr);
            fail("Non-reachable");
        } catch (CompositeOpenlException t) {
            assertEquals(expected, t.getErrors()[0].getMessage());
        } catch (Exception t) {
            assertEquals(expected, t.getMessage());
        }
    }

    private static void assertErrorStartWith(String expr, String expected) {
        try {
            runExpression(expr);
            fail("Non-reachable");
        } catch (CompositeOpenlException t) {
            assertTrue(t.getErrors()[0].getMessage().startsWith(expected));
        } catch (Exception t) {
            assertTrue(t.getMessage().startsWith(expected));
        }
    }

    @Test
    void testBig() {
        assertToExpected("Vector x = new Vector(); x.size()", 0);

        assertToExpected("BigDecimal x = 10, y = 20; x > y", false);
        assertToExpected("BigDecimal x = 10, y = 20; x < y", true);
        assertToExpected("BigDecimal x = 10, y = 20; x + y == 30", true);
        assertToExpected("BigDecimal x = 10, y = 20; x + y  - 5", new BigDecimal(25));

        assertToExpected("BigInteger x = 10; BigDecimal y = x; x + x  - 5", new BigInteger("15", 10));
        assertToExpected("BigInteger x = 10; BigDecimal y = x; x == y", true);
        assertToExpected("BigInteger x = 10; BigDecimal y = x; y == x", true);

        assertToExpected("BigInteger x = 10; x != null", true);
        assertToExpected("BigInteger x = 10; null != x", true);

        assertToExpected("BigDecimal x = 10; x != null", true);
        assertToExpected("BigDecimal x = 10; null != x", true);

        assertToExpected("BigInteger x = 10; x == null", false);
        assertToExpected("BigInteger x = 10; null == x", false);

        assertToExpected("BigDecimal x = 10; x == null", false);
        assertToExpected("BigDecimal x = 10; null == x", false);

    }

    @Test
    void testComparable() {
        assertToExpected("String x = \"abc\";String y = \"abc\"; x < y", false);
        assertToExpected("String x = \"abc\";String y = \"abc\"; x <= y", true);

        assertError("String x = \"abc\";Integer y = 10; x <= y",
                "Operator 'le(java.lang.String, java.lang.Integer)' is not found.");
    }

    @Test
    void testLong() {
        assertToExpected("long x = 4; x + 5.0", 9.0);
        assertToExpected("long x = 4; x - 5.0", -1.0);
        assertToExpected("long x = 4; x - 5", -1L);
        assertToExpected("Long x = null; x - 5.0", -5.0);

    }

    static Stream<Arguments> testNullLiteralOperand() {
        return Stream.of(
                arguments("null + 3", 3),
                arguments("null - 3", -3),
                arguments("3 - null", 3),
                arguments("byte x = 3; null + x", (byte) 3),
                arguments("short x = 3; null - x", (short) -3),
                arguments("null + 3.5", 3.5),
                arguments("null + 'c'", 99),
                arguments("\"\" + (null + 3)", "3"),
                arguments("(null + 3) * 2", 6),
                arguments("null + 3 == 3", true),
                arguments("null * 3", null),
                arguments("null * 3 + 1", 1),
                arguments("null / 3", null),
                arguments("null / 2 + 1", 1.0),
                arguments("null == 3", false),
                arguments("null != 3", true),
                arguments("null < 3", null),
                arguments("null >= 3", null),
                arguments("null + \"a\"", "nulla"),
                arguments("null + true", "nulltrue"));
    }

    @ParameterizedTest
    @MethodSource
    void testNullLiteralOperand(String expression, Object expected) {
        assertToExpected(expression, expected);
    }

    static Stream<Arguments> testNamedConstructorArgument() {
        return Stream.of(
                arguments("int x = 5; new java.awt.Point(x = x).x", 5),
                arguments("int y = 7; new java.awt.Point(x = y).x", 7),
                arguments("int x = 3; new java.awt.Point(x = 1, y = x).y", 3),
                arguments("int x = 5; new java.awt.Point(x = x, y = x + 1).y", 6),
                arguments("int x = 5; new java.awt.Point(x = 1, y = new java.awt.Point(x = x).x).y", 5),
                arguments("int x = 1; int y = 2; new java.awt.Point(y = y, x = x).x", 1),
                arguments("int x = 1; int y = 2; java.awt.Point p = new java.awt.Point(x = y, y = x); "
                        + "x + \",\" + y + \",\" + p.x + \",\" + p.y", "1,2,2,1"));
    }

    @ParameterizedTest
    @MethodSource
    void testNamedConstructorArgument(String expression, Object expected) {
        assertToExpected(expression, expected);
    }

    @Test
    void testNamedConstructorArgumentDoesNotReadNewObject() {
        assertError("new java.awt.Point(x = 1, y = x).y", "Identifier 'x' is not found.");
    }

    @Test
    void testNamedConstructorArgumentIsNotAssignment() {
        assertError("java.awt.Point z = null; new java.awt.Point(z = new java.awt.Point()).x",
                "Field 'z' is not found.");
    }

    static Stream<Arguments> testRun() {
        return Stream.of(
                arguments("String $x$y=null; $x$y == null || $x$y.length() < 10", true),

                arguments("String x=null; x == null || x.length() < 10", true),
                arguments("String x=null; x != null && x.length() < 10", false),

                arguments("String x=null; Boolean b = true; b || x.length() < 10", true),
                arguments("String x=null; Boolean b = false; b && x.length() < 10", false),

                arguments("String x=\"abc\"; x == null || x.length() < 10", true),
                arguments("String x=\"abc\"; x != null && x.length() < 10", true),

                arguments("int x = 5; x += 4", 9),
                arguments("DoubleValue d1 = new DoubleValue(5); DoubleValue d2 = new DoubleValue(4); d1 += d2; d1",
                        9.0),
                arguments("int i=0; for(int j=0; j < 10; ) {i += j;j += 1;} i", 45),

                // Testing new implementation of s1 == s2 for Strings. To achieve old
                // identity test Strings must be upcasted to Object
                arguments("String a=\"a\"; String b = \"b\"; a + b == a + 'b'", Boolean.TRUE),
                arguments("String a=\"a\"; String b = \"b\"; a + b == a + 'c'", Boolean.FALSE),
                arguments("String a=\"a\"; String b = \"b\"; a + b != a + 'b'", Boolean.FALSE),
                arguments("String a=\"a\"; String b = \"b\"; a + b != a + 'c'", Boolean.TRUE),
                arguments("String a=\"a\"; String b = \"b\"; (Object)(a + b) == (Object)(a + 'b')", Boolean.TRUE),
                arguments("String a=\"a\"; String b = \"b\"; (Object)(a + b) ==== (Object)(a + 'b')", Boolean.FALSE),

                arguments("boolean a=true; boolean b = false; a == !b", Boolean.TRUE),
                arguments("boolean a=true; boolean b = false; a != b", Boolean.TRUE),

                arguments("Integer x = 1; \"aaa\".substring(x)", "aaa".substring(1)),

                arguments("int x=5, y=7; x < y ? 'a'+1 : 'b'+1", 'a' + 1),
                arguments("int x=5, y=7; x < y ? 0.7 : 3", 0.7),
                arguments("int x=5, y=7; x >= y ? 3 : 0.7", 0.7),
                arguments("int x=5, y=7; x >= y ? null : 0.7", 0.7),
                arguments("int x=5, y=7; x < y ? 0.7 : null", 0.7),
                arguments("int x=5, y=7; x < y ? 3 : (int)0.7", 3),
                arguments("Number x=new Integer(5);Integer y = 7; 5 < 4 ? x : y", 7),

                arguments("true ? 10 : 20", 10),
                arguments("true ? 10 : 20", 10),
                arguments("false ? 10 : 20", 20),

                arguments("10%", 0.1),
                arguments("10% of \n the  50", 5.0),
                arguments("10% of    the  50", 5.0),

                arguments("1 == 1", true),
                arguments("1 is same as 1", true),
                arguments("1 is same \n as 1", true),
                arguments("1   is   same   as   1", true),
                arguments("1 is the same as 1", true),
                arguments("1 is the \n same as 1", true),
                arguments("1   is   the   same   as   1", true),
                arguments("1 equals to 1", true),
                arguments("1 equals \n to 1", true),
                arguments("1  equals  to  1", true),

                arguments("not false", true),

                arguments("true and true", true),
                arguments("(true)and(true)", true),
                arguments("true and false", false),
                arguments("(true)and(false)", false),
                arguments("true or false", true),
                arguments("(true)or(false)", true),
                arguments("(false)or(false)", false),
                arguments("false or false", false),

                arguments("1 does not equal to 2", true),
                arguments("2 does not \n     equal to 2", false),

                arguments("1 is different from 2", true),
                arguments("2 is different \n  from 2", false),

                arguments("1 is less than 2", true),
                arguments("2 is \n less    than 2", false),

                arguments("2 is more than 1", true),
                arguments("2 is \n more    than 2", false),

                arguments("1 is less or equal 1", true),
                arguments("2 is \n less or   equal 1", false),

                arguments("1 is no more than 1", true),
                arguments("2 is \n no more   than 1", false),

                arguments("1 is in 1", true),
                arguments("1 is \n     in 1", true),

                arguments("1 is more or equal 1", true),
                arguments("1 is \n more or   equal 2", false),

                arguments("1 is no less than 1", true),
                arguments("1 is \n no less     than 2", false));
    }

    @ParameterizedTest
    @MethodSource
    void testRun(String expression, Object expected) {
        assertToExpected(expression, expected);
    }

    static Stream<Arguments> testIncrementOperators() {
        return Stream.of(arguments("int x = 3; int y = x++; y * 10 + x", 34),
                arguments("int x = 3; int y = ++x; y * 10 + x", 44),
                arguments("int x = 3; int y = x--; y * 10 + x", 32),
                arguments("int x = 3; int y = --x; y * 10 + x", 22),
                arguments("int sum = 0; for (int i = 0; i < 10; i++) sum += i; sum", 45),
                arguments("Double x = 1.5; x--; x", 0.5),
                arguments("int[] ary = {1, 2}; ary[1]++; ary[1]", 3),
                arguments("java.awt.Point p = new java.awt.Point(1, 2); --p.y; p.y", 1));
    }

    @ParameterizedTest
    @MethodSource
    void testIncrementOperators(String expression, Object expected) {
        assertToExpected(expression, expected);
    }

    static Stream<Arguments> testIncrementOperatorTypes() {
        return Stream.of(arguments("byte", (byte) 2, (byte) 4),
                arguments("Byte", (byte) 2, (byte) 4),
                arguments("short", (short) 2, (short) 4),
                arguments("Short", (short) 2, (short) 4),
                arguments("int", 2, 4),
                arguments("Integer", 2, 4),
                arguments("long", 2L, 4L),
                arguments("Long", 2L, 4L),
                arguments("float", 2f, 4f),
                arguments("Float", 2f, 4f),
                arguments("double", 2d, 4d),
                arguments("Double", 2d, 4d),
                arguments("BigInteger", BigInteger.TWO, BigInteger.valueOf(4)),
                arguments("BigDecimal", BigDecimal.TWO, BigDecimal.valueOf(4)));
    }

    @ParameterizedTest
    @MethodSource
    void testIncrementOperatorTypes(String type, Object decremented, Object incremented) {
        assertToExpected(type + " x = 3; --x", decremented);
        assertToExpected(type + " x = 3; ++x", incremented);
    }

    @Test
    void testIncrementOperatorErrors() {
        assertError("5++", "The node is not an Lvalue");
        assertError("int[] ary = {1}; ary++", "Operator 'inc(int[])' is not found.");
        assertError("char c = 'a'; --c", "Operator '--' must return the same type as its operand.");
    }

    static Stream<Arguments> testRemainderAndPowerMatchFunctions() {
        var types = Stream.of("byte",
                "Byte",
                "short",
                "Short",
                "int",
                "Integer",
                "long",
                "Long",
                "float",
                "Float",
                "double",
                "Double",
                "BigInteger",
                "BigDecimal");
        var operands = List.of(List.of("7", "3"),
                List.of("-7", "3"),
                List.of("7", "-3"),
                List.of("-7", "-3"),
                List.of("0", "3"),
                List.of("0", "-3"),
                List.of("7", "0"),
                List.of("0", "0"));
        return types.flatMap(type -> operands.stream().map(xy -> arguments(type, xy.getFirst(), xy.get(1))));
    }

    @ParameterizedTest
    @MethodSource
    void testRemainderAndPowerMatchFunctions(String type, String x, String y) {
        var operands = "%1$s x = (%1$s) %2$s; %1$s y = (%1$s) %3$s; ".formatted(type, x, y);
        assertEquals(outcome(operands + "remainder(x, y)"), outcome(operands + "x % y"));
        assertEquals(outcome(operands + "pow(x, y)"), outcome(operands + "x ** y"));
    }

    @Test
    void testRemainderAndPowerOfEmptyValues() {
        assertToExpected("Integer x = null; x % 3", null);
        assertToExpected("Integer y = null; 7 % y", null);
        assertToExpected("Integer x = null; x ** 3", null);
        assertToExpected("Integer y = null; 7 ** y", null);
        assertToExpected("null % 3", null);
        assertToExpected("2 ** null", null);
    }

    static Stream<Arguments> testRemainderAndPowerPrecedence() {
        return Stream.of(arguments("7 % 3", 1),
                arguments("-7 % 3", -1),
                arguments("7.5 % 2", 1.5),
                arguments("2 ** 10", 1024.0),
                arguments("2 ** -1", 0.5),
                arguments("-2 ** 2", 4.0),
                arguments("2 ** 3 ** 2", 64.0),
                arguments("2 * 3 ** 2", 18.0),
                arguments("1 + 7 % 3 * 2", 3),
                arguments("7 * 3 % 4", 1),
                arguments("10 %3", 1),
                arguments("int x = 3; x%2", 1));
    }

    @ParameterizedTest
    @MethodSource
    void testRemainderAndPowerPrecedence(String expression, Object expected) {
        assertEquals(expected, runExpression(expression));
    }

    static Stream<Arguments> testWholePowerOperator() {
        return Stream.of(arguments("BigInteger", "2", "100"),
                arguments("BigInteger", "-2", "3"),
                arguments("BigInteger", "0", "0"),
                arguments("BigInteger", "2", "-1"),
                arguments("BigInteger", "null", "2"),
                arguments("BigDecimal", "1.5", "2"),
                arguments("BigDecimal", "3", "-2"),
                arguments("BigDecimal", "-2", "-3"),
                arguments("BigDecimal", "0", "-1"),
                arguments("BigDecimal", "1.5", "null"));
    }

    @ParameterizedTest
    @MethodSource
    void testWholePowerOperator(String type, String x, String n) {
        var operands = "%s x = %s; Integer n = %s; ".formatted(type, x, n);
        assertEquals(outcome(operands + "pow(x, n)"), outcome(operands + "x ** n"));
    }

    static Stream<Arguments> testPowerResultTypes() {
        return Stream.of(arguments("pow(2, 3)", 8.0),
                arguments("2 ** 3", 8.0),
                arguments("pow(2.5, 2)", 6.25),
                arguments("pow(2L, 3)", 8.0),
                arguments("pow(2, 3L)", 8.0),
                arguments("pow((short) 2, 3)", 8.0),
                arguments("pow('a', 1)", 97.0),
                arguments("pow(2.5f, 2)", 6.25),
                arguments("pow((Integer) 2, (Integer) 3)", 8.0),
                arguments("pow(2, 0.5)", Math.sqrt(2)),
                arguments("Double x = null; pow(x, 2)", null),
                arguments("pow(2, null)", null),
                arguments("2.5 ** 2", 6.25),
                arguments("(byte) 2 ** 3", 8.0),
                arguments("pow((BigInteger) 2, 100)", BigInteger.TWO.pow(100)),
                arguments("new BigDecimal(\"1.5\") ** 2", new BigDecimal("2.25")),
                arguments("pow(new BigDecimal(\"2\"), -2)", new BigDecimal("0.25")));
    }

    @ParameterizedTest
    @MethodSource
    void testPowerResultTypes(String expression, Object expected) {
        assertEquals(expected, runExpression(expression));
    }

    @Test
    void testRemainderAndPowerErrors() {
        assertError("\"a\" % 2", "Operator 'rem(java.lang.String, int)' is not found.");
        assertError("true ** 2", "Operator 'pow(boolean, int)' is not found.");
        assertErrorStartWith("BigDecimal x = 1.5; x ** x",
                "Operator 'pow(java.math.BigDecimal, java.math.BigDecimal)' is not found.");
        assertErrorStartWith("10%3", "Encountered");
    }

    /**
     * Returns the type and the value of the result of an expression, the type and the message of the error that
     * stops it, or only the type of the error when the expression does not compile.
     */
    private static List<?> outcome(String expression) {
        try {
            var result = runExpression(expression);
            return result == null ? List.of() : List.of(result.getClass(), result);
        } catch (CompositeOpenlException e) {
            return List.of(e.getClass());
        } catch (RuntimeException e) {
            Throwable cause = e;
            while (cause.getCause() != null) {
                cause = cause.getCause();
            }
            return List.of(cause.getClass(), Objects.toString(cause.getMessage()));
        }
    }

    @Test
    void testDollarStartsIdentifier() {
        assertErrorStartWith("$100 + 1", "Identifier '$100' is not found");
    }

    @Test
    void testGroupedNumbers() {
        assertToExpected("1,000 + 12,345,678", 12346678);
        assertToExpected("1,000.50 * 2", 2001.0);
        assertToExpected("12,345,678,901", 12345678901L);
        assertToExpected("1,500K", 1500000);
        assertToExpected("int[] ary = {1,000}; ary.length", 1);
        assertToExpected("int[] ary = {1,000,2}; ary[1]", 2);
        assertToExpected("int[] ary = {10,500,600}; ary[0]", 10500600);
        // A space or a leading zero keeps the comma a separator of values
        assertToExpected("int[] ary = {1, 500}; ary[1]", 500);
        assertToExpected("int[] ary = {1, 000}; ary.length", 2);
        assertToExpected("int[] ary = {10, 500, 600}; ary.length", 3);
        assertToExpected("max(1, 000)", 1);
        assertToExpected("max(0,500)", 500);
    }

    @Test
    void testMultipliedNumbers() {
        assertToExpected("10M is more or equal 1K", true);
        assertToExpected("10K is more or equal 1L", true);
        assertToExpected("1K is more or equal 100", true);
        assertToExpected("-1K is more or equal 100", false);
        assertToExpected("2.5K", 2500);
        assertToExpected("3B", 3000000000L);
        assertToExpected("1.0005K", 1000.5);
        assertToExpected("1.005K == 1005", true);
        assertToExpected("Integer x = 1.5K; x", 1500);
        assertToExpected("1.5K / 1K", 1.5);
        assertToExpected("2 * 1.5M", 3000000);
        assertToExpected("int[] ary = {1K, 2.5K}; ary[1]", 2500);
        assertToExpected("double[] ary = {1K, 1.0005K}; ary[1]", 1000.5);
    }

    @Test
    void testLeadingZerosAreDecimal() {
        assertToExpected("010", 10);
        assertToExpected("08 + 09", 17);
        assertToExpected("008 + 009", 17);
        assertToExpected("0x10", 16);
    }

    @Test
    void testAggregate() {
        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[2]", "aaa");
        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[!@ startsWith(\"b\")]", "bb");

        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; int x = 3; ary[@ length() == x][0]", "ddd");

        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[^@ substring(1,2)][0]", "aaa");
        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[^@ substring(1)][1]", "bb");
        assertToExpected("String[] ary = {\"aab\", \"ddd\", \"aac\", \"aaba\"}; ary[^@ substring(0,1)][0]", "aab");
        assertToExpected("String[] ary = {\"aab\", \"ddd\", \"aac\", \"aaba\"}; ary[v@ substring(0,1)][0]", "ddd");

        assertToExpected("String[] ary = {\"aab\", \"ddd\", \"aac\", \"aaba\"}; ary[~@ substring(0,1)].length", 2);
        assertToExpected("String[] ary = {\"aab\", \"ddd\", \"aac\", \"aaba\"}; ary[~@ substring(0,1)][0].length", 3);
        assertToExpected("String[] ary = {\"aab\", \"ddd\", \"aac\", \"aaba\"}; ary[~@ substring(0,1)][1].length", 1);
        assertToExpected("String[] ary = {\"aab\", \"ddd\", \"aac\", \"aaba\"}; ary[~@ substring(0,1)][0][2]", "aaba");

        assertToExpected("String[] ary = {\"daab\",\"aab\", \"ddd\", \"aac\", \"aaba\"}; ary[~@ substring(0,1)][0][1]",
                "ddd");

        assertToExpected("String[] ary = {\"aab\", \"ddd\", \"aac\", \"aaba\"}; ary[*@ substring(0,1)].length", 4);
        assertToExpected("String[] ary = {\"aab\", \"ddd\", \"aac\", \"aaba\"}; ary[*!@ substring(0,1)].length", 2);
    }

    @Test
    void testAggregateNamedElements() {
        // test named element

        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; int x = 3; ary[(String s) @ length() == x][0]", "ddd");
        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[(String s) !@ s.startsWith(\"b\")]", "bb");
        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[( s ) !@ s.startsWith(\"aa\")]", "aaa");
        // Index variable in parentheses must not be parsed as aggregate operator
        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; int i = 1; ary[ (i) ]", "ddd");

        assertToExpected(
                "String[] ary = {\"bbcc\", \"dddee\",\"aaabbe\" ,\"aaabb\",}; ary[!@startsWith (ary[( s ) !@ s.toUpperCase().endsWith(\"BB\")])]",
                "aaabbe");

        assertToExpected(
                "String[] ary = {\"bbccdd\", \"dddee\",\"dddeedd\", \"ddd\" ,\"aaabbdd\",}; ary[(s1)!@ s1.startsWith (ary[( s2 ) !@ s2.toUpperCase().startsWith(\"DD\") && s2 != s1])]",
                "dddeedd");

        assertToExpected(
                "String[] ary1 = {\"bbccdd\", \"dddee\",\"dddeedd\", \"ddd\" ,\"aaabbdd\",}; String[] ary2 = {\"ZZZ\", \"XXXX\",\"YYYYYY\", \"ddd\" ,\"aaabbdd\",}; ary1[(s)!@ s.startsWith(\"aa\")] + ary2[(s)!@ s.startsWith(\"ZZ\")]",
                "aaabbddZZZ");

        assertError("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[(String s) !@ s.getDay() < 5]",
                "Method 'getDay()' is not found in type 'java.lang.String'.");
        assertError("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[(Date d) !@ d.getDay() < 5]",
                "Cannot cast 'java.lang.String' to 'java.util.Date'.");

        assertToExpected("String[] ary = {\"a\", \"b\",\"c\" ,\"a\",\"d\",\"b\",}; ary[(x)~@ x][(str)*@str[0]].length", 4);
    }

    @Test
    void testAggregateLists() {
        // test lists

        assertToExpected(
                "List list = new ArrayList(); list.add(\"bbccdd\"); list.add(\"dddee\");list.add(\"dddeedd\"); list.get(0)",
                "bbccdd");

        assertErrorStartWith(
                "List list = new ArrayList(); list.add(\"bbccdd\"); list.add(\"dddee\");list.add(\"dddeedd\"); list[(Date d)!@ d.getDay() < 6]",
                "java.lang.ClassCastException: Cannot cast java.lang.String to java.util.Date");
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bbccdd\"); list.add(\"dddee\");list.add(\"dddeedd\"); list[(String s)!@ s.contains(\"ee\")]",
                "dddee");
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bbccdd\"); list.add(\"dddee\");list.add(\"dddeedd\"); list[(String str) select first where str.contains(\"ee\")]",
                "dddee");

        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); int x = 3; list[(String s) @ length() == x][0]",
                "ddd");
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); int x = 3; list[(String s) select all having length() == x][0]",
                "ddd");

        assertToExpected(
                "List list = new ArrayList(); list.add(\"AABA\"); list.add(\"ddd\"); list.add( \"aac\"); list.add(\"aab\"); list[(String x) ^@ toLowerCase()][0]",
                "aab");
        assertToExpected(
                "List list = Arrays.asList(\"aab\", \"ddd\", \"aac\", \"aaba\"); list[(String s) v@  substring(0,1)][0]",
                "ddd");

        assertToExpected(
                "List list = new ArrayList(); list.add(\"AABA\"); list.add(\"ddd\"); list.add( \"aac\"); list.add(\"aab\"); list[(String x) ~@ substring(0,1)][1][0]",
                "ddd");

        assertToExpected(
                "List list = new ArrayList(); list.add(\"AABA\"); list.add(\"ddd\"); list.add( \"aac\"); list.add(\"aab\"); list[(String x) *@ substring(0,1)].length",
                4);
        assertToExpected(
                "List list = new ArrayList(); list.add(\"AABA\"); list.add(\"ddd\"); list.add( \"aac\"); list.add(\"aab\"); list[(String x) *!@ substring(0,1).toLowerCase()].length",
                2);
    }

    @Test
    void testAggregateSpaces() {
        // Test spaces
        assertToExpected("String[] ary = {\"z\", \"dd\", \"aac\", \"aaba\"}; ary[ order by toString() ][0]", "aaba");
        assertToExpected("String[] ary = {\"z\", \"dd\", \"aac\", \"aaba\"}; ary[ order \n      by toString() ][0]",
                "aaba");
        assertToExpected(
                "String[] ary = {\"z\", \"dd\", \"aac\", \"aaba\"}; ary[ order \n      increasing by toString() ][0]",
                "aaba");
        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[ !@ startsWith(\"d\") ]", "ddd");
    }

    @Test
    void testSelectAllForList() {
        // Select all should return array
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) select all having length() == 3]",
                new String[]{"ddd", "aaa"});
        // Demonstrate that no need to cast to String if "select all" returns array instead of List
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add(\"aaaa\"); list[(String a) select all having a.startsWith(\"a\")][0].length()",
                4);
        // Select all with spaces between words
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) select all \n    having length() == 3]",
                new String[]{"ddd", "aaa"});
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) select all \n     where length() == 3]",
                new String[]{"ddd", "aaa"});
    }

    @Test
    void testOrderByForList() {
        // Order by should return array
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) order by s]",
                new String[]{"aaa", "bb", "ddd"});
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) order decreasing by s]",
                new String[]{"ddd", "bb", "aaa"});
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) order \n     decreasing by s]",
                new String[]{"ddd", "bb", "aaa"});
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s)^@s]",
                new String[]{"aaa", "bb", "ddd"});
        assertError("List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[^@s]",
                "Identifier 's' is not found.");
    }

    @Test
    void testTransformForList() {
        // Transform to should return array
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) transform to s + s.length()]",
                new String[]{"bb2", "ddd3", "aaa3"});
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) transform \n     to s + s.length()]",
                new String[]{"bb2", "ddd3", "aaa3"});
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) transform \n     unique to s + s.length()]",
                new String[]{"bb2", "ddd3", "aaa3"});
        // Transform String array to array of List
        assertToExpected("String[] ary = {\"bb\", \"ddd\", \"aaa\"}; ary[(String s) transform to Arrays.asList(s)]",
                new List[]{List.of("bb"),
                        List.of("ddd"),
                        List.of("aaa")});
        // Transform List to List of Lists
        assertToExpected(
                "List list = new ArrayList(); list.add(\"bb\");list.add( \"ddd\");list.add(\"aaa\"); list[(String s) transform to Arrays.asList(s)]",
                new List[]{List.of("bb"),
                        List.of("ddd"),
                        List.of("aaa")});
    }

    @Test
    void testSplitByForList() {
        // Split By should return array of arrays
        assertToExpected(
                "List list = new ArrayList(); list.add(\"5000\");list.add( \"2002\");list.add(\"3300\");list.add(\"2113\"); list[(String s) split by substring(0,1)]",
                new String[][]{{"5000"}, {"2002", "2113"}, {"3300"}});

        // Split By when list contains Lists
        assertToExpected(
                "List list = new ArrayList(); list.add(Arrays.asList(1));list.add(Arrays.asList(2, 3));list.add(Arrays.asList(4)); list[(List l) split by size()]",
                new List[][]{{List.of(1), List.of(4)}, {Arrays.asList(2, 3)}});
        // Check array element type. It must be List, not Object (Object does not contain method size()).
        assertToExpected(
                "List list = new ArrayList(); list.add(Arrays.asList(1));list.add(Arrays.asList(2, 3));list.add(Arrays.asList(4)); list[(List l) split by size()][0][1].size()",
                1);
    }

    @Test
    void testArrayOfList() {
        // When array has the type List[] then inside of aggregate function array element type must be List, not Object.
        assertToExpected("List[] ary = {Arrays.asList(1), Arrays.asList(2, 3), Arrays.asList(4)}; ary[split by size()]",
                new List[][]{{List.of(1), List.of(4)}, {Arrays.asList(2, 3)}});
        assertToExpected(
                "List[] ary = {Arrays.asList(1), Arrays.asList(2, 3), Arrays.asList(4)}; ary[split \n    by size()]",
                new List[][]{{List.of(1), List.of(4)}, {Arrays.asList(2, 3)}});
    }

    @Test
    void testStatic() {
        assertToExpected("int.class", int.class);
        assertToExpected("Double.class", Double.class);
        assertToExpected("String.valueOf(5)", String.valueOf(5));
        assertToExpected("Math.PI", Math.PI);
        // A constant the class inherits from its superclass
        assertToExpected("GregorianCalendar.YEAR", Calendar.YEAR);
        assertToExpected("\"c\".getClass()", "c".getClass());
        assertToExpected("\"c\".class", String.class); // getClass()

        assertToExpected("'c'.class", char.class);
        assertToExpected("1.1.class", double.class);
        assertToExpected("10d.class", double.class);
        assertToExpected("int x = 5; x.class", int.class);

        assertError("String.length()", "Static method 'length()' is not found in type 'java.lang.String'.");
        assertError("Double.isNaN()", "Static method 'isNaN()' is not found in type 'java.lang.Double'.");
        assertError("Double.getClass()", "Static method 'getClass()' is not found in type 'java.lang.Double'.");
        assertError("int.getClass()", "Static method 'getClass()' is not found in type 'int'.");
    }

    @Test
    void testLongName() {
        assertToExpected("new java.math.BigDecimal(10)", new BigDecimal(10));
        assertToExpected("java.io.File f = new java.io.File(\"./temp\"); f.getName()", "temp");
    }

    @Test
    void testArrayInitializationObject() {
        assertToExpected("new Byte[0]", new Byte[0]);
        assertToExpected("new Byte[5]", new Byte[5]);
        assertToExpected("new Byte[]{1,2,3}", new Byte[]{1, 2, 3});
        assertToExpected("new Byte[3][]", new Byte[3][]);
        assertToExpected("new Byte[3][5]", new Byte[3][5]);
        assertToExpected("new Byte[3][5][]", new Byte[3][5][]);
        assertToExpected("new Byte[]{}", new Byte[]{});
        assertToExpected("new Byte[][]{}", new Byte[][]{});
        assertToExpected("new Byte[][]{{},{4}}", new Byte[][]{{}, {4}});
        assertToExpected("new Byte[][]{{1,2,3},{4}}", new Byte[][]{{1, 2, 3}, {4}});
        assertToExpected("new Byte[]{4}", new Byte[]{4});
    }

    @Test
    void testArrayInitializationPrimitives() {
        assertToExpected("new int[0]", new int[0]);
        assertToExpected("new int[5]", new int[5]);
        assertToExpected("new int[]{1,2,3}", new int[]{1, 2, 3});
        assertToExpected("new int[3][]", new int[3][]);
        assertToExpected("new int[3][5]", new int[3][5]);
        assertToExpected("new int[3][5][]", new int[3][5][]);
        assertToExpected("new int[]{}", new int[]{});
        assertToExpected("new int[][]{}", new int[][]{});
        assertToExpected("new int[][]{{},{4}}", new int[][]{{}, {4}});
        assertToExpected("new int[][]{{1,2,3},{4}}", new int[][]{{1, 2, 3}, {4}});
        assertToExpected("new int[]{4}", new int[]{4});
    }
}
