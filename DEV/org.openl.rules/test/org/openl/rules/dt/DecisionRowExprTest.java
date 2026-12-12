package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.binding.IBoundNode;
import org.openl.binding.impl.BinaryOpNode;
import org.openl.binding.impl.ConstantBoundNode;
import org.openl.binding.impl.LiteralBoundNode;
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

    /**
     * The code that reads an expression finds the operators and the literals its author wrote, though the rule runs
     * with the constants computed.
     */
    @Test
    void anExpressionReadByTheTableIsBoundAsWritten() throws IOException {
        var table = compile("a == x + 2 * 3", "= 10 * 4", "ret + $Expr.C1.textValue + $Expr.x.textValue");
        var condition = (IDecisionRow) table.getConditionRows()[0];

        var expression = condition.getExpr().getAST().getBoundNode();
        var formula = condition.getExprValue(0, 0).getAST().getBoundNode();

        assertEquals("a == x + 2 * 3", condition.getExpr().getTextValue());
        assertEquals("10 * 4", condition.getExprValue(0, 0).getTextValue());
        assertEquals(0, count(expression, ConstantBoundNode.class));
        assertEquals(2, count(expression, LiteralBoundNode.class));
        assertEquals(0, count(formula, ConstantBoundNode.class));
        assertEquals(1, count(formula, BinaryOpNode.class));
        assertEquals(2, count(formula, LiteralBoundNode.class));
    }

    private static int count(IBoundNode node, Class<?> type) {
        var count = type.isInstance(node) ? 1 : 0;
        for (var child : node.getChildren()) {
            count += count(child, type);
        }
        return count;
    }

    private DecisionTable compile(String returnCode) throws IOException {
        return compile("a == x", "1", returnCode);
    }

    /** A decision table of one condition and one return written with the given code. */
    private DecisionTable compile(String conditionCode, String value, String returnCode) throws IOException {
        String[][] rows = {{"Rules String r(Integer a)"},
                {"C1", "RET1"},
                {conditionCode, returnCode},
                {"Integer x", "String ret"},
                {"X", "Ret"},
                {value, "one"}};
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
