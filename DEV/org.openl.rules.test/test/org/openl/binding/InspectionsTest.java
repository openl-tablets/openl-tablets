package org.openl.binding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import org.openl.OpenL;
import org.openl.engine.OpenLManager;
import org.openl.message.Severity;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.types.IOpenMethodHeader;

class InspectionsTest {
    private static final String ALWAYS_TRUE = "The comparison always returns true: both sides are the same.";
    private static final String ALWAYS_FALSE = "The comparison always returns false: both sides are the same.";
    private static final String SAME_SIDES = "Both sides of the comparison are the same.";

    @Test
    void testConditionTypes() {
        checkWarning("Integer num = 7; num == num ? 1 : 2", ALWAYS_TRUE);
        checkWarning("Integer num = 7; num ==== num ? 1 : 2", SAME_SIDES);
        checkWarning("Integer num = 7; num <= num ? 1 : 2", ALWAYS_TRUE);
        checkWarning("Integer num = 7; num <=== num ? 1 : 2", SAME_SIDES);
        checkWarning("Integer num = 7; num >= num ? 1 : 2", ALWAYS_TRUE);
        checkWarning("Integer num = 7; num >=== num ? 1 : 2", SAME_SIDES);

        checkWarning("Integer num = 7; num != num ? 1 : 2", ALWAYS_FALSE);
        checkWarning("Integer num = 7; num !=== num ? 1 : 2", SAME_SIDES);
        checkWarning("Integer num = 7; num < num ? 1 : 2", ALWAYS_FALSE);
        checkWarning("Integer num = 7; num <== num ? 1 : 2", SAME_SIDES);
        checkWarning("Integer num = 7; num > num ? 1 : 2", ALWAYS_FALSE);
        checkWarning("Integer num = 7; num >== num ? 1 : 2", SAME_SIDES);
    }

    @Test
    void testDifferentExpressionTypes() {
        checkWarning("Integer num = 7; num == num ? 1 : 2", ALWAYS_TRUE);
        // Same field of same object
        checkWarning("String[] arr = {\"bb\"}; arr == arr ? 1 : 2", ALWAYS_TRUE);
        // Literal
        checkWarning("1 == 1 ? 5 : 6", ALWAYS_TRUE);

        // Deep field access
        Object result = checkWarning(
                "java.io.File f = new java.io.File(\"/some/fictional/path/\"); f.parentFile.parentFile.name == f.parentFile.parentFile.name ? 1 : 2",
                ALWAYS_TRUE);
        assertEquals(1, result);
        result = checkNoMessage(
                "java.io.File f = new java.io.File(\"/some/fictional/path/\"); f.parentFile.name == f.parentFile.parentFile.name ? 1 : 2");
        assertEquals(2, result);

        checkWarning("Integer[] arr = {1, 0, 2, 3}; arr[(a) select first having a == a]", ALWAYS_TRUE);
        checkWarning("Integer[] arr = {1, 0, 2, 3}; arr[(a) select first \n    having a == a]", ALWAYS_TRUE);
        checkWarning("Integer[] arr = {1, 0, 2, 3}; arr[(a) select first \n    where a == a]", ALWAYS_TRUE);
        checkWarning("Integer i = 0; while(i < i) i += 1; i", ALWAYS_FALSE);
        checkWarning("Integer sum = 0; for (int i = 0; i < i; i += 1) sum += 1; sum", ALWAYS_FALSE);
    }

    @Test
    void testComparisonOutsideCondition() {
        checkWarning("Integer num = 7; num == num", ALWAYS_TRUE);
        checkWarning("Integer num = 7; num != num", ALWAYS_FALSE);
        checkWarning("Integer num = 7; boolean same = num >= num; same", ALWAYS_TRUE);
        checkWarning("Integer num = 7; num == num && num > 1", ALWAYS_TRUE);
        checkWarning("Integer num = 7; num > 1 || num < num ? 1 : 2", ALWAYS_FALSE);
        checkWarning("Integer num = 7; !(num == num)", ALWAYS_TRUE);

        assertEquals(Boolean.TRUE, checkWarning("Double num = null; num == num", ALWAYS_TRUE));
        assertEquals(Boolean.TRUE, checkWarning("Double num = 0.0 / 0; num == num", ALWAYS_TRUE));

        checkNoMessage("Integer num = 7; Integer other = 7; num == other");
        checkNoMessage("Integer num = 7; num + num");
        checkNoMessage("Integer[] arr = {1, 2}; arr[0] == arr[1]");
    }

    /** The warning does not name a result that depends on the value. */
    @Test
    void testComparisonWithResultOfValue() {
        assertEquals(Boolean.TRUE, checkWarning("double num = 0.0 / 0; num !=== num", SAME_SIDES));
        assertEquals(Boolean.FALSE, checkWarning("double num = 0.0 / 0; num ==== num", SAME_SIDES));
        assertNull(checkWarning("Double num = null; num >=== num", SAME_SIDES));
        assertNull(checkWarning("double num = 0.0 / 0; num < num", SAME_SIDES));
        assertNull(checkWarning("float num = (float) (0.0 / 0); num > num", SAME_SIDES));
        assertEquals(Boolean.FALSE, checkWarning("\"abc\" ==== \"abc\"", SAME_SIDES));

        assertEquals(Boolean.FALSE, checkWarning("Double num = 0.0 / 0; num < num", ALWAYS_FALSE));
        assertEquals(Boolean.FALSE, checkWarning("Double num = null; num > num", ALWAYS_FALSE));
        assertEquals(Boolean.TRUE, checkWarning("double num = 0.0 / 0; num <= num", ALWAYS_TRUE));
        assertEquals(Boolean.TRUE, checkWarning("String text = null; text >= text", ALWAYS_TRUE));
        assertEquals(Boolean.FALSE, checkWarning("String text = null; text < text", ALWAYS_FALSE));
    }

    @Test
    void testStringComparisonOperators() {
        for (var text : new String[]{"\"a1\"", "null"}) {
            var declaration = "String text = " + text + "; ";
            assertEquals(Boolean.TRUE, checkWarning(declaration + "text string== text", ALWAYS_TRUE));
            assertEquals(Boolean.TRUE, checkWarning(declaration + "text string<= text", ALWAYS_TRUE));
            assertEquals(Boolean.TRUE, checkWarning(declaration + "text string>= text", ALWAYS_TRUE));
            assertEquals(Boolean.FALSE, checkWarning(declaration + "text string!= text", ALWAYS_FALSE));
            assertEquals(Boolean.FALSE, checkWarning(declaration + "text string< text", ALWAYS_FALSE));
            assertEquals(Boolean.FALSE, checkWarning(declaration + "text string> text", ALWAYS_FALSE));
        }
    }

    @Test
    void testComputedConstants() {
        assertEquals(Boolean.TRUE, checkWarning("-1 == -1", ALWAYS_TRUE));
        assertEquals(Boolean.FALSE, checkWarning("(1 + 1) != (1 + 1)", ALWAYS_FALSE));
        checkNoMessage("-1 == -2");
    }

    /** An operator of a project can return any result, so the warning does not name one. */
    @Test
    void testOperatorOfProject() {
        assertEquals(Boolean.FALSE, checkWarning(
                "org.openl.binding.OwnComparison a = new org.openl.binding.OwnComparison(); a <= a", SAME_SIDES));
    }

    @Test
    void testUnknownOperatorHasNoComparisonWarning() {
        var bindingContext = bind("Object value = null; value < value");
        assertEquals("Operator 'lt(java.lang.Object, java.lang.Object)' is not found.",
                bindingContext.getErrors()[0].getMessage());
        assertTrue(bindingContext.getMessages().isEmpty());
    }

    @Test
    void testDeprecatedIncrementOperators() {
        var increment = "DEPRECATED '++' operator will be removed in the next version. Use 'x += 1' instead.";
        var decrement = "DEPRECATED '--' operator will be removed in the next version. Use 'x -= 1' instead.";
        assertEquals(3, (Integer) checkWarning("int x = 3; x++", increment));
        assertEquals(4, (Integer) checkWarning("int x = 3; ++x", increment));
        assertEquals(3, (Integer) checkWarning("int x = 3; x--", decrement));
        assertEquals(2, (Integer) checkWarning("int x = 3; --x", decrement));
        assertEquals(3, (Integer) checkNoMessage("int x = 3; - -x"));
    }

    @Test
    void testNoWarning() {
        Object result = checkNoMessage(
                "Integer[] arr = {1, 0, 2, 3}; arr[(a) @ a == 0] == arr ? \"All zero\" : \"Has non zero values\"");
        assertEquals("Has non zero values", result);

        result = checkNoMessage(
                "Integer[] arr = {0, 0, 0}; arr[(a) @ a == 0] == arr ? \"All zero\" : \"Has non zero values\"");
        assertEquals("All zero", result);

        result = checkNoMessage("String[] arr1 = {\"bb\"}; String[] arr2 = {\"bb\"}; arr1 == arr2 ? \"1\" : \"2\"");
        assertEquals("1", result);

        result = checkNoMessage("Integer[] arr = {0, 0, 1}; arr[(a) @ a == 0] != arr ? \"1\" : \"2\"");
        assertEquals("1", result);
        result = checkNoMessage("Integer[] arr = {0, 0, 0}; arr[(a) @ a == 0] != arr ? \"1\" : \"2\"");
        assertEquals("2", result);
    }

    @SuppressWarnings("unchecked")
    private <T> T checkWarning(String expression, String expectedMessage) {
        var messages = bind(expression).getMessages();

        assertEquals(1, messages.size());
        var message = messages.iterator().next();
        assertEquals(Severity.WARN, message.getSeverity());
        assertEquals(expectedMessage, message.getSummary());

        return (T) run(expression);
    }

    @SuppressWarnings("unchecked")
    private <T> T checkNoMessage(String expression) {
        assertTrue(bind(expression).getMessages().isEmpty());

        return (T) run(expression);
    }

    private static IBindingContext bind(String expression) {
        OpenL openl = OpenL.getInstance();
        var bindingContext = openl.getBinder().makeBindingContext();
        IOpenMethodHeader header = OpenLManager
                .makeMethodHeader(openl, new StringSourceCodeModule("Object main()", null), bindingContext);
        OpenLManager.makeMethod(openl, new StringSourceCodeModule(expression, null), header, bindingContext);
        return bindingContext;
    }

    private static Object run(String expression) {
        return OpenLManager.run(OpenL.getInstance(), new StringSourceCodeModule(expression, null));
    }
}
