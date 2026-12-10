package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.poi.ss.SpreadsheetVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.lang.xls.SpreadsheetConstants;

/**
 * Reads the cells and the ranges a table address names, and measures and compares the regions of a sheet.
 */
class GridRegionUtilsTest {

    @ParameterizedTest
    @CsvSource({"A1, 0, 0", "Z9, 25, 8", "AA10, 26, 9", "AZ1, 51, 0", "BA2, 52, 1", "XFD1048576, 16383, 1048575"})
    void readsTheColumnAndTheRowOfACell(String cell, int column, int row) {
        assertEquals(column, GridRegionUtils.getColumn(cell));
        assertEquals(row, GridRegionUtils.getRow(cell));
    }

    @Test
    void refusesACellWithoutARowOrAColumn() {
        assertThrows(IllegalArgumentException.class, () -> GridRegionUtils.getColumn("AB"));
        assertThrows(IllegalArgumentException.class, () -> GridRegionUtils.getRow("AB"));
    }

    @Test
    void readsARangeAndASingleCell() {
        assertEquals(new GridRegion(2, 1, 11, 3), GridRegionUtils.makeRegion("B3:D12"));
        assertEquals(new GridRegion(4, 2, 4, 2), GridRegionUtils.makeRegion("C5"));
    }

    @Test
    void measuresARegion() {
        var region = GridRegionUtils.makeRegion("B3:D12");

        assertEquals(3, GridRegionUtils.width(region));
        assertEquals(10, GridRegionUtils.height(region));
        assertTrue(GridRegionUtils.contains(region, 1, 2));
        assertTrue(GridRegionUtils.contains(region, 3, 11));
        assertFalse(GridRegionUtils.contains(region, 4, 2));
        assertFalse(GridRegionUtils.contains(region, 1, 12));
    }

    @Test
    void findsTheCommonPartOfTwoRegions() {
        var region = GridRegionUtils.makeRegion("B3:D12");

        assertEquals(new GridRegion(9, 3, 11, 3),
                GridRegionUtils.intersect(region, GridRegionUtils.makeRegion("D10:F20")));
        assertTrue(GridRegionUtils.intersects(region, GridRegionUtils.makeRegion("D12")));
        assertEquals(region, GridRegionUtils.intersect(region, GridRegionUtils.makeRegion("A1:Z99")));
    }

    @Test
    void findsNoCommonPartOfRegionsThatOnlyTouch() {
        var region = GridRegionUtils.makeRegion("B3:D12");

        assertNull(GridRegionUtils.intersect(region, GridRegionUtils.makeRegion("E3:F12")));
        assertFalse(GridRegionUtils.intersects(region, GridRegionUtils.makeRegion("E3:F12")));
        assertNull(GridRegionUtils.intersect(region, GridRegionUtils.makeRegion("B13:D14")));
        assertFalse(GridRegionUtils.intersects(region, GridRegionUtils.makeRegion("B13:D14")));
    }

    @Test
    void movesARegion() {
        assertEquals(GridRegionUtils.makeRegion("D2:F11"),
                GridRegionUtils.move(GridRegionUtils.makeRegion("B3:D12"), 2, -1));
    }

    @Test
    void tellsWhetherARegionFitsTheSheet() {
        var xls = new SpreadsheetConstants(SpreadsheetVersion.EXCEL97);

        assertTrue(GridRegionUtils.isValidRegion(GridRegionUtils.makeRegion("A1:IV65536"), xls));
        assertFalse(GridRegionUtils.isValidRegion(GridRegionUtils.makeRegion("A1:IW1"), xls));
        assertFalse(GridRegionUtils.isValidRegion(GridRegionUtils.makeRegion("A1:A65537"), xls));
    }
}
