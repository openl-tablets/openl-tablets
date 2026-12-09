package org.openl.rules.ruleservice.core.interceptors.converters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.rules.calc.AnySpreadsheetResultOpenClass;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.types.IOpenMember;

class SPRToPlainConverterAdviceTest {

    @Test
    void convertsTwoDimensionalSpreadsheetResultsToTwoDimensionalArrays() {
        var openMember = mock(IOpenMember.class);
        when(openMember.getType()).thenReturn(AnySpreadsheetResultOpenClass.INSTANCE.getArrayType(2));
        var advice = new SPRToPlainConverterAdvice();

        advice.setIOpenMember(openMember);

        assertEquals(Map[][].class, advice.getConvertToType().getLeft());
        assertEquals(SpreadsheetResult[][].class, advice.getConvertToType().getRight().getInstanceClass());
    }
}
