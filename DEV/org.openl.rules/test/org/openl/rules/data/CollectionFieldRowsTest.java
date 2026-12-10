package org.openl.rules.data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Array;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.lang.xls.TestWorkbooks;

/**
 * A Data table fills a field of a collection type from the rows its key cell is merged over, or from the values of
 * one cell.
 *
 * @author Yury Molchan
 */
class CollectionFieldRowsTest {

    @TempDir
    Path dir;

    @ParameterizedTest
    @ValueSource(strings = {"java.util.Collection", "java.util.Set"})
    void aCollectionFieldIsFilledFromSeveralRows(String type) throws Exception {
        var node = TestWorkbooks.compileFirstTable(dir, sheet -> {
            String[][] rows = {{"Data Holder holders"},
                    {"name", "values"},
                    {"Name", "Values"},
                    {"a", "x"},
                    {null, "y"},
                    {"b", "z"},
                    {"c", "p,q"},
                    {},
                    {"Datatype Holder"},
                    {"String", "name"},
                    {type, "values"}};
            for (var index = 0; index < rows.length; index++) {
                var row = sheet.createRow(index);
                for (var column = 0; column < rows[index].length; column++) {
                    if (rows[index][column] != null) {
                        row.createCell(column).setCellValue(rows[index][column]);
                    }
                }
            }
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 1));
            sheet.addMergedRegion(new CellRangeAddress(3, 4, 0, 0));
        });

        var holders = ((DataOpenField) node.getMember()).getTable().getDataArray();
        assertEquals(List.of("x", "y"), List.copyOf(valuesOf(Array.get(holders, 0))));
        assertEquals(List.of("z"), List.copyOf(valuesOf(Array.get(holders, 1))));
        assertEquals(List.of("p", "q"), List.copyOf(valuesOf(Array.get(holders, 2))));
    }

    private static Collection<?> valuesOf(Object holder) throws ReflectiveOperationException {
        return (Collection<?>) holder.getClass().getMethod("getValues").invoke(holder);
    }
}
