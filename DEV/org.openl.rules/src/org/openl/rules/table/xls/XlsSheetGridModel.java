/*
 * Created on Sep 19, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.table.xls;

import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.poi.hssf.record.PaletteRecord;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.hssf.util.HSSFColor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellPropertyType;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellUtil;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jspecify.annotations.Nullable;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;

import org.openl.rules.lang.xls.SpreadsheetConstants;
import org.openl.rules.lang.xls.XlsSheetSourceCodeModule;
import org.openl.rules.lang.xls.XlsWorkbookSourceCodeModule;
import org.openl.rules.lang.xls.load.SimpleSheetLoader;
import org.openl.rules.lang.xls.load.SimpleWorkbookLoader;
import org.openl.rules.lang.xls.syntax.TableIds;
import org.openl.rules.table.AGrid;
import org.openl.rules.table.CellMove;
import org.openl.rules.table.GridRegion;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IWritableGrid;
import org.openl.rules.table.RegionsPool;
import org.openl.rules.table.ui.ICellStyle;
import org.openl.rules.table.xls.PoiExcelHelper.ThemedColor;
import org.openl.rules.table.xls.writers.AXlsCellWriter;
import org.openl.rules.table.xls.writers.XlsCellArrayWriter;
import org.openl.rules.table.xls.writers.XlsCellBooleanWriter;
import org.openl.rules.table.xls.writers.XlsCellDateWriter;
import org.openl.rules.table.xls.writers.XlsCellEnumArrayWriter;
import org.openl.rules.table.xls.writers.XlsCellEnumWriter;
import org.openl.rules.table.xls.writers.XlsCellFormulaWriter;
import org.openl.rules.table.xls.writers.XlsCellNumberWriter;
import org.openl.rules.table.xls.writers.XlsCellStringWriter;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.util.EnumUtils;
import org.openl.util.StringUtils;

/**
 * @author snshor
 */
@RequiredArgsConstructor
public class XlsSheetGridModel extends AGrid implements IWritableGrid {

    /** The row a table written on a sheet holding nothing starts at: row 2. */
    private static final int FIRST_TABLE_ROW = 1;
    /** The column a table starts at on a sheet holding nothing, or when too wide for the column of the others: B. */
    private static final int FIRST_TABLE_COLUMN = 1;
    /** How many empty rows separate a new table from the table above it. */
    private static final int EMPTY_ROWS_ABOVE_TABLE = 1;

    @Getter
    private final XlsSheetSourceCodeModule sheetSource;

    private RegionsPool mergedRegionsPool;

    private final Map<String, AXlsCellWriter> cellWriters = new HashMap<>();
    private final Apostrophes apostrophes = new Apostrophes();

    /**
     * A grid over a sheet of a workbook that is no module of a project, such as one built in memory.
     *
     * <p>The engine reads a sheet only through the modules of its workbook, so the grid is read through modules of no
     * file.
     *
     * @param sheet the sheet
     * @return the grid over the sheet
     */
    public static XlsSheetGridModel of(Sheet sheet) {
        var workbook = new XlsWorkbookSourceCodeModule(new StringSourceCodeModule("", ""),
                new SimpleWorkbookLoader(sheet.getWorkbook()));
        return new XlsSheetGridModel(new XlsSheetSourceCodeModule(new SimpleSheetLoader(sheet), workbook));
    }

    private void extractMergedRegions() {
        mergedRegionsPool = new RegionsPool(null);
        var nregions = getNumberOfMergedRegions();
        var sheet = getSheet();
        for (var i = 0; i < nregions; i++) {
            var reg = sheet.getMergedRegion(i);
            mergedRegionsPool.add(new XlsGridRegion(reg));
        }
    }

    // Kept as an open refactoring task: it needs a design change beyond this cleanup.
    @SuppressWarnings("java:S1135")
    // TODO: move to factory class.
    private void initCellWriters() {
        cellWriters.put(AXlsCellWriter.ARRAY_WRITER, new XlsCellArrayWriter(this));
        cellWriters.put(AXlsCellWriter.BOOLEAN_WRITER, new XlsCellBooleanWriter(this));
        cellWriters.put(AXlsCellWriter.DATE_WRITER, new XlsCellDateWriter(this));
        cellWriters.put(AXlsCellWriter.ENUM_ARRAY_WRITER, new XlsCellEnumArrayWriter(this));
        cellWriters.put(AXlsCellWriter.ENUM_WRITER, new XlsCellEnumWriter(this));
        cellWriters.put(AXlsCellWriter.FORMULA_WRITER, new XlsCellFormulaWriter(this));
        cellWriters.put(AXlsCellWriter.NUMBER_WRITER, new XlsCellNumberWriter(this));
        cellWriters.put(AXlsCellWriter.STRING_WRITER, new XlsCellStringWriter(this));
    }

    /**
     * Merges the cells of the region.
     *
     * <p>The merge shows the first value of the region. A top-left cell holding a value keeps it as it is. An empty
     * one takes the first value the region holds, moved as it is stored. A date moved into a top-left cell of no date
     * format gets one, so it is still read as a date.
     *
     * <p>The other cells of the region are emptied and keep their styles.
     */
    @Override
    public int addMergedRegion(IGridRegion reg) {
        var first = findFirstValueInRegion(reg);
        if (first != null && (first.getColumn() != reg.getLeft() || first.getRow() != reg.getTop())) {
            moveIntoTopLeft(first, reg);
        }
        return merge(reg);
    }

    /**
     * Moves a merged region of the sheet to another place, where its top-left cell already holds the value it shows.
     *
     * <p>Unlike {@link #addMergedRegion(IGridRegion)} the merge takes no value from the cells it covers: they are
     * emptied, and the top-left cell keeps what it holds, empty or not.
     */
    @Override
    public void moveMergedRegion(IGridRegion from, IGridRegion to) {
        removeMergedRegion(from);
        merge(to);
    }

    private void moveIntoTopLeft(ICell first, IGridRegion reg) {
        var value = first.getObjectValue();
        var topLeft = PoiExcelHelper.getOrCreateCell(reg.getLeft(), reg.getTop(), getSheetToWrite());
        if (value instanceof Date && !DateUtil.isCellDateFormatted(topLeft)) {
            setCellValue(reg.getLeft(), reg.getTop(), value);
        } else {
            copyCellValue(first.getColumn(), first.getRow(), reg.getLeft(), reg.getTop());
        }
    }

    /** Empties the cells the region covers below and right of its top-left one, and merges the region. */
    private int merge(IGridRegion reg) {
        for (var row = reg.getTop(); row <= reg.getBottom(); row++) {
            for (var column = reg.getLeft(); column <= reg.getRight(); column++) {
                if (column != reg.getLeft() || row != reg.getTop()) {
                    clearCellValue(column, row);
                }
            }
        }
        getMergedRegionsPool().add(reg);
        return getSheetToWrite()
                .addMergedRegion(new CellRangeAddress(reg.getTop(), reg.getBottom(), reg.getLeft(), reg.getRight()));
    }

    private RegionsPool getMergedRegionsPool() {
        if (mergedRegionsPool == null) {
            extractMergedRegions();
        }
        return mergedRegionsPool;
    }

    /** The first cell of the region holding a value, row by row from the top-left cell. */
    private @Nullable ICell findFirstValueInRegion(IGridRegion reg) {
        for (var row = reg.getTop(); row <= reg.getBottom(); row++) {
            for (var column = reg.getLeft(); column <= reg.getRight(); column++) {
                var cell = getCell(column, row);
                if (cell.getObjectValue() != null) {
                    return cell;
                }
            }
        }
        return null;
    }

    public void clearCellValue(int col, int row) {
        setCellValue(col, row, null);
    }

    @Override
    public void clearCell(int col, int row) {
        var sheet = getSheetToWrite();
        Cell cell = PoiExcelHelper.getCell(col, row, sheet);
        if (cell != null) {
            cell.removeCellComment();
            cell.removeHyperlink();
            // the master cell of a shared formula hands the formula to the next cell of its group, which removing the
            // cell alone does not do: the other cells of the group would refer to a formula no cell holds any more
            if (cell.getCellType() == CellType.FORMULA) {
                cell.setBlank();
            }
            sheet.getRow(row).removeCell(cell);
        }
    }

    @Override
    public void copyCell(int colFrom, int rowFrom, int colTo, int rowTo) {
        var sheet = getSheetToWrite();
        Cell cellFrom = PoiExcelHelper.getCell(colFrom, rowFrom, sheet);
        Cell cellTo = PoiExcelHelper.getCell(colTo, rowTo, sheet);

        if (cellFrom == null) {
            if (cellTo != null) {
                clearCell(colTo, rowTo);
            }
            return;
        }
        if (cellTo == null) {
            cellTo = PoiExcelHelper.getOrCreateCell(colTo, rowTo, sheet);
        }

        copyCellValue(cellFrom, cellTo);
        var styleFrom = cellFrom.getCellStyle();
        try {
            cellTo.setCellStyle(styleFrom);
        } catch (IllegalArgumentException e) { // copy cell style to cell of
            // another workbook
            CellStyle styleTo = PoiExcelHelper.createCellStyle(sheet.getWorkbook());
            styleTo.cloneStyleFrom(styleFrom);
            cellTo.setCellStyle(styleTo);
        }
        cellTo.removeCellComment();
    }

    @Override
    public void copyCellValue(int colFrom, int rowFrom, int colTo, int rowTo) {
        copyCellValue(this, colFrom, rowFrom, colTo, rowTo);
    }

    /**
     * Copies the value of a cell of another sheet into a cell of this one, as
     * {@link #copyCellValue(int, int, int, int)} does on one sheet.
     *
     * <p>A cell of another workbook is copied by its value, since what one workbook stores refers to its own texts and
     * styles.
     *
     * @param source the sheet the cell is copied from
     */
    public void copyCellValue(XlsSheetGridModel source, int colFrom, int rowFrom, int colTo, int rowTo) {
        var sheet = getSheetToWrite();
        Cell cellFrom = PoiExcelHelper.getCell(colFrom, rowFrom, source == this ? sheet : source.getSheet());
        if (cellFrom != null) {
            copyCellValue(cellFrom, PoiExcelHelper.getOrCreateCell(colTo, rowTo, sheet));
        } else {
            Cell cellTo = PoiExcelHelper.getCell(colTo, rowTo, sheet);
            if (cellTo != null) {
                cellTo.setBlank();
            }
        }
    }

    private static void copyCellValue(Cell cellFrom, Cell cellTo) {
        cellTo.setBlank();
        if (cellFrom instanceof XSSFCell from && cellTo instanceof XSSFCell to && !isSharedFormula(from)
                && from.getSheet().getWorkbook() == to.getSheet().getWorkbook()) {
            copyStoredValue(from, to);
            return;
        }
        switch (cellFrom.getCellType()) {
            case BLANK:
                break;
            case BOOLEAN:
                cellTo.setCellValue(cellFrom.getBooleanCellValue());
                break;
            case FORMULA:
                cellTo.setCellFormula(cellFrom.getCellFormula());
                try {
                    PoiExcelHelper.evaluateFormula(cellTo);
                } catch (Exception ignored) {
                    // the formula is copied anyway; it only lacks a cached value until it can be evaluated
                }
                break;
            case NUMERIC:
                PoiExcelHelper.setNumber(cellTo, cellFrom.getNumericCellValue());
                break;
            case STRING:
                cellTo.setCellValue(cellFrom.getRichStringCellValue());
                break;
            case ERROR:
                cellTo.setCellErrorValue(cellFrom.getErrorCellValue());
                break;
            default:
                throw new IllegalArgumentException("Unknown cell type: " + cellFrom.getCellType());
        }
    }

    /**
     * Copies a cell of an {@code .xlsx} workbook as Excel stored it: type, text of the value, text of a formula and
     * its last result.
     *
     * <p>Reading the value and writing it back would store it in another notation: {@code 24} as {@code 24.0}, a
     * date as a number in a new style, a text trimmed and without the fonts of its parts.
     *
     * <p>The target keeps its address and its style.
     */
    private static void copyStoredValue(XSSFCell from, XSSFCell to) {
        var target = to.getCTCell();
        var address = target.getR();
        var styled = target.isSetS();
        var style = target.getS();
        target.set(from.getCTCell());
        target.setR(address);
        if (styled) {
            target.setS(style);
        } else if (target.isSetS()) {
            target.unsetS();
        }
    }

    /**
     * Whether the cell shares its formula with other cells or is part of an array formula. Such a formula is read
     * relative to the cells it spans, so it cannot be copied as it is stored.
     */
    private static boolean isSharedFormula(XSSFCell cell) {
        var ct = cell.getCTCell();
        return ct.isSetF() && ct.getF().getT() != STCellFormulaType.NORMAL;
    }

    /**
     * Finds the place of a new table: under the lowest table of the sheet, in its left column, with an empty row
     * between them. Of two lowest tables ending on one row, the left one is followed.
     *
     * <p>Cells holding a value, merged regions and comments count, so the new table covers none of them. Rows that
     * hold nothing else, styled or not, do not count. A new table on a sheet holding nothing starts at cell
     * {@code B2}. A table too wide for the column of the lowest table starts in column {@code B}.
     *
     * @return the region of the new table, or {@code null} when the sheet has no room for it below the lowest table
     */
    @Override
    public @Nullable IGridRegion findEmptyRect(int width, int height) {
        var lowest = lowestTable();
        var bottom = lowestUsedRow(lowest);
        var top = bottom < 0 ? FIRST_TABLE_ROW : bottom + 1 + EMPTY_ROWS_ABOVE_TABLE;
        var left = lowest == null ? FIRST_TABLE_COLUMN : lowest.getLeft();
        var aligned = new GridRegion(top, left, top + height - 1, left + width - 1);
        var constants = getSpreadsheetConstants();
        if (GridRegionUtils.isValidRegion(aligned, constants)) {
            return aligned;
        }
        var inFirstColumn = new GridRegion(top, FIRST_TABLE_COLUMN, top + height - 1, FIRST_TABLE_COLUMN + width - 1);
        return GridRegionUtils.isValidRegion(inFirstColumn, constants) ? inFirstColumn : null;
    }

    /** The table of the sheet ending on the lowest row, the left one of several. */
    private @Nullable IGridRegion lowestTable() {
        return Arrays.stream(getTables())
                .map(IGridTable::getRegion)
                .max(Comparator.comparingInt(IGridRegion::getBottom)
                        .thenComparing(IGridRegion::getLeft, Comparator.reverseOrder()))
                .orElse(null);
    }

    /**
     * The lowest row a new table must stay under: the last row of the lowest table, of a merged region or of a
     * comment, or {@code -1} on a sheet holding none of them.
     */
    private int lowestUsedRow(@Nullable IGridRegion lowestTable) {
        var table = lowestTable == null ? -1 : lowestTable.getBottom();
        return Math.max(table, MovedRows.lastMergedOrCommentedRow(getSheet()));
    }

    /**
     * Moves every row of the sheet from a row to the last used one by an offset: down, as Excel inserts whole rows
     * above them, or up over as many empty rows, as Excel deletes them. The merged regions, the comments, the row
     * heights, the data validations and the formulas referring to the moved cells follow them, and so do the ids
     * OpenL Studio pinned the tables of the moved rows to.
     *
     * <p>The rows stay where they are when something they hold could not follow them: an array formula, an Excel
     * table or the auto filter of an {@code .xlsx} reaching them, the data validations of an {@code .xls} sheet
     * reaching them, or the data validations, the conditional formatting and the sparklines an {@code .xlsx} keeps
     * in the extensions of Excel 2010.
     *
     * @return {@code false}, leaving the sheet as it was, when the last row would pass the end of the sheet, the rows
     * moved up over are not empty, or the rows cannot move with all they hold
     */
    public boolean moveRows(int firstRow, int offset) {
        var sheet = getSheet();
        var lastRow = MovedRows.lastUsedRow(sheet);
        if (firstRow > lastRow) {
            return true;
        }
        var pastTheEnd = lastRow + offset > getSpreadsheetConstants().getMaxRowIndex();
        var overFilledRows = offset < 0 && !MovedRows.areEmpty(sheet, firstRow + offset, firstRow - 1);
        if (pastTheEnd || overFilledRows || !MovedRows.canMove(sheet, firstRow)) {
            return false;
        }
        MovedRows.move(getSheetToWrite(), firstRow, lastRow, offset);
        mergedRegionsPool = null;
        TableIds.rowsMoved(sheetSource, firstRow, offset);
        return true;
    }

    @Override
    public ICell getCell(int column, int row) {
        return new XlsCell(column, row, this);
    }

    @Override
    public int getColumnWidth(int col) {
        var sheet = getSheet();
        var w = sheet.getColumnWidth((short) col);
        if (w == sheet.getDefaultColumnWidth()) {
            return 79;
        }
        return w / 40;
    }

    @Override
    public int getMaxColumnIndex(int rownum) {
        var row = getSheet().getRow(rownum);
        return row == null ? 0 : row.getLastCellNum();
    }

    @Override
    public int getMaxRowIndex() {
        return getSheet().getLastRowNum();
    }

    @Override
    public synchronized IGridRegion getMergedRegion(int i) {
        return new XlsGridRegion(getSheet().getMergedRegion(i));
    }

    @Override
    public int getMinColumnIndex(int rownum) {
        var row = getSheet().getRow(rownum);
        return row == null ? 0 : row.getFirstCellNum();
    }

    @Override
    public int getMinRowIndex() {
        return getSheet().getFirstRowNum();
    }

    public String getName() {
        return sheetSource.getSheetName();
    }

    @Override
    public int getNumberOfMergedRegions() {
        try {
            return getSheet().getNumMergedRegions();
        } catch (NullPointerException e) {
            return 0;
        }
    }

    @Override
    public IGridRegion getRegionContaining(int x, int y) {
        return getMergedRegionsPool().getRegionContaining(x, y);
    }

    @Override
    public String getUri() {
        return sheetSource == null ? "" : sheetSource.getUri();// + "#" + name;
    }

    @Override
    public boolean isEmpty(int x, int y) {
        Cell cell = PoiExcelHelper.getCell(x, y, getSheet());
        if (cell == null) {
            return true;
        }

        final var cellType = cell.getCellType();
        if (cellType == CellType.BLANK) {
            return true;
        }

        if (cellType == CellType.STRING) {
            var v = cell.getStringCellValue();
            return StringUtils.isBlank(v);
        }
        return false;
    }

    @Override
    public void removeMergedRegion(IGridRegion remove) {
        removeMergedRegion(remove.getLeft(), remove.getTop());
    }

    @Override
    public void removeMergedRegion(int x, int y) {
        var sheet = getSheetToWrite();
        getMergedRegionsPool().remove(x, y);
        var nregions = getNumberOfMergedRegions();
        for (var i = 0; i < nregions; i++) {
            var reg = sheet.getMergedRegion(i);
            if (reg.getFirstColumn() == x && reg.getFirstRow() == y) {
                sheet.removeMergedRegion(i);
                return;
            }
        }
    }

    @Override
    public void setCellValue(int col, int row, Object value) {
        Cell poiCell = PoiExcelHelper.getOrCreateCell(col, row, getSheetToWrite());
        if (value != null) {
            dropInlineText(poiCell);
            var cellWriter = getCellWriter(value);
            cellWriter.setCellToWrite(poiCell);
            cellWriter.setValueToWrite(value);
            cellWriter.writeCellValue();
        } else {
            poiCell.setBlank();
        }
        apostrophes.set(poiCell);
    }

    /**
     * Sets the apostrophe of Excel of a cell by the value it holds, after its style was written over it.
     *
     * @see Apostrophes
     */
    public void setApostrophe(int col, int row) {
        apostrophes.set(PoiExcelHelper.getOrCreateCell(col, row, getSheetToWrite()));
    }

    /**
     * Empties a cell that keeps its text in itself, as tools other than Excel, such as openpyxl, write texts.
     *
     * <p>Apache POI writes a new value next to such a text and leaves the text in place. The cell then holds both, and
     * a number written so is read back together with the old text, which fails the compilation of the module.
     *
     * <p>The cell keeps its style.
     */
    private static void dropInlineText(Cell cell) {
        if (cell instanceof XSSFCell xssf && xssf.getCTCell().isSetIs()) {
            cell.setBlank();
        }
    }

    @Override
    public void setCellFormula(int col, int row, String formula) {
        Cell poiCell = PoiExcelHelper.getOrCreateCell(col, row, getSheetToWrite());

        if (formula != null) {
            var cellWriter = getCellWriters().get(AXlsCellWriter.FORMULA_WRITER);
            cellWriter.setCellToWrite(poiCell);
            cellWriter.setValueToWrite(formula);
            cellWriter.writeCellValue();
            apostrophes.set(poiCell);
        }
    }

    @Override
    public void moveReferences(CellMove move) {
        FormulaReferences.move(getSheetToWrite(), move);
    }

    private Map<String, AXlsCellWriter> getCellWriters() {
        if (cellWriters.isEmpty()) {
            initCellWriters();
        }
        return cellWriters;
    }

    @Override
    public void setCellStyle(int col, int row, ICellStyle style) {
        var sheet = getSheetToWrite();
        Cell poiCell = PoiExcelHelper.getOrCreateCell(col, row, sheet);
        CellStyle newPoiStyle;

        if (style instanceof XlsCellStyle cellStyle) {
            newPoiStyle = cellStyle.getXlsStyle();
            newPoiStyle.cloneStyleFrom(newPoiStyle);
        } else {
            newPoiStyle = PoiExcelHelper.cloneStyleFrom(poiCell);
        }

        poiCell.setCellStyle(newPoiStyle);
    }

    /*
     * Set only BorderStyle and BorderRGB properties
     */
    @Override
    public void setCellBorderStyle(int col, int row, ICellStyle style) {
        if (style == null) {
            // no needs to set absent styles.
            return;
        }
        var sheet = getSheetToWrite();
        Cell poiCell = PoiExcelHelper.getOrCreateCell(col, row, sheet);
        CellStyle newPoiStyle = PoiExcelHelper.cloneStyleFrom(poiCell);

        if (style.getBorderStyle() != null) {
            var borderStyle = style.getBorderStyle();

            newPoiStyle.setBorderTop(borderStyle[0]);
            newPoiStyle.setBorderRight(borderStyle[1]);
            newPoiStyle.setBorderBottom(borderStyle[2]);
            newPoiStyle.setBorderLeft(borderStyle[3]);

        }

        if (style.getBorderRGB() != null) {
            PoiExcelHelper.setCellBorderColors(newPoiStyle, style.getBorderRGB(), sheet.getWorkbook());
        }

        poiCell.setCellStyle(newPoiStyle);
    }

    @Override
    public void setCellAlignment(int col, int row, HorizontalAlignment alignment) {
        var sheet = getSheetToWrite();
        Cell cell = PoiExcelHelper.getOrCreateCell(col, row, sheet);
        CellUtil.setCellStyleProperty(cell, CellPropertyType.ALIGNMENT, alignment);
    }

    @Override
    public void setCellIndent(int col, int row, int indent) {
        var sheet = getSheetToWrite();
        Cell cell = PoiExcelHelper.getOrCreateCell(col, row, sheet);
        CellUtil.setCellStyleProperty(cell, CellPropertyType.INDENTION, (short) indent);
    }

    @Override
    public void setCellFillColor(int col, int row, short[] color) {
        setCellFill(col, row, color == null ? null : newStyle -> setCellFillColor(newStyle, color));
    }

    @Override
    public void setCellFillColor(int col, int row, ThemedColor color) {
        var workbook = getSheetToWrite().getWorkbook();
        if (PoiExcelHelper.hasTheme(workbook)) {
            setCellFill(col, row, newStyle -> ((XSSFCellStyle) newStyle)
                    .setFillForegroundColor(color.toColor((XSSFWorkbook) workbook)));
        } else {
            setCellFillColor(col, row, color.toOfficeRgb());
        }
    }

    /**
     * Gives a cell a style of its own, alike the one it has but for the fill: solid in the colour set by the given
     * way, or none.
     */
    private void setCellFill(int col, int row, @Nullable Consumer<CellStyle> colour) {
        Cell cell = PoiExcelHelper.getOrCreateCell(col, row, getSheetToWrite());
        CellStyle newStyle = PoiExcelHelper.cloneStyleFrom(cell);

        if (colour != null) {
            if (newStyle.getFillPattern() == FillPatternType.NO_FILL) {
                newStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            colour.accept(newStyle);
        } else {
            newStyle.setFillPattern(FillPatternType.NO_FILL);
        }

        cell.setCellStyle(newStyle);
    }

    private void setCellFillColor(CellStyle dest, short[] rgb) {
        // Xlsx
        if (dest instanceof XSSFCellStyle style) {
            var workbook = (XSSFWorkbook) getSheet().getWorkbook();
            style.setFillForegroundColor(PoiExcelHelper.getColor(rgb, workbook));

            // Xls
        } else {
            var color = findIndexedColor(rgb);
            if (color != null) {
                dest.setFillForegroundColor(color);
            }
        }
    }

    @Override
    public void setCellFontColor(int col, int row, short[] color) {
        setCellFont(col, row, newFont -> setFontColor(newFont, color));
    }

    /** Colours a font with the given colour, or black for none. */
    private void setFontColor(Font font, short[] rgb) {
        if (rgb == null) {
            font.setColor(HSSFColor.HSSFColorPredefined.BLACK.getIndex());
            // Xlsx
        } else if (font instanceof XSSFFont xssf) {
            xssf.setColor(PoiExcelHelper.getColor(rgb, (XSSFWorkbook) getSheetToWrite().getWorkbook()));
            // Xls
        } else {
            var color = findIndexedColor(rgb);
            if (color != null) {
                font.setColor(color);
            }
        }
    }

    @Override
    public void setCellFontColor(int col, int row, ThemedColor color) {
        var workbook = getSheetToWrite().getWorkbook();
        if (PoiExcelHelper.hasTheme(workbook)) {
            setCellFont(col, row,
                    newFont -> PoiExcelHelper.setThemedColor((XSSFFont) newFont, color, (XSSFWorkbook) workbook));
        } else {
            setCellFontColor(col, row, color.toOfficeRgb());
        }
    }

    /** Gives a cell a font of its own, alike the one it has but for the colour, which is set by the given way. */
    private void setCellFont(int col, int row, Consumer<Font> colour) {
        var sheet = getSheetToWrite();
        Cell cell = PoiExcelHelper.getOrCreateCell(col, row, sheet);
        var workbook = sheet.getWorkbook();

        CellStyle newStyle = PoiExcelHelper.cloneStyleFrom(cell);
        var newFont = workbook.createFont();
        var fontIndex = cell.getCellStyle().getFontIndex();
        var fromFont = workbook.getFontAt(fontIndex);

        newFont.setBold(fromFont.getBold());
        newFont.setColor(fromFont.getColor());
        newFont.setFontHeight(fromFont.getFontHeight());
        newFont.setFontName(fromFont.getFontName());
        newFont.setItalic(fromFont.getItalic());
        newFont.setStrikeout(fromFont.getStrikeout());
        newFont.setTypeOffset(fromFont.getTypeOffset());
        newFont.setUnderline(fromFont.getUnderline());
        newFont.setCharSet(fromFont.getCharSet());
        colour.accept(newFont);

        newStyle.setFont(newFont);
        cell.setCellStyle(newStyle);
    }

    private Short findIndexedColor(short[] rgb) {
        var palette = ((HSSFWorkbook) getSheet().getWorkbook()).getCustomPalette();
        var color = palette.findColor((byte) rgb[0], (byte) rgb[1], (byte) rgb[2]);

        if (color == null) {
            Set<Short> usedColors = sheetSource.getWorkbookSource().getWorkbookColors();

            short fromIndex = PaletteRecord.FIRST_COLOR_INDEX;
            var toIndex = (short) (PaletteRecord.STANDARD_PALETTE_SIZE + fromIndex);
            for (short colorIndex = fromIndex; colorIndex < toIndex; colorIndex++) {
                if (!usedColors.contains(colorIndex)) {
                    palette.setColorAtIndex(colorIndex, (byte) rgb[0], (byte) rgb[1], (byte) rgb[2]);
                    color = palette.getColor(colorIndex);
                    usedColors.add(colorIndex);
                    break;
                }
            }
            if (color == null) {
                color = palette.findSimilarColor((byte) rgb[0], (byte) rgb[1], (byte) rgb[2]);
            }
        }
        return color == null ? null : color.getIndex();
    }

    @Override
    public void setCellFontBold(int col, int row, boolean bold) {
        Cell cell = PoiExcelHelper.getOrCreateCell(col, row, getSheetToWrite());
        PoiExcelHelper.setCellFontBold(cell, bold);
    }

    @Override
    public void setCellFontItalic(int col, int row, boolean italic) {
        Cell cell = PoiExcelHelper.getOrCreateCell(col, row, getSheetToWrite());
        PoiExcelHelper.setCellFontItalic(cell, italic);
    }

    @Override
    public void setCellFontUnderline(int col, int row, boolean underlined) {
        Cell cell = PoiExcelHelper.getOrCreateCell(col, row, getSheetToWrite());
        byte underline = underlined ? Font.U_SINGLE : Font.U_NONE;
        PoiExcelHelper.setCellFontUnderline(cell, underline);
    }

    @Override
    public void setCellComment(int col, int row, String comment, String prevCommentAuthor) {
        Cell poiCell = PoiExcelHelper.getOrCreateCell(col, row, getSheetToWrite());
        Comment poiComment = null;
        if (comment != null) {
            var sheet = getSheet();
            var factory = sheet.getWorkbook().getCreationHelper();
            var anchor = factory.createClientAnchor();
            anchor.setCol1(poiCell.getColumnIndex());
            anchor.setCol2(poiCell.getColumnIndex());
            anchor.setRow1(poiCell.getRowIndex());
            anchor.setRow2(poiCell.getRowIndex());
            if (poiCell.getCellComment() == null) {
                poiComment = sheet.createDrawingPatriarch().createCellComment(anchor);
            } else {
                poiComment = poiCell.getCellComment();
            }
            poiComment.setString(factory.createRichTextString(comment));
            poiComment.setAuthor(prevCommentAuthor);
        }
        poiCell.setCellComment(poiComment);
    }

    // Kept as an open refactoring task: it needs a design change beyond this cleanup.
    @SuppressWarnings("java:S1135")
    // TODO: move to factory.
    public AXlsCellWriter getCellWriter(Object value) {
        Map<String, AXlsCellWriter> writers = getCellWriters();
        AXlsCellWriter result;
        if (value instanceof Number) {
            result = writers.get(AXlsCellWriter.NUMBER_WRITER);
        } else if (value instanceof Date) {
            result = writers.get(AXlsCellWriter.DATE_WRITER);
        } else if (value instanceof Boolean) {
            result = writers.get(AXlsCellWriter.BOOLEAN_WRITER);
        } else if (EnumUtils.isEnum(value)) {
            result = writers.get(AXlsCellWriter.ENUM_WRITER);
        } else if (EnumUtils.isEnumArray(value)) {
            result = writers.get(AXlsCellWriter.ENUM_ARRAY_WRITER);
        } else if (value.getClass().isArray()) {
            result = writers.get(AXlsCellWriter.ARRAY_WRITER);
        } else {
            // A text starting with "=" is an OpenL formula. Excel formulas are written by setCellFormula alone.
            result = writers.get(AXlsCellWriter.STRING_WRITER);
        }
        return result;
    }

    private Sheet getSheet() {
        return sheetSource.getSheet();
    }

    /**
     * The sheet this grid is about to change.
     *
     * <p>Asking for it says the workbook will hold something the file it was read from does not, so it is kept in
     * memory until it is saved. Unloading it would throw the change away and read the file back in its place.
     *
     * <p>Whoever writes into the sheet or the workbook behind this grid asks for it here, so that what they write
     * and what the grid writes end up in the same workbook.
     */
    public Sheet getSheetToWrite() {
        sheetSource.getWorkbookSource().getWorkbookLoader().setModified(true);
        return getSheet();
    }

    /**
     * The workbook this grid is about to change, kept in memory until it is saved.
     *
     * @see #getSheetToWrite()
     */
    public Workbook getWorkbookToWrite() {
        return getSheetToWrite().getWorkbook();
    }

    @Override
    public void save() throws IOException {
        sheetSource.getWorkbookSource().save();
    }

    public SpreadsheetConstants getSpreadsheetConstants() {
        return sheetSource.getWorkbookSource().getWorkbookLoader().getSpreadsheetConstants();
    }

}
