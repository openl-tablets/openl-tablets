package org.openl.rules.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;

import org.openl.rules.table.ILogicalTable;

/**
 * The {@code _PK_} values the rows of a Data table are given.
 *
 * @author Yury Molchan
 */
class TablePrimaryKeyTest {

    private final Table table = new Table(mock(ITableModel.class), mock(ILogicalTable.class));

    @Test
    void aValueAnotherRowHasIsNotSet() {
        table.setPrimaryIndexKey(0, "a");
        table.setPrimaryIndexKey(1, "a");

        assertEquals("a", table.getPrimaryIndexKey(0));
        assertNull(table.getPrimaryIndexKey(1));
    }

    @Test
    void aRowGivenAnotherValueGivesUpItsPreviousOne() {
        table.setPrimaryIndexKey(0, "a");
        table.setPrimaryIndexKey(0, "b");
        table.setPrimaryIndexKey(1, "a");

        assertEquals("b", table.getPrimaryIndexKey(0));
        assertEquals("a", table.getPrimaryIndexKey(1));
    }

    @Test
    void aRowGivenItsValueAgainKeepsIt() {
        table.setPrimaryIndexKey(0, "a");
        table.setPrimaryIndexKey(0, "a");
        table.setPrimaryIndexKey(1, "a");

        assertEquals("a", table.getPrimaryIndexKey(0));
        assertNull(table.getPrimaryIndexKey(1));
    }
}
