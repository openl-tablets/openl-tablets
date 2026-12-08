package org.openl.rules.dt.element;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import org.openl.rules.dt.IDecisionTableConstants;
import org.openl.rules.table.ILogicalTable;

/**
 * @author Yury Molchan
 */
class RuleRowTest {

    private static final int ROW = 3;

    private final ILogicalTable table = mock(ILogicalTable.class);
    private final RuleRow ruleRow = new RuleRow(ROW, table);

    @Test
    void the_name_of_a_rule_is_read_from_its_cell_once() {
        nameAt(2, "Senior");

        assertEquals("Senior", ruleRow.getRuleName(2));
        assertEquals("Senior", ruleRow.getRuleName(2));

        verify(table, times(1)).getSubtable(anyInt(), anyInt(), anyInt(), anyInt());
    }

    @Test
    void a_rule_with_an_empty_name_cell_has_an_empty_name() {
        nameAt(0, null);

        assertEquals("", ruleRow.getRuleName(0));
    }

    @Test
    void the_failure_of_reading_the_cell_is_the_one_reported() {
        var failure = new IllegalStateException("The table is closed");
        when(table.getSubtable(anyInt(), anyInt(), anyInt(), anyInt())).thenThrow(failure);

        assertSame(failure, assertThrows(IllegalStateException.class, () -> ruleRow.getRuleName(0)));
    }

    private void nameAt(int column, String name) {
        var cell = mock(ILogicalTable.class, RETURNS_DEEP_STUBS);
        when(cell.getSource().getCell(0, 0).getStringValue()).thenReturn(name);
        when(table.getSubtable(column + IDecisionTableConstants.SERVICE_COLUMNS_NUMBER, ROW, 1, 1)).thenReturn(cell);
    }
}
