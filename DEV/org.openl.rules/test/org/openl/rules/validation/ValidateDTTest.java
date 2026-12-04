package org.openl.rules.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.ArrayList;

import org.junit.jupiter.api.Test;

import org.openl.rules.BaseOpenlBuilderHelper;
import org.openl.rules.dt.IDecisionTable;
import org.openl.rules.dt.validator.DecisionTableValidationResult;

class ValidateDTTest extends BaseOpenlBuilderHelper {

    private static final String SRC = "test/rules/validation/TestValidateDT.xls";

    ValidateDTTest() {
        super(SRC);
    }

    @Test
    void testHello1() {
        var vv = validate("Rules int tableAScore(String maritalStatus, String gender, int tyde, int dsr)");

        assertEquals(8, vv.getOverlappings().length);
        assertEquals(0, vv.getUncovered().length);
        assertEquals(0, vv.getOverlappingBlocks().size());
        assertEquals(8, vv.getOverlappingPartialOverlaps().size());
    }

    @Test
    void testHello2() {
        var vv = validate("SimpleRules String check2(String dd1, String dd2)");

        assertEquals(1, vv.getOverlappingBlocks().size());
        assertEquals(2, vv.getOverlappingOverrides().size());
        assertEquals(1, vv.getUncovered().length);
    }

    @Test
    void testHello3() {
        var vv = validate("Rules String check3(int dd1, String dd2)");

        assertEquals(1, vv.getOverlappings().length);
        assertEquals(1, vv.getUncovered().length);
    }

    @Test
    void testHello4() {
        var vv = validate("Rules String check4(int dd1, String dd2)");

        assertFalse(vv.hasProblems());
    }

    private DecisionTableValidationResult validate(String tableName) {
        var resultTsn = findTable(tableName);
        assertNotNull(resultTsn);
        var result = new GapOverlapValidator().validate(new ArrayList<>(),
                getCompiledOpenClass().getOpenClass(),
                (IDecisionTable) resultTsn.getMember());
        assertNotNull(result);
        return result;
    }
}
