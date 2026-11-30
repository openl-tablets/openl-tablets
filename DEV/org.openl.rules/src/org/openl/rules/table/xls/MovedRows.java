package org.openl.rules.table.xls;

import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.poi.hssf.usermodel.HSSFSheet;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.CellMove;
import org.openl.rules.table.GridRegion;

/**
 * Moves the rows of a sheet from a row to its end up or down, as Excel inserts or deletes whole rows above them.
 *
 * <p>Apache POI moves the cells, the merged regions, the row heights, the conditional formatting and the formulas
 * referring to the moved cells. What it leaves behind is moved here or, when that cannot be done, keeps the rows where
 * they are:
 *
 * <ul>
 *     <li>a comment on a row holding nothing else moves with the rows;</li>
 *     <li>a data validation of an {@code .xlsx}, such as the drop-down list of a cell, moves with its cells, as Excel
 *     moves it; an {@code .xls} sheet whose validations reach the moved rows keeps them, as Apache POI cannot change
 *     its validations;</li>
 *     <li>an array formula among the moved rows, an Excel table or the auto filter reaching them, and the data
 *     validations, the conditional formatting and the sparklines an {@code .xlsx} holds in its extensions, keep the
 *     rows: Apache POI would lose or break them.</li>
 * </ul>
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class MovedRows {

    /** The extensions of Excel 2010 that name cells of the sheet, which Apache POI does not move. */
    private static final Set<String> CELL_EXTENSIONS = Set.of(
            // data validations
            "{CCE6A557-97BC-4b89-ADB6-D9C93CAAB3DF}",
            // conditional formatting
            "{78C0D931-6437-407d-A8EE-F0AAD7539E65}",
            // sparklines
            "{05C60535-1F16-4fd2-B633-F4F36F0B64E0}");

    /**
     * The last row a sheet uses: the last row holding cells, a merged region or a comment, or {@code -1} for a sheet
     * using none.
     */
    static int lastUsedRow(Sheet sheet) {
        return Math.max(sheet.getLastRowNum(), lastMergedOrCommentedRow(sheet));
    }

    /** The last row of the merged regions and of the comments of a sheet, or {@code -1} for a sheet with none. */
    static int lastMergedOrCommentedRow(Sheet sheet) {
        var merged = sheet.getMergedRegions().stream().mapToInt(CellRangeAddress::getLastRow).max().orElse(-1);
        return Math.max(merged, commentRows(sheet).max().orElse(-1));
    }

    /** The rows of the comments of a sheet. An {@code .xls} sheet with no drawing has none, and gets no drawing. */
    static IntStream commentRows(Sheet sheet) {
        if (sheet instanceof HSSFSheet xls && xls.getDrawingPatriarch() == null) {
            return IntStream.empty();
        }
        return sheet.getCellComments().keySet().stream().mapToInt(CellAddress::getRow);
    }

    /**
     * Whether the rows from the given one can move with all they hold.
     */
    static boolean canMove(Sheet sheet, int firstRow) {
        var keptApart = sheet instanceof XSSFSheet xlsx
                ? holdsCellExtensions(xlsx) || holdsTablesOrFilter(xlsx, firstRow)
                : validationsReach(sheet, firstRow);
        // the cells are looked through last: the other checks read a list each
        return !keptApart && !holdsArrayFormula(sheet, firstRow);
    }

    /**
     * Whether the rows over which rows move up hold nothing: no cell holding a value, no merged region and no
     * comment.
     */
    static boolean areEmpty(Sheet sheet, int fromRow, int toRow) {
        var cells = cellsOf(sheet, fromRow, toRow).anyMatch(cell -> cell.getCellType() != CellType.BLANK);
        var merged = sheet.getMergedRegions()
                .stream()
                .anyMatch(range -> range.getLastRow() >= fromRow && range.getFirstRow() <= toRow);
        var comments = commentRows(sheet).anyMatch(row -> row >= fromRow && row <= toRow);
        return !cells && !merged && !comments;
    }

    /**
     * Moves the rows of the sheet from the first one to the last used one by the offset: down when it is positive,
     * up over as many empty rows when it is negative.
     */
    static void move(Sheet sheet, int firstRow, int lastRow, int offset) {
        // A comment moves with its row, so a row holding nothing but a comment is made to exist
        commentRows(sheet).filter(row -> row >= firstRow && sheet.getRow(row) == null).forEach(sheet::createRow);
        sheet.shiftRows(firstRow, lastRow, offset, true, false);
        if (sheet instanceof XSSFSheet xlsx) {
            moveValidations(xlsx, firstRow, offset);
        }
    }

    private static boolean holdsArrayFormula(Sheet sheet, int firstRow) {
        return cellsOf(sheet, firstRow, sheet.getLastRowNum()).anyMatch(Cell::isPartOfArrayFormulaGroup);
    }

    /** The cells of the rows of a sheet from one to another. */
    private static Stream<Cell> cellsOf(Sheet sheet, int fromRow, int toRow) {
        return IntStream.rangeClosed(Math.max(fromRow, 0), Math.min(toRow, sheet.getLastRowNum()))
                .mapToObj(sheet::getRow)
                .filter(Objects::nonNull)
                .flatMap(row -> StreamSupport.stream(row.spliterator(), false));
    }

    private static boolean holdsCellExtensions(XSSFSheet sheet) {
        var worksheet = sheet.getCTWorksheet();
        return worksheet.isSetExtLst() && worksheet.getExtLst()
                .getExtList()
                .stream()
                .anyMatch(extension -> CELL_EXTENSIONS.contains(extension.getUri()));
    }

    /**
     * Whether an Excel table or the auto filter of the sheet reaches the moved rows: Apache POI moves neither.
     */
    private static boolean holdsTablesOrFilter(XSSFSheet sheet, int firstRow) {
        var tables = sheet.getTables().stream().anyMatch(table -> table.getEndRowIndex() >= firstRow);
        var worksheet = sheet.getCTWorksheet();
        var filter = worksheet.isSetAutoFilter()
                && CellRangeAddress.valueOf(worksheet.getAutoFilter().getRef()).getLastRow() >= firstRow;
        return tables || filter;
    }

    private static boolean validationsReach(Sheet sheet, int firstRow) {
        return sheet.getDataValidations()
                .stream()
                .flatMap(validation -> Arrays.stream(validation.getRegions().getCellRangeAddresses()))
                .anyMatch(range -> range.getLastRow() >= firstRow);
    }

    /**
     * Moves the ranges of the data validations of an {@code .xlsx} sheet as its rows move. A range below the first
     * moved row moves with it, a range across it grows or shrinks by the rows put in or taken away, and a range that
     * would pass the end of the sheet ends there, as in Excel.
     */
    private static void moveValidations(XSSFSheet sheet, int firstRow, int offset) {
        var worksheet = sheet.getCTWorksheet();
        if (!worksheet.isSetDataValidations()) {
            return;
        }
        var version = SpreadsheetVersion.EXCEL2007;
        var wholeSheet = new GridRegion(0, 0, version.getLastRowIndex(), version.getLastColumnIndex());
        var move = new CellMove.Shift(wholeSheet, CellMove.Axis.ROWS, firstRow, offset);
        var validations = worksheet.getDataValidations();
        for (var i = validations.sizeOfDataValidationArray() - 1; i >= 0; i--) {
            var validation = validations.getDataValidationArray(i);
            var ranges = validation.getSqref()
                    .stream()
                    .map(reference -> moved(move, CellRangeAddress.valueOf(Objects.toString(reference)), version))
                    .filter(Objects::nonNull)
                    .toList();
            if (ranges.isEmpty()) {
                validations.removeDataValidation(i);
            } else {
                validation.setSqref(ranges);
            }
        }
        validations.setCount(validations.sizeOfDataValidationArray());
    }

    /** Where a range goes, or {@code null} when none of its rows is left on the sheet. */
    private static @Nullable String moved(CellMove.Shift move, CellRangeAddress range, SpreadsheetVersion version) {
        if (range.isFullColumnRange()) {
            // whole columns, such as E:E, take every row, wherever the rows move
            return range.formatAsString();
        }
        // whole rows, such as 5:5, move as the rows of every column
        var left = range.isFullRowRange() ? 0 : range.getFirstColumn();
        var right = range.isFullRowRange() ? version.getLastColumnIndex() : range.getLastColumn();
        var area = new GridRegion(range.getFirstRow(), left, range.getLastRow(), right);
        var moved = move.moved(area);
        if (moved == null || moved.getTop() > version.getLastRowIndex()) {
            return null;
        }
        var bottom = Math.min(moved.getBottom(), version.getLastRowIndex());
        var result = new CellRangeAddress(moved.getTop(), bottom, range.getFirstColumn(), range.getLastColumn());
        return result.formatAsString();
    }
}
