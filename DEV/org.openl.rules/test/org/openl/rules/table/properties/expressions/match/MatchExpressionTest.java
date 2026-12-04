package org.openl.rules.table.properties.expressions.match;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import org.openl.exception.OpenLRuntimeException;

class MatchExpressionTest {

    @Test
    void testMatchExpressionLE() {
        var operationTest = "<=";

        var operationNameTest = "LE";

        testMatchExpression(operationNameTest, operationTest);
    }

    @Test
    void testMatchExpressionGT() {
        var operationTest = ">=";

        var operationNameTest = "GT";

        testMatchExpression(operationNameTest, operationTest);
    }

    @Test
    void testMatchExpressionEQ() {
        var operationTest = "==";

        var operationNameTest = "EQ";

        testMatchExpression(operationNameTest, operationTest);
    }

    @Test
    void testMatchExpressionContains() {
        var operationTest = "==";

        var operationNameTest = "CONTAINS";

        testMatchExpression(operationNameTest, operationTest);
    }

    @Test
    void testUnknownMatchExpression() {
        var operationTest = "unknown";

        var operationNameTest = "unknownOperation";

        var e = assertThrows(OpenLRuntimeException.class, () -> testMatchExpression(operationNameTest, operationTest));
        assertEquals("Unknown match expression operation 'UNKNOWNOPERATION'.", e.getMessage());
    }

    private void testMatchExpression(String operationNameTest, String operationTest) {
        var contextAttributeTest = "contextAttributeTest";
        var matchExpressionStr = "%s(%s)".formatted(operationNameTest, contextAttributeTest);
        var matchExpression = new MatchingExpression(matchExpressionStr);

        var param = "paramTest";

        assertEquals(operationNameTest, matchExpression.getOperationName());
        assertEquals(contextAttributeTest, matchExpression.getContextAttribute());

        var codeExpressionTest = "%s %s %s".formatted(param, operationTest, contextAttributeTest);

        assertEquals(codeExpressionTest, matchExpression.getCodeExpression(param));
    }

}
