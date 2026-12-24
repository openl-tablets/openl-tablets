package org.openl.excel.parser.sax;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;

import org.apache.poi.xssf.model.StylesTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.table.GridRegion;

/**
 * @author Yury Molchan
 */
class SAXTableStylesTest {

    /** A table of one row and two columns at C3. */
    private final SAXTableStyles styles = new SAXTableStyles(new GridRegion(2, 2, 2, 3),
            new int[][]{{0, 0}},
            new StylesTable(),
            null,
            Map.of(),
            Map.of());

    @Test
    void givesTheStyleAndTheFontOfACellOfTheTable() {
        assertNotNull(styles.getStyle(2, 3));
        assertNotNull(styles.getFont(2, 3));
    }

    @ParameterizedTest
    @CsvSource({"1, 2", "3, 2", "2, 1", "2, 4"})
    void givesNoStyleAndNoFontOutsideTheTable(int row, int column) {
        assertNull(styles.getStyle(row, column));
        assertNull(styles.getFont(row, column));
    }
}
