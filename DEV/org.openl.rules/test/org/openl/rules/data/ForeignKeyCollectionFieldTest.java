package org.openl.rules.data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Array;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.lang.xls.TestWorkbooks;

/**
 * A Data table fills a field of a collection type with the rows of another table its keys refer to, from the rows its
 * key cell is merged over or from the keys of one cell.
 *
 * @author Yury Molchan
 */
class ForeignKeyCollectionFieldTest {

    @TempDir
    Path dir;

    @ParameterizedTest
    @CsvSource({"java.util.Collection, true", "java.util.Collection, false", "java.util.Set, true",
            "java.util.Set, false", "java.util.List, true", "java.util.List, false"})
    void aCollectionFieldIsFilledWithTheReferredRows(String type, boolean mergedRows) throws Exception {
        var node = TestWorkbooks.compileFirstTable(dir, sheet -> {
            String[][] rows = {{"Data Holder holders"},
                    {"name", "items"},
                    {null, ">items"},
                    {"Name", "Items"},
                    mergedRows ? new String[]{"a", "x"} : new String[]{"a", "x,y"},
                    mergedRows ? new String[]{null, "y"} : new String[]{"b", "z"},
                    mergedRows ? new String[]{"b", "z"} : new String[]{},
                    {},
                    {"Data Item items"},
                    {"code"},
                    {"Code"},
                    {"x"},
                    {"y"},
                    {"z"},
                    {},
                    {"Datatype Item"},
                    {"String", "code"},
                    {},
                    {"Datatype Holder"},
                    {"String", "name"},
                    {type, "items"}};
            for (var index = 0; index < rows.length; index++) {
                var row = sheet.createRow(index);
                for (var column = 0; column < rows[index].length; column++) {
                    if (rows[index][column] != null) {
                        row.createCell(column).setCellValue(rows[index][column]);
                    }
                }
            }
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 1));
            if (mergedRows) {
                sheet.addMergedRegion(new CellRangeAddress(4, 5, 0, 0));
            }
        });

        var holders = ((DataOpenField) node.getMember()).getTable().getDataArray();
        assertEquals(List.of("x", "y"), codesOf(Array.get(holders, 0)));
        assertEquals(List.of("z"), codesOf(Array.get(holders, 1)));
    }

    private static List<Object> codesOf(Object holder) throws ReflectiveOperationException {
        var items = (Collection<?>) holder.getClass().getMethod("getItems").invoke(holder);
        var codes = new ArrayList<>();
        for (var item : items) {
            codes.add(item.getClass().getMethod("getCode").invoke(item));
        }
        codes.sort(null);
        return codes;
    }
}
