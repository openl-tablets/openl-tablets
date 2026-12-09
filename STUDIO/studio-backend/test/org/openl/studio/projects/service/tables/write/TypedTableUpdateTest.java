package org.openl.studio.projects.service.tables.write;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.studio.projects.model.tables.SpreadsheetCellView;
import org.openl.studio.projects.model.tables.SpreadsheetColumnView;
import org.openl.studio.projects.model.tables.SpreadsheetRowView;
import org.openl.studio.projects.model.tables.SpreadsheetView;
import org.openl.studio.projects.service.tables.TableTestProjects;

/**
 * A table written through the view of its type ends up holding what the view holds: the parts the view no longer
 * names are taken out of the sheet, and a part the view leaves out is written empty.
 *
 * @author Yury Molchan
 */
class TypedTableUpdateTest {

    @TempDir
    Path tempDir;

    @Test
    void takesOutTheStepsAndColumnsASpreadsheetNoLongerHas() throws Exception {
        var project = project("spreadsheet", new String[][]{
                {"Spreadsheet String Total()", null, null},
                {"Step", "X", "Y"},
                {"A", "a", "b"},
                {"B", "c", "d"}});

        new SpreadsheetTableWriter(TableTestProjects.onlyTable(project)).write(SpreadsheetView.builder()
                .name("Total")
                .returnType("String")
                .rows(List.of(SpreadsheetRowView.builder().name("A").build()))
                .columns(List.of(SpreadsheetColumnView.builder().name("X").build()))
                .cells(new SpreadsheetCellView[][]{{SpreadsheetCellView.builder().value("e").build()}})
                .build());

        assertEquals(List.of(
                row("Spreadsheet String Total()", null),
                row("Step", "X"),
                row("A", "e")), rawSource(project));
    }

    private Path project(String name, String[][] grid) throws Exception {
        return TableTestProjects.writeProject(tempDir.resolve(name), name, "Rules", grid);
    }

    /** The table's cells as plain text, read back from the workbook the writer saved. */
    private static List<List<String>> rawSource(Path project) {
        return TableTestProjects.rawSource(TableTestProjects.onlyTable(project));
    }

    private static List<String> row(String... cells) {
        return Arrays.asList(cells);
    }
}
