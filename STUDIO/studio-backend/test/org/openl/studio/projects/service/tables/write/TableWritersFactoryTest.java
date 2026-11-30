package org.openl.studio.projects.service.tables.write;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.table.IWritableGrid;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.projects.model.tables.RawTableCell;
import org.openl.studio.projects.model.tables.RawTableView;
import org.openl.studio.projects.service.tables.TableFormatting;

class TableWritersFactoryTest {

    @Test
    void aSheetWithNoRoomForTheNewTableRefusesIt() {
        var view = RawTableView.builder()
                .source(List.of(List.of(RawTableCell.builder().value("Datatype Full").build())))
                .build();
        var grid = mock(IWritableGrid.class);
        when(grid.findEmptyRect(view.getWidth(), view.getHeight())).thenReturn(null);
        var factory = new TableWritersFactory(mock(TableFormatting.class));

        assertThrows(ConflictException.class, () -> factory.getNewTableWriter(view, grid));
    }
}
