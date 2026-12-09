package org.openl.studio.projects.service.tables.write;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.studio.projects.model.tables.ArgumentView;
import org.openl.studio.projects.model.tables.LookupHeaderView;
import org.openl.studio.projects.model.tables.LookupView;
import org.openl.studio.projects.model.tables.SimpleRuleHeaderView;
import org.openl.studio.projects.model.tables.SimpleRulesView;
import org.openl.studio.projects.model.tables.SmartRulesHeaderView;
import org.openl.studio.projects.model.tables.SmartRulesView;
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

    @Test
    void keepsTheTitlesOfSimpleRulesLeftWithNoRule() throws Exception {
        var project = project("simple", new String[][]{
                {"SimpleRules String Price(String make)", null},
                {"make", "Price"},
                {"Audi", "100"}});

        new SimpleRulesWriter(TableTestProjects.onlyTable(project)).write(SimpleRulesView.builder()
                .name("Price")
                .returnType("String")
                .args(List.of(argument("String", "make")))
                .headers(List.of(SimpleRuleHeaderView.builder().title("make").build(),
                        SimpleRuleHeaderView.builder().title("Price").build()))
                .rules(List.of())
                .build());

        assertEquals(List.of(
                row("SimpleRules String Price(String make)", null),
                row("make", "Price")), rawSource(project));
    }

    @Test
    void keepsTheTitlesOfSmartRulesLeftWithNoRule() throws Exception {
        var project = project("smart", new String[][]{
                {"SmartRules String Price(String make)", null},
                {"make", "Price"},
                {"Audi", "100"}});

        new SmartRulesWriter(TableTestProjects.onlyTable(project)).write(SmartRulesView.builder()
                .name("Price")
                .returnType("String")
                .args(List.of(argument("String", "make")))
                .headers(List.of(SmartRulesHeaderView.builder().title("make").build(),
                        SmartRulesHeaderView.builder().title("Price").build()))
                .rules(List.of())
                .build());

        assertEquals(List.of(
                row("SmartRules String Price(String make)", null),
                row("make", "Price")), rawSource(project));
    }

    @Test
    void writesEmptyCellsForALookupGroupARowLeavesOut() throws Exception {
        var project = project("lookup", new String[][]{{"SmartLookup String Price(String make, String year)"}});
        var year = LookupHeaderView.builder()
                .title("year")
                .children(List.of(LookupHeaderView.builder().title("2020").build(),
                        LookupHeaderView.builder().title("2021").build()))
                .build();
        var rule = new LinkedHashMap<String, Object>();
        rule.put("make", "Audi");

        new LookupWriter(TableTestProjects.onlyTable(project)).write(LookupView.builder()
                .tableType(LookupView.SMART_TABLE_TYPE)
                .name("Price")
                .returnType("String")
                .args(List.of(argument("String", "make"), argument("String", "year")))
                .headers(List.of(LookupHeaderView.builder().title("make").build(), year))
                .rows(List.of(rule))
                .build());

        assertEquals(row("Audi", null, null), rawSource(project).getLast());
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

    private static ArgumentView argument(String type, String name) {
        return ArgumentView.builder().type(type).name(name).build();
    }
}
