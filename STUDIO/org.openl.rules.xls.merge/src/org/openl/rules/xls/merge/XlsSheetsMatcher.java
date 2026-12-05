package org.openl.rules.xls.merge;

import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.hssf.usermodel.HSSFFont;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.hssf.util.HSSFColor;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.BuiltinFormats;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Shape;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.jspecify.annotations.Nullable;

import org.openl.util.CollectionUtils;

/**
 * Finds changes in two sheets from two workbooks.
 *
 * @author Vladyslav Pikus
 */
@Slf4j
public class XlsSheetsMatcher {

    private XlsSheetsMatcher() {
        // Utility class
    }

    private static final Pattern THREADED_COMMENT_MARKER = Pattern
            .compile("^tc=\\{[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}}$");

    /**
     * Finds changes in two sheets from two workbooks.
     *
     * @param baseWorkbook base workbook
     * @param baseSheet    sheet of {@code baseWorkbook}
     * @param workbook     updated workbook
     * @param sheet        sheet of {@code workbook}
     * @return {@code true} if any difference is detected between {@code baseSheet} and {@code sheet}, otherwise
     * {@code false}
     */
    public static boolean hasChanges(Workbook baseWorkbook, Sheet baseSheet, Workbook workbook, Sheet sheet) {
        var baseCursor = new Cursor(baseWorkbook, baseSheet);
        var cursor = new Cursor(workbook, sheet);

        return !equalSheets(baseCursor, cursor);
    }

    /**
     * Equals two sheets from two workbooks.
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalSheets(Cursor baseCursor, Cursor cursor) {
        // number of rows and cells equal for base sheet and second one, let's check content
        var isHidden1 = baseCursor.isSheetHidden();
        var isHidden2 = cursor.isSheetHidden();
        if (isHidden1 != isHidden2) {
            log.debug("Base '{}' sheet is hidden={}, but another sheet is hidden={}.",
                    baseCursor.sheet.getSheetName(),
                    isHidden1,
                    isHidden2);
            return false;
        }

        var lastRowNum = Math.max(baseCursor.sheet.getLastRowNum(), cursor.sheet.getLastRowNum());
        var firstRowNum = Math.min(baseCursor.sheet.getFirstRowNum(), cursor.sheet.getFirstRowNum());
        for (var i = firstRowNum; i <= lastRowNum; i++) {
            baseCursor.row = baseCursor.sheet.getRow(i);
            cursor.row = cursor.sheet.getRow(i);
            if (!equalContentInRow(baseCursor, cursor)) {
                return false;
            }
        }

        return equalDrawings(baseCursor, cursor);
    }

    /**
     * Equals drawings elements from two sheets
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    static boolean equalDrawings(Cursor baseCursor, Cursor cursor) {
        List<XSSFPicture> shapes1 = baseCursor.getSheetPictures();
        List<XSSFPicture> shapes2 = cursor.getSheetPictures();
        if (CollectionUtils.isEmpty(shapes1)) {
            if (CollectionUtils.isNotEmpty(shapes2)) {
                log.debug("Base '{}' sheet hasn't drawings, but another sheet has", baseCursor.sheet.getSheetName());
                return false;
            } else {
                return true;
            }
        }
        if (CollectionUtils.isEmpty(shapes2)) {
            log.debug("Base '{}' sheet has drawings, but another sheet hasn't", baseCursor.sheet.getSheetName());
            return false;
        }
        if (shapes1.size() != shapes2.size()) {
            log.debug("Base '{}' sheet has {} drawings, but another sheet has {}",
                    baseCursor.sheet.getSheetName(),
                    shapes1.size(),
                    shapes2.size());
            return false;
        }
        var shapesMap2 = cursor.getSheetShapes()
                .stream()
                .collect(Collectors.toMap(Shape::getShapeName, Function.identity()));
        for (XSSFPicture picture1 : shapes1) {
            var picture2 = Optional.ofNullable(shapesMap2.get(picture1.getShapeName()))
                    .filter(XSSFPicture.class::isInstance)
                    .map(XSSFPicture.class::cast)
                    .orElse(null);
            if (picture2 == null) {
                log.debug("Base '{}' sheet has picture '{}', but another sheet hasn't",
                        baseCursor.sheet.getSheetName(),
                        picture1.getShapeName());
                return false;
            }
            if (!equalPictureData(baseCursor, picture1, picture2)) {
                return false;
            }
        }
        return true;
    }

    private static boolean equalPictureData(Cursor baseCursor, XSSFPicture picture1, XSSFPicture picture2) {
        var pictureData1 = picture1.getPictureData();
        var pictureData2 = picture2.getPictureData();

        var pictureType1 = pictureData1.getPictureType();
        var pictureType2 = pictureData2.getPictureType();
        if (pictureType1 != pictureType2) {
            log.debug("Base '{}' sheet, picture '{}' PictureType={}, but another PictureType={}",
                    baseCursor.sheet.getSheetName(),
                    picture1.getShapeName(),
                    pictureType1,
                    pictureType2);
            return false;
        }
        var mimeType1 = pictureData1.getMimeType();
        var mimeType2 = pictureData2.getMimeType();
        if (!mimeType1.equals(mimeType2)) {
            log.debug("Base '{}' sheet, picture '{}' MimeType={}, but another MimeType={}",
                    baseCursor.sheet.getSheetName(),
                    picture1.getShapeName(),
                    mimeType1,
                    mimeType2);
            return false;
        }
        var data1 = pictureData1.getData();
        var data2 = pictureData2.getData();
        if (data1.length != data2.length) {
            log.debug("Base '{}' sheet, picture '{}' data.length={}, but another data.length={}",
                    baseCursor.sheet.getSheetName(),
                    picture1.getShapeName(),
                    data1.length,
                    data2.length);
            return false;
        }
        for (var i = 0; i < data1.length; i++) {
            if (data1[i] != data2[i]) {
                log.debug("Base '{}' sheet, picture '{}' data[{}]={}, but another data.[{}]={}",
                        baseCursor.sheet.getSheetName(),
                        picture1.getShapeName(),
                        i,
                        data1[i],
                        i,
                        data2[i]);
                return false;
            }
        }
        return true;
    }

    /**
     * Equals rows from two sheets
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalContentInRow(Cursor baseCursor, Cursor cursor) {
        if (isNullOrEmpty(baseCursor.row)) {
            // if row has no cell, we assume that it's equal to null
            if (isNullOrEmpty(cursor.row)) {
                return true;
            } else {
                log.debug("Base '{}' sheet {} row is null. But the same row in another sheet is not.",
                        baseCursor.sheet.getSheetName(),
                        cursor.row.getRowNum());
                return false;
            }
        }
        if (isNullOrEmpty(cursor.row)) {
            log.debug("Base '{}' sheet {} row isn't null. But the same row in another sheet is null.",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.row.getRowNum());
            return false;
        }

        var lastCellNum = Math.max(baseCursor.row.getLastCellNum(), cursor.row.getLastCellNum());
        var firstCellNum = Math.min(baseCursor.row.getFirstCellNum(), cursor.row.getFirstCellNum());
        for (var i = firstCellNum; i <= lastCellNum; i++) {
            baseCursor.cell = baseCursor.row.getCell(i);
            cursor.cell = cursor.row.getCell(i);
            if (!equalContentInCell(baseCursor, cursor)) {
                return false;
            }
        }
        return true;
    }

    public static boolean isNullOrEmpty(Row row) {
        if (row == null) {
            return true;
        }
        Iterator<Cell> cells = row.cellIterator();
        while (cells.hasNext()) {
            if (!isNullOrEmpty(cells.next())) {
                return false;
            }
        }
        // if row has no cell, assume that it's equal to null or no custom styles
        return true;
    }

    /**
     * Equals cells from two sheets
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalContentInCell(Cursor baseCursor, Cursor cursor) {
        if (hasNoContent(baseCursor)) {
            if (hasNoContent(cursor)) {
                return true;
            } else {
                log.debug("Base sheet={}&cell={} is null, but second is not",
                        baseCursor.sheet.getSheetName(),
                        cursor.cell.getAddress());
                return false;
            }
        }
        if (hasNoContent(cursor)) {
            log.debug("Base sheet={}&cell={} isn't null, but second is null",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.cell.getAddress());
            return false;
        }

        if (!equalCellMergedRegions(baseCursor, cursor)) {
            return false;
        }

        if (baseCursor.cell.getCellType() != cursor.cell.getCellType()) {
            log.debug("Base sheet={}&cell={} contentType='{}', but second contentType='{}'",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.cell.getAddress(),
                    baseCursor.cell.getCellType(),
                    cursor.cell.getCellType());
            return false;
        }

        if (!equalValueInCell(baseCursor, cursor)) {
            return false;
        }

        baseCursor.comment = baseCursor.cell.getCellComment();
        cursor.comment = cursor.cell.getCellComment();
        if (!equalCommentInCell(baseCursor, cursor)) {
            log.debug("Base sheet={}&cell={} cell comment doesn't equal to another",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.cell.getAddress());
            return false;
        }

        baseCursor.cellStyle = baseCursor.cell.getCellStyle();
        cursor.cellStyle = cursor.cell.getCellStyle();
        return equalStylesInCell(baseCursor, cursor);
    }

    /**
     * Equals the values or formulas of the current cells of two cursors. A missing cell and a blank one have no value.
     *
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    static boolean equalValues(Cursor baseCursor, Cursor cursor) {
        var hasValue1 = hasValue(baseCursor.cell);
        var hasValue2 = hasValue(cursor.cell);
        if (!hasValue1 || !hasValue2) {
            return hasValue1 == hasValue2;
        }
        var type = baseCursor.cell.getCellType();
        if (type != cursor.cell.getCellType()) {
            return false;
        }
        // A number shown as a date is still the same number: the date format belongs to the style.
        return type == CellType.NUMERIC
                ? baseCursor.cell.getNumericCellValue() == cursor.cell.getNumericCellValue()
                : equalValueInCell(baseCursor, cursor);
    }

    /**
     * Equals the comments of the current cells of two cursors. A missing cell has no comment.
     *
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    static boolean equalComments(Cursor baseCursor, Cursor cursor) {
        baseCursor.comment = baseCursor.cell == null ? null : baseCursor.cell.getCellComment();
        cursor.comment = cursor.cell == null ? null : cursor.cell.getCellComment();
        if (baseCursor.cell == null || cursor.cell == null) {
            return baseCursor.comment == null && cursor.comment == null;
        }
        return equalCommentInCell(baseCursor, cursor);
    }

    /**
     * Equals the styles of the current cells of two cursors. A missing cell has the default style.
     *
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    static boolean equalStyles(Cursor baseCursor, Cursor cursor) {
        if (baseCursor.cell == null) {
            return cursor.cell == null || isUnstyled(cursor.cell);
        } else if (cursor.cell == null) {
            return isUnstyled(baseCursor.cell);
        }
        baseCursor.cellStyle = baseCursor.cell.getCellStyle();
        cursor.cellStyle = cursor.cell.getCellStyle();
        return equalStylesInCell(baseCursor, cursor);
    }

    /**
     * Tells whether two sheets hold the same: the same values, formulas, comments, merged cells and pictures, the same
     * visibility, and the same data validation and hyperlinks, whatever their look: the formatting of their cells,
     * their conditional formatting, their frozen panes and the sizes of their rows and columns.
     */
    static boolean equalContent(Cursor baseCursor, Cursor cursor) {
        if (!Set.copyOf(baseCursor.getMergedRegions()).equals(Set.copyOf(cursor.getMergedRegions()))
                || !equalDrawings(baseCursor, cursor)
                || baseCursor.isSheetHidden() != cursor.isSheetHidden()
                || !XlsSheetMerger.settingsOf(baseCursor.sheet).equals(XlsSheetMerger.settingsOf(cursor.sheet))) {
            return false;
        }
        var first = Math.min(firstRowOf(baseCursor.sheet), firstRowOf(cursor.sheet));
        var last = Math.max(baseCursor.sheet.getLastRowNum(), cursor.sheet.getLastRowNum());
        var equal = true;
        for (var row = first; equal && row <= last; row++) {
            equal = rowsHoldAlike(baseCursor, cursor, baseCursor.sheet.getRow(row), cursor.sheet.getRow(row));
        }
        return equal;
    }

    private static boolean rowsHoldAlike(Cursor baseCursor, Cursor cursor, @Nullable Row baseRow, @Nullable Row row) {
        var first = Math.min(firstCellOf(baseRow), firstCellOf(row));
        var last = Math.max(endOf(baseRow), endOf(row));
        var equal = true;
        for (var column = first; equal && column < last; column++) {
            equal = holdAlike(baseCursor, cursor, cellOf(baseRow, column), cellOf(row, column));
        }
        return equal;
    }

    /** The first row of a sheet, or {@link Integer#MAX_VALUE} for a sheet with no row. */
    private static int firstRowOf(Sheet sheet) {
        return sheet.getFirstRowNum() < 0 ? Integer.MAX_VALUE : sheet.getFirstRowNum();
    }

    /** The column of the first cell of a row, or {@link Integer#MAX_VALUE} for a row with no cell. */
    private static int firstCellOf(@Nullable Row row) {
        return row == null || row.getFirstCellNum() < 0 ? Integer.MAX_VALUE : row.getFirstCellNum();
    }

    /** The column after the last cell of a row, or {@code -1} for a row with no cell. */
    private static int endOf(@Nullable Row row) {
        return row == null ? -1 : row.getLastCellNum();
    }

    private static @Nullable Cell cellOf(@Nullable Row row, int column) {
        return row == null ? null : row.getCell(column);
    }

    private static boolean holdAlike(Cursor baseCursor, Cursor cursor, @Nullable Cell baseCell, @Nullable Cell cell) {
        baseCursor.cell = baseCell;
        cursor.cell = cell;
        try {
            return equalValues(baseCursor, cursor) && equalComments(baseCursor, cursor);
        } finally {
            baseCursor.cell = null;
            cursor.cell = null;
        }
    }

    /**
     * Tells whether two cells are formatted alike, as the merge compares them: the number format, the alignment, the
     * font, the borders and the fill.
     *
     * <p>The cells may come from different workbooks. A cell in the default font of its workbook takes another font
     * when the workbook changes its default font. A missing cell has the default formatting.
     */
    public static boolean equalFormatting(@Nullable Cell cell, @Nullable Cell other) {
        if (cell == null || other == null) {
            return cell == other || isUnstyled(Objects.requireNonNullElse(cell, other));
        }
        return equalStyles(cursorAt(cell), cursorAt(other));
    }

    private static Cursor cursorAt(Cell cell) {
        var cursor = new Cursor(cell.getSheet().getWorkbook(), cell.getSheet());
        cursor.cell = cell;
        return cursor;
    }

    /**
     * Tells whether a cell has a value or a formula: a missing cell and a blank one have none.
     */
    static boolean hasValue(@Nullable Cell cell) {
        return cell != null && cell.getCellType() != CellType.BLANK;
    }

    /**
     * Tells whether a cell looks like a cell with no style: the default format, alignment, borders and fill, no
     * wrapping or shrinking of the text, and the default font of the workbook.
     */
    static boolean isUnstyled(Cell cell) {
        var style = cell.getCellStyle();
        if (!isDefaultStyle(style) || style.getWrapText() || style.getShrinkToFit()) {
            return false;
        }
        var workbook = cell.getSheet().getWorkbook();
        var font = workbook.getFontAt(style.getFontIndex());
        var defaultFont = workbook.getFontAt(0);
        return font.getFontName().equals(defaultFont.getFontName())
                && font.getFontHeight() == defaultFont.getFontHeight()
                && font.getBold() == defaultFont.getBold()
                && font.getItalic() == defaultFont.getItalic()
                && font.getUnderline() == defaultFont.getUnderline()
                && font.getStrikeout() == defaultFont.getStrikeout()
                && font.getColor() == defaultFont.getColor();
    }

    /**
     * Compares the values of two cells of the same type.
     *
     * @throws IllegalStateException if the cell type is not supported
     */
    // A when guard is allowed only on a pattern label, not on the constant labels this switch dispatches on.
    @SuppressWarnings("java:S6916")
    private static boolean equalValueInCell(Cursor baseCursor, Cursor cursor) {
        final var baseCellType = baseCursor.cell.getCellType();
        switch (baseCellType) {
            case BLANK, STRING, ERROR -> {
                if (!baseCursor.cell.toString().equals(cursor.cell.toString())) {
                    log.debug("Base sheet={}&cell={} string content='{}', but second string content='{}'",
                            baseCursor.sheet.getSheetName(),
                            baseCursor.cell.getAddress(),
                            baseCursor.cell.toString(),
                            cursor.cell.toString());
                    return false;
                }
            }
            case BOOLEAN -> {
                if (baseCursor.cell.getBooleanCellValue() != cursor.cell.getBooleanCellValue()) {
                    log.debug("Base sheet={}&cell={} boolean content='{}', but another boolean content='{}'",
                            baseCursor.sheet.getSheetName(),
                            baseCursor.cell.getAddress(),
                            baseCursor.cell.getBooleanCellValue(),
                            cursor.cell.getBooleanCellValue());
                    return false;
                }
            }
            case NUMERIC -> {
                return equalNumericValueInCell(baseCursor, cursor);
            }
            case FORMULA -> {
                // Trim leading/trailing spaces from formulas
                // For some unknown reason Apache POI org.apache.poi.ss.usermodel.Cell#setCellFormula trims spaces
                // automatically.As a result formula cell will not be equals if the same value is set via
                // Apache POI and Microsoft Office 360
                if (differs(baseCursor,
                        "formula content",
                        baseCursor.cell.getCellFormula().trim(),
                        cursor.cell.getCellFormula().trim())) {
                    return false;
                }
            }
            default -> throw new IllegalStateException("Unexpected cell type: " + baseCellType);
        }
        return true;
    }

    private static boolean equalNumericValueInCell(Cursor baseCursor, Cursor cursor) {
        if (DateUtil.isCellDateFormatted(baseCursor.cell)) {
            if (!DateUtil.isCellDateFormatted(cursor.cell)) {
                log.debug("Base sheet={}&cell={} cell is date formatted, but another cell is not",
                        baseCursor.sheet.getSheetName(),
                        baseCursor.cell.getAddress());
                return false;
            }
            if (differs(baseCursor,
                    "date content",
                    baseCursor.cell.getDateCellValue(),
                    cursor.cell.getDateCellValue())) {
                return false;
            }
        } else {
            var num1 = baseCursor.cell.getNumericCellValue();
            var num2 = cursor.cell.getNumericCellValue();
            if (num1 != num2) {
                log.debug("Base sheet={}&cell={} numeric content='{}', but second numeric content='{}'",
                        baseCursor.sheet.getSheetName(),
                        baseCursor.cell.getAddress(),
                        num1,
                        num2);
                return false;
            }
        }
        return true;
    }

    /**
     * Tells whether a property of the two cells differs, and logs the difference.
     */
    private static boolean differs(Cursor base, String what, @Nullable Object value1, @Nullable Object value2) {
        if (Objects.equals(value1, value2)) {
            return false;
        }
        logDifference(base, what, value1, value2);
        return true;
    }

    private static boolean differsInColor(Cursor base, String what, XSSFColor color1, XSSFColor color2) {
        if (equalColor(color1, color2)) {
            return false;
        }
        logDifference(base, what, toARGBHex(color1), toARGBHex(color2));
        return true;
    }

    private static boolean differsInColor(Cursor base, String what, HSSFColor color1, HSSFColor color2) {
        if (equalColor(color1, color2)) {
            return false;
        }
        logDifference(base, what, toARGBHex(color1), toARGBHex(color2));
        return true;
    }

    private static void logDifference(Cursor base, String what, @Nullable Object value1, @Nullable Object value2) {
        log.debug("Base sheet={}&cell={} {}='{}', but second {}='{}'",
                base.sheet.getSheetName(),
                base.cell.getAddress(),
                what,
                value1,
                what,
                value2);
    }

    /**
     * Equals merged regions from two sheets
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalCellMergedRegions(Cursor baseCursor, Cursor cursor) {
        var mergedRegion1 = baseCursor.getCellMergedRegion();
        var mergedRegion2 = cursor.getCellMergedRegion();
        if (mergedRegion1 == null) {
            if (mergedRegion2 != null) {
                log.debug("Base sheet={}&cell={} is not merged, but second is merged",
                        baseCursor.sheet.getSheetName(),
                        baseCursor.cell.getAddress());
                return false;
            } else {
                return true;
            }
        }
        if (mergedRegion2 == null) {
            log.debug("Base sheet={}&cell={} is merged, but second is not",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.cell.getAddress());
            return false;
        }

        if (differs(baseCursor,
                "merged region FirstColumn",
                mergedRegion1.getFirstColumn(),
                mergedRegion2.getFirstColumn())) {
            return false;
        }

        if (differs(baseCursor,
                "merged region LastColumn",
                mergedRegion1.getLastColumn(),
                mergedRegion2.getLastColumn())) {
            return false;
        }

        if (differs(baseCursor, "merged region FirstRow", mergedRegion1.getFirstRow(), mergedRegion2.getFirstRow())) {
            return false;
        }

        if (differs(baseCursor, "merged region LastRow", mergedRegion1.getLastRow(), mergedRegion2.getLastRow())) {
            return false;
        }

        return true;
    }

    /**
     * Equals cell comments
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalCommentInCell(Cursor baseCursor, Cursor cursor) {
        if (baseCursor.comment == null) {
            if (cursor.comment == null) {
                return true;
            } else {
                log.debug("Base sheet={}&cell={} cell comment is null, but second is not",
                        baseCursor.sheet.getSheetName(),
                        baseCursor.cell.getAddress());
                return false;
            }
        }
        if (cursor.comment == null) {
            log.debug("Base sheet={}&cell={} cell comment is not null, but second is null",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.cell.getAddress());
            return false;
        }

        if (differs(baseCursor,
                "cell comment author",
                getCommentAuthor(baseCursor.comment),
                getCommentAuthor(cursor.comment))) {
            return false;
        }

        var commentTxt1 = baseCursor.comment.getString();
        var commentTxt2 = cursor.comment.getString();
        if (commentTxt1.length() != commentTxt2.length()) {
            log.debug("Base sheet={}&cell={} cell comment length='{}', but second cell comment length='{}'",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.cell.getAddress(),
                    commentTxt1.length(),
                    commentTxt2.length());
            return false;
        }
        if (!commentTxt1.getString().equals(commentTxt2.getString())) {
            log.debug("Base sheet={}&cell={} cell comment='{}', but second cell comment='{}'",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.cell.getAddress(),
                    commentTxt1.getString(),
                    commentTxt2.getString());
            return false;
        }
        return true;
    }

    /**
     * Get comment author. For now, Apache POI doesn't support Threaded Comments, that was introduced in MS Excel 365,
     * such comments has an identifier instead of author name that matches the following pattern {@code tc={UUID}}, if
     * author name matches this pattern, it means that it's a threaded comment, so returns stubbed author. If don't use
     * a stub, copied comment will never visible in Excel
     *
     * @param comment comment
     * @return return original author or threaded comment stub
     * @see <a href="https://bz.apache.org/bugzilla/show_bug.cgi?id=65462">Apache POI Threaded Comment Issue</a>
     */
    public static String getCommentAuthor(Comment comment) {
        var match = THREADED_COMMENT_MARKER.matcher(comment.getAuthor());
        if (match.matches()) {
            return "Mock User";
        }
        return comment.getAuthor();
    }

    /**
     * Equals cell styles
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    static boolean equalStylesInCell(Cursor baseCursor, Cursor cursor) {
        short dataFormat1 = baseCursor.cellStyle.getDataFormat();
        short dataFormat2 = cursor.cellStyle.getDataFormat();
        if (dataFormat1 != dataFormat2) {
            var dataFormatStr1 = baseCursor.cellStyle.getDataFormatString();
            var dataFormatStr2 = cursor.cellStyle.getDataFormatString();
            // For some reason, dataformat index may not be equal, but String representation is equal
            // In this case, there is no visual difference in MS Excel. So, it may sense to assume,
            // if string representation of dataformat is equal, dataformat index may be ignored
            if (!Objects.equals(dataFormatStr1, dataFormatStr2)) {
                log.debug("Base sheet={}&cell={} DataFormat='{}', but second DataFormat='{}'",
                        baseCursor.sheet.getSheetName(),
                        baseCursor.cell.getAddress(),
                        dataFormatStr1,
                        dataFormatStr2);
                return false;
            }
        }

        if (differs(baseCursor,
                "horizontalAlignment",
                baseCursor.cellStyle.getAlignment(),
                cursor.cellStyle.getAlignment())) {
            return false;
        }

        if (differs(baseCursor,
                "VerticalAlignment",
                baseCursor.cellStyle.getVerticalAlignment(),
                cursor.cellStyle.getVerticalAlignment())) {
            return false;
        }

        if (differs(baseCursor, "Indention", baseCursor.cellStyle.getIndention(), cursor.cellStyle.getIndention())) {
            return false;
        }

        if (differs(baseCursor, "Rotation", baseCursor.cellStyle.getRotation(), cursor.cellStyle.getRotation())) {
            return false;
        }

        if (differs(baseCursor, "WrapText", baseCursor.cellStyle.getWrapText(), cursor.cellStyle.getWrapText())) {
            return false;
        }

        if (differs(baseCursor,
                "ShrinkToFit",
                baseCursor.cellStyle.getShrinkToFit(),
                cursor.cellStyle.getShrinkToFit())) {
            return false;
        }

        return equalFontInCell(baseCursor, cursor) && equalBorderInCell(baseCursor,
                cursor) && equalFillInCell(baseCursor, cursor);
    }

    /**
     * Equals cell fonts
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalFontInCell(Cursor baseCursor, Cursor cursor) {
        var baseFont = baseCursor.workbook.getFontAt(baseCursor.cellStyle.getFontIndex());
        var font = cursor.workbook.getFontAt(cursor.cellStyle.getFontIndex());

        if (differs(baseCursor, "FontName", baseFont.getFontName(), font.getFontName())) {
            return false;
        }

        if (differs(baseCursor, "FontHeightInPoints", baseFont.getFontHeightInPoints(), font.getFontHeightInPoints())) {
            return false;
        }

        if (baseFont instanceof XSSFFont fFont2 && font instanceof XSSFFont fFont3) {
            if (differsInColor(baseCursor, "XSSFColor", fFont2.getXSSFColor(), fFont3.getXSSFColor())) {
                return false;
            }
        } else if (baseFont instanceof HSSFFont fFont && font instanceof HSSFFont fFont1) {
            if (differsInColor(baseCursor,
                    "HSSFColor",
                    fFont.getHSSFColor((HSSFWorkbook) baseCursor.originalWorkbook()),
                    fFont1.getHSSFColor((HSSFWorkbook) cursor.originalWorkbook()))) {
                return false;
            }
        }

        if (differs(baseCursor, "FontColor", baseFont.getColor(), font.getColor())) {
            return false;
        }

        if (differs(baseCursor, "font Bold", baseFont.getBold(), font.getBold())) {
            return false;
        }

        if (differs(baseCursor, "font Underline", baseFont.getUnderline(), font.getUnderline())) {
            return false;
        }

        if (differs(baseCursor, "font Italic", baseFont.getItalic(), font.getItalic())) {
            return false;
        }
        return true;
    }

    /**
     * Equals cell borders
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalBorderInCell(Cursor baseCursor, Cursor cursor) {
        if (differs(baseCursor,
                "BorderBottom",
                baseCursor.cellStyle.getBorderBottom(),
                cursor.cellStyle.getBorderBottom())) {
            return false;
        }

        if (differs(baseCursor, "BorderLeft", baseCursor.cellStyle.getBorderLeft(), cursor.cellStyle.getBorderLeft())) {
            return false;
        }

        if (differs(baseCursor, "BorderTop", baseCursor.cellStyle.getBorderTop(), cursor.cellStyle.getBorderTop())) {
            return false;
        }

        if (differs(baseCursor,
                "BorderRight",
                baseCursor.cellStyle.getBorderRight(),
                cursor.cellStyle.getBorderRight())) {
            return false;
        }

        if (baseCursor.cellStyle instanceof XSSFCellStyle baseCellStyle) {
            return equalXSSFBorderColorInCell(baseCursor, cursor, baseCellStyle);
        } else {
            return equalBorderColorInCell(baseCursor, cursor);
        }
    }

    private static boolean equalXSSFBorderColorInCell(Cursor baseCursor,
                                                      Cursor cursor,
                                                      XSSFCellStyle baseCellStyle) {
        var cellStyle = (XSSFCellStyle) cursor.cellStyle;

        if (differsInColor(baseCursor,
                "BottomBorderColor",
                baseCellStyle.getBottomBorderXSSFColor(),
                cellStyle.getBottomBorderXSSFColor())) {
            return false;
        }

        if (differsInColor(baseCursor,
                "LeftBorderColor",
                baseCellStyle.getLeftBorderXSSFColor(),
                cellStyle.getLeftBorderXSSFColor())) {
            return false;
        }

        if (differsInColor(baseCursor,
                "TopBorderColor",
                baseCellStyle.getTopBorderXSSFColor(),
                cellStyle.getTopBorderXSSFColor())) {
            return false;
        }

        if (differsInColor(baseCursor,
                "RightBorderColor",
                baseCellStyle.getRightBorderXSSFColor(),
                cellStyle.getRightBorderXSSFColor())) {
            return false;
        }
        return true;
    }

    private static boolean equalBorderColorInCell(Cursor baseCursor, Cursor cursor) {
        if (differs(baseCursor,
                "BottomBorderColor",
                baseCursor.cellStyle.getBottomBorderColor(),
                cursor.cellStyle.getBottomBorderColor())) {
            return false;
        }

        if (differs(baseCursor,
                "LeftBorderColor",
                baseCursor.cellStyle.getLeftBorderColor(),
                cursor.cellStyle.getLeftBorderColor())) {
            return false;
        }

        if (differs(baseCursor,
                "TopBorderColor",
                baseCursor.cellStyle.getTopBorderColor(),
                cursor.cellStyle.getTopBorderColor())) {
            return false;
        }

        if (differs(baseCursor,
                "RightBorderColor",
                baseCursor.cellStyle.getRightBorderColor(),
                cursor.cellStyle.getRightBorderColor())) {
            return false;
        }
        return true;
    }

    /**
     * Equals cell background
     *
     * @param baseCursor base cursor
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalFillInCell(Cursor baseCursor, Cursor cursor) {
        if (baseCursor.cellStyle instanceof XSSFCellStyle baseCellStyle) {
            var cellStyle = (XSSFCellStyle) cursor.cellStyle;

            if (differsInColor(baseCursor,
                    "FillBackgroundColor",
                    baseCellStyle.getFillBackgroundXSSFColor(),
                    cellStyle.getFillBackgroundXSSFColor())) {
                return false;
            }

            if (differsInColor(baseCursor,
                    "FillForegroundColor",
                    baseCellStyle.getFillForegroundXSSFColor(),
                    cellStyle.getFillForegroundXSSFColor())) {
                return false;
            }
        } else {
            if (differs(baseCursor,
                    "FillBackgroundColor",
                    baseCursor.cellStyle.getFillBackgroundColor(),
                    cursor.cellStyle.getFillBackgroundColor())) {
                return false;
            }

            if (differs(baseCursor,
                    "FillForegroundColor",
                    baseCursor.cellStyle.getFillForegroundColor(),
                    cursor.cellStyle.getFillForegroundColor())) {
                return false;
            }
        }

        if (differs(baseCursor,
                "FillPattern",
                baseCursor.cellStyle.getFillPattern(),
                cursor.cellStyle.getFillPattern())) {
            return false;
        }

        if (differs(baseCursor,
                "FillForegroundColorColor",
                baseCursor.cellStyle.getFillForegroundColorColor(),
                cursor.cellStyle.getFillForegroundColorColor())) {
            return false;
        }

        if (differs(baseCursor,
                "FillBackgroundColorColor",
                baseCursor.cellStyle.getFillBackgroundColorColor(),
                cursor.cellStyle.getFillBackgroundColorColor())) {
            return false;
        }

        return true;
    }

    /**
     * Try to determine, if cell is empty that means that it has not customization
     *
     * @param cell cell
     * @return empty or not
     */
    private static boolean isNullOrEmpty(Cell cell) {
        if (cell == null) {
            return true;
        }
        if (!isBlankWithDefaultStyle(cell)) {
            return false;
        }
        for (CellRangeAddress range : cell.getSheet().getMergedRegions()) {
            if (range.isInRange(cell)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tells whether the current cell of the cursor is empty for the sheet comparison, as {@link #isNullOrEmpty(Cell)}
     * tells it, with the merged regions the cursor has read once. The font of a blank cell is not looked at.
     */
    private static boolean hasNoContent(Cursor cursor) {
        return cursor.cell == null || isBlankWithDefaultStyle(cursor.cell) && cursor.getCellMergedRegion() == null;
    }

    private static boolean isBlankWithDefaultStyle(Cell cell) {
        return cell.getCellType() == CellType.BLANK && cell.getCellComment() == null
                && isDefaultStyle(cell.getCellStyle());
    }

    /**
     * Tells whether the current cell of the cursor has nothing in it for a cell by cell merge: no value, no comment,
     * no style, the font included, and no merged cell over it. The merged regions are those the cursor has read once.
     */
    static boolean isEmptyCell(Cursor cursor) {
        return cursor.cell == null || cursor.cell.getCellType() == CellType.BLANK
                && cursor.cell.getCellComment() == null && isUnstyled(cursor.cell)
                && cursor.getCellMergedRegion() == null;
    }

    /**
     * Checks whether the cell style has the default format, alignment, rotation, borders, colors and fill.
     */
    static boolean isDefaultStyle(CellStyle cellStyle) {
        if (!BuiltinFormats.getBuiltinFormat(0).equals(cellStyle.getDataFormatString())) {
            return false;
        }
        if (cellStyle.getAlignment() != HorizontalAlignment.GENERAL) {
            return false;
        }
        if (cellStyle.getVerticalAlignment() != VerticalAlignment.BOTTOM) {
            return false;
        }
        if (cellStyle.getIndention() != 0) {
            return false;
        }
        if (cellStyle.getRotation() != 0) {
            return false;
        }
        if (cellStyle.getBorderBottom() != BorderStyle.NONE) {
            return false;
        }
        if (cellStyle.getBorderLeft() != BorderStyle.NONE) {
            return false;
        }
        if (cellStyle.getBorderTop() != BorderStyle.NONE) {
            return false;
        }
        if (cellStyle.getBorderRight() != BorderStyle.NONE) {
            return false;
        }
        return hasDefaultColors(cellStyle) && cellStyle.getFillPattern() == FillPatternType.NO_FILL;
    }

    private static boolean hasDefaultColors(CellStyle cellStyle) {
        if (cellStyle instanceof XSSFCellStyle xssfCellStyle) {
            return hasDefaultXSSFColors(xssfCellStyle);
        }
        if (cellStyle.getBottomBorderColor() != 0) {
            return false;
        }
        if (cellStyle.getLeftBorderColor() != 0) {
            return false;
        }
        if (cellStyle.getTopBorderColor() != 0) {
            return false;
        }
        if (cellStyle.getRightBorderColor() != 0) {
            return false;
        }
        return cellStyle.getFillBackgroundColor() == 0 && cellStyle.getFillForegroundColor() == 0;
    }

    private static boolean hasDefaultXSSFColors(XSSFCellStyle xssfCellStyle) {
        if (!isNullOrEmpty(xssfCellStyle.getBottomBorderXSSFColor())) {
            return false;
        }
        if (!isNullOrEmpty(xssfCellStyle.getLeftBorderXSSFColor())) {
            return false;
        }
        if (!isNullOrEmpty(xssfCellStyle.getTopBorderXSSFColor())) {
            return false;
        }
        if (!isNullOrEmpty(xssfCellStyle.getRightBorderXSSFColor())) {
            return false;
        }
        return isNullOrEmpty(xssfCellStyle.getFillBackgroundXSSFColor())
                && isNullOrEmpty(xssfCellStyle.getFillForegroundXSSFColor());
    }

    private static boolean equalColor(XSSFColor color1, XSSFColor color2) {
        if (isNullOrEmpty(color1)) {
            return isNullOrEmpty(color2);
        }
        return !isNullOrEmpty(color2) && Objects.equals(color1, color2);
    }

    private static boolean isNullOrEmpty(XSSFColor color) {
        return color == null || (color.getARGB() == null && color.getTheme() == 0 && color.getIndexed() == 0 && color
                .getTint() == 0.0d);
    }

    private static boolean equalColor(HSSFColor color1, HSSFColor color2) {
        if (isNullOrEmpty(color1)) {
            return isNullOrEmpty(color2);
        }
        return !isNullOrEmpty(color2) && Objects.equals(color1, color2);
    }

    private static boolean isNullOrEmpty(HSSFColor color) {
        return color == null || color.getTriplet() == null;
    }

    private static String toARGBHex(XSSFColor color) {
        return color == null ? null : color.getARGBHex();
    }

    private static String toARGBHex(HSSFColor color) {
        return color == null ? null : color.getHexString();
    }

}
