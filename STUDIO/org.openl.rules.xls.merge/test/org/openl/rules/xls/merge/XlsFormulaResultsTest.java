package org.openl.rules.xls.merge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.openl.rules.xls.merge.MergeFixture.OTHER;
import static org.openl.rules.xls.merge.MergeFixture.cellOf;
import static org.openl.rules.xls.merge.MergeFixture.number;
import static org.openl.rules.xls.merge.MergeFixture.other;
import static org.openl.rules.xls.merge.MergeFixture.set;
import static org.openl.rules.xls.merge.MergeFixture.text;

import java.io.IOException;
import java.util.function.Consumer;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellPropertyType;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellUtil;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.junit.jupiter.api.Test;

/**
 * Merges workbooks whose formulas store another result than Apache POI calculates.
 */
class XlsFormulaResultsTest {

    /** The result Excel stored. Apache POI calculates 0 for the formula. */
    private static final double STORED = 205.83;

    /** The sheet beside the tables: the formula in A3 stores a result Apache POI does not calculate. */
    private static final Consumer<Workbook> FIXTURE_CONTENT = workbook -> {
        MergeFixture.tables(workbook);
        var sheet = workbook.createSheet(OTHER);
        set(sheet, 0, 0, 5);
        set(sheet, 1, 0, 5);
        formula(sheet, 2, 0, "A1-A2", STORED);
        formula(sheet, 3, 0, "Rules!B11*2", 60);
    };
    private static final MergeFixture FIXTURE = new MergeFixture(FIXTURE_CONTENT);

    @Test
    void formulaTheMergeDoesNotAffect_keepsStoredResult() throws IOException {
        var merged = FIXTURE.mergeXlsx(sheet -> set(sheet, 3, 1, 10), sheet -> set(sheet, 10, 1, 31));

        assertEquals(STORED, number(other(merged), 2, 0));
        assertEquals(62, number(other(merged), 3, 0));
    }

    @Test
    void formulaCopiedWithItsSheet_keepsStoredResult() throws IOException {
        var merged = FIXTURE.mergeXlsx(sheet -> set(sheet, 3, 1, 10), sheet -> {
            set(other(sheet), 5, 0, "theirs");
            formula(other(sheet), 6, 0, "A2-A1", STORED);
        });

        assertEquals(STORED, number(other(merged), 2, 0));
        assertEquals(STORED, number(other(merged), 6, 0));
    }

    @Test
    void formulaCopiedWithItsTable_keepsStoredResult() throws IOException {
        var merged = FIXTURE.mergeXlsx(sheet -> set(sheet, 3, 1, 10),
                sheet -> formula(sheet, 10, 1, "Other!A1-Other!A2", STORED));

        assertEquals(STORED, number(merged, 10, 1));
    }

    /** A formula of a sheet the merge leaves alone reads a sheet copied whole from THEIR revision. */
    @Test
    void formulaReadingCopiedSheet_isRecalculated() throws IOException {
        var merged = FIXTURE.mergeXlsx(sheet -> set(other(sheet), 5, 0, "ours"), sheet -> set(sheet, 10, 1, 31));

        assertEquals(STORED, number(other(merged), 2, 0));
        assertEquals(62, number(other(merged), 3, 0));
    }

    @Test
    void formulaWithNoStoredResult_isCalculated() throws IOException {
        var merged = FIXTURE.mergeXlsx(sheet -> cellOf(other(sheet), 5, 0).setCellFormula("A1+A2"),
                sheet -> {
                    cellOf(sheet, 10, 1).setBlank();
                    cellOf(sheet, 10, 1).setCellFormula("Other!A1*3");
                });

        assertEquals(10, number(other(merged), 5, 0));
        assertEquals(15, number(merged, 10, 1));
    }

    /** Tools that do not calculate formulas write an empty value. */
    @Test
    void formulaWithEmptyResult_isCalculated() throws IOException {
        var merged = mergeChangedInput(sheet -> {
            formula(sheet, 4, 0, "A1+A2", 0);
            ((XSSFCell) cellOf(sheet, 4, 0)).getCTCell().setV("");
        });

        assertEquals(10, number(other(merged), 4, 0));
    }

    /** The second formula reads the result the first one keeps, not the one Apache POI calculates for it. */
    @Test
    void recalculatedFormula_readsStoredResults() throws IOException {
        var merged = mergeChangedInput(sheet -> formula(sheet, 4, 0, "A3+Rules!B11", STORED + 30));

        assertEquals(STORED, number(other(merged), 2, 0));
        assertEquals(STORED + 31, number(other(merged), 4, 0));
    }

    /** Apache POI cannot read the date, before the merge and after it. The old result belongs to the old input. */
    @Test
    void formulaOfTheSameErrorFromChangedInput_showsTheError() throws IOException {
        var merged = mergeChangedInput(sheet -> formula(sheet, 4, 0, "DATEVALUE(\"1 Jan 20\"&Rules!B11)", 47484));

        assertEquals(CellType.ERROR, cellOf(other(merged), 4, 0).getCachedFormulaResultType());
    }

    /** THEIR revision adds an empty cell with a border to the range. Apache POI cannot read the date. */
    @Test
    void emptyCellAddedToInput_isNoChange() throws IOException {
        var fixture = new MergeFixture(workbook -> {
            FIXTURE_CONTENT.accept(workbook);
            formula(workbook.createSheet("Dates"), 0, 0, "DATEVALUE(\"1 Jan 2030\")+SUM(Other!F7:F8)", 47484);
        });

        var merged = fixture.mergeXlsx(sheet -> set(sheet, 3, 1, 10), sheet -> {
            set(other(sheet), 5, 0, "theirs");
            CellUtil.setCellStyleProperty(cellOf(other(sheet), 6, 5), CellPropertyType.BORDER_TOP, BorderStyle.THIN);
        });

        assertNotNull(other(merged).getRow(6).getCell(5));
        assertEquals(47484, number(merged.getWorkbook().getSheet("Dates"), 0, 0));
    }

    @Test
    void volatileFormulaWithTheSameInput_keepsStoredResult() throws IOException {
        var merged = mergeChangedInput(sheet -> {
            formula(sheet, 4, 0, "RAND()+A1", 5.5);
            formula(sheet, 5, 0, "NOW()", 45000);
            formula(sheet, 6, 0, "A6+1", 45001);
        });

        assertEquals(5.5, number(other(merged), 4, 0));
        assertEquals(45000, number(other(merged), 5, 0));
        assertEquals(45001, number(other(merged), 6, 0));
    }

    /** Each formula reads the one below it, so the first one waits for all of them. */
    @Test
    void longChainOfFormulas_isRecalculated() throws IOException {
        var last = 5000;
        var merged = mergeChangedInput(sheet -> {
            for (var row = 0; row < last; row++) {
                formula(sheet, row, 3, "D" + (row + 2) + "+1", 30 + last - row);
            }
            formula(sheet, last, 3, "Rules!B11", 30);
        });

        assertEquals(31 + last, number(other(merged), 0, 3));
        assertEquals(31, number(other(merged), last, 3));
    }

    /** The merge calculates each formula once: the second one reads the result the first one had. */
    @Test
    void circleOfFormulas_endsTheUpdate() throws IOException {
        var merged = mergeChangedInput(sheet -> {
            formula(sheet, 4, 0, "A6+Rules!B11", 40);
            formula(sheet, 5, 0, "A5/4", 10);
        });

        assertEquals(41, number(other(merged), 4, 0));
        assertEquals(10, number(other(merged), 5, 0));
    }

    /** SUBTOTAL leaves out the other subtotals of its range. */
    @Test
    void subtotalOfSubtotals_isRecalculated() throws IOException {
        var merged = mergeChangedInput(sheet -> {
            formula(sheet, 0, 3, "Rules!B11", 30);
            formula(sheet, 1, 3, "SUBTOTAL(9,D1:D1)", 30);
            formula(sheet, 2, 3, "SUBTOTAL(9,D1:D2)", 30);
        });

        assertEquals(31, number(other(merged), 1, 3));
        assertEquals(31, number(other(merged), 2, 3));
    }

    @Test
    void inputFoundByNameOrText_isNoticed() throws IOException {
        var merged = mergeChangedInput(sheet -> {
            var name = sheet.getWorkbook().createName();
            name.setNameName("Rate");
            name.setRefersToFormula("Rules!$B$11");
            formula(sheet, 4, 0, "Rate*2", 60);
            formula(sheet, 5, 0, "INDIRECT(\"Rules!B\"&11)*3", 90);
        });

        assertEquals(62, number(other(merged), 4, 0));
        assertEquals(93, number(other(merged), 5, 0));
    }

    /** OUR revision changes the numbers the names hold. The formulas come from THEIR revision. */
    @Test
    void changedDefinitionOfName_isNoticed() throws IOException {
        var fixture = new MergeFixture(workbook -> {
            FIXTURE_CONTENT.accept(workbook);
            define(workbook, "Rate", -1, "30");
            define(workbook, "Factor", workbook.getSheetIndex(OTHER), "30");
            var sheet = workbook.createSheet("Names");
            formula(sheet, 0, 0, "Rate*2", 60);
            formula(sheet, 1, 0, "Other!Factor*2", 60);
        });

        var merged = fixture.mergeXlsx(sheet -> {
            set(sheet, 3, 1, 10);
            sheet.getWorkbook().getName("Rate").setRefersToFormula("31");
            sheet.getWorkbook().getName("Factor").setRefersToFormula("31");
        }, sheet -> set(sheet.getWorkbook().getSheet("Names"), 2, 0, "theirs"));

        var names = merged.getWorkbook().getSheet("Names");
        assertEquals("theirs", text(names, 2, 0));
        assertEquals(62, number(names, 0, 0));
        assertEquals(62, number(names, 1, 0));
    }

    @Test
    void resultsOfEveryType_areRecalculated() throws IOException {
        var merged = mergeChangedInput(sheet -> {
            formula(sheet, 4, 0, "Rules!B11&\" pts\"", 0);
            formula(sheet, 5, 0, "Rules!B11>30", 0);
            formula(sheet, 6, 0, "A5&A6", 0);
        });

        assertEquals("31 pts", text(other(merged), 4, 0));
        assertTrue(cellOf(other(merged), 5, 0).getBooleanCellValue());
        assertEquals("31 ptsTRUE", text(other(merged), 6, 0));
    }

    /** Merges a change of Rules!B11 from 30 to 31 into a workbook with more formulas on the other sheet. */
    private static Sheet mergeChangedInput(Consumer<Sheet> formulas) throws IOException {
        var fixture = new MergeFixture(workbook -> {
            FIXTURE_CONTENT.accept(workbook);
            formulas.accept(workbook.getSheet(OTHER));
        });
        return fixture.mergeXlsx(sheet -> set(sheet, 3, 1, 10), sheet -> set(sheet, 10, 1, 31));
    }

    private static void define(Workbook workbook, String text, int sheetIndex, String definition) {
        var name = workbook.createName();
        name.setNameName(text);
        name.setSheetIndex(sheetIndex);
        name.setRefersToFormula(definition);
    }

    /** Writes a formula with the result Excel stored. */
    private static void formula(Sheet sheet, int row, int column, String formula, double stored) {
        set(sheet, row, column, stored);
        cellOf(sheet, row, column).setCellFormula(formula);
    }
}
