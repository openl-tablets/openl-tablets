package org.openl.rules.xls.merge;

import static org.openl.rules.xls.merge.XlsSheetsMatcher.getCommentAuthor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.Shape;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellUtil;
import org.apache.poi.ss.util.SheetUtil;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFPictureData;
import org.apache.poi.xssf.usermodel.XSSFRelation;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.xmlbeans.XmlObject;
import org.jspecify.annotations.Nullable;
import org.openxmlformats.schemas.drawingml.x2006.main.CTBlip;
import org.openxmlformats.schemas.drawingml.x2006.main.CTBlipFillProperties;
import org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTAbsoluteAnchor;
import org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTOneCellAnchor;
import org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTPicture;
import org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTTwoCellAnchor;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTConditionalFormatting;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTDxf;

/**
 * This service copies all content from one sheet to another
 *
 * @author Vladyslab Pikus
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class XlsSheetCopier {

    /**
     * Copy content from {@code srcSheet} to {@code destSheet}. If {@code destSheet} has content, it will be erased
     *
     * @param srcWorkbook  source workbook
     * @param srcSheet     source sheet
     * @param destWorkbook destination workbook
     * @param destSheet    destination sheet
     * @param formulas     the results of the formulas of the destination workbook, or {@code null} to leave them as
     *                     they are copied
     * @throws IOException if happened while copy
     */
    static void copy(Workbook srcWorkbook,
                     Sheet srcSheet,
                     Workbook destWorkbook,
                     Sheet destSheet,
                     @Nullable FormulaResults formulas) throws IOException {
        // prepare sheet
        removeAllRows(destSheet);
        // do full copy
        copySheet(new Cursor(srcWorkbook, srcSheet), new Cursor(destWorkbook, destSheet, formulas));
    }

    /**
     * Copy content from source sheet to destination sheet
     *
     * @param src  source
     * @param dest destination
     * @throws IOException if happened while copy
     */
    private static void copySheet(Cursor src, Cursor dest) throws IOException {
        dest.workbook.setSheetHidden(dest.getSheetIndex(), src.isSheetHidden());
        copyColumns(src.sheet, dest.sheet);
        for (var rowNum = src.sheet.getFirstRowNum(); rowNum <= src.sheet.getLastRowNum(); rowNum++) {
            if (rowNum < 0) {
                break;
            }
            src.row = src.sheet.getRow(rowNum);
            if (!XlsSheetsMatcher.hasNoRowContent(src)) {
                dest.row = dest.sheet.createRow(rowNum);
                copyRow(src, dest);
            } else if (src.row != null && (src.row.getZeroHeight() || XlsSheetMerger.customHeight(src.row) >= 0
                    || src.row.isFormatted())) {
                // an empty row keeps the height a user set for it, whether it is hidden, and its style
                dest.row = dest.sheet.createRow(rowNum);
                dest.row.setHeight(XlsSheetMerger.customHeight(src.row));
                dest.row.setZeroHeight(src.row.getZeroHeight());
                copyRowStyle(src, dest);
            }
            dest.row = src.row = null;
        }
        restoreArrayFormulas(dest);
        replaceMergedRegions(src.sheet.getMergedRegions(), dest.sheet);
        copyDrawings(src, dest);
        copyPanes(src.sheet, dest.sheet);
        copyConditionalFormatting(src.sheet, dest.sheet);
    }

    /**
     * Gives a sheet the frozen or split panes of another sheet, or none when the other sheet has none.
     */
    static void copyPanes(Sheet src, Sheet dest) {
        var pane = src.getPaneInformation();
        if (pane == null) {
            dest.createFreezePane(0, 0);
        } else if (pane.isFreezePane()) {
            dest.createFreezePane(pane.getVerticalSplitPosition(),
                    pane.getHorizontalSplitPosition(),
                    pane.getVerticalSplitLeftColumn(),
                    pane.getHorizontalSplitTopRow());
        } else {
            dest.createSplitPane(pane.getVerticalSplitPosition(),
                    pane.getHorizontalSplitPosition(),
                    pane.getVerticalSplitLeftColumn(),
                    pane.getHorizontalSplitTopRow(),
                    pane.getActivePaneType());
        }
    }

    /**
     * Gives a sheet the conditional formatting of another sheet in place of its own, with the formats its rules paint
     * cells with. An .xls sheet keeps its own conditional formatting.
     */
    static void copyConditionalFormatting(Sheet src, Sheet dest) {
        if (!(src instanceof XSSFSheet from) || !(dest instanceof XSSFSheet to)) {
            return;
        }
        var fromStyles = from.getWorkbook().getStylesSource();
        var toStyles = to.getWorkbook().getStylesSource();
        // a format several rules paint with is added once
        var formats = new HashMap<Long, Long>();
        var formattings = new ArrayList<CTConditionalFormatting>();
        for (var source : from.getCTWorksheet().getConditionalFormattingArray()) {
            var formatting = (CTConditionalFormatting) source.copy();
            for (var rule : formatting.getCfRuleArray()) {
                if (rule.isSetDxfId()) {
                    // the size of the formats once one is added, which is one more than its index
                    rule.setDxfId(formats.computeIfAbsent(rule.getDxfId(),
                            id -> toStyles.putDxf((CTDxf) fromStyles.getDxfAt(id.intValue()).copy()) - 1L));
                }
            }
            formattings.add(formatting);
        }
        to.getCTWorksheet().setConditionalFormattingArray(formattings.toArray(CTConditionalFormatting[]::new));
    }

    /**
     * Copies the default width of the columns and height of the rows, and the width and the visibility of every
     * column either sheet lays out.
     */
    private static void copyColumns(Sheet src, Sheet dest) {
        dest.setDefaultColumnWidth(src.getDefaultColumnWidth());
        dest.setDefaultRowHeight(src.getDefaultRowHeight());
        var last = Math.max(XlsSheetMerger.lastLaidOutColumn(src), XlsSheetMerger.lastLaidOutColumn(dest));
        var columns = new TreeSet<Integer>();
        for (var column = 0; column <= last; column++) {
            if (XlsSheetMerger.columnLayout(dest, column) != XlsSheetMerger.columnLayout(src, column)) {
                columns.add(column);
            }
        }
        XlsSheetMerger.takeColumns(src, dest, columns);
    }

    /**
     * Replaces the merged regions of the destination sheet with the given ones.
     *
     * @param regions the merged regions the destination sheet gets
     * @param dest    destination sheet
     * @throws IllegalStateException when two of the regions overlap, or a region crosses an array formula of the
     *                               destination sheet
     */
    static void replaceMergedRegions(List<CellRangeAddress> regions, Sheet dest) {
        dest.removeMergedRegions(IntStream.range(0, dest.getNumMergedRegions()).boxed().collect(Collectors.toSet()));
        // checked once for all the regions: checking each one as it is added compares it with all added before
        for (CellRangeAddress mergedRegion : regions) {
            dest.addMergedRegionUnsafe(mergedRegion);
        }
        dest.validateMergedRegions();
    }

    /**
     * Removes all rows from sheet, its array formulas first: a row holding a part of an array formula cannot be
     * removed.
     */
    private static void removeAllRows(Sheet sheet) {
        for (var row : sheet) {
            for (var cell : row) {
                if (cell.isPartOfArrayFormulaGroup()) {
                    sheet.removeArrayFormula(cell);
                }
            }
        }
        for (var rowNum = sheet.getFirstRowNum(); rowNum <= sheet.getLastRowNum(); rowNum++) {
            var row = sheet.getRow(rowNum);
            if (row != null) {
                sheet.removeRow(row);
            }
        }
    }

    /**
     * Copy row from source sheet to dest sheet
     *
     * @param src  source
     * @param dest destination
     */
    private static void copyRow(Cursor src, Cursor dest) {
        dest.row.setZeroHeight(src.row.getZeroHeight());
        // a row Excel fits to its content stays fitted: only a height a user set is kept
        dest.row.setHeight(XlsSheetMerger.customHeight(src.row));
        copyRowStyle(src, dest);
        for (var cell : src.row) {
            src.cell = cell;
            dest.cell = dest.row.createCell(cell.getColumnIndex());
            copyCell(src, dest);
            dest.cellStyle = src.cellStyle = null;
            dest.cell = src.cell = null;
        }
    }

    /**
     * Gives the destination row the style the source row has of its own: the look of its cells that are not there.
     */
    private static void copyRowStyle(Cursor src, Cursor dest) {
        if (!src.row.isFormatted()) {
            return;
        }
        src.cellStyle = src.row.getRowStyle();
        dest.row.setRowStyle(dest.styleCopies(src.workbook)
                .computeIfAbsent(src.cellStyle.getIndex(), index -> findOrCreateStyle(src, dest)));
        dest.cellStyle = src.cellStyle = null;
    }

    /**
     * Copy cell from source sheet to dest sheet
     *
     * @param src  source
     * @param dest destination
     */
    private static void copyCell(Cursor src, Cursor dest) {
        copyStyles(src, dest);
        copyValue(src, dest);
        copyCommentOf(src, dest);
    }

    /**
     * Copies the value or the formula of a cell. The destination cell keeps its style and comment.
     *
     * <p>A formula comes with the value it keeps, which it goes on showing when it cannot be recalculated, such as a
     * formula that reads another workbook. An array formula is written as a plain formula in its first cell, which
     * notes the cells the formula spans where they land, for {@link #restoreArrayFormulas(Cursor)}; the other cells it
     * spans get the values it gave them. A cell written over the first cell of an array formula copied before is no
     * longer the first cell of that array formula.
     *
     * @param src  source
     * @param dest destination
     * @throws LinkedWorkbookMismatchException when the formula reads another workbook through a link the workbook of
     *                                         the destination numbers differently; a link it lacks is brought along
     */
    static void copyValue(Cursor src, Cursor dest) {
        dest.arrayFormulas.removeIf(range -> range.getFirstRow() == dest.cell.getRowIndex()
                && range.getFirstColumn() == dest.cell.getColumnIndex());
        switch (src.cell.getCellType()) {
            case BLANK -> dest.cell.setBlank();
            case STRING -> dest.cell.setCellValue(src.cell.getRichStringCellValue());
            case ERROR -> dest.cell.setCellErrorValue(src.cell.getErrorCellValue());
            case BOOLEAN -> dest.cell.setCellValue(src.cell.getBooleanCellValue());
            case NUMERIC -> numberOf(src.cell).accept(dest.cell);
            case FORMULA -> {
                if (src.cell.isPartOfArrayFormulaGroup() && !startsArrayFormula(src.cell)) {
                    valueOf(src.cell, src.cell.getCachedFormulaResultType()).accept(dest.cell);
                    // the cell is a part of the array formula once it is restored
                    dest.formulaCopied(src.cell);
                    return;
                }
                XlsExternalLinks.linkWorkbooks(src.cell, dest.cell);
                dest.cell.setCellFormula(src.cell.getCellFormula());
                valueOf(src.cell, src.cell.getCachedFormulaResultType()).accept(dest.cell);
                dest.formulaCopied(src.cell);
                if (startsArrayFormula(src.cell)) {
                    var range = src.cell.getArrayFormulaRange();
                    var rows = dest.cell.getRowIndex() - src.cell.getRowIndex();
                    var columns = dest.cell.getColumnIndex() - src.cell.getColumnIndex();
                    dest.arrayFormulas.add(new CellRangeAddress(range.getFirstRow() + rows,
                            range.getLastRow() + rows,
                            range.getFirstColumn() + columns,
                            range.getLastColumn() + columns));
                }
            }
            default -> throw new IllegalStateException("Unexpected cell type: " + src.cell.getCellType());
        }
    }

    private static boolean startsArrayFormula(Cell cell) {
        if (!cell.isPartOfArrayFormulaGroup()) {
            return false;
        }
        var range = cell.getArrayFormulaRange();
        return range.getFirstRow() == cell.getRowIndex() && range.getFirstColumn() == cell.getColumnIndex();
    }

    /**
     * Makes the array formulas copied into a sheet array formulas again, once every cell they span is written: the
     * first cell keeps the formula, and the other cells keep the values the formula gave them.
     *
     * <p>An array formula whose first cell no longer holds a formula, or that crosses an array formula restored
     * before, was written over later, and is left as it was written.
     */
    static void restoreArrayFormulas(Cursor dest) {
        dest.arrayFormulas.stream()
                .filter(range -> isWhole(dest.sheet, range))
                .forEach(range -> rewriteArray(dest.sheet,
                        range,
                        formula -> dest.sheet.setArrayFormula(formula, range)));
        dest.arrayFormulas.clear();
    }

    private static boolean isWhole(Sheet sheet, CellRangeAddress range) {
        var first = SheetUtil.getCell(sheet, range.getFirstRow(), range.getFirstColumn());
        if (first == null || first.getCellType() != CellType.FORMULA) {
            return false;
        }
        for (var address : range) {
            var cell = SheetUtil.getCell(sheet, address.getRow(), address.getColumn());
            if (cell != null && cell.isPartOfArrayFormulaGroup()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Turns the array formula a cell belongs to into plain content, so that each cell it spans can be written: the
     * first cell keeps the formula as a plain one, and the other cells keep the values the formula gave them.
     *
     * <p>A cell of no array formula is left as it is.
     */
    static void releaseArrayFormula(Cell cell) {
        if (!cell.isPartOfArrayFormulaGroup()) {
            return;
        }
        var sheet = cell.getSheet();
        var range = cell.getArrayFormulaRange();
        rewriteArray(sheet, range, formula -> {
            sheet.removeArrayFormula(cell);
            cellAt(sheet, new CellAddress(range.getFirstRow(), range.getFirstColumn())).setCellFormula(formula);
        });
    }

    /**
     * Changes how the cells of a range hold an array formula, and keeps what they show: the change gets the formula of
     * the first cell, and every cell gets back the value it showed, which an .xls workbook resets.
     */
    private static void rewriteArray(Sheet sheet, CellRangeAddress range, Consumer<String> change) {
        var formula = cellAt(sheet, new CellAddress(range.getFirstRow(), range.getFirstColumn())).getCellFormula();
        var values = new LinkedHashMap<CellAddress, Consumer<Cell>>();
        for (var address : range) {
            var cell = SheetUtil.getCell(sheet, address.getRow(), address.getColumn());
            if (cell != null) {
                values.put(address, valueOf(cell, cell.getCellType() == CellType.FORMULA
                        ? cell.getCachedFormulaResultType()
                        : cell.getCellType()));
            }
        }
        change.accept(formula);
        values.forEach((address, value) -> value.accept(cellAt(sheet, address)));
    }

    private static Cell cellAt(Sheet sheet, CellAddress address) {
        return CellUtil.getCell(CellUtil.getRow(address.getRow(), sheet), address.getColumn());
    }

    /**
     * Writes into another cell the value a cell holds as the given type: the type of a cell with a value, or the type
     * of the value a formula cell keeps.
     */
    private static Consumer<Cell> valueOf(Cell cell, CellType type) {
        return switch (type) {
            case NUMERIC -> numberOf(cell);
            case STRING -> {
                var value = cell.getRichStringCellValue();
                yield dest -> dest.setCellValue(value);
            }
            case BOOLEAN -> {
                var value = cell.getBooleanCellValue();
                yield dest -> dest.setCellValue(value);
            }
            case ERROR -> {
                var value = cell.getErrorCellValue();
                yield dest -> dest.setCellErrorValue(value);
            }
            default -> dest -> {
                // no value
            };
        };
    }

    /**
     * Writes into another cell the number a cell holds, as the cell stores it.
     *
     * <p>Apache POI writes a number as Java writes a {@code double}, so {@code 24} would be stored as {@code 24.0} and
     * show as changed in the merged workbook. The text and the type of a stored number carry no reference to the
     * workbook, so they are copied as they are.
     */
    private static Consumer<Cell> numberOf(Cell cell) {
        var value = cell.getNumericCellValue();
        if (!(cell instanceof XSSFCell xssf) || !xssf.getCTCell().isSetV()) {
            return dest -> dest.setCellValue(value);
        }
        var text = xssf.getCTCell().getV();
        var typed = xssf.getCTCell().isSetT();
        return dest -> {
            dest.setCellValue(value);
            if (dest instanceof XSSFCell to) {
                var ct = to.getCTCell();
                ct.setV(text);
                if (!typed && ct.isSetT()) {
                    ct.unsetT();
                }
            }
        };
    }

    /**
     * Copies the comment of a cell, or removes the comment of the destination cell when the source has none.
     *
     * @param src  source
     * @param dest destination
     */
    static void copyCommentOf(Cursor src, Cursor dest) {
        src.comment = src.cell.getCellComment();
        if (src.comment != null) {
            copyComment(src, dest);
            src.comment = null;
            dest.comment = null;
        } else if (dest.cell.getCellComment() != null) {
            dest.cell.removeCellComment();
        }
    }

    /**
     * Copy cell styles from source sheet to dest sheet
     *
     * @param src  source
     * @param dest destination
     */
    static void copyStyles(Cursor src, Cursor dest) {
        src.cellStyle = src.cell.getCellStyle();
        dest.cellStyle = dest.cell.getCellStyle();
        if (XlsSheetsMatcher.equalStylesInCell(src, dest)) {
            // nothing to copy
            return;
        }
        dest.cellStyle = dest.styleCopies(src.workbook)
                .computeIfAbsent(src.cellStyle.getIndex(), index -> findOrCreateStyle(src, dest));
        dest.cell.setCellStyle(dest.cellStyle);
    }

    /**
     * The first style of the destination workbook that looks as the source style does, or a copy of the source style
     * added to it.
     */
    private static CellStyle findOrCreateStyle(Cursor src, Cursor dest) {
        var numCellStyles = dest.workbook.getNumCellStyles();
        for (var i = 0; i < numCellStyles; i++) {
            dest.cellStyle = dest.workbook.getCellStyleAt(i);
            if (XlsSheetsMatcher.equalStylesInCell(src, dest)) {
                return dest.cellStyle;
            }
        }
        dest.cellStyle = dest.workbook.createCellStyle();

        dest.cellStyle.cloneStyleFrom(src.cellStyle);
        copyNumberFormat(src, dest);

        if (dest.cellStyle instanceof XSSFCellStyle style) {
            var coreCtxf = style.getCoreXf();
            var styleId = coreCtxf.getXfId();
            var stylesSource = ((XSSFWorkbook) dest.originalWorkbook()).getStylesSource();
            if (stylesSource.getCellStyleXfAt((int) styleId) == null) {
                // if parent style doesn't exist in the table, just reset it
                coreCtxf.setXfId(0);
            }
        }
        return dest.cellStyle;
    }

    /**
     * Gives the copy of a style the number format of the source style.
     *
     * <p>A built-in format keeps its id. For a custom format, the workbook finds or adds the format by its code.
     */
    private static void copyNumberFormat(Cursor src, Cursor dest) {
        if (src.cellStyle.getDataFormatString() == null && dest.originalWorkbook() instanceof XSSFWorkbook xssf) {
            // the clone added a format with no code to the workbook, which breaks the formats added after it
            xssf.getStylesSource().removeNumberFormat(dest.cellStyle.getDataFormat());
        }
        dest.cellStyle.setDataFormat(switch (XlsSheetsMatcher.numberFormatOf(src.cellStyle)) {
            case String code -> dest.workbook.createDataFormat().getFormat(code);
            case Object id -> (short) id;
        });
    }

    /**
     * Copy cell comment from source sheet to dest sheet
     *
     * @param src  source
     * @param dest destination
     */
    private static void copyComment(Cursor src, Cursor dest) {
        var srcClientAnchor = src.comment.getClientAnchor();
        var version = dest.workbook.getSpreadsheetVersion();
        var box = areaOf(srcClientAnchor);
        // a box next to a cell moved to the edge of the sheet would leave it: it stays inside, at the edge
        var rows = shift(dest.cell.getRowIndex() - src.cell.getRowIndex(),
                -box.getFirstRow(),
                version.getLastRowIndex() - box.getLastRow());
        var columns = shift(dest.cell.getColumnIndex() - src.cell.getColumnIndex(),
                -box.getFirstColumn(),
                version.getLastColumnIndex() - box.getLastColumn());
        if (dest.cell.getCellComment() != null) {
            dest.comment = dest.cell.getCellComment();
            var destClientAnchor = dest.comment.getClientAnchor();
            copyClientAnchor(srcClientAnchor, destClientAnchor, rows, columns);
        } else {
            // Apache POI doesn't support properly threaded comments
            // see https://bz.apache.org/bugzilla/show_bug.cgi?id=65462
            // So they may coppied incorrectly
            var creationHelper = dest.workbook.getCreationHelper();
            var destClientAnchor = creationHelper.createClientAnchor();
            // raw comment initialization without resize
            destClientAnchor.setRow1(dest.cell.getRowIndex());
            destClientAnchor.setRow2(dest.cell.getRowIndex());
            destClientAnchor.setCol1(dest.cell.getColumnIndex());
            destClientAnchor.setCol2(dest.cell.getColumnIndex());
            Drawing<?> drawingPatriarch = dest.sheet.createDrawingPatriarch();
            dest.comment = drawingPatriarch.createCellComment(destClientAnchor);

            // set comment position and resize
            copyClientAnchor(srcClientAnchor, destClientAnchor, rows, columns);
            dest.cell.setCellComment(dest.comment);
        }

        dest.comment.setAuthor(getCommentAuthor(src.comment));
        dest.comment.setString(src.comment.getString());
    }

    /**
     * The shift of a box by its cell, kept so the box stays inside the sheet. A box that already reaches past the
     * edge of the sheet only moves towards it.
     */
    private static int shift(int by, int least, int most) {
        return by == 0 ? 0 : Math.clamp(by, least, Math.max(least, most));
    }

    /**
     * The cells a box anchored to a sheet lies over.
     */
    static CellRangeAddress areaOf(ClientAnchor anchor) {
        return new CellRangeAddress(Math.min(anchor.getRow1(), anchor.getRow2()),
                Math.max(anchor.getRow1(), anchor.getRow2()),
                Math.min(anchor.getCol1(), anchor.getCol2()),
                Math.max(anchor.getCol1(), anchor.getCol2()));
    }

    /**
     * Copies the place of a box moved by rows and columns, so a comment copied to another cell stays next to it.
     */
    private static void copyClientAnchor(ClientAnchor src, ClientAnchor dest, int rows, int columns) {
        dest.setCol1(src.getCol1() + columns);
        dest.setCol2(src.getCol2() + columns);
        dest.setRow1(src.getRow1() + rows);
        dest.setRow2(src.getRow2() + rows);
        dest.setDx1(src.getDx1());
        dest.setDx2(src.getDx2());
        dest.setDy1(src.getDy1());
        dest.setDy2(src.getDy2());
        dest.setAnchorType(src.getAnchorType());
    }

    /**
     * Copy drawings from source sheet to dest sheet
     *
     * @param src  source
     * @param dest destination
     */
    static void copyDrawings(Cursor src, Cursor dest) throws IOException {
        if (!(src.sheet instanceof XSSFSheet) || !(dest.sheet instanceof XSSFSheet)) {
            return;
        }

        var srcDrawing = (XSSFDrawing) src.sheet.getDrawingPatriarch();
        var destDrawing = (XSSFDrawing) dest.sheet.getDrawingPatriarch();
        if (srcDrawing == null) {
            if (destDrawing != null) {
                deletePictures(destDrawing);
            }
            return;
        }

        Function<XSSFDrawing, Map<String, XSSFPicture>> pictureGroup = drawing -> XlsSheetsMatcher
                .picturesByName(drawing.getShapes()
                        .stream()
                        .filter(XSSFPicture.class::isInstance)
                        .map(XSSFPicture.class::cast)
                        .toList());

        var pictures1 = pictureGroup.apply(srcDrawing);
        if (destDrawing == null) {
            for (XSSFPicture srcPicture : pictures1.values()) {
                src.picture = srcPicture;
                createPicture(src, dest);
                src.picture = null;
            }
        } else {
            var pictures2 = pictureGroup.apply(destDrawing);
            replacePictures(src, dest, pictures1, pictures2);
        }
    }

    private static void deletePictures(XSSFDrawing drawing) {
        for (Shape shape : drawing.getShapes()) {
            if (shape instanceof XSSFPicture picture) {
                deletePicture(picture);
            }
        }
    }

    /**
     * Makes the destination pictures match the source ones: rewrites the data of the pictures present in both, creates
     * the missing ones and deletes the pictures the source does not have.
     */
    private static void replacePictures(Cursor src,
                                        Cursor dest,
                                        Map<String, XSSFPicture> pictures1,
                                        Map<String, XSSFPicture> pictures2) throws IOException {
        for (Map.Entry<String, XSSFPicture> entry : pictures1.entrySet()) {
            src.picture = entry.getValue();
            var destPic = pictures2.get(entry.getKey());
            if (destPic != null) {
                replacePictureData(destPic, src.picture.getPictureData());
            } else {
                createPicture(src, dest);
            }
            src.picture = null;
        }

        for (Map.Entry<String, XSSFPicture> entry : pictures2.entrySet()) {
            if (pictures1.get(entry.getKey()) == null) {
                deletePicture(entry.getValue());
            }
        }
    }

    /**
     * Gives the picture the data of another one. A picture that shares its data with other pictures, as copies of
     * one picture do, gets data of its own, so the others show what they showed.
     */
    private static void replacePictureData(XSSFPicture picture, XSSFPictureData data) throws IOException {
        var media = picture.getPictureData().getPackagePart();
        var workbook = picture.getSheet().getWorkbook();
        if (picturesOf(workbook, media) == 1) {
            try (var os = media.getOutputStream()) {
                os.write(data.getData());
            }
            return;
        }
        var id = embedOf(picture);
        var drawing = picture.getDrawing();
        var added = workbook.getAllPictures().get(workbook.addPicture(data.getData(), data.getPictureType()));
        var relation = drawing.addRelation(null, XSSFRelation.IMAGES, added).getRelationship();
        picture.getCTPicture().getBlipFill().getBlip().setEmbed(relation.getId());
        if (picturesOf(drawing, id) == 0) {
            drawing.getPackagePart().removeRelationship(id);
        }
    }

    /** The id of the relationship of the drawing that leads to the data of the picture, or {@code null}. */
    private static @Nullable String embedOf(XSSFPicture picture) {
        return Optional.ofNullable(picture.getCTPicture())
                .map(CTPicture::getBlipFill)
                .map(CTBlipFillProperties::getBlip)
                .map(CTBlip::getEmbed)
                .orElse(null);
    }

    /** How many pictures of the drawing show the data the relationship leads to. */
    private static long picturesOf(XSSFDrawing drawing, @Nullable String id) {
        return drawing.getShapes()
                .stream()
                .filter(XSSFPicture.class::isInstance)
                .filter(shape -> id != null && id.equals(embedOf((XSSFPicture) shape)))
                .count();
    }

    /** How many pictures of the workbook show the data the part holds. */
    private static long picturesOf(XSSFWorkbook workbook, PackagePart media) {
        var pictures = 0L;
        for (Sheet sheet : workbook) {
            if (sheet.getDrawingPatriarch() instanceof XSSFDrawing drawing) {
                pictures += drawing.getRelationParts()
                        .stream()
                        .filter(relation -> media.equals(relation.getDocumentPart().getPackagePart()))
                        .mapToLong(relation -> picturesOf(drawing, relation.getRelationship().getId()))
                        .sum();
            }
        }
        return pictures;
    }

    /**
     * Deletes the picture from its sheet. Its data stays while another picture shows it: copies of one picture share
     * their data.
     *
     * @param picture to delete
     */
    private static void deletePicture(XSSFPicture picture) {
        var id = embedOf(picture);
        var drawing = picture.getDrawing();
        // The picture is still counted: it is taken out of the drawing below
        if (id != null && picturesOf(drawing, id) == 1) {
            var packagePart = drawing.getPackagePart();
            var media = drawing.getRelationPartById(id).getDocumentPart().getPackagePart();
            var last = picturesOf(picture.getSheet().getWorkbook(), media) == 1;
            packagePart.removeRelationship(id);
            if (last) {
                packagePart.getPackage().deletePartRecursive(media.getPartName());
            }
        }

        try (var cursor = picture.getCTPicture().newCursor()) {
            cursor.toParent();
            if (cursor.getObject() instanceof CTTwoCellAnchor) {
                var i = indexOf(drawing.getCTDrawing().getTwoCellAnchorArray(), cursor.getObject());
                if (i >= 0) {
                    drawing.getCTDrawing().removeTwoCellAnchor(i);
                }
            } else if (cursor.getObject() instanceof CTOneCellAnchor) {
                var i = indexOf(drawing.getCTDrawing().getOneCellAnchorArray(), cursor.getObject());
                if (i >= 0) {
                    drawing.getCTDrawing().removeOneCellAnchor(i);
                }
            } else if (cursor.getObject() instanceof CTAbsoluteAnchor) {
                var i = indexOf(drawing.getCTDrawing().getAbsoluteAnchorArray(), cursor.getObject());
                if (i >= 0) {
                    drawing.getCTDrawing().removeAbsoluteAnchor(i);
                }
            }
        }
    }

    /**
     * Finds the position of the anchor among the anchors of a drawing.
     *
     * @return the index of the anchor, or {@code -1} if the drawing does not hold it
     */
    private static int indexOf(XmlObject[] anchors, XmlObject anchor) {
        for (var i = 0; i < anchors.length; i++) {
            if (anchor.equals(anchors[i])) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Copy picture from source sheet to dest sheet
     *
     * @param src  source
     * @param dest destination
     */
    private static void createPicture(Cursor src, Cursor dest) {
        var creationHelper = dest.workbook.getCreationHelper();
        var srcClientAnchor = src.picture.getClientAnchor();
        var destClientAnchor = creationHelper.createClientAnchor();
        copyClientAnchor(srcClientAnchor, destClientAnchor, 0, 0);

        var srcPictureData = src.picture.getPictureData();
        var pictureIdx = dest.workbook.addPicture(srcPictureData.getData(), srcPictureData.getPictureType());
        Drawing<?> destDrawing = dest.sheet.getDrawingPatriarch();
        if (destDrawing == null) {
            destDrawing = dest.sheet.createDrawingPatriarch();
        }
        destDrawing.createPicture(destClientAnchor, pictureIdx);
    }

}
