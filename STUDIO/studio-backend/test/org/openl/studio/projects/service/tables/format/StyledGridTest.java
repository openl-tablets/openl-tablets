package org.openl.studio.projects.service.tables.format;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import org.openl.rules.table.GridTable;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.xls.XlsSheetGridModel;
import org.openl.studio.projects.model.tables.RawTableGroups;
import org.openl.studio.projects.model.tables.RawTableRegion;
import org.openl.studio.projects.model.tables.RawTableRole;

/**
 * A table drawn in the OpenL table style looks as the formatter writes it: each cell in the look of its role, with
 * the emphasis of its region.
 *
 * @author Yury Molchan
 */
class StyledGridTest {

    @Test
    void drawsTheCellsReturnedAmongOthersBoldAndTheLocalOnesItalicInTheMutedColour() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Rules");
            var row = sheet.createRow(0);
            for (var column = 0; column < 3; column++) {
                row.createCell(column).setCellValue("v" + column);
            }
            var table = new GridTable(0, 0, 0, 2, XlsSheetGridModel.of(sheet));
            var regions = new TableRegions(List.of(
                    new RawTableRegion(RawTableRole.OUTPUT, null, 0, 0, 0, 0),
                    new RawTableRegion(RawTableRole.OUTPUT, null, 0, 1, 0, 1, true, false),
                    new RawTableRegion(RawTableRole.OUTPUT, null, 0, 2, 0, 2, false, true)),
                    RawTableGroups.NONE, List.of(), Map.of());

            IGridTable styled = StyledGrid.of(table, regions);

            var plain = styled.getCell(0, 0).getFont();
            assertFalse(plain.isBold());
            assertFalse(plain.isItalic());
            assertTrue(styled.getCell(1, 0).getFont().isBold(), "a cell returned among others is bold");
            var local = styled.getCell(2, 0).getFont();
            assertTrue(local.isItalic(), "a local cell is italic");
            assertArrayEquals(TableStyle.Look.MUTED.toOfficeRgb(), local.getFontColor(), "in the muted colour");
        }
    }
}
