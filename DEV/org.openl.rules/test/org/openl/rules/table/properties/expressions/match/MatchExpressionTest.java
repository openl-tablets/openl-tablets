package org.openl.rules.table.properties.expressions.match;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.exception.OpenLRuntimeException;

class MatchExpressionTest {

    @ParameterizedTest
    @CsvSource({"LE, <=", "GE, >=", "EQ, ==", "CONTAINS, =="})
    void testMatchExpression(String operationNameTest, String operationTest) {
        var contextAttributeTest = "contextAttributeTest";
        var matchExpressionStr = "%s(%s)".formatted(operationNameTest, contextAttributeTest);
        var matchExpression = new MatchingExpression(matchExpressionStr);

        var param = "paramTest";

        assertEquals(operationNameTest, matchExpression.getOperationName());
        assertEquals(contextAttributeTest, matchExpression.getContextAttribute());

        var codeExpressionTest = "%s %s %s".formatted(param, operationTest, contextAttributeTest);

        assertEquals(codeExpressionTest, matchExpression.getCodeExpression(param));
    }

    @Test
    void testUnknownMatchExpression() {
        var operationTest = "unknown";

        var operationNameTest = "unknownOperation";

        var e = assertThrows(OpenLRuntimeException.class, () -> testMatchExpression(operationNameTest, operationTest));
        assertEquals("Unknown match expression operation 'UNKNOWNOPERATION'.", e.getMessage());
    }

}
