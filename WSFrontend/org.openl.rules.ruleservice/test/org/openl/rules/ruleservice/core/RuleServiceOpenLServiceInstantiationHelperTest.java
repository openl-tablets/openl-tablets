package org.openl.rules.ruleservice.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.openl.rules.ruleservice.core.RuleServiceOpenLServiceInstantiationHelper.spreadsheetResultTypeOf;

import org.junit.jupiter.api.Test;

import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.calc.SpreadsheetResultBeanClass;

class RuleServiceOpenLServiceInstantiationHelperTest {

    @SpreadsheetResultBeanClass
    static class Bean {
    }

    @Test
    void spreadsheetResultTypeKeepsTheDimensionsOfBeanArrays() {
        assertEquals(SpreadsheetResult.class, spreadsheetResultTypeOf(Bean.class));
        assertEquals(SpreadsheetResult[].class, spreadsheetResultTypeOf(Bean[].class));
        assertEquals(SpreadsheetResult[][].class, spreadsheetResultTypeOf(Bean[][].class));
        assertEquals(String[][].class, spreadsheetResultTypeOf(String[][].class));
    }
}
