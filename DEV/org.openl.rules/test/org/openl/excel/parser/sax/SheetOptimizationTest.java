package org.openl.excel.parser.sax;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.excel.parser.ExcelReaderFactory;
import org.openl.excel.parser.FolderUtils;
import org.openl.excel.parser.MergedCell;
import org.openl.excel.parser.SheetDescriptor;

class SheetOptimizationTest {
    @Test
    void readFileWithBigSheets() {
        var reader = ExcelReaderFactory.sequentialFactory()
                .create(FolderUtils.getResourcesFolder() + "big-sheet.xlsx");
        List<? extends SheetDescriptor> sheets = reader.getSheets();
        assertEquals(1, sheets.size());

        var firstSheet = reader.getCells(sheets.getFirst());
        assertEquals(3, firstSheet.length);
        assertEquals(2, firstSheet[0].length);
        assertEquals("Environment", firstSheet[0][0]);
        assertEquals(MergedCell.MERGE_WITH_LEFT, firstSheet[0][1]);
        assertEquals("dependency", firstSheet[1][0]);
        assertEquals("datatypes", firstSheet[1][1]);
    }

    @Test
    void mergedCells() {
        var reader = ExcelReaderFactory.sequentialFactory()
                .create(FolderUtils.getResourcesFolder() + "sheet-optimization.xlsx");
        List<? extends SheetDescriptor> sheets = reader.getSheets();
        assertEquals(3, sheets.size());

        var sheet1 = reader.getCells(sheets.getFirst());
        assertEquals(18, sheet1.length);
        assertEquals(6, sheet1[0].length);

        var sheet2 = reader.getCells(sheets.get(1));
        assertEquals(0, sheet2.length);

        var sheet3 = reader.getCells(sheets.get(2));
        assertEquals(10, sheet3.length);
        assertEquals(20, sheet3[0].length);
        assertEquals("S3", sheet3[5][17]);
        assertEquals(MergedCell.MERGE_WITH_LEFT, sheet3[5][19]);
        assertNull(sheet3[9][19]);
    }

    @Test
    void emptyCellsFarAwayDoNotStretchTheSheet() {
        try (var reader = ExcelReaderFactory.sequentialFactory()
                .create(FolderUtils.getResourcesFolder() + "empty-cells-far-away.xlsx")) {
            List<? extends SheetDescriptor> sheets = reader.getSheets();
            assertEquals(List.of("Dimension", "Blank", "Merge", "Origin", "Below", "Order"),
                    sheets.stream().map(SheetDescriptor::getName).toList());

            for (var sheet : sheets.subList(0, 5)) {
                var name = sheet.getName();
                var cells = reader.getCells(sheet);
                assertEquals(3, cells.length, name);
                assertEquals(2, cells[0].length, name);
                assertEquals("Title", cells[0][0], name);
                assertEquals("d", cells[2][1], name);
                // The grid starts at the first value, wherever the used range the sheet records starts
                var below = "Below".equals(name);
                assertEquals(below ? 1_047_999 : 0, sheet.getFirstRowNum(), name);
                assertEquals(below ? 16_380 : 0, sheet.getFirstColNum(), name);
                // A merged region starting with a value still spans its cells
                assertEquals("Merge".equals(name) ? MergedCell.MERGE_WITH_LEFT : null, cells[0][1], name);
            }

            // An empty merged region is marked where a merged region starting with a value stretched the grid over it
            var order = reader.getCells(sheets.get(5));
            assertEquals(12, order.length);
            assertEquals(5, order[0].length);
            assertEquals(MergedCell.MERGE_WITH_LEFT, order[0][4]);
            assertNull(order[9][2]);
            assertEquals(MergedCell.MERGE_WITH_LEFT, order[9][3]);
            assertEquals("e", order[11][0]);
        }
    }
}
