package org.openl.studio.projects.service.tables.read;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import org.openl.rules.table.IGridTable;

class TableWindowSliceTest {

    @Test
    void aWindowOpeningOnTheFirstRowHoldsTheWholeTable() {
        var table = mock(IGridTable.class);

        assertSame(table, new TableWindow(0, 2).slice(table));
    }

    @Test
    void aWindowOpeningInsideTheTableHoldsTheRowsFromItsFirstRowDown() {
        var table = mock(IGridTable.class);
        var rows = mock(IGridTable.class);
        when(table.getHeight()).thenReturn(5);
        when(table.getRows(2)).thenReturn(rows);

        assertSame(rows, new TableWindow(2, 2).slice(table));
    }

    @Test
    void aWindowOpeningPastTheLastRowHoldsNoTable() {
        var table = mock(IGridTable.class);
        when(table.getHeight()).thenReturn(5);

        assertNull(new TableWindow(5, 0).slice(table));
    }
}
