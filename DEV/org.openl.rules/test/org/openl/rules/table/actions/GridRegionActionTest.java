package org.openl.rules.table.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import org.openl.rules.table.GridTable;
import org.openl.rules.table.xls.XlsSheetGridModel;

/**
 * @author Yury Molchan
 */
class GridRegionActionTest {

    @Test
    void movedRegionDescribesItsNewRange() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var grid = XlsSheetGridModel.of(workbook.createSheet("Rules"));
            var table = new GridTable(1, 2, 3, 3, grid);
            assertEquals("C2:D4", table.getUriParser().getRange());

            new GridRegionAction(table.getRegion(), false, true, GridRegionAction.ActionType.MOVE, 2)
                    .doAction(table);

            assertEquals("C4:D6", table.getUri().substring(table.getUri().indexOf("range=") + 6));
            assertEquals("C4:D6", table.getUriParser().getRange());
        }
    }
}
