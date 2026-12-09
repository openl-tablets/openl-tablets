package org.openl.studio.projects.service.tables.write;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNodeAdapter;
import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.GridSplitter;
import org.openl.rules.table.IGrid;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.projects.model.tables.AppendTarget;
import org.openl.studio.projects.model.tables.DeleteTarget;
import org.openl.studio.projects.model.tables.InsertTarget;
import org.openl.studio.projects.model.tables.MergeTarget;
import org.openl.studio.projects.model.tables.RawCellColor;
import org.openl.studio.projects.model.tables.RawCellInput;
import org.openl.studio.projects.model.tables.RawCellStyleInput;
import org.openl.studio.projects.model.tables.RawTableAppend;
import org.openl.studio.projects.model.tables.RawTableCell;
import org.openl.studio.projects.model.tables.RawTableCellStyle;
import org.openl.studio.projects.model.tables.RawTableHorizontalAlign;
import org.openl.studio.projects.model.tables.RawTableSourceAction;
import org.openl.studio.projects.model.tables.RawTableThemeColorName;
import org.openl.studio.projects.model.tables.RawTableView;
import org.openl.studio.projects.model.tables.StyleTarget;
import org.openl.studio.projects.model.tables.UnmergeTarget;
import org.openl.studio.projects.model.tables.UpdateTarget;
import org.openl.studio.projects.service.tables.StyledRead.StyledCell;
import org.openl.studio.projects.service.tables.TableFormatting;
import org.openl.studio.projects.service.tables.TableTestProjects;
import org.openl.studio.projects.service.tables.read.RawTableReader;

/**
 * Verifies the raw-source edits applied by {@link RawTableWriter#apply}. Each test starts from a freshly written
 * spreadsheet, applies one action, reloads the project from disk, and asserts against the reloaded matrix — the
 * in-memory grid is stale after a save.
 */
class RawTableWriterTest {

    private static final String HEADER = "Datatype Greeting";

    @TempDir
    Path tempDir;

    private Path mainProject;

    @BeforeEach
    void setUp() throws IOException {
        mainProject = writeProject("main", new String[][]{
                {HEADER, null, null},
                {"String", "code", "alpha"},
                {"String", "text", "beta"},
                {"int", "hour", "gamma"}
        });
    }

    @Test
    void appendsRowToTheEnd() {
        apply(appendRow(row("double", "rate", "delta")));

        var source = reload(mainProject);
        assertEquals(5, source.size());
        assertEquals("double", value(source, 4, 0));
        assertEquals("rate", value(source, 4, 1));
        assertEquals("delta", value(source, 4, 2));
    }

    @Test
    void writesWhatTheInstallationNotesAboutTheEditIntoTheTableItself() {
        var writer = new RawTableWriter(load(mainProject));
        writer.stampEditWith(Map.of("modifiedBy", "admin"));

        writer.apply(appendRow(row("double", "rate", "delta")));

        // The note rides in the same save as the change it is about, so the table comes back carrying both.
        var source = reload(mainProject);
        assertEquals("properties", value(source, 1, 0));
        assertEquals("modifiedBy", value(source, 1, 1));
        assertEquals("admin", value(source, 1, 2));
        assertEquals("delta", value(source, 5, 2));
    }

    @Test
    void insertsAndRemovesAColumnLeavingThePropertiesWhereTheyAre() {
        stampedApply("admin", updateCell(2, 2, "alpha"));
        // header, properties | modifiedBy | admin, then the three fields

        stampedApply("bob", insertColumn(1, row("", "", "x", "y", "z")));

        var inserted = reload(mainProject);
        assertEquals("properties", value(inserted, 1, 0));
        assertEquals("modifiedBy", value(inserted, 1, 1));
        assertEquals("bob", value(inserted, 1, 2));
        assertEquals("x", value(inserted, 2, 1));
        assertEquals("code", value(inserted, 2, 2));
        assertEquals("String", value(inserted, 3, 0));

        stampedApply("carol", deleteColumn(1));

        var removed = reload(mainProject);
        assertEquals(5, removed.size(), "no property row is added");
        assertEquals("properties", value(removed, 1, 0));
        assertEquals("modifiedBy", value(removed, 1, 1));
        assertEquals("carol", value(removed, 1, 2));
        assertEquals("code", value(removed, 2, 1));
        assertEquals("alpha", value(removed, 2, 2));
    }

    @Test
    void refusesToRemoveAColumnThePropertiesTake() {
        stampedApply("admin", updateCell(2, 2, "alpha"));

        // the properties take three columns, the whole width of the table
        var writer = new RawTableWriter(load(mainProject));
        var removal = deleteColumn(2);
        var error = assertThrows(BadRequestException.class, () -> writer.apply(removal));
        assertEquals("openl.error.400.table.remove.column.properties.message", error.getErrorCode());
    }

    @Test
    void insertsAColumnLeavingThePropertiesWhereARowInsertedBeforeMovedThem() {
        stampedApply("admin", updateCell(2, 2, "alpha"));

        // the row goes above the properties, and the column among the columns they are written in
        apply(List.of(insertRow(1, row("String", "added", "beta")), insertColumn(1, row("", "w", "", "x", "y", "z"))));

        var source = reload(mainProject);
        assertEquals("w", value(source, 1, 1));
        assertEquals("added", value(source, 1, 2));
        assertEquals("properties", value(source, 2, 0));
        assertEquals("modifiedBy", value(source, 2, 1));
        assertEquals("admin", value(source, 2, 2));
        assertEquals("x", value(source, 3, 1));
        assertEquals("code", value(source, 3, 2));
    }

    @Test
    void movesThePropertyRowsAlongTheRowsInsertedAndRemoved() {
        var rows = new TableWriter.PropertyRows(1, 2, 3);
        assertEquals(new TableWriter.PropertyRows(3, 2, 3), rows.rowsInserted(1, 2));
        assertEquals(new TableWriter.PropertyRows(1, 3, 3), rows.rowsInserted(2, 1));
        assertEquals(rows, rows.rowsInserted(3, 1));
        assertEquals(new TableWriter.PropertyRows(0, 2, 3), rows.rowsRemoved(0, 1));
        assertEquals(new TableWriter.PropertyRows(1, 1, 3), rows.rowsRemoved(2, 2));
        assertEquals(rows, rows.rowsRemoved(3, 1));
        assertEquals(TableWriter.PropertyRows.NONE, rows.rowsRemoved(0, 5));
        assertEquals(TableWriter.PropertyRows.NONE, TableWriter.PropertyRows.NONE.rowsInserted(0, 1));
    }

    /** Applies an action to the table as an installation recording who edited it does. */
    private void stampedApply(String author, RawTableSourceAction action) {
        var writer = new RawTableWriter(load(mainProject));
        writer.stampEditWith(Map.of("modifiedBy", author));
        writer.apply(action);
    }

    @Test
    void writesNoteOfAnEditWhereTheInstallationRecordsNothing() {
        apply(appendRow(row("double", "rate", "delta")));

        var source = reload(mainProject);
        // Recording is off by default, and a table nobody asked to be stamped is left as its author wrote it.
        assertEquals("String", value(source, 1, 0));
    }

    @Test
    void insertsRowAtPosition() {
        apply(insertRow(1, row("long", "id", "epsilon")));

        var source = reload(mainProject);
        assertEquals(5, source.size());
        assertEquals("long", value(source, 1, 0));
        assertEquals("id", value(source, 1, 1));
        // the row that previously sat at index 1 is shifted down
        assertEquals("String", value(source, 2, 0));
        assertEquals("code", value(source, 2, 1));
    }

    @Test
    void appliesActionsInTheOrderGivenEachSeeingWhatThePreviousLeft() {
        apply(List.of(
                insertRow(1, row("long", "id", "epsilon")),
                updateCell(2, 2, "alpha-2"),
                deleteRow(3)));

        var source = reload(mainProject);
        // one row added and one taken away, so the table is back to the height it started at
        assertEquals(4, source.size());
        assertEquals("id", value(source, 1, 1));
        // the update addressed the row the insert had shifted down, not the one that stood there before it
        assertEquals("code", value(source, 2, 1));
        assertEquals("alpha-2", value(source, 2, 2));
        // and the delete took the row the insert had shifted to index 3
        assertEquals("hour", value(source, 3, 1));
    }

    @Test
    void writesNothingWhenAnActionOfTheSequenceIsRefused() {
        assertBadRequest(List.of(
                updateCell(1, 2, "alpha-2"),
                deleteRow(9)));

        var source = reload(mainProject);
        assertEquals(4, source.size());
        // the edit that was accepted is not saved either: the sequence is one change
        assertEquals("alpha", value(source, 1, 2));
    }

    @Test
    void setsTheStylingOfEveryCellOfARange() {
        apply(style(1, 0, 3, 2, new RawCellStyleInput(rgb("#FFFF00"), rgb("#FF0000"),
                RawTableHorizontalAlign.CENTER, true, true, true, 2)));

        var source = reloadStyled(mainProject);
        var styled = styleOf(source, 1, 0);
        assertEquals("#ffff00", styled.background());
        assertEquals("#ff0000", styled.color());
        assertEquals(RawTableHorizontalAlign.CENTER, styled.align());
        assertEquals(Boolean.TRUE, styled.bold());
        assertEquals(Boolean.TRUE, styled.italic());
        assertEquals(Boolean.TRUE, styled.underline());
        assertEquals(2, styled.indent().intValue());
        // the far corner of the range carries it too
        assertEquals("#ffff00", styleOf(source, 3, 1).background());
        // and the column just outside the range is left as it was: plain, so it carries no style at all
        assertNull(styleOf(source, 1, 2));
    }

    @Test
    void leavesTheAttributesAStyleDoesNotNameAsTheyStand() {
        apply(style(1, 1, 1, 1, new RawCellStyleInput(null, null, null, true, null, null, null)));
        apply(style(1, 1, 1, 1, new RawCellStyleInput(rgb("#00b050"), null, null, null, null, null, null)));

        var styled = styleOf(reloadStyled(mainProject), 1, 1);
        assertEquals("#00b050", styled.background());
        // the second style named no font weight, so the bold the first one set is still there
        assertEquals(Boolean.TRUE, styled.bold());
    }

    @Test
    void coloursACellOfAWorkbookWithNoThemeInTheColoursOfOffice() {
        apply(style(1, 0, 1, 1, new RawCellStyleInput(theme(RawTableThemeColorName.ACCENT1, 0.6),
                theme(RawTableThemeColorName.DK1, 0.5), null, null, null, null, null)));

        var styled = styleOf(reloadStyled(mainProject), 1, 0);
        assertEquals("#b4c6e7", styled.background(), "Blue, Accent 1, Lighter 60%");
        assertEquals("#808080", styled.color(), "Black, Text 1, Lighter 50%");
    }

    @Test
    void rejectsAColourOutsideThePaletteOfExcel() {
        var green = style(1, 0, 1, 1, new RawCellStyleInput(rgb("#00ff00"), null, null, null, null, null, null));
        var refused = assertThrows(BadRequestException.class, () -> apply(green));

        assertEquals("openl.error.400.table.action.style.colour.not-standard.message", refused.getErrorCode());
        assertNull(styleOf(reloadStyled(mainProject), 1, 0), "Nothing is written");
    }

    @Test
    void rejectsAColourGivenTwoWaysOrNone() {
        for (var colour : List.of(new RawCellColor(RawTableThemeColorName.ACCENT1, null, "#FF0000"),
                new RawCellColor(null, 0.4, "#FF0000"), new RawCellColor(null, null, null))) {
            var coloured = style(1, 0, 1, 1, new RawCellStyleInput(null, colour, null, null, null, null, null));
            var refused = assertThrows(BadRequestException.class, () -> apply(coloured));
            assertEquals("openl.error.400.table.action.style.colour.invalid.message", refused.getErrorCode());
        }
    }

    @Test
    void setsNothingButTheIndentWhileTablesAreFormattedOnSave() {
        var writer = new RawTableWriter(load(mainProject));
        writer.formatOnSave(true);

        var bold = style(1, 0, 1, 1, new RawCellStyleInput(null, null, null, true, null, null, 1));
        var refused = assertThrows(BadRequestException.class, () -> writer.apply(bold));
        assertEquals("openl.error.400.table.action.style.format-on-save.message", refused.getErrorCode());

        var indenting = new RawTableWriter(load(mainProject));
        indenting.formatOnSave(true);
        indenting.apply(style(1, 0, 1, 1, new RawCellStyleInput(null, null, null, null, null, null, 2)));

        assertEquals(2, styleOf(reloadStyled(mainProject), 1, 0).indent().intValue());
    }

    @Test
    void rejectsAStyleThatNamesNoAttribute() {
        assertBadRequest(style(1, 0, 1, 1, new RawCellStyleInput(null, null, null, null, null, null, null)));
    }

    @Test
    void rejectsAStyleRangeReachingOutsideTheTable() {
        assertBadRequest(style(3, 0, 2, 1, new RawCellStyleInput(null, null, null, true, null, null, null)));
    }

    @Test
    void deletesRow() {
        apply(deleteRow(1));

        var source = reload(mainProject);
        assertEquals(3, source.size());
        // the row that previously sat at index 2 is shifted up
        assertEquals("text", value(source, 1, 1));
    }

    @Test
    void appendsColumnToTheEnd() {
        apply(appendColumn(row("a", "b", "c", "d")));

        var source = reload(mainProject);
        assertEquals(4, width(source));
        assertEquals("a", value(source, 0, 3));
        assertEquals("b", value(source, 1, 3));
        assertEquals("d", value(source, 3, 3));
    }

    @Test
    void insertsColumnAtPosition() {
        apply(insertColumn(1, row("p", "q", "r", "s")));

        var source = reload(mainProject);
        assertEquals(4, width(source));
        assertEquals("p", value(source, 0, 1));
        assertEquals("q", value(source, 1, 1));
        // the column that previously sat at index 1 is shifted right
        assertEquals("code", value(source, 1, 2));
    }

    @Test
    void growsTheTableOnceForEachAppendedColumnNotForEachOfItsCells() {
        var writer = new GrowthCountingWriter(load(mainProject));

        writer.apply(appendColumns(List.of(row("a", "b", "c", "d"), row("e", "f", "g", "h"))));

        // The first cell of a column lies past the edge and grows the table; the cells under it are already inside.
        assertEquals(List.of(1, 1), writer.columnsGrown);
        assertEquals(List.of(), writer.rowsGrown);
        assertEquals("h", value(reload(mainProject), 3, 4));
    }

    @Test
    void growsTheTableOnceForEachAppendedRowNotForEachOfItsCells() {
        var writer = new GrowthCountingWriter(load(mainProject));

        writer.apply(appendRows(List.of(row("double", "rate", "delta"), row("long", "id", "epsilon"))));

        assertEquals(List.of(1, 1), writer.rowsGrown);
        assertEquals(List.of(), writer.columnsGrown);
        assertEquals("epsilon", value(reload(mainProject), 5, 2));
    }

    @Test
    void writesTheLastColumnAndTheLastRowWithoutGrowingTheTable() {
        var writer = new GrowthCountingWriter(load(mainProject));

        // A column inserted at the end is laid down before its cells are written, so they are inside the table.
        writer.apply(List.of(
                insertColumn(3, row("p", "q", "r", "s")),
                updateColumn(3, row("p2", "q2", "r2", "s2")),
                updateRow(3, row("int", "minute", "delta", "s3"))));

        assertEquals(List.of(), writer.columnsGrown);
        assertEquals(List.of(), writer.rowsGrown);
        var source = reload(mainProject);
        assertEquals(4, width(source));
        assertEquals(4, source.size());
        assertEquals("q2", value(source, 1, 3));
        assertEquals("s3", value(source, 3, 3));
    }

    @Test
    void readsTheSheetForTheOtherTablesOnceForEveryRowAnEditLaysDown() {
        var table = load(mainProject);

        try (var splits = mockConstruction(GridSplitter.class,
                (splitter, context) -> when(splitter.split()).thenReturn(IGridTable.EMPTY_GRID))) {
            new RawTableWriter(table).apply(List.of(
                    appendRows(List.of(row("double", "rate", "delta"), row("long", "id", "epsilon"))),
                    insertRows(1, List.of(row("int", "a", "x"), row("int", "b", "y")))));

            // Each row grows the table and asks for room around it, yet the sheet is read for the other tables once.
            assertEquals(1, splits.constructed().size());
        }
        assertEquals(8, reload(mainProject).size());
    }

    @Test
    void readsTheSheetForTheOtherTablesOnceForEveryColumnAnEditLaysDown() {
        var table = load(mainProject);

        try (var splits = mockConstruction(GridSplitter.class,
                (splitter, context) -> when(splitter.split()).thenReturn(IGridTable.EMPTY_GRID))) {
            new RawTableWriter(table).apply(List.of(
                    appendColumns(List.of(row("a", "b", "c", "d"), row("e", "f", "g", "h"))),
                    insertColumns(1, List.of(row("p", "q", "r", "s"), row("t", "u", "v", "w")))));

            assertEquals(1, splits.constructed().size());
        }
        assertEquals(7, width(reload(mainProject)));
    }

    @Test
    void writesTheWholeTableWithoutGrowingIt() {
        var table = load(mainProject);
        var writer = new GrowthCountingWriter(table);

        writer.write(new RawTableReader().read(table));

        assertEquals(List.of(), writer.columnsGrown);
        assertEquals(List.of(), writer.rowsGrown);
        assertEquals("gamma", value(reload(mainProject), 3, 2));
    }

    @Test
    void writesTheWholeTableWithoutRewritingTheCellsItKeeps() throws IOException {
        var project = writeProject("kept", new String[][]{
                {"SimpleRules Double Score(Integer level)", null},
                {"Level", "Score"},
                {"007", "1"},
                {"8", "2"}
        });
        var view = new RawTableReader().read(load(project));
        // A client sends back what it read, and changes one score
        view.source.get(3).set(1, cell(20));

        write(project, view.source);

        // Written again, the level kept as a text would become the number 7
        var table = load(project).getGridTable(IXlsTableNames.VIEW_DEVELOPER);
        assertEquals("007", table.getCell(0, 2).getStringValue());
        assertEquals(20, ((Number) value(reload(project), 3, 1)).intValue());
    }

    @Test
    void unmergesThroughAFullUpdateWritingTheValuesSentForTheCoveredCells() throws IOException {
        var project = bankedHeaderProject("unmerge-full");
        var view = new RawTableReader().read(load(project));
        var header = view.source.getFirst().getFirst().value();
        // The header is sent without its span, and its text again for the cells it covered
        view.source.set(0, new ArrayList<>(List.of(cell(header), cell(header), cell(header))));

        write(project, view.source);

        // A covered cell reads as the value of its merged cell, so it was written though it read the same
        var source = reload(project);
        assertEquals(header, value(source, 0, 1));
        assertEquals(header, value(source, 0, 2));
    }

    @Test
    void comparesCellValuesByWhatTheyHold() {
        assertTrue(TableWriter.sameValue(1, 1.0));
        assertTrue(TableWriter.sameValue(Double.NaN, Double.NaN));
        assertTrue(TableWriter.sameValue(new Object[]{1, "a"}, List.of(1.0, "a")));
        assertTrue(TableWriter.sameValue(new Object[]{"US", null}, Arrays.asList("US", null)));
        assertTrue(TableWriter.sameValue(null, null));
        assertFalse(TableWriter.sameValue(1, 2));
        assertFalse(TableWriter.sameValue(new Object[]{1}, List.of(1, 2)));
        assertFalse(TableWriter.sameValue(List.of("a", "b"), List.of("a", "c")));
        assertFalse(TableWriter.sameValue("1", 1));
    }

    /**
     * A cell keeps a number a double does not hold as its text: the same number written again is no change. Another
     * text of the same value, such as one OpenL cannot read, is written over.
     */
    @Test
    void comparesNumberBeyondDoubleWithItsText() {
        assertTrue(TableWriter.sameValue("9007199254740993", 9007199254740993L));
        assertTrue(TableWriter.sameValue("0.66666666666666663", new BigDecimal("0.66666666666666663")));
        assertTrue(TableWriter.sameValue("1E999999999", new BigDecimal("1E+999999999")));
        assertFalse(TableWriter.sameValue("9007199254740995", 9007199254740993L));
        assertFalse(TableWriter.sameValue("abc", 9007199254740993L));
        assertFalse(TableWriter.sameValue("09007199254740993", 9007199254740993L));
        assertFalse(TableWriter.sameValue("9.007199254740993E+15", 9007199254740993L));
        assertFalse(TableWriter.sameValue("1E+999999999", new BigDecimal("1E+999999999")));
        assertFalse(TableWriter.sameValue("9007199254740993", Double.NaN));
        assertFalse(TableWriter.sameValue("9007199254740993", Double.POSITIVE_INFINITY));
        assertFalse(TableWriter.sameValue("9007199254740993", Float.NEGATIVE_INFINITY));
    }

    @Test
    void insertsRowsBlock() {
        // insert two valid datatype rows at position 1, shifting the rest down
        apply(insertRows(1, List.of(row("String", "f1", "d1"), row("String", "f2", "d2"))));

        var source = reload(mainProject);
        assertEquals(6, source.size());
        assertEquals("f1", value(source, 1, 1));
        assertEquals("f2", value(source, 2, 1));
        // the row that previously sat at index 1 is shifted down by two
        assertEquals("code", value(source, 3, 1));
    }

    @Test
    void movesTheRowsUnderAnInsertedBlockOnce() {
        var writer = new MetaInfoSpyingWriter(load(mainProject));

        writer.apply(insertRows(1, List.of(row("int", "a", "x"), row("int", "b", "y"), row("int", "c", "z"))));

        // The table stands from row 2 of the sheet: its rows 2 to 4 end at rows 5 to 7. Every cell there is written
        // twice, cleared as a row past the table and then moved onto. Laying the rows down one at a time would move
        // the rows once for each new row, and write row 5 four times.
        var writes = new HashMap<String, Integer>();
        Mockito.mockingDetails(writer.metaInfoWriter).getInvocations().stream()
                .filter(invocation -> "setMetaInfo".equals(invocation.getMethod().getName()))
                .filter(invocation -> invocation.<Integer>getArgument(0) >= 5)
                .forEach(invocation -> writes.merge(invocation.getArgument(0) + ":" + invocation.getArgument(1), 1,
                        Integer::sum));
        assertEquals(9, writes.size());
        assertEquals(Set.of(2), Set.copyOf(writes.values()));
        var source = reload(mainProject);
        assertEquals("c", value(source, 3, 1));
        assertEquals("hour", value(source, 6, 1));
    }

    @Test
    void insertsColumnsBlock() {
        // insert two full-height columns at position 1, shifting the rest right
        apply(insertColumns(1, List.of(row("p", "q", "r", "s"), row("t", "u", "v", "w"))));

        var source = reload(mainProject);
        assertEquals(5, width(source));
        assertEquals("p", value(source, 0, 1));
        assertEquals("t", value(source, 0, 2));
        // the column that previously sat at index 1 is shifted right by two
        assertEquals("code", value(source, 1, 3));
    }

    @Test
    void insertsRowsAtEndWithRowspanAcrossBlock() {
        apply(insertRows(4, List.of(
                List.of(
                        new RawCellInput("String", null, 2, null),
                        new RawCellInput("group1", null, null, null),
                        new RawCellInput("x1", null, null, null)),
                List.of(
                        new RawCellInput(null, null, null, true),
                        new RawCellInput("group2", null, null, null),
                        new RawCellInput("x2", null, null, null)))));

        var source = reload(mainProject);
        assertEquals(6, source.size());
        assertEquals(Integer.valueOf(2), source.get(4).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(5).getFirst().covered());
        assertEquals("group2", value(source, 5, 1));
    }

    @Test
    void insertsColumnsAtEndWithColspanAcrossBlock() {
        apply(insertColumns(3, List.of(
                List.of(
                        new RawCellInput("group", 2, null, null),
                        new RawCellInput("a", null, null, null),
                        new RawCellInput("b", null, null, null),
                        new RawCellInput("c", null, null, null)),
                List.of(
                        new RawCellInput(null, null, null, true),
                        new RawCellInput("d", null, null, null),
                        new RawCellInput("e", null, null, null),
                        new RawCellInput("f", null, null, null)))));

        var source = reload(mainProject);
        assertEquals(5, width(source));
        assertEquals(Integer.valueOf(2), source.getFirst().get(3).colspan());
        assertEquals(Boolean.TRUE, source.getFirst().get(4).covered());
        assertEquals("f", value(source, 3, 4));
    }

    @Test
    void insertsRowsInsideTableWithoutLosingExistingRowsOrGrowingRowspan() {
        apply(insertRows(2, List.of(
                List.of(
                        new RawCellInput("String", null, 2, null),
                        new RawCellInput("group1", null, null, null),
                        new RawCellInput("x1", null, null, null)),
                List.of(
                        new RawCellInput(null, null, null, true),
                        new RawCellInput("group2", null, null, null),
                        new RawCellInput("x2", null, null, null)))));

        var source = reload(mainProject);
        assertEquals(6, source.size());
        assertEquals(Integer.valueOf(2), source.get(2).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(3).getFirst().covered());
        assertEquals("text", value(source, 4, 1));
        assertEquals("hour", value(source, 5, 1));
    }

    @Test
    void insertsColumnsInsideTableWithoutLosingExistingColumnsOrGrowingColspan() {
        apply(insertColumns(1, List.of(
                List.of(
                        new RawCellInput("group", 2, null, null),
                        new RawCellInput("a", null, null, null),
                        new RawCellInput("b", null, null, null),
                        new RawCellInput("c", null, null, null)),
                List.of(
                        new RawCellInput(null, null, null, true),
                        new RawCellInput("d", null, null, null),
                        new RawCellInput("e", null, null, null),
                        new RawCellInput("f", null, null, null)))));

        var source = reload(mainProject);
        assertEquals(5, width(source));
        assertEquals(Integer.valueOf(2), source.getFirst().get(1).colspan());
        assertEquals(Boolean.TRUE, source.getFirst().get(2).covered());
        assertEquals("code", value(source, 1, 3));
        assertEquals("alpha", value(source, 1, 4));
    }

    @Test
    void rejectsRowBlockNotMatchingWidth() {
        // each row of the block must be as wide as the table
        assertBadRequest(insertRows(1, List.of(row("a", "b"), row("c", "d"))));
    }

    @Test
    void appendsRowsBlock() {
        apply(appendRows(List.of(row("String", "g1", "x1"), row("String", "g2", "x2"))));

        var source = reload(mainProject);
        assertEquals(6, source.size());
        assertEquals("g1", value(source, 4, 1));
        assertEquals("g2", value(source, 5, 1));
    }

    @Test
    void appendsColumnsBlock() {
        apply(appendColumns(List.of(row("a", "b", "c", "d"), row("e", "f", "g", "h"))));

        var source = reload(mainProject);
        assertEquals(5, width(source));
        assertEquals("a", value(source, 0, 3));
        assertEquals("e", value(source, 0, 4));
    }

    @Test
    void appendsRowsWithRowspanAcrossBlock() {
        apply(appendRows(List.of(
                List.of(
                        new RawCellInput("String", null, 2, null),
                        new RawCellInput("group1", null, null, null),
                        new RawCellInput("x1", null, null, null)),
                List.of(
                        new RawCellInput(null, null, null, true),
                        new RawCellInput("group2", null, null, null),
                        new RawCellInput("x2", null, null, null)))));

        var source = reload(mainProject);
        assertEquals(6, source.size());
        assertEquals(Integer.valueOf(2), source.get(4).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(5).getFirst().covered());
        assertEquals("group2", value(source, 5, 1));
    }

    @Test
    void appendsColumnsWithColspanAcrossBlock() {
        apply(appendColumns(List.of(
                List.of(
                        new RawCellInput("group", 2, null, null),
                        new RawCellInput("a", null, null, null),
                        new RawCellInput("b", null, null, null),
                        new RawCellInput("c", null, null, null)),
                List.of(
                        new RawCellInput(null, null, null, true),
                        new RawCellInput("d", null, null, null),
                        new RawCellInput("e", null, null, null),
                        new RawCellInput("f", null, null, null)))));

        var source = reload(mainProject);
        assertEquals(5, width(source));
        assertEquals(Integer.valueOf(2), source.getFirst().get(3).colspan());
        assertEquals(Boolean.TRUE, source.getFirst().get(4).covered());
        assertEquals("f", value(source, 3, 4));
    }

    @Test
    void appendsRowFullyCoveredByEarlierBatchSpans() {
        var coveredRow = List.of(
                new RawCellInput(null, null, null, true),
                new RawCellInput(null, null, null, true),
                new RawCellInput(null, null, null, true));
        apply(appendRows(List.of(
                List.of(
                        new RawCellInput("full block", 3, 2, null),
                        new RawCellInput(null, null, null, true),
                        new RawCellInput(null, null, null, true)),
                coveredRow)));

        var source = reload(mainProject);
        assertEquals(6, source.size());
        assertEquals(Integer.valueOf(2), source.get(4).getFirst().rowspan());
        assertEquals(Integer.valueOf(3), source.get(4).getFirst().colspan());
        assertTrue(source.get(5).stream().allMatch(cell -> Boolean.TRUE.equals(cell.covered())));
    }

    @Test
    void appendsColumnFullyCoveredByEarlierBatchSpans() {
        var coveredColumn = List.of(
                new RawCellInput(null, null, null, true),
                new RawCellInput(null, null, null, true),
                new RawCellInput(null, null, null, true),
                new RawCellInput(null, null, null, true));
        apply(appendColumns(List.of(
                List.of(
                        new RawCellInput("full block", 2, 4, null),
                        new RawCellInput(null, null, null, true),
                        new RawCellInput(null, null, null, true),
                        new RawCellInput(null, null, null, true)),
                coveredColumn)));

        var source = reload(mainProject);
        assertEquals(5, width(source));
        assertEquals(Integer.valueOf(2), source.getFirst().get(3).colspan());
        assertEquals(Integer.valueOf(4), source.getFirst().get(3).rowspan());
        assertTrue(source.stream().allMatch(row -> Boolean.TRUE.equals(row.get(4).covered())));
    }

    @Test
    void rejectsOverlappingSpansDeclaredAcrossBatchRows() {
        assertBadRequest(appendRows(List.of(
                List.of(
                        new RawCellInput("String", null, null, null),
                        new RawCellInput("vertical", null, 2, null),
                        new RawCellInput("x", null, null, null)),
                List.of(
                        new RawCellInput("horizontal", 2, null, null),
                        new RawCellInput(null, null, null, true),
                        new RawCellInput("y", null, null, null)))));

        var source = reload(mainProject);
        assertEquals(4, source.size(), "a rejected batch must not be saved");
    }

    @Test
    void rejectsBatchSpansOutsideProjectedDimensionsWithoutSavingChanges() {
        assertBadRequest(appendRows(List.of(
                List.of(
                        new RawCellInput("String", null, null, null),
                        new RawCellInput("group1", null, 3, null),
                        new RawCellInput("x1", null, null, null)),
                row("String", "group2", "x2"))));
        assertBadRequest(appendColumns(List.of(
                List.of(
                        new RawCellInput("group", 3, null, null),
                        new RawCellInput("a", null, null, null),
                        new RawCellInput("b", null, null, null),
                        new RawCellInput("c", null, null, null)),
                row("d", "e", "f", "g"))));
        assertBadRequest(insertRows(4, List.of(
                List.of(
                        new RawCellInput("String", null, 3, null),
                        new RawCellInput("group1", null, null, null),
                        new RawCellInput("x1", null, null, null)),
                row("String", "group2", "x2"))));
        assertBadRequest(insertColumns(3, List.of(
                List.of(
                        new RawCellInput("group", 3, null, null),
                        new RawCellInput("a", null, null, null),
                        new RawCellInput("b", null, null, null),
                        new RawCellInput("c", null, null, null)),
                row("d", "e", "f", "g"))));

        var source = reload(mainProject);
        assertEquals(4, source.size());
        assertEquals(3, width(source));
        assertEquals("gamma", value(source, 3, 2));
    }

    @Test
    void deletesRowsBlock() {
        apply(deleteRows(1, 2));

        var source = reload(mainProject);
        assertEquals(2, source.size());
        // rows 1-2 removed; the row that was at index 3 shifts up to 1
        assertEquals("int", value(source, 1, 0));
    }

    @Test
    void deletesColumnsBlock() {
        apply(deleteColumns(1, 2));

        var source = reload(mainProject);
        assertEquals(1, width(source));
        assertEquals("String", value(source, 1, 0));
    }

    @Test
    void deletingABlockClearsAFullyContainedMerge() {
        // merge two stacked body cells, then delete exactly that 2-row block; the merge must not linger as an orphan
        apply(merge(1, 0, 2, 1));
        apply(deleteRows(1, 2));

        var source = reload(mainProject);
        assertEquals(2, source.size());
        assertNull(source.get(1).getFirst().rowspan(), "a fully-contained merge must be removed, not left stale");
        assertNull(source.get(1).getFirst().covered());
        assertEquals("int", value(source, 1, 0));
    }

    @Test
    void laysAColumnDownBeforeTheFirstAndWidensTheHeaderOverIt() {
        // The other way round: the bank widens over a column laid down before the one it starts in, and the
        // corner OpenL finds the table by stays where it is.
        apply(merge(0, 0, 1, 3));

        apply(insertColumn(0, List.of(new RawCellInput(null, null, null, true),
                new RawCellInput("long", null, null, null),
                new RawCellInput("id", null, null, null),
                new RawCellInput("epsilon", null, null, null))));

        var source = reload(mainProject);
        assertEquals(4, width(source));
        assertEquals(HEADER, value(source, 0, 0));
        assertEquals(Integer.valueOf(4), source.getFirst().getFirst().colspan());
        assertEquals("long", value(source, 1, 0));
        assertEquals("String", value(source, 1, 1));
    }

    @Test
    void takesAwayTheFirstColumnAndKeepsTheHeaderBankedOverTheTable() {
        // A table's header is one cell banked across every column, as OpenL writes it. Taking the first column
        // away narrows the bank; the header stays where the engine looks for it.
        apply(merge(0, 0, 1, 3));
        apply(deleteColumn(0));

        var source = reload(mainProject);
        assertEquals(2, width(source));
        assertEquals(HEADER, value(source, 0, 0));
        assertEquals(Integer.valueOf(2), source.getFirst().getFirst().colspan());
        // the column that previously sat at index 1 is shifted left
        assertEquals("code", value(source, 1, 0));
    }

    @Test
    void keepsAMergeReachingPastTheColumnsTakenAway() throws IOException {
        var project = writeProject("merged", new String[][]{
                {HEADER, null, null},
                {"String", null, null},
                {"int", "hour", "gamma"}
        });
        apply(project, merge(1, 0, 1, 3));

        apply(project, deleteColumn(1));

        var source = reload(project);
        assertEquals(2, width(source));
        // the merge reached past the column that went, so it narrows rather than being dropped with its value
        assertEquals("String", value(source, 1, 0));
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().colspan());
    }

    @Test
    void growsAMergeOverARowLaidDownInsideIt() throws IOException {
        var project = writeProject("grouped", new String[][]{
                {HEADER, null, null},
                {"String", "group", "alpha"},
                {"String", "group", "beta"},
                {"int", "hour", "gamma"}
        });
        apply(project, merge(1, 1, 2, 1));

        apply(project, insertRow(2, List.of(new RawCellInput("long", null, null, null),
                new RawCellInput(null, null, null, true),
                new RawCellInput("epsilon", null, null, null))));

        var source = reload(project);
        // The merge reaches over the new row rather than breaking in two, so the row has a cell only where
        // the merge leaves it room. A screen drawing the row with a cell there as well puts every cell after
        // it one column out, and each value is then written under the heading of its neighbour.
        assertEquals(Integer.valueOf(3), source.get(1).get(1).rowspan());
        assertEquals(Boolean.TRUE, source.get(2).get(1).covered());
        assertEquals("long", value(source, 2, 0));
        assertEquals("epsilon", value(source, 2, 2));
    }

    @Test
    void laysDownOneRowInsideAGroupMergedInTheFirstColumn() throws IOException {
        var project = writeProject("grouped-first-column", new String[][]{
                {HEADER, null, null},
                {"String", "code", "alpha"},
                {"String", "text", "beta"},
                {"String", "hour", "gamma"},
                {"int", "rate", "delta"}
        });
        apply(project, merge(1, 0, 3, 1));

        apply(project, insertRow(2, List.of(new RawCellInput(null, null, null, true),
                new RawCellInput("id", null, null, null),
                new RawCellInput("epsilon", null, null, null))));

        var source = reload(project);
        // One row was asked for and one row is laid down. Counting the height of the group the first column
        // holds laid down three, of which two stayed blank — and a blank row either splits the table or, once
        // a caller fills it, is written over the rules that stood at those indexes.
        assertEquals(6, source.size());
        assertEquals(Integer.valueOf(4), source.get(1).getFirst().rowspan());
        assertEquals("id", value(source, 2, 1));
        assertEquals("text", value(source, 3, 1));
        assertEquals("rate", value(source, 5, 1));
    }

    @Test
    void laysDownOneColumnBesideOneMergedInTheFirstRow() throws IOException {
        var project = writeProject("grouped-first-row", new String[][]{
                {HEADER, null, null, null},
                {"String", "code", "alpha", "one"},
                {"int", "hour", "gamma", "two"}
        });
        apply(project, merge(0, 1, 1, 2));

        apply(project, insertColumn(1, List.of(new RawCellInput(null, null, null, true),
                new RawCellInput("x", null, null, null),
                new RawCellInput("y", null, null, null))));

        var source = reload(project);
        // As with rows: the width of the merge the first row holds is none of the count's business.
        assertEquals(5, width(source));
        assertEquals("x", value(source, 1, 1));
        assertEquals("code", value(source, 1, 2));
        assertEquals("one", value(source, 1, 4));
    }

    @Test
    void growsAMergeOverAColumnLaidDownInsideIt() throws IOException {
        var project = bankedHeaderProject("banked");

        apply(project, insertColumn(1, List.of(new RawCellInput(null, null, null, true),
                new RawCellInput("one", null, null, null),
                new RawCellInput("two", null, null, null))));

        var source = reload(project);
        assertEquals(Integer.valueOf(4), source.getFirst().getFirst().colspan());
        assertEquals(Boolean.TRUE, source.getFirst().get(1).covered());
        assertEquals("one", value(source, 1, 1));
        assertEquals("code", value(source, 1, 2));
    }

    @Test
    void keepsAMergeReachingPastTheRowsTakenAway() throws IOException {
        var project = writeProject("stacked", new String[][]{
                {HEADER, null, null},
                {"String", "code", "alpha"},
                {"String", "text", "beta"},
                {"String", "hour", "gamma"}
        });
        apply(project, merge(1, 0, 3, 1));

        apply(project, deleteRow(2));

        var source = reload(project);
        // As with columns: the merge reached past the row that went, so it shortens rather than lingering
        // over a row that is no longer beneath it.
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(2).getFirst().covered());
    }

    @Test
    void takesAwayRowsAcrossTwoMergesAndShortensEachByTheRowsItHeld() throws IOException {
        var project = writeProject("two-groups", new String[][]{
                {HEADER, null},
                {"A", "a1"},
                {"A", "a2"},
                {"A", "a3"},
                {"B", "b1"},
                {"B", "b2"},
                {"B", "b3"}
        });
        apply(project, merge(1, 0, 3, 1));
        apply(project, merge(4, 0, 3, 1));

        // The last row of the first group and the first row of the second one.
        apply(project, deleteRows(3, 2));

        var source = reload(project);
        assertEquals(5, source.size());
        // Each group loses only its own row: the first one is not shortened by the whole block.
        assertEquals("A", value(source, 1, 0));
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(2).getFirst().covered());
        // The second group lost the row its value stood on, and keeps the value over the rows it has left.
        assertEquals("B", value(source, 3, 0));
        assertEquals(Integer.valueOf(2), source.get(3).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(4).getFirst().covered());
        assertEquals(List.of("a1", "a2", "b2", "b3"),
                source.subList(1, 5).stream().map(row -> row.get(1).value()).toList());
    }

    @Test
    void takesAwayColumnsAcrossTwoMergesAndLeavesEachItsValue() throws IOException {
        var project = writeProject("two-banks", new String[][]{
                {HEADER, null, null, null},
                {"x", "x", "y", "y"},
                {"a", "b", "c", "d"}
        });
        apply(project, merge(1, 0, 1, 2));
        apply(project, merge(1, 2, 1, 2));

        // The last column of the first bank and the first column of the second one.
        apply(project, deleteColumns(1, 2));

        var source = reload(project);
        assertEquals(2, width(source));
        // Each bank is left one cell wide: no longer a merge, still carrying its value.
        assertEquals("x", value(source, 1, 0));
        assertNull(source.get(1).getFirst().colspan());
        assertEquals("y", value(source, 1, 1));
        assertNull(source.get(1).get(1).covered());
        assertEquals("a", value(source, 2, 0));
        assertEquals("d", value(source, 2, 1));
    }

    @Test
    void refusesToTakeAwayTheRowTheHeaderStandsOn() {
        // Nothing bars the first row itself. What bars this write is that the table would be left starting
        // with a line OpenL does not read as a header, which is a table nobody could find again.
        var deletion = deleteRow(0);
        assertThrows(BadRequestException.class, () -> apply(deletion));

        var source = reload(mainProject);
        assertEquals(4, source.size());
        assertEquals(HEADER, value(source, 0, 0));
    }

    @Test
    void refusesAColumnBeforeTheFirstOneThatLeavesTheHeaderBehind() {
        // The header is banked from the first column, and a column laid down before it moves the bank aside:
        // the corner OpenL finds the table by is left blank.
        apply(merge(0, 0, 1, 3));
        var insertion = insertColumn(0, row(null, "long", "id", "epsilon"));

        assertThrows(BadRequestException.class, () -> apply(insertion));

        var source = reload(mainProject);
        assertEquals(3, width(source));
        assertEquals(HEADER, value(source, 0, 0));
    }

    @Test
    void deletesColumn() {
        apply(deleteColumn(2));

        var source = reload(mainProject);
        assertEquals(2, width(source));
        assertEquals("code", value(source, 1, 1));
    }

    @Test
    void updatesRow() {
        apply(updateRow(2, row("BIGINT", "renamed", "newDefault")));

        var source = reload(mainProject);
        assertEquals(4, source.size());
        assertEquals("BIGINT", value(source, 2, 0));
        assertEquals("renamed", value(source, 2, 1));
        assertEquals("newDefault", value(source, 2, 2));
        // a neighbouring row is left untouched
        assertEquals("String", value(source, 1, 0));
    }

    @Test
    void updatesColumn() {
        apply(updateColumn(1, row("h", "c1", "c2", "c3")));

        var source = reload(mainProject);
        assertEquals(3, width(source));
        assertEquals("c1", value(source, 1, 1));
        assertEquals("c2", value(source, 2, 1));
        assertEquals("c3", value(source, 3, 1));
        // a neighbouring column is left untouched
        assertEquals("String", value(source, 1, 0));
    }

    @Test
    void updatesCell() {
        apply(updateCell(2, 1, "updated"));

        var source = reload(mainProject);
        assertEquals("updated", value(source, 2, 1));
    }

    @Test
    void updatesRange() {
        // overwrite the 2x2 block at (1,1) in place; the table keeps its size and neighbours are untouched
        apply(updateRange(1, 1, List.of(row("X1", "X2"), row("Y1", "Y2"))));

        var source = reload(mainProject);
        assertEquals(4, source.size());
        assertEquals(3, width(source));
        assertEquals("X1", value(source, 1, 1));
        assertEquals("X2", value(source, 1, 2));
        assertEquals("Y1", value(source, 2, 1));
        assertEquals("Y2", value(source, 2, 2));
        assertEquals("String", value(source, 1, 0));
        assertEquals("int", value(source, 3, 0));
    }

    @Test
    void rejectsRangeOutOfBounds() {
        // a 3x3 block at (2,1) runs past the 4x3 table
        assertBadRequest(updateRange(2, 1, List.of(row("a", "b", "c"), row("d", "e", "f"), row("g", "h", "i"))));
    }

    @Test
    void rejectsSingleCellRange() {
        // a 1x1 range is the cell update's job
        assertBadRequest(updateRange(1, 1, List.of(row("x"))));
    }

    @Test
    void rejectsRaggedRange() {
        // rows of unequal length are not a rectangle
        assertBadRequest(updateRange(1, 1, List.of(row("a", "b"), row("c"))));
    }

    @Test
    void rejectsAllBlankRange() {
        // a range that blanks an entire row would split the table, like an all-empty updateRow
        assertBadRequest(updateRange(1, 0, List.of(row(null, null, null))));
    }

    @Test
    void updateRangeKeepsTheMergesItHolds() {
        // The two stacked "String" cells are one merged cell, written back as values only.
        apply(merge(1, 0, 2, 1));
        apply(updateRange(1, 0, List.of(row("long", "code"), List.of(COVERED, input("changed")))));

        var source = reload(mainProject);
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(2).getFirst().covered());
        assertEquals("long", value(source, 1, 0));
        assertEquals("changed", value(source, 2, 1));
    }

    @Test
    void updateRangeTakesALineAKeptMergeCovers() {
        apply(merge(1, 0, 2, 1));
        // The second line of the range holds only the position the kept merge covers, so it is not blank.
        apply(updateRange(1, 0, List.of(row("long"), List.of(COVERED))));

        var source = reload(mainProject);
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().rowspan());
        assertEquals("long", value(source, 1, 0));
    }

    @Test
    void updateRangeRefusesALineLeftBlankByTheSpanReplacingAMerge() {
        // The second row holds nothing but the lower half of the merge.
        apply(List.of(merge(1, 0, 2, 1), updateCell(1, 1, null), updateCell(2, 1, null), updateCell(2, 2, null)));
        // The merge goes, replaced by a span of one row, and nothing holds the second row any longer.
        var update = updateRange(1, 0, List.of(List.of(new RawCellInput("long", 2, null, null), COVERED)));

        var refused = assertThrows(BadRequestException.class, () -> apply(update));
        assertEquals("openl.error.400.table.action.line.all-empty.message", refused.getErrorCode());
        var source = reload(mainProject);
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().rowspan(), "the merge is kept");
        assertEquals("String", value(source, 1, 0));
    }

    @Test
    void updateRangeClearsPartOfAFilledColumn() {
        // The column keeps "hour", and each cleared row keeps its other cells.
        apply(updateRange(1, 1, List.of(row((Object) null), row((Object) null))));

        var source = reload(mainProject);
        assertNull(value(source, 1, 1));
        assertNull(value(source, 2, 1));
        assertEquals("hour", value(source, 3, 1));
        assertEquals("alpha", value(source, 1, 2));
    }

    @Test
    void updateRangeAndCellUpdatesClearAlike() throws IOException {
        var byCells = writeProject("by-cells", new String[][]{
                {HEADER, null, null},
                {"String", "code", "alpha"},
                {"String", "text", "beta"},
                {"int", "hour", "gamma"}
        });

        // The row keeps its type, so clearing its other cells leaves it filled.
        apply(updateRange(2, 1, List.of(row(null, null))));
        apply(byCells, List.of(updateCell(2, 1, null), updateCell(2, 2, null)));

        var byRange = TableTestProjects.rawSource(load(mainProject));
        assertEquals(Arrays.asList("String", null, null), byRange.get(2));
        assertEquals(TableTestProjects.rawSource(load(byCells)), byRange);
    }

    @Test
    void updateRangeKeepsTheCellsItSendsNothingFor() {
        // A missing cell writes nothing, so the row keeps its values and is not blank.
        apply(updateRange(1, 0, List.of(Arrays.asList(null, null, input("omega")))));

        var source = reload(mainProject);
        assertEquals("String", value(source, 1, 0));
        assertEquals("code", value(source, 1, 1));
        assertEquals("omega", value(source, 1, 2));
    }

    @Test
    void updateRangeReplacesTheMergeUnderASpanItNames() {
        apply(List.of(merge(1, 0, 2, 1), updateCell(3, 0, "String")));
        // A span reaching past the range takes the place of the merge it starts on.
        apply(updateRange(1, 0, List.of(List.of(new RawCellInput("String", null, 3, null), input("code")),
                List.of(COVERED, input("text")))));

        var source = reload(mainProject);
        assertEquals(Integer.valueOf(3), source.get(1).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(3).getFirst().covered());
    }

    @Test
    void appendsRowWithInlineMerge() {
        apply(appendRow(List.of(
                new RawCellInput("MERGED", 2, null, null),
                new RawCellInput(null, null, null, true),
                new RawCellInput("tail", null, null, null))));

        var source = reload(mainProject);
        var last = source.size() - 1;
        assertEquals("MERGED", value(source, last, 0));
        assertEquals(Integer.valueOf(2), source.get(last).getFirst().colspan());
        assertEquals(Boolean.TRUE, source.get(last).get(1).covered());
        assertEquals("tail", value(source, last, 2));
    }

    @Test
    void mergesCellRange() {
        // merge the two leftmost cells of the header row (header + blank) into one spanning two columns
        apply(merge(0, 0, 1, 2));

        var source = reload(mainProject);
        assertEquals(Integer.valueOf(2), source.getFirst().getFirst().colspan());
        assertEquals(Boolean.TRUE, source.getFirst().get(1).covered());
    }

    @Test
    void rejectsInvalidMergeRange() {
        // a single cell is not a range
        assertBadRequest(merge(1, 0, 1, 1));
        // a range that leaves the table bounds
        assertBadRequest(merge(0, 0, 99, 99));
    }

    @Test
    void rejectsMergeThatWouldDiscardData() {
        // the two leftmost cells of row 1 hold different values ("String" and "code"); merging would drop one
        assertBadRequest(merge(1, 0, 1, 2));
    }

    @Test
    void mergesEqualAdjacentValues() {
        // rows 1 and 2 of the first column both hold "String", so merging them loses nothing
        apply(merge(1, 0, 2, 1));

        var source = reload(mainProject);
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(2).getFirst().covered());
    }

    @Test
    void mergeBlanksCoveredCells() {
        // merging two equal "String" cells then unmerging must leave the covered cell empty, not a hidden orphan
        apply(merge(1, 0, 2, 1));
        apply(unmerge(1, 0));

        var source = reload(mainProject);
        assertEquals("String", value(source, 1, 0));
        assertNull(source.get(2).getFirst().value(), "the covered cell's orphan value must be cleared by the merge");
    }

    @Test
    void unmergesCellRange() {
        apply(merge(0, 0, 1, 2));
        // pointing at any cell of the merged region unmerges it
        apply(unmerge(0, 1));

        var source = reload(mainProject);
        assertNull(source.getFirst().getFirst().colspan());
        assertNull(source.getFirst().get(1).covered());
    }

    @Test
    void rejectsUnmergeOfPlainCell() {
        assertBadRequest(unmerge(2, 2));
    }

    @Test
    void updateRowKeepsAMergeItStartsDownTheRowsBelow() {
        // A group: one "String" merged over two rows, as a condition of a decision table spans its rules.
        apply(merge(1, 0, 2, 1));
        // The row is written back as values only, the way a client changing one value sends it.
        apply(updateRow(1, row("String", "code", "changed")));

        var source = reload(mainProject);
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().rowspan(), "the group keeps its rows");
        assertEquals(Boolean.TRUE, source.get(2).getFirst().covered());
        assertEquals("changed", value(source, 1, 2));
        assertEquals("text", value(source, 2, 1));
    }

    @Test
    void updateColumnKeepsAMergeItStartsAcrossTheColumnsBeside() {
        // The header is merged over the table, as one value of a lookup spans the columns it answers for.
        apply(merge(0, 0, 1, 3));
        apply(updateColumn(0, row(HEADER, "String", "String", "long")));

        var source = reload(mainProject);
        assertEquals(Integer.valueOf(3), source.getFirst().getFirst().colspan(), "the header keeps its columns");
        assertEquals(Boolean.TRUE, source.getFirst().get(2).covered());
        assertEquals("long", value(source, 3, 0));
    }

    @Test
    void updateRowReplacesAMergeWithTheSpanItNames() {
        apply(List.of(merge(1, 0, 2, 1), updateCell(3, 0, "String")));
        apply(updateRow(1, List.of(new RawCellInput("String", null, 3, null), input("code"), input("alpha"))));

        var source = reload(mainProject);
        assertEquals(Integer.valueOf(3), source.get(1).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(3).getFirst().covered());
    }

    @Test
    void updateRowBlanksTheCellsItsSpanNewlyCovers() {
        apply(List.of(merge(1, 0, 2, 1), updateCell(3, 0, "String")));
        // The value the span newly covers equals the merged one, and is not kept hidden under the merge.
        apply(List.of(updateRow(1, List.of(new RawCellInput("String", null, 3, null), input("code"), input("alpha"))),
                unmerge(1, 0)));

        var source = reload(mainProject);
        assertEquals("String", value(source, 1, 0));
        assertNull(source.get(3).getFirst().value());
    }

    @Test
    void updateRowRefusesASpanHidingAnotherValue() {
        apply(merge(1, 0, 2, 1));
        // Growing the merge over "int" would hide it, as a merge action refuses to.
        var update = updateRow(1, List.of(new RawCellInput("String", null, 3, null), input("code"), input("alpha")));

        var refused = assertThrows(BadRequestException.class, () -> apply(update));
        assertEquals("openl.error.400.table.action.merge.data-loss.message", refused.getErrorCode());
        var source = reload(mainProject);
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().rowspan());
        assertEquals("int", value(source, 3, 0));
    }

    @Test
    void updateRowRefusesAValueUnderTheSpanItLays() {
        // The header is laid over the empty cell beside it, which is given a value of its own in the same row.
        var update = updateRow(0, List.of(new RawCellInput(HEADER, 2, null, null), input("x"), input(null)));

        var refused = assertThrows(BadRequestException.class, () -> apply(update));
        assertEquals("openl.error.400.table.action.cell.under-span.message", refused.getErrorCode());
        var source = reload(mainProject);
        assertNull(source.getFirst().getFirst().colspan());
        assertNull(value(source, 0, 1));
    }

    @Test
    void updateRowTakesAnEmptyCellUnderAMergeAsCovered() {
        // A merge laid by an earlier edit of the same sequence covers the cell the row sends empty, not as covered.
        apply(List.of(merge(1, 0, 2, 1), updateRow(2, row(null, "text", "changed"))));

        var source = reload(mainProject);
        assertEquals(Integer.valueOf(2), source.get(1).getFirst().rowspan());
        assertEquals(Boolean.TRUE, source.get(2).getFirst().covered());
        assertEquals("changed", value(source, 2, 2));
    }

    @Test
    void updateRowRefusesASpanPastTheTable() {
        apply(merge(1, 0, 2, 1));
        var update = updateRow(1, List.of(new RawCellInput("String", null, 50, null), input("code"), input("alpha")));

        var refused = assertThrows(BadRequestException.class, () -> apply(update));
        assertEquals("openl.error.400.table.action.span.out-of-bounds.message", refused.getErrorCode());
        assertEquals(Integer.valueOf(2), reload(mainProject).get(1).getFirst().rowspan());
    }

    @Test
    void updateRowRefusesAValueForACellAMergeItStartsCovers() {
        apply(merge(0, 0, 1, 2));
        // The merge stays, so the cell it covers takes no value of its own.
        var update = updateRow(0, row("Datatype", "q", "r"));

        assertBadRequest(update);
        var source = reload(mainProject);
        assertEquals(Integer.valueOf(2), source.getFirst().getFirst().colspan());
    }

    @Test
    void updateRowWritesTheCellsOfAMergeSplitBeforeIt() {
        apply(merge(0, 0, 1, 2));
        apply(List.of(unmerge(0, 0), updateRow(0, row("Datatype", "q", "r"))));

        var source = reload(mainProject);
        assertNull(source.getFirst().getFirst().colspan());
        assertNull(source.getFirst().get(1).covered());
        assertEquals("Datatype", value(source, 0, 0));
        assertEquals("q", value(source, 0, 1));
        assertEquals("r", value(source, 0, 2));
    }

    @Test
    void rejectsPositionOutOfRange() {
        assertBadRequest(insertRow(99, row("x", "y", "z")));
    }

    @Test
    void rejectsInsertingBeforeTheHeader() {
        // The header must remain the first row, so position 0 is not allowed for insertion.
        assertBadRequest(insertRow(0, row("x", "y", "z")));
        assertBadRequest(insertColumn(0, row("x", "y", "z", "w")));
    }

    @Test
    void rejectsRowWiderThanTable() {
        assertBadRequest(appendRow(row("a", "b", "c", "d")));
    }

    @Test
    void rejectsColumnTallerThanTable() {
        assertBadRequest(appendColumn(row("a", "b", "c", "d", "e")));
    }

    @Test
    void rejectsRowNarrowerThanTable() {
        // fewer cells than the 3 columns must fail rather than leaving the trailing cell empty
        assertBadRequest(appendRow(row("a", "b")));
    }

    @Test
    void rejectsColumnShorterThanTable() {
        // fewer cells than the 4 rows must fail rather than leaving the trailing cell empty
        assertBadRequest(appendColumn(row("a", "b", "c")));
    }

    @Test
    void rejectsInsertColumnShorterThanTable() {
        assertBadRequest(insertColumn(1, row("a", "b", "c")));
    }

    @Test
    void appendsRawRowsWithACellForEveryColumn() {
        appendRaw(List.of(cell("double"), cell("rate"), cell(null)), List.of(cell("long"), cell("id"), cell("delta")));

        var source = reload(mainProject);
        assertEquals(6, source.size());
        assertEquals("rate", value(source, 4, 1));
        assertNull(value(source, 4, 2));
        assertEquals("delta", value(source, 5, 2));
    }

    @Test
    void rejectsAppendedRawRowNarrowerThanTable() {
        // A missing trailing cell is refused rather than written blank, and the rows before it are not written either
        assertRefusedForWidth(List.of(cell("double"), cell("rate"), cell("delta")), List.of(cell("long"), cell("id")));

        assertEquals(4, reload(mainProject).size(), "Nothing is written");
    }

    @Test
    void rejectsABlankAppendedRawRowNarrowerThanTableForItsWidth() {
        assertRefusedForWidth(List.of(cell(null), cell("")));
    }

    @Test
    void rejectsAppendedRawRowWiderThanTable() {
        assertRefusedForWidth(List.of(cell("double"), cell("rate"), cell("delta"), cell("extra")));

        assertEquals(3, width(reload(mainProject)), "The table keeps its width");
    }

    @Test
    void rejectsEmptyCells() {
        // an empty block (no lines) is rejected
        assertBadRequest(appendRows(List.of()));
    }

    @Test
    void rejectsEmptyUpdateCells() {
        // an empty cell list for a row update is rejected
        assertBadRequest(updateRow(1, List.of()));
    }

    @Test
    void writesARowAndAColumnWhoseOnlyValueStandsWhereTheyCross() throws IOException {
        // The header is banked across the table, so the column laid down between two others is inside it and
        // stays part of the table holding nothing of its own. Neither of the two lines holds anything: the value
        // they are laid down for stands where they cross, and it belongs to whichever is written second. Asked
        // of each action apart, the one written first is blank whichever way round the pair is sent.
        var project = bankedHeaderProject("crossing");

        apply(project, List.of(
                insertColumns(1, List.of(row(null, null, null))),
                insertRows(3, List.of(row(null, "k", null, null)))));

        var source = reload(project);
        assertEquals(4, source.size(), "the row is laid down");
        assertEquals(4, source.get(1).size(), "the column is laid down");
        assertEquals("k", value(source, 3, 1), "and the value stands where they cross");
        assertEquals("code", value(source, 1, 2), "the columns it was laid down before are pushed aside");
    }

    @Test
    void rejectsABlankRowNothingReachesOver() throws IOException {
        var project = bankedHeaderProject("row-first");

        // The header is banked across the columns, so it reaches over a column laid down between them — but
        // nothing of this table is banked down its rows, so a blank row is held by nothing and is refused. The
        // Editor lays its columns down before its rows for exactly this reason, and gives the row the value.
        var actions = List.of(
                insertRows(3, List.of(row(null, null, null))),
                insertColumns(1, List.of(row(null, null, null, "k"))));

        assertThrows(BadRequestException.class, () -> apply(project, actions));
    }

    @Test
    void laysDownSeveralBlankColumnsInsideTheHeaderBankedOverTheLastColumn() throws IOException {
        // The header is banked over the three columns. Two columns laid down before the last one go in one after
        // another, the second beside the first, so the bank widens over both: neither ends the table blank.
        var project = bankedHeaderProject("two-columns");

        apply(project, List.of(
                insertColumns(2, List.of(row(null, null, null), row(null, null, null))),
                insertRows(3, List.of(row(null, null, "k", "m", null)))));

        var source = reload(project);
        assertEquals(5, source.get(1).size(), "both columns are laid down");
        assertEquals("k", value(source, 3, 2));
        assertEquals("m", value(source, 3, 3));
        assertEquals("alpha", value(source, 1, 4), "the last column is pushed aside");
    }

    @Test
    void rejectsABlankLineNoMergeOfTheTableReachesOver() {
        // The header of this table is written into one cell and banked across nothing, so a column laid down
        // beside it is held by nothing at all: blank, it would end the table where it stands.
        assertBadRequest(insertColumns(1, List.of(row(null, null, null, null))));
    }

    @Test
    void rejectsAllEmptyWrittenLine() {
        // a fully blank inserted/appended line would become a table-splitting blank line
        assertBadRequest(insertRows(1, List.of(row(null, null, null))));
        assertBadRequest(appendRow(row("", "", "")));
    }

    @Test
    void rejectsAllCoveredWrittenLine() {
        // a line of only covered placeholders writes nothing: the writer skips covered cells, so an append is a no-op
        // and an insert leaves a table-splitting blank line. At least one non-covered value/span cell is required.
        var allCovered = List.of(
                new RawCellInput(null, null, null, true),
                new RawCellInput(null, null, null, true),
                new RawCellInput(null, null, null, true));
        assertBadRequest(appendRow(allCovered));
        assertBadRequest(insertRows(1, List.of(allCovered)));
    }

    @Test
    void rejectsNullLineInBlock() {
        // a null row inside a block is rejected with 400, not a NullPointerException (500)
        assertBadRequest(insertRows(1, Arrays.asList(row("a", "b", "c"), null)));
        assertBadRequest(updateRange(1, 1, Arrays.asList(row("a", "b"), null)));
    }

    @Test
    void rejectsCellUpdatesThatBlankAWholeRow() {
        // Clearing a row one cell at a time leaves it blank on the last one, which would end the table there and
        // drop every row below it. The first two clears are legitimate; the last one is refused.
        apply(updateCell(2, 0, null));
        apply(updateCell(2, 1, null));
        assertBadRequest(updateCell(2, 2, null));

        var source = reload(mainProject);
        assertEquals(4, source.size(), "the refused update must leave the table as it was");
        assertEquals("beta", value(source, 2, 2));
    }

    @Test
    void rejectsCellUpdatesThatBlankAWholeColumn() {
        // The same, one column over: a blank column cuts the table off before the columns beyond it.
        apply(updateCell(1, 1, null));
        apply(updateCell(2, 1, null));
        assertBadRequest(updateCell(3, 1, null));

        var source = reload(mainProject);
        assertEquals(3, width(source), "the refused update must leave the table as it was");
        assertEquals("hour", value(source, 3, 1));
    }

    @Test
    void rejectsRangeUpdateThatBlanksAWholeColumn() {
        // Every row of the block keeps a value, so the block itself is not blank — the column it blanks is.
        assertBadRequest(updateRange(1, 1, List.of(
                row(null, "alpha"),
                row(null, "beta"),
                row(null, "gamma"))));
    }

    @Test
    void rejectsFullUpdateWithABlankColumn() {
        // A complete matrix whose middle column is blank in every row: the rows pass their own check, and the
        // table would still be cut off before the third column.
        var withBlankColumn = List.of(
                List.of(cell("Datatype Greeting"), cell(null), cell(null)),
                List.of(cell("String"), cell(null), cell("alpha")),
                List.of(cell("String"), cell(null), cell("beta")));

        assertThrows(BadRequestException.class, () -> write(mainProject, withBlankColumn));

        var source = reload(mainProject);
        assertEquals(4, source.size(), "the refused update must leave the table as it was");
        assertEquals("code", value(source, 1, 1));
    }

    @Test
    void rejectsCreateThatLeavesNothingUnderTheHeader() throws IOException {
        // The header fills one cell and the first row holds nothing under it, so OpenL would read the header alone.
        var project = writeProject("create-cut-under-header", new String[][]{{"Environment"}});
        var cutUnderHeader = List.of(
                List.of(cell("Datatype CutUnderHeader"), cell(null)),
                List.of(cell(null), cell("String field1")),
                List.of(cell("String"), cell("field2")));

        var refused = assertThrows(BadRequestException.class,
                () -> create(project, "CutUnderHeader", cutUnderHeader));
        assertEquals("openl.error.400.table.action.line.cut-off.message", refused.getErrorCode());
    }

    @Test
    void writesATableWhoseTopLeftCellIsEmpty() throws IOException {
        // The rows under the header reach left of it, so OpenL reads the table from the empty cell beside the header.
        var project = writeProject("empty-corner", new String[][]{
                {null, "Datatype Greeting", null},
                {"String", "code", "alpha"},
                {"int", "hour", "gamma"}
        });

        apply(project, updateCell(1, 2, "omega"));

        var source = reload(project);
        assertNull(value(source, 0, 0));
        assertEquals("omega", value(source, 1, 2));
    }

    @Test
    void rejectsCellUpdateThatLeavesAColumnApartOfATableReadFromAnEmptyCorner() throws IOException {
        // Only "code" joins the first column to the header. Cleared, it leaves the first column a table of its own.
        var project = writeProject("empty-corner-apart", new String[][]{
                {null, null, "Datatype Greeting"},
                {"String", "code", "alpha"},
                {"int", null, "gamma"}
        });

        var update = updateCell(1, 1, null);
        var refused = assertThrows(BadRequestException.class, () -> apply(project, update));
        assertEquals("openl.error.400.table.action.line.all-empty.message", refused.getErrorCode());
        assertEquals("code", value(reload(project), 1, 1));
    }

    @Test
    void rejectsCellUpdateThatLeavesNothingUnderTheHeader() {
        // The header fills one cell. Cleared, the first cell of the first row would end the table at the header,
        // though no row or column of the table is blank.
        var update = updateCell(1, 0, null);
        var refused = assertThrows(BadRequestException.class, () -> apply(update));
        assertEquals("openl.error.400.table.action.line.cut-off.message", refused.getErrorCode());

        var source = reload(mainProject);
        assertEquals(4, source.size(), "the refused update must leave the table as it was");
        assertEquals(3, width(source));
        assertEquals("String", value(source, 1, 0));
    }

    @Test
    void rejectsCreateWithABlankColumn() throws IOException {
        // The table is laid out into a sheet of its own, and the middle column of the matrix reaches it blank.
        var project = writeProject("create-blank-column", new String[][]{{"Environment"}});
        var withBlankColumn = List.of(
                List.of(cell("Datatype BlankColumnCheck"), cell(null), cell(null)),
                List.of(cell("String field1"), cell(null), cell("String field2")));

        assertThrows(BadRequestException.class, () -> create(project, "BlankColumn", withBlankColumn));
    }

    @Test
    void rejectsActionThatBreaksTheHeader() {
        // an action that rewrites the header to an unrecognized keyword is rejected (mirrors create/update validation)
        assertBadRequest(updateCell(0, 0, "NotATableType"));
    }

    @Test
    void rejectsCellOutOfBounds() {
        assertBadRequest(updateCell(99, 0, "x"));
    }

    @Test
    void deletesColumnUnderMergedHeader() throws IOException {
        // Header row spans all 3 columns (a common rule/datatype layout); deleting a column must still shrink the
        // table to 2 columns and resize the header merge, not just blank the column.
        var project = writeProjectWithMergedHeader("merged", new String[][]{
                {"Header Spanning All", null, null},
                {"a", "b", "c"},
                {"d", "e", "f"}
        });
        new RawTableWriter(load(project)).apply(deleteColumn(2));

        var source = reload(project);
        assertEquals(2, width(source), "the column must be removed, leaving 2 columns");
        assertEquals("a", value(source, 1, 0));
        assertEquals("b", value(source, 1, 1));
        // header still spans the remaining columns
        assertEquals(Integer.valueOf(2), source.getFirst().getFirst().colspan());
    }

    @Test
    void rejectsUpdatingACellHiddenByASpanningHeader() throws IOException {
        // The row-0 cell of column 2 is hidden under the spanning header; writing a value there must be rejected
        // (consistent with updateCell), not silently dropped. Such positions are marked with "covered": true instead.
        var project = writeProjectWithMergedHeader("masked", new String[][]{
                {"Header Spanning All", null, null},
                {"a", "b", "c"},
                {"d", "e", "f"}
        });
        assertBadRequest(project, updateColumn(2, row("masked-top", "C2", "F2")));
    }

    @Test
    void rejectsDeletingTheLastLine() throws IOException {
        var single = writeProject("single", new String[][]{{"Environment"}});

        assertBadRequest(single, deleteRow(0));
        assertBadRequest(single, deleteColumn(0));
    }

    @Test
    void rejectsDeletingHeaderLine() {
        // Neither line is barred for being the first. What bars these two is that this table's header stands in
        // one cell at the corner, and either write would leave a table OpenL cannot read a header from — unlike
        // a header banked across the table, which narrows with the first column and stays where it began.
        assertBadRequest(deleteRow(0));
        assertBadRequest(deleteColumn(0));
    }

    @Test
    void deletesTable() throws Exception {
        var project = writeProject("two-tables", new String[][]{
                {"Datatype First", null, null},
                {"String", "a", "x"},
                {null, null, null},
                {"Datatype Second", null, null},
                {"String", "b", "y"}
        });
        assertEquals(2, loadTables(project).size(), "project must start with two tables");

        new RawTableWriter(tableByHeader(project, "Datatype First")).delete();

        var headers = loadTables(project).stream()
                .map(table -> readSource(table).getFirst().getFirst().value())
                .toList();
        assertEquals(List.of("Datatype Second"), headers, "only the other table must remain");
    }

    @Test
    void deletesTableWithMergedHeader() throws Exception {
        var project = writeProjectWithMergedHeader("merged-delete", new String[][]{
                {"Header Spanning All", null, null},
                {"a", "b", "c"}
        });
        new RawTableWriter(load(project)).delete();

        try (var in = Files.newInputStream(project.resolve("merged-delete.xlsx"));
                var workbook = new XSSFWorkbook(in)) {
            assertEquals(0, workbook.getSheetAt(0).getNumMergedRegions(),
                    "the header merge must be removed together with the table");
        }
    }

    private void apply(RawTableSourceAction action) {
        new RawTableWriter(load(mainProject)).apply(action);
    }

    private static RawCellColor rgb(String rgb) {
        return new RawCellColor(null, null, rgb);
    }

    private static RawCellColor theme(RawTableThemeColorName name, double tint) {
        return new RawCellColor(name, tint, null);
    }

    private void apply(List<RawTableSourceAction> actions) {
        new RawTableWriter(load(mainProject)).apply(actions);
    }

    private void apply(Path project, RawTableSourceAction action) {
        new RawTableWriter(load(project)).apply(action);
    }

    private void apply(Path project, List<RawTableSourceAction> actions) {
        new RawTableWriter(load(project)).apply(actions);
    }

    /** Append the rows the way {@code POST /tables/{tableId}/lines} does. */
    @SafeVarargs
    private void appendRaw(List<RawTableCell>... rows) {
        var append = new RawTableAppend();
        append.setRows(List.of(rows));
        new RawTableWriter(load(mainProject)).append(append);
    }

    /** Append the rows and expect the refusal of a row that has not one cell per column of the table. */
    @SafeVarargs
    private void assertRefusedForWidth(List<RawTableCell>... rows) {
        var refused = assertThrows(BadRequestException.class, () -> appendRaw(rows));

        assertEquals("openl.error.400.table.action.row.width.message", refused.getErrorCode());
    }

    private void write(Path project, List<List<RawTableCell>> source) {
        new RawTableWriter(load(project)).write(RawTableView.builder().source(source).build());
    }

    /** Write the matrix into a sheet of its own, the way the create endpoint does. */
    private static void create(Path project, String sheetName, List<List<RawTableCell>> source) {
        var view = RawTableView.builder().source(source).build();
        var grid = TableTestProjects.sheetGrid(project, sheetName);
        var factory = new TableWritersFactory(mock(TableFormatting.class));
        ((RawTableWriter) factory.getNewTableWriter(view, grid)).write(view);
    }

    private static RawTableCell cell(Object value) {
        return RawTableCell.builder().value(value).build();
    }

    private void assertBadRequest(RawTableSourceAction action) {
        assertThrows(BadRequestException.class, () -> apply(action));
    }

    private void assertBadRequest(List<RawTableSourceAction> actions) {
        assertThrows(BadRequestException.class, () -> apply(actions));
    }

    private void assertBadRequest(Path project, RawTableSourceAction action) {
        assertThrows(BadRequestException.class, () -> apply(project, action));
    }

    private List<List<RawTableCell>> reload(Path project) {
        return readSource(load(project));
    }

    /** The table read back with the styling attached, which the plain read leaves out. */
    private List<List<StyledCell>> reloadStyled(Path project) {
        return TableTestProjects.styledSource(load(project));
    }

    private static RawTableCellStyle styleOf(List<List<StyledCell>> source, int row, int col) {
        return source.get(row).get(col).style();
    }

    private static List<List<RawTableCell>> readSource(IOpenLTable table) {
        var view = new RawTableReader().read(table);
        return view.source;
    }

    private static Object value(List<List<RawTableCell>> source, int row, int col) {
        return source.get(row).get(col).value();
    }

    private static int width(List<List<RawTableCell>> source) {
        return source.getFirst().size();
    }

    private static final RawCellInput COVERED = new RawCellInput(null, null, null, true);

    private static RawCellInput input(Object value) {
        return new RawCellInput(value, null, null, null);
    }

    private static List<RawCellInput> row(Object... values) {
        return Arrays.stream(values)
                .map(v -> new RawCellInput(v, null, null, null))
                .toList();
    }

    // Thin factories so the call sites read clearly. The single-line helpers wrap one line into a one-line block, so
    // the existing single-line tests now exercise the block variants.

    private static RawTableSourceAction appendRow(List<RawCellInput> cells) {
        return appendRows(List.of(cells));
    }

    private static RawTableSourceAction appendColumn(List<RawCellInput> cells) {
        return appendColumns(List.of(cells));
    }

    private static RawTableSourceAction appendRows(List<List<RawCellInput>> cells) {
        return new RawTableSourceAction.Append(new AppendTarget.Rows(cells));
    }

    private static RawTableSourceAction appendColumns(List<List<RawCellInput>> cells) {
        return new RawTableSourceAction.Append(new AppendTarget.Columns(cells));
    }

    private static RawTableSourceAction insertRow(int position, List<RawCellInput> cells) {
        return insertRows(position, List.of(cells));
    }

    private static RawTableSourceAction insertColumn(int position, List<RawCellInput> cells) {
        return insertColumns(position, List.of(cells));
    }

    private static RawTableSourceAction insertRows(int position, List<List<RawCellInput>> cells) {
        return new RawTableSourceAction.Insert(new InsertTarget.Rows(position, cells));
    }

    private static RawTableSourceAction insertColumns(int position, List<List<RawCellInput>> cells) {
        return new RawTableSourceAction.Insert(new InsertTarget.Columns(position, cells));
    }

    private static RawTableSourceAction deleteRow(int position) {
        return deleteRows(position, 1);
    }

    private static RawTableSourceAction deleteColumn(int position) {
        return deleteColumns(position, 1);
    }

    private static RawTableSourceAction deleteRows(int position, int count) {
        return new RawTableSourceAction.Delete(new DeleteTarget.Rows(position, count));
    }

    private static RawTableSourceAction deleteColumns(int position, int count) {
        return new RawTableSourceAction.Delete(new DeleteTarget.Columns(position, count));
    }

    private static RawTableSourceAction updateRow(int position, List<RawCellInput> cells) {
        return new RawTableSourceAction.Update(new UpdateTarget.Row(position, cells));
    }

    private static RawTableSourceAction updateColumn(int position, List<RawCellInput> cells) {
        return new RawTableSourceAction.Update(new UpdateTarget.Column(position, cells));
    }

    private static RawTableSourceAction updateCell(int row, int column, Object value) {
        return new RawTableSourceAction.Update(new UpdateTarget.Cell(row, column, value));
    }

    private static RawTableSourceAction updateRange(int row, int column, List<List<RawCellInput>> cells) {
        return new RawTableSourceAction.Update(new UpdateTarget.Range(row, column, cells));
    }

    private static RawTableSourceAction merge(int row, int column, int rowspan, int colspan) {
        return new RawTableSourceAction.Merge(new MergeTarget.Cells(row, column, rowspan, colspan));
    }

    private static RawTableSourceAction style(int row, int column, int rowspan, int colspan,
            RawCellStyleInput style) {
        return new RawTableSourceAction.Style(new StyleTarget.Cells(row, column, rowspan, colspan, style));
    }

    private static RawTableSourceAction unmerge(int row, int column) {
        return new RawTableSourceAction.Unmerge(new UnmergeTarget.Cells(row, column));
    }

    /**
     * Resolve the single-module project at {@code dir} and return its first table.
     */
    private static IOpenLTable load(Path dir) {
        for (TableSyntaxNode tsn : TableTestProjects.projectModel(dir).getAllTableSyntaxNodes()) {
            var table = new TableSyntaxNodeAdapter(tsn);
            if (table.getGridTable(IXlsTableNames.VIEW_DEVELOPER) != null) {
                return table;
            }
        }
        throw new IllegalStateException("No table resolved in " + dir);
    }

    private Path writeProject(String name, String[][] grid) throws IOException {
        return TableTestProjects.writeProject(tempDir.resolve(name), name, name, grid);
    }

    /** A project holding one table whose header is banked across every column of it. */
    private Path bankedHeaderProject(String name) throws IOException {
        return writeProjectWithMergedHeader(name, new String[][]{
                {HEADER, null, null},
                {"String", "code", "alpha"},
                {"String", "text", "beta"}
        });
    }

    private Path writeProjectWithMergedHeader(String name, String[][] grid) throws IOException {
        return TableTestProjects.writeProjectWithMergedHeader(tempDir.resolve(name), name, name, grid);
    }

    private static final Path FIXTURE = Path.of("test-resources/org/openl/rules/table/TableLogicTest.xlsx");

    @Test
    void updateDropsMergesRemovedFromTheSource(@TempDir Path projectDir) throws Exception {
        Files.copy(FIXTURE, projectDir.resolve("TableLogicTest.xlsx"));

        // Flatten a merged table and write it back (which saves the workbook to disk).
        var table = firstTableWithMerges(projectDir);
        var region = table.getGridTable().getRegion();
        assertTrue(mergesWithin(table.getGridTable().getGrid(), region) > 0,
                "fixture table must start with merged regions");
        new RawTableWriter(table).write(flatten(new RawTableReader().read(table)));

        // Re-open the saved project: a subsequent read must not see the dropped merges.
        var reloaded = tableWithin(projectDir, region);
        assertEquals(0, mergesWithin(reloaded.getGridTable().getGrid(), region),
                "merges dropped from the source must not linger after update");
    }

    /**
     * Replaces every cell with a plain, span-free cell so the written source carries no merge information.
     */
    private static RawTableView flatten(RawTableView view) {
        var flat = new ArrayList<List<RawTableCell>>();
        for (var row : view.source) {
            var flatRow = new ArrayList<RawTableCell>();
            for (var cell : row) {
                Object value = cell.value() != null ? cell.value() : "";
                flatRow.add(RawTableCell.builder().value(value).build());
            }
            flat.add(flatRow);
        }
        return RawTableView.builder()
                .name(view.name)
                .kind(view.kind)
                .source(flat)
                .build();
    }

    private static int mergesWithin(IGrid grid, IGridRegion region) {
        var count = 0;
        for (var i = 0; i < grid.getNumberOfMergedRegions(); i++) {
            var merged = grid.getMergedRegion(i);
            if (GridRegionUtils.contains(region, merged.getLeft(), merged.getTop())) {
                count++;
            }
        }
        return count;
    }

    private static IOpenLTable firstTableWithMerges(Path projectDir) throws Exception {
        for (IOpenLTable table : loadTables(projectDir)) {
            if (mergesWithin(table.getGridTable().getGrid(), table.getGridTable().getRegion()) > 0) {
                return table;
            }
        }
        throw new IllegalStateException("No table with merged regions found in the fixture");
    }

    private static IOpenLTable tableWithin(Path projectDir, IGridRegion region) throws Exception {
        for (IOpenLTable table : loadTables(projectDir)) {
            var r = table.getGridTable().getRegion();
            if (r.getTop() == region.getTop() && r.getLeft() == region.getLeft()) {
                return table;
            }
        }
        throw new IllegalStateException("Table not found after reload");
    }

    private static List<IOpenLTable> loadTables(Path projectDir) throws Exception {
        var module = ProjectResolver.getInstance().resolve(projectDir).getModules().getFirst();
        var projectModel = new ProjectModel(mock(WebStudio.class), null);
        projectModel.setModuleInfo(module);
        var tables = new ArrayList<IOpenLTable>();
        for (TableSyntaxNode tsn : projectModel.getAllTableSyntaxNodes()) {
            tables.add(new TableSyntaxNodeAdapter(tsn));
        }
        return tables;
    }

    private static IOpenLTable tableByHeader(Path projectDir, String header) throws Exception {
        for (IOpenLTable table : loadTables(projectDir)) {
            if (header.equals(readSource(table).getFirst().getFirst().value())) {
                return table;
            }
        }
        throw new IllegalStateException("No table with header " + header);
    }

    /**
     * A writer whose writes of what the compiler knows about a cell can be read back: one goes with every cell
     * written, moved included.
     */
    private static final class MetaInfoSpyingWriter extends RawTableWriter {

        private @Nullable MetaInfoWriter metaInfoWriter;

        private MetaInfoSpyingWriter(IOpenLTable table) {
            super(table);
        }

        @Override
        protected MetaInfoWriter getMetaInfoWriter() {
            if (metaInfoWriter == null) {
                metaInfoWriter = spy(super.getMetaInfoWriter());
            }
            return metaInfoWriter;
        }
    }

    /**
     * A writer that notes by how many columns or rows each cell written past the edge of the table grew it.
     *
     * <p>Every growth looks over the whole sheet for room, so a write growing the table for each cell of a long
     * column takes time quadratic in its length.
     */
    private static final class GrowthCountingWriter extends RawTableWriter {

        private final List<Integer> columnsGrown = new ArrayList<>();
        private final List<Integer> rowsGrown = new ArrayList<>();

        private GrowthCountingWriter(IOpenLTable table) {
            super(table);
        }

        @Override
        void insertColumns(IGridTable gridTable, int nCols, int beforeCol) {
            columnsGrown.add(nCols);
            super.insertColumns(gridTable, nCols, beforeCol);
        }

        @Override
        void insertRows(IGridTable gridTable, int nRows, int beforeRow) {
            rowsGrown.add(nRows);
            super.insertRows(gridTable, nRows, beforeRow);
        }
    }
}
