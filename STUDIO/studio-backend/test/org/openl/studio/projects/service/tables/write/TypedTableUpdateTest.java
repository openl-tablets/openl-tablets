package org.openl.studio.projects.service.tables.write;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.table.GridRegionUtils;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.projects.model.tables.ArgumentView;
import org.openl.studio.projects.model.tables.DataHeaderView;
import org.openl.studio.projects.model.tables.DataRowView;
import org.openl.studio.projects.model.tables.DataView;
import org.openl.studio.projects.model.tables.LookupAppend;
import org.openl.studio.projects.model.tables.LookupHeaderView;
import org.openl.studio.projects.model.tables.LookupView;
import org.openl.studio.projects.model.tables.SimpleRuleHeaderView;
import org.openl.studio.projects.model.tables.SimpleRulesView;
import org.openl.studio.projects.model.tables.SimpleSpreadsheetAppend;
import org.openl.studio.projects.model.tables.SimpleSpreadsheetView;
import org.openl.studio.projects.model.tables.SmartRulesHeaderView;
import org.openl.studio.projects.model.tables.SmartRulesView;
import org.openl.studio.projects.model.tables.SpreadsheetCellView;
import org.openl.studio.projects.model.tables.SpreadsheetColumnView;
import org.openl.studio.projects.model.tables.SpreadsheetRowView;
import org.openl.studio.projects.model.tables.SpreadsheetStepView;
import org.openl.studio.projects.model.tables.SpreadsheetView;
import org.openl.studio.projects.service.tables.TableTestProjects;
import org.openl.studio.projects.service.tables.read.LookupTableReader;
import org.openl.studio.projects.service.tables.read.SimpleRulesTableReader;
import org.openl.studio.projects.service.tables.read.SimpleSpreadsheetReader;
import org.openl.studio.projects.service.tables.read.SmartRulesTableReader;
import org.openl.studio.projects.service.tables.read.TestTableReader;

/**
 * A table written through the view of its type ends up holding what the view holds: the parts the view no longer
 * names are taken out of the sheet, and a part the view leaves out is written empty.
 *
 * @author Yury Molchan
 */
class TypedTableUpdateTest {

    /** The titles and the rows of a table whose titles are merged down two rows. */
    private static final List<List<String>> TALL_TITLES = List.of(row("Make", "Price"), row(null, null),
            row("Audi", "100"), row("BMW", "200"));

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
    void refusesASpreadsheetWhoseCellsLeaveOutAStepOrAColumn() throws Exception {
        var project = project("cells", new String[][]{
                {"Spreadsheet String Total()", null, null},
                {"Step", "X", "Y"},
                {"A", "a", "b"}});
        var rows = List.of(SpreadsheetRowView.builder().name("A").build(),
                SpreadsheetRowView.builder().name("B").build());
        var columns = List.of(SpreadsheetColumnView.builder().name("X").build(),
                SpreadsheetColumnView.builder().name("Y").build());
        var cell = SpreadsheetCellView.builder().value("e").build();

        for (var cells : List.of(new SpreadsheetCellView[][]{{cell, cell}},
                new SpreadsheetCellView[][]{{cell, cell}, {cell}},
                new SpreadsheetCellView[][]{{cell, cell}, {cell, null}},
                new SpreadsheetCellView[][]{{cell, cell}, null})) {
            var writer = new SpreadsheetTableWriter(TableTestProjects.onlyTable(project));
            var view = SpreadsheetView.builder()
                    .name("Total")
                    .returnType("String")
                    .rows(rows)
                    .columns(columns)
                    .cells(cells)
                    .build();

            var refused = assertThrows(BadRequestException.class, () -> writer.write(view));

            assertEquals("openl.error.400.spreadsheet.cells.mismatch.message", refused.getErrorCode());
        }
        assertEquals(List.of(
                row("Spreadsheet String Total()", null, null),
                row("Step", "X", "Y"),
                row("A", "a", "b")), rawSource(project));
    }

    @Test
    void writesTheStepsOfASpreadsheetLaidAcrossTheColumnsAcrossTheColumns() throws Exception {
        var project = project("across", new String[][]{
                {"Spreadsheet String Total()", null, null},
                {"Step", "A", "B"},
                {"Value", "a", "b"}});
        var read = (SimpleSpreadsheetView) new SimpleSpreadsheetReader().read(TableTestProjects.onlyTable(project));

        new SimpleSpreadsheetTableWriter(TableTestProjects.onlyTable(project)).write(SimpleSpreadsheetView.builder()
                .name("Total")
                .returnType("String")
                .steps(List.of(read.steps.getFirst(), read.steps.getLast(), step("C", "c")))
                .build());

        assertEquals(List.of(
                row("Spreadsheet String Total()", null, null, null),
                row("Step", "A", "B", "C"),
                row("Value", "a", "b", "c")), rawSource(project));
    }

    @Test
    void keepsATestTableWithoutANameWithoutOne() throws Exception {
        var project = project("unnamedTest", new String[][]{
                {"Spreadsheet String Total()", null},
                {"Step", "Value"},
                {"A", "a"},
                {null, null},
                {"Test Total", null},
                {"_res_.$Value$A", null},
                {"A", null},
                {"a", null}});
        var table = TableTestProjects.tableHeaded(TableTestProjects.projectModel(project), "Test Total");

        new TestTableWriter(table).write(new TestTableReader().read(table));

        var headers = TableTestProjects.projectModel(project).getAllTableSyntaxNodes().stream()
                .map(node -> node.getGridTable().getCell(0, 0).getStringValue())
                .toList();
        assertTrue(headers.contains("Test Total"), headers::toString);
    }

    @Test
    void splitsTheCellsOfALookupMergedOverValuesItsRowsNoLongerShare() throws Exception {
        var project = tempDir.resolve("lookupSplit");
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SimpleLookup Double Score(String country, Boolean adequate)");
            TableTestProjects.row(sheet, 2, 1, "Country/Adequate", "yes", "no");
            TableTestProjects.row(sheet, 3, 1, "DE", "1", null);
            TableTestProjects.row(sheet, 4, 1, null, "0.9", "0.5");
            TableTestProjects.row(sheet, 5, 1, "IT", "1", "0.7");
            TableTestProjects.merge(sheet, 1, 1, 1, 3);
            TableTestProjects.merge(sheet, 3, 3, 2, 3);
            TableTestProjects.merge(sheet, 3, 4, 1, 1);
        });
        var table = TableTestProjects.onlyTable(project);
        var read = new LookupTableReader().read(table);

        new LookupWriter(table).write(LookupView.builder()
                .tableType(read.tableType)
                .name(read.name)
                .returnType(read.returnType)
                .args(read.args)
                .headers(read.headers)
                .rows(read.rows.subList(1, read.rows.size()))
                .build());

        var source = rawSource(project);
        assertEquals(List.of(row("DE", "0.9", "0.5"), row("IT", "1", "0.7")), source.subList(2, source.size()));
    }

    @Test
    void keepsTheTitlesASimpleSpreadsheetGivesItsSteps() throws Exception {
        var project = project("titles", new String[][]{
                {"Spreadsheet String Total()", null},
                {"Step", "Formula"},
                {"A", "a"}});

        new SimpleSpreadsheetTableWriter(TableTestProjects.onlyTable(project)).write(SimpleSpreadsheetView.builder()
                .name("Total")
                .returnType("String")
                .steps(List.of(step("A", "b")))
                .build());

        assertEquals(List.of(
                row("Spreadsheet String Total()", null),
                row("Step", "Formula"),
                row("A", "b")), rawSource(project));
    }

    @Test
    void appendsTheStepsOfASpreadsheetLaidAcrossTheColumnsAsColumns() throws Exception {
        var project = project("appended", new String[][]{
                {"Spreadsheet String Total()", null, null},
                {"Step", "A", "B"},
                {"Value", "a", "b"}});

        var append = new SimpleSpreadsheetAppend();
        append.setSteps(List.of(step("C", "c")));

        new SimpleSpreadsheetTableWriter(TableTestProjects.onlyTable(project)).append(append);

        assertEquals(List.of(
                row("Spreadsheet String Total()", null, null, null),
                row("Step", "A", "B", "C"),
                row("Value", "a", "b", "c")), rawSource(project));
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

    /** A value other than the one a formula Excel filled down computes replaces the formula, the first one or not. */
    @ParameterizedTest
    @CsvSource({"true, false", "false, true"})
    void replacesAnExcelFormulaWithAnotherValueWrittenInItsPlace(boolean first, boolean second) throws Exception {
        var project = Files.createDirectories(tempDir.resolve("formula" + first));
        var bytes = new ByteArrayOutputStream();
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Rules");
            TableTestProjects.row(sheet, 1, 1, "Data Boolean flags");
            TableTestProjects.row(sheet, 2, 1, "this");
            TableTestProjects.row(sheet, 3, 1, "Flag");
            sheet.createRow(4).createCell(1).setCellFormula("TRUE()");
            sheet.createRow(5).createCell(1).setCellFormula("TRUE()");
            workbook.write(bytes);
        }
        // Excel fills a formula down as one formula the cells under the first one share
        writeReplacing(bytes.toByteArray(), project.resolve("Rules.xlsx"), "xl/worksheets/sheet1.xml",
                xml -> xml.replace("<c r=\"B5\" s=\"0\"><f>TRUE()</f></c>",
                                "<c r=\"B5\" s=\"0\" t=\"b\">"
                                        + "<f t=\"shared\" si=\"0\" ref=\"B5:B6\">TRUE()</f><v>1</v></c>")
                        .replace("<c r=\"B6\" s=\"0\"><f>TRUE()</f></c>",
                                "<c r=\"B6\" s=\"0\" t=\"b\"><f t=\"shared\" si=\"0\"/><v>1</v></c>"));

        new DataTableWriter(TableTestProjects.onlyTable(project)).write(DataView.builder()
                .name("flags")
                .dataType("Boolean")
                .headers(List.of(DataHeaderView.builder().fieldName("this").displayName("Flag").build()))
                .rows(List.of(DataRowView.builder().values(List.of(first)).build(),
                        DataRowView.builder().values(List.of(second)).build()))
                .build());

        assertEquals(List.of(row("Data Boolean flags"), row("this"), row("Flag"), row(String.valueOf(first)),
                row(String.valueOf(second))), rawSource(project));
    }

    /** Copies a workbook, changing the text of one of its parts. */
    private static void writeReplacing(byte[] workbook, Path target, String part, UnaryOperator<String> change)
            throws IOException {
        try (var in = new ZipInputStream(new ByteArrayInputStream(workbook));
             var out = new ZipOutputStream(Files.newOutputStream(target))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                var content = in.readAllBytes();
                if (entry.getName().equals(part)) {
                    var text = change.apply(new String(content, StandardCharsets.UTF_8));
                    content = text.getBytes(StandardCharsets.UTF_8);
                }
                out.putNextEntry(new ZipEntry(entry.getName()));
                out.write(content);
                out.closeEntry();
            }
        }
    }

    @Test
    void writesTheRecordsOfADataTableUnderAHeaderMergedDownTwoRows() throws Exception {
        var project = tempDir.resolve("data");
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Data String names");
            sheet.createRow(2);
            TableTestProjects.row(sheet, 3, 1, "this");
            TableTestProjects.row(sheet, 4, 1, "Name");
            TableTestProjects.row(sheet, 5, 1, "Audi");
            sheet.addMergedRegion(new CellRangeAddress(1, 2, 1, 1));
        });

        new DataTableWriter(TableTestProjects.onlyTable(project)).write(DataView.builder()
                .name("names")
                .dataType("String")
                .headers(List.of(DataHeaderView.builder().fieldName("this").displayName("Name").build()))
                .rows(List.of(DataRowView.builder().values(List.of("BMW")).build(),
                        DataRowView.builder().values(List.of("Kia")).build()))
                .build());

        assertEquals(List.of(row("Data String names"), row((String) null), row("this"), row("Name"), row("BMW"),
                row("Kia")), rawSource(project));
    }

    @Test
    void appendsARowUnderTheColumnsOfALookupGroup() throws Exception {
        var project = tempDir.resolve("lookupAppend");
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartLookup String Price(String make, String year)");
            TableTestProjects.row(sheet, 2, 1, "make", "year", "year");
            TableTestProjects.row(sheet, 3, 1, "make", "2020", "2021");
            TableTestProjects.row(sheet, 4, 1, "Audi", "100", "110");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 3));
            sheet.addMergedRegion(new CellRangeAddress(2, 3, 1, 1));
            sheet.addMergedRegion(new CellRangeAddress(2, 2, 2, 3));
        });
        var year = new LinkedHashMap<String, Object>();
        year.put("2020", "200");
        year.put("2021", "210");
        var rule = new LinkedHashMap<String, Object>();
        rule.put("make", "BMW");
        rule.put("year", year);
        var appended = new LookupAppend();
        appended.setRows(List.of(rule));

        new LookupWriter(TableTestProjects.onlyTable(project)).append(appended);

        assertEquals(row("BMW", "200", "210"), rawSource(project).getLast());
    }

    @Test
    void writesTheRulesOfASmartRulesUnderTitlesMergedDownTwoRows() throws Exception {
        var project = tallTitles("smartRules", "SmartRules String Price(String make)");

        var table = TableTestProjects.onlyTable(project);
        new SmartRulesWriter(table).write(new SmartRulesTableReader().read(table));

        assertEquals(TALL_TITLES, rawSource(project).stream().skip(1).toList());
    }

    @Test
    void splitsAValueOfASmartRulesMergedOverRulesThatNoLongerShareIt() throws Exception {
        var project = tempDir.resolve("smartSplit");
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules String Price(String make, String year)");
            TableTestProjects.row(sheet, 2, 1, "Make", "Year", "Price");
            TableTestProjects.row(sheet, 3, 1, "Audi", "2020", "100");
            TableTestProjects.row(sheet, 4, 1, null, "2021", "110");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 3));
            sheet.addMergedRegion(new CellRangeAddress(3, 4, 1, 1));
        });
        var table = TableTestProjects.onlyTable(project);
        var view = new SmartRulesTableReader().read(table);
        view.rules.get(1).put("Make", "BMW");

        new SmartRulesWriter(table).write(view);

        assertEquals("[{Make=Audi, Year=2020, Price=100}, {Make=BMW, Year=2021, Price=110}]",
                new SmartRulesTableReader().read(TableTestProjects.onlyTable(project)).rules.toString());
    }

    @Test
    void keepsATextOfASmartRulesMergedOverRulesThatShareIt() throws Exception {
        var project = tempDir.resolve("smartShared");
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules String Price(Boolean used)");
            TableTestProjects.row(sheet, 2, 1, "Used", "Price");
            TableTestProjects.row(sheet, 3, 1, "TRUE", "100");
            TableTestProjects.row(sheet, 4, 1, null, "110");
            TableTestProjects.row(sheet, 5, 1, null, "120");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 2));
            sheet.addMergedRegion(new CellRangeAddress(3, 5, 1, 1));
        });
        var table = TableTestProjects.onlyTable(project);

        new SmartRulesWriter(table).write(new SmartRulesTableReader().read(table));

        assertEquals(2, TableTestProjects.onlyTable(project).getGridTable().getGrid().getNumberOfMergedRegions());
    }

    @Test
    void keepsTheTwoColumnsOfARangeOfASmartRulesNoRuleGivesAValue() throws Exception {
        var project = tempDir.resolve("smartEmptyRange");
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules String Price(String make, Integer age)");
            TableTestProjects.row(sheet, 2, 1, "Make", "Age", null, "Price");
            TableTestProjects.row(sheet, 3, 1, "Audi", null, null, "100");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 4));
            sheet.addMergedRegion(new CellRangeAddress(2, 2, 2, 3));
        });
        var table = TableTestProjects.onlyTable(project);
        var view = new SmartRulesTableReader().read(table);
        // A request gives no widths, and leaves out a range without values, as the API answers it
        view.headers.forEach(header -> header.width = 1);
        view.rules.forEach(rule -> rule.remove("Age"));

        new SmartRulesWriter(table).write(view);

        assertEquals(List.of(
                row("SmartRules String Price(String make, Integer age)", null, null, null),
                row("Make", "Age", null, "Price"),
                row("Audi", null, null, "100")), rawSource(project));
    }

    @Test
    void keepsTheTitleOfARangeOfASmartRulesMergedDownTwoRows() throws Exception {
        var project = tempDir.resolve("smartTallRange");
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules String Price(Integer age, String make)");
            TableTestProjects.row(sheet, 2, 1, "Age", null, "Make", "Price");
            sheet.createRow(3);
            TableTestProjects.row(sheet, 4, 1, "18", "65", "Audi", "100");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 4));
            sheet.addMergedRegion(new CellRangeAddress(2, 3, 1, 2));
            sheet.addMergedRegion(new CellRangeAddress(2, 3, 3, 3));
            sheet.addMergedRegion(new CellRangeAddress(2, 3, 4, 4));
        });
        var table = TableTestProjects.onlyTable(project);

        new SmartRulesWriter(table).write(new SmartRulesTableReader().read(table));

        var age = TableTestProjects.onlyTable(project).getGridTable().getGrid().getRegionStartingAt(1, 2);
        assertEquals(2, age == null ? 1 : GridRegionUtils.height(age));
    }

    @Test
    void writesTheRowsOfALookupUnderTitlesMergedDownTwoRows() throws Exception {
        var project = tallTitles("lookupTall", "SmartLookup String Price(String make, String price)");

        var table = TableTestProjects.onlyTable(project);
        new LookupWriter(table).write(new LookupTableReader().read(table));

        assertEquals(TALL_TITLES, rawSource(project).stream().skip(1).toList());
    }

    @Test
    void writesTheRulesOfASimpleRulesUnderTitlesMergedDownTwoRows() throws Exception {
        var project = tallTitles("simpleRules", "SimpleRules String Price(String make)");

        var table = TableTestProjects.onlyTable(project);
        new SimpleRulesWriter(table).write(new SimpleRulesTableReader().read(table));

        assertEquals(TALL_TITLES, rawSource(project).stream().skip(1).toList());
    }

    @Test
    void writesTheTitlesOfARangeColumnMadeASingleOneIntoTheirOwnCells() throws Exception {
        var project = tempDir.resolve("smartRulesRange");
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules String Price(Integer age)");
            TableTestProjects.row(sheet, 2, 1, "Age", null, "Price");
            TableTestProjects.row(sheet, 3, 1, "18", "65", "low");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 3));
            sheet.addMergedRegion(new CellRangeAddress(2, 2, 1, 2));
        });
        var rule = new LinkedHashMap<String, Object>();
        rule.put("Age", "18");
        rule.put("Price", "low");

        new SmartRulesWriter(TableTestProjects.onlyTable(project)).write(SmartRulesView.builder()
                .name("Price")
                .returnType("String")
                .args(List.of(argument("Integer", "age")))
                .headers(List.of(SmartRulesHeaderView.builder().title("Age").build(),
                        SmartRulesHeaderView.builder().title("Price").build()))
                .rules(List.of(rule))
                .build());

        // Left merged over the two columns of the range, the title of the first would hide the title of the second
        assertEquals(List.of(row("Age", "Price"), row("18", "low")), rawSource(project).stream().skip(1).toList());
    }

    @Test
    void writesTheTitlesOfALookupGroupMadeAColumnIntoTheirOwnCells() throws Exception {
        var project = tempDir.resolve("lookupGroup");
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartLookup String Price(String make, String year)");
            TableTestProjects.row(sheet, 2, 1, "make", "year", "year");
            TableTestProjects.row(sheet, 3, 1, "make", "2020", "2021");
            TableTestProjects.row(sheet, 4, 1, "Audi", "100", "110");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 3));
            sheet.addMergedRegion(new CellRangeAddress(2, 3, 1, 1));
            sheet.addMergedRegion(new CellRangeAddress(2, 2, 2, 3));
        });
        var rule = new LinkedHashMap<String, Object>();
        rule.put("make", "Audi");
        rule.put("year", "2020");
        rule.put("price", "100");

        new LookupWriter(TableTestProjects.onlyTable(project)).write(LookupView.builder()
                .tableType(LookupView.SMART_TABLE_TYPE)
                .name("Price")
                .returnType("String")
                .args(List.of(argument("String", "make"), argument("String", "year")))
                .headers(List.of(LookupHeaderView.builder().title("make").build(),
                        LookupHeaderView.builder().title("year").build(),
                        LookupHeaderView.builder().title("price").build()))
                .rows(List.of(rule))
                .build());

        // Left merged over the two years, the title of the group would hide the title of the next column
        assertEquals(List.of(rule), new LookupTableReader().read(TableTestProjects.onlyTable(project)).rows);
    }

    /** A table of two columns whose titles are merged down two rows, over two rows of values. */
    private Path tallTitles(String name, String header) throws Exception {
        var project = tempDir.resolve(name);
        TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, header);
            TableTestProjects.row(sheet, 2, 1, "Make", "Price");
            TableTestProjects.row(sheet, 4, 1, "Audi", "100");
            TableTestProjects.row(sheet, 5, 1, "BMW", "200");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 2));
            sheet.addMergedRegion(new CellRangeAddress(2, 3, 1, 1));
            sheet.addMergedRegion(new CellRangeAddress(2, 3, 2, 2));
        });
        return project;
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

    private static SpreadsheetStepView step(String name, String value) {
        return SpreadsheetStepView.builder().name(name).value(value).build();
    }

    private static ArgumentView argument(String type, String name) {
        return ArgumentView.builder().type(type).name(name).build();
    }
}
