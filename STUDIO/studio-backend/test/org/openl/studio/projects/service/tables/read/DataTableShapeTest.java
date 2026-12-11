package org.openl.studio.projects.service.tables.read;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.function.Consumer;

import org.apache.poi.ss.usermodel.Sheet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.service.tables.TableTestProjects;

/**
 * A Data or a Test table is read as its records only when it holds a row for each record and a cell for each value.
 * Any other one is read as the grid it is: its records would lose values, and writing them back would overwrite the
 * records below.
 *
 * @author Yury Molchan
 */
class DataTableShapeTest {

    @TempDir
    Path tempDir;

    @Test
    void readsTheRecordsOfATableOfARowForEachRecord() throws Exception {
        var table = people("plain", sheet -> {
            TableTestProjects.row(sheet, 6, 1, "Data Person people");
            TableTestProjects.row(sheet, 7, 1, "name", "phones");
            TableTestProjects.row(sheet, 8, 1, "Name", "Phones");
            TableTestProjects.row(sheet, 9, 1, "Ann", "111");
            TableTestProjects.row(sheet, 10, 1, "Bob", "333");
        });

        assertTrue(new DataTableReader().supports(table));
    }

    @Test
    void readsAsTheGridATableWhoseRecordTakesTwoRows() throws Exception {
        var table = people("merged", sheet -> {
            TableTestProjects.row(sheet, 6, 1, "Data Person people");
            TableTestProjects.row(sheet, 7, 1, "name", "phones");
            TableTestProjects.row(sheet, 8, 1, "Name", "Phones");
            TableTestProjects.row(sheet, 9, 1, "Ann", "111");
            TableTestProjects.row(sheet, 10, 1, null, "222");
            TableTestProjects.row(sheet, 11, 1, "Bob", "333");
            TableTestProjects.merge(sheet, 9, 10, 1, 1);
        });

        // Read as records, Ann would have one phone, and writing her back would put Bob's phone in her second row
        assertFalse(new DataTableReader().supports(table));
    }

    @Test
    void readsAsTheGridATableWrittenTransposed() throws Exception {
        var table = people("transposed", sheet -> {
            TableTestProjects.row(sheet, 6, 1, "Data Person people");
            TableTestProjects.row(sheet, 7, 1, "name", "Name", "Ann", "Bob", "Cid");
            TableTestProjects.row(sheet, 8, 1, "phones", "Phones", "111", "333", "555");
        });

        assertFalse(new DataTableReader().supports(table));
    }

    @Test
    void readsAsTheGridATestTableWhoseCaseTakesTwoRows() throws Exception {
        var path = tempDir.resolve("test");
        var model = TableTestProjects.projectModel(path, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Spreadsheet Integer count(String[] phones)");
            TableTestProjects.row(sheet, 2, 1, "Step", "Value");
            TableTestProjects.row(sheet, 3, 1, "Total", "= length(phones)");
            TableTestProjects.row(sheet, 5, 1, "Test count countTest");
            TableTestProjects.row(sheet, 6, 1, "_res_", "phones");
            TableTestProjects.row(sheet, 7, 1, "Count", "Phones");
            TableTestProjects.row(sheet, 8, 1, "2", "111");
            TableTestProjects.row(sheet, 9, 1, null, "222");
            TableTestProjects.merge(sheet, 8, 9, 1, 1);
        });

        assertFalse(new TestTableReader().supports(TableTestProjects.table(model, "countTest")));
    }

    /** The Data table {@code people} of a module that declares a person of a name and phones. */
    private IOpenLTable people(String name, Consumer<Sheet> data) throws Exception {
        var model = TableTestProjects.projectModel(tempDir.resolve(name), "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Datatype Person");
            TableTestProjects.row(sheet, 2, 1, "String", "name");
            TableTestProjects.row(sheet, 3, 1, "String[]", "phones");
            data.accept(sheet);
        });
        return TableTestProjects.table(model, "people");
    }
}
