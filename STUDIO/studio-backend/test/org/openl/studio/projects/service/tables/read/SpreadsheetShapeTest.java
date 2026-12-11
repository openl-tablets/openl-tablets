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
 * A Spreadsheet table is read as its steps only when each of its cells takes one row and one column. Any other one
 * is read as the grid it is: its steps would lose values, and writing them back would put them into the wrong cells.
 *
 * @author Yury Molchan
 */
class SpreadsheetShapeTest {

    @TempDir
    Path tempDir;

    @Test
    void readsTheStepsOfASpreadsheetWhoseTitleAloneIsMerged() throws Exception {
        var table = spreadsheet("title", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Spreadsheet SpreadsheetResult calc()");
            TableTestProjects.row(sheet, 2, 1, "Step", "Note", "Value");
            TableTestProjects.row(sheet, 3, 1, "A", "first", "= 1");
            TableTestProjects.row(sheet, 4, 1, "B", "second", "= 2");
            TableTestProjects.merge(sheet, 1, 1, 1, 3);
        });

        assertTrue(new SpreadsheetTableReader().supports(table));
    }

    @Test
    void readsAsTheGridASpreadsheetWhoseColumnTakesTwoColumns() throws Exception {
        var table = spreadsheet("legacy", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Spreadsheet SpreadsheetResult calc()");
            TableTestProjects.row(sheet, 2, 1, "Step", "Note", null, "Value");
            TableTestProjects.row(sheet, 3, 1, "A", "first", null, "= 1");
            TableTestProjects.row(sheet, 4, 1, "B", "second", null, "= 2");
            TableTestProjects.merge(sheet, 2, 2, 2, 3);
            TableTestProjects.merge(sheet, 3, 3, 2, 3);
            TableTestProjects.merge(sheet, 4, 4, 2, 3);
        });

        // Read as steps, the Value column would be written into the second column of Note, and then taken out
        assertFalse(new SpreadsheetTableReader().supports(table));
    }

    @Test
    void readsAsTheGridASimpleSpreadsheetWhoseStepTakesTwoRows() throws Exception {
        var table = spreadsheet("simple", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Spreadsheet Integer calc()");
            TableTestProjects.row(sheet, 2, 1, "Step", "Value");
            TableTestProjects.row(sheet, 3, 1, "A", "= 1");
            TableTestProjects.row(sheet, 5, 1, "B", "= 2");
            TableTestProjects.merge(sheet, 3, 4, 1, 1);
            TableTestProjects.merge(sheet, 3, 4, 2, 2);
        });

        // Read as steps, B would be written into the second row of A, and then taken out
        assertFalse(new SimpleSpreadsheetReader().supports(table));
    }

    private IOpenLTable spreadsheet(String name, Consumer<Sheet> content) throws Exception {
        var model = TableTestProjects.projectModel(tempDir.resolve(name), "Rules", content);
        return TableTestProjects.table(model, "calc");
    }
}
