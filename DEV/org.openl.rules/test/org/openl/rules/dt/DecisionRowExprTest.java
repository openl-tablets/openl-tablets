package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.dt.element.IDecisionRow;
import org.openl.rules.lang.xls.TestWorkbooks;

/**
 * The expression of a condition is kept after the compilation only when an expression of the table reads it as
 * {@code $Expr.C1}.
 *
 * @author Yury Molchan
 */
class DecisionRowExprTest {

    @TempDir
    Path dir;

    @Test
    void anExpressionNoneReadsIsLetGoOf() throws IOException {
        var table = compile("ret");

        assertNull(((IDecisionRow) table.getConditionRows()[0]).getExpr());
    }

    @Test
    void anExpressionReadByTheTableIsKept() throws IOException {
        var table = compile("ret + $Expr.C1.textValue");

        assertEquals("a == x", ((IDecisionRow) table.getConditionRows()[0]).getExpr().getTextValue());
    }

    /** A decision table of one condition and one return written with the given code. */
    private DecisionTable compile(String returnCode) throws IOException {
        String[][] rows = {{"Rules String r(Integer a)"},
                {"C1", "RET1"},
                {"a == x", returnCode},
                {"Integer x", "String ret"},
                {"X", "Ret"},
                {"1", "one"}};
        var node = TestWorkbooks.compileFirstTable(dir, sheet -> {
            for (var index = 0; index < rows.length; index++) {
                var row = sheet.createRow(index);
                for (var column = 0; column < rows[index].length; column++) {
                    row.createCell(column).setCellValue(rows[index][column]);
                }
            }
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 1));
        });
        return (DecisionTable) node.getMember();
    }
}
