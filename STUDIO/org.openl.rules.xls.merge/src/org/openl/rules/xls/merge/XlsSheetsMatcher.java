package org.openl.rules.xls.merge;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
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
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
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
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class XlsSheetsMatcher {

    private static final Short GENERAL_FORMAT = 0;
    private static final Pattern THREADED_COMMENT_MARKER = Pattern
            .compile("^tc=\\{[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}}$");

    /**
     * Finds changes in two sheets from two workbooks.
     *
     * @param baseSheet    sheet of {@code baseWorkbook}
     * @param workbook     updated workbook
     * @param sheet        sheet of {@code workbook}
     * @return {@code true} if any difference is detected between {@code baseSheet} and {@code sheet}, otherwise
     * {@code false}
     */
    static boolean hasChanges(Workbook baseWorkbook, Sheet baseSheet, Workbook workbook, Sheet sheet) {
        var baseCursor = new Cursor(baseWorkbook, baseSheet);
        var cursor = new Cursor(workbook, sheet);

        return !equalSheets(baseCursor, cursor);
    }

    /**
     * Equals two sheets from two workbooks.
     *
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
            }
            return true;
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
        var pictures2 = picturesByName(shapes2);
        for (var entry : picturesByName(shapes1).entrySet()) {
            var picture1 = entry.getValue();
            var picture2 = pictures2.get(entry.getKey());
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

    /**
     * The pictures of a sheet by their names. Pictures that share a name, as Apache POI names every picture it adds,
     * are told apart by their order.
     */
    static Map<String, XSSFPicture> picturesByName(List<XSSFPicture> pictures) {
        var byName = new LinkedHashMap<String, XSSFPicture>();
        var counts = new HashMap<String, Integer>();
        for (var picture : pictures) {
            var name = String.valueOf(picture.getShapeName());
            var count = counts.merge(name, 1, Integer::sum);
            byName.put(count == 1 ? name : name + '\n' + count, picture);
        }
        return byName;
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
        var mismatch = Arrays.mismatch(data1, data2);
        if (mismatch >= 0) {
            log.debug("Base '{}' sheet, picture '{}' data of {} bytes differs from data of {} bytes at byte {}",
                    baseCursor.sheet.getSheetName(),
                    picture1.getShapeName(),
                    data1.length,
                    data2.length,
                    mismatch);
            return false;
        }
        return true;
    }

    /**
     * Equals rows from two sheets
     *
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalContentInRow(Cursor baseCursor, Cursor cursor) {
        if (hasNoRowContent(baseCursor)) {
            // if row has no cell, we assume that it's equal to null
            if (hasNoRowContent(cursor)) {
                return true;
            }
            log.debug("Base '{}' sheet {} row is null. But the same row in another sheet is not.",
                    baseCursor.sheet.getSheetName(),
                    cursor.row.getRowNum());
            return false;
        }
        if (hasNoRowContent(cursor)) {
            log.debug("Base '{}' sheet {} row isn't null. But the same row in another sheet is null.",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.row.getRowNum());
            return false;
        }

        var lastCellNum = Math.max(baseCursor.row.getLastCellNum(), cursor.row.getLastCellNum());
        var firstCellNum = Math.min(baseCursor.row.getFirstCellNum(), cursor.row.getFirstCellNum());
        for (var i = firstCellNum; i < lastCellNum; i++) {
            baseCursor.cell = baseCursor.row.getCell(i);
            cursor.cell = cursor.row.getCell(i);
            if (!equalContentInCell(baseCursor, cursor)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tells whether the current row of the cursor has no cell with content, as {@link #hasNoContent(Cursor)} tells it
     * for a cell, with the merged regions the cursor has read once.
     */
    static boolean hasNoRowContent(Cursor cursor) {
        if (cursor.row == null) {
            return true;
        }
        for (var cell : cursor.row) {
            if (!isBlankWithDefaultStyle(cell)
                    || cursor.getMergedRegion(cell.getRowIndex(), cell.getColumnIndex()) != null) {
                return false;
            }
        }
        // if row has no cell, assume that it's equal to null or no custom styles
        return true;
    }

    /**
     * Equals cells from two sheets
     *
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalContentInCell(Cursor baseCursor, Cursor cursor) {
        if (hasNoContent(baseCursor)) {
            if (hasNoContent(cursor)) {
                return true;
            }
            log.debug("Base sheet={}&cell={} is null, but second is not",
                    baseCursor.sheet.getSheetName(),
                    cursor.cell.getAddress());
            return false;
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

    private static boolean differsInColor(Cursor base,
            String what,
            @Nullable XSSFColor color1,
            @Nullable XSSFColor color2) {
        if (equalColor(color1, color2)) {
            return false;
        }
        logDifference(base, what, toARGBHex(color1), toARGBHex(color2));
        return true;
    }

    private static boolean differsInColor(Cursor base,
            String what,
            @Nullable HSSFColor color1,
            @Nullable HSSFColor color2) {
        if (equalColor(color1, color2)) {
            return false;
        }
        logDifference(base, what, toARGBHex(color1), toARGBHex(color2));
        return true;
    }

    private static void logDifference(Cursor base, String what, @Nullable Object value1, @Nullable Object value2) {
        log.debug("Base sheet={}&cell={} {}='{}', but second {}='{}'",
                base.sheet.getSheetName(),
                // the style of a row is compared with no cell at hand
                base.cell == null ? null : base.cell.getAddress(),
                what,
                value1,
                what,
                value2);
    }

    /**
     * Equals merged regions from two sheets
     *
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
            }
            return true;
        }
        if (mergedRegion2 == null) {
            log.debug("Base sheet={}&cell={} is merged, but second is not",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.cell.getAddress());
            return false;
        }

        return !differs(baseCursor, "merged region FirstColumn",
                        mergedRegion1.getFirstColumn(), mergedRegion2.getFirstColumn())
                && !differs(baseCursor, "merged region LastColumn",
                        mergedRegion1.getLastColumn(), mergedRegion2.getLastColumn())
                && !differs(baseCursor, "merged region FirstRow",
                        mergedRegion1.getFirstRow(), mergedRegion2.getFirstRow())
                && !differs(baseCursor, "merged region LastRow",
                        mergedRegion1.getLastRow(), mergedRegion2.getLastRow());
    }

    /**
     * Equals cell comments
     *
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalCommentInCell(Cursor baseCursor, Cursor cursor) {
        if (baseCursor.comment == null) {
            if (cursor.comment == null) {
                return true;
            }
            log.debug("Base sheet={}&cell={} cell comment is null, but second is not",
                    baseCursor.sheet.getSheetName(),
                    baseCursor.cell.getAddress());
            return false;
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
     * @return return original author or threaded comment stub
     * @see <a href="https://bz.apache.org/bugzilla/show_bug.cgi?id=65462">Apache POI Threaded Comment Issue</a>
     */
    static String getCommentAuthor(Comment comment) {
        var match = THREADED_COMMENT_MARKER.matcher(comment.getAuthor());
        if (match.matches()) {
            return "Mock User";
        }
        return comment.getAuthor();
    }

    /**
     * Equals cell styles. Two styles are compared once, and the answer is kept for the cells of the same styles.
     *
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    static boolean equalStylesInCell(Cursor baseCursor, Cursor cursor) {
        return baseCursor.equalStyles(cursor, () -> compareStyles(baseCursor, cursor));
    }

    private static boolean compareStyles(Cursor baseCursor, Cursor cursor) {
        if (differs(baseCursor, "DataFormat",
                        numberFormatOf(baseCursor.cellStyle), numberFormatOf(cursor.cellStyle))
                || differs(baseCursor, "horizontalAlignment",
                        baseCursor.cellStyle.getAlignment(), cursor.cellStyle.getAlignment())
                || differs(baseCursor, "VerticalAlignment",
                        baseCursor.cellStyle.getVerticalAlignment(), cursor.cellStyle.getVerticalAlignment())
                || differs(baseCursor, "Indention",
                        baseCursor.cellStyle.getIndention(), cursor.cellStyle.getIndention())
                || differs(baseCursor, "Rotation", baseCursor.cellStyle.getRotation(), cursor.cellStyle.getRotation())
                || differs(baseCursor, "WrapText", baseCursor.cellStyle.getWrapText(), cursor.cellStyle.getWrapText())
                || differs(baseCursor, "ShrinkToFit",
                        baseCursor.cellStyle.getShrinkToFit(), cursor.cellStyle.getShrinkToFit())) {
            return false;
        }

        return equalFontInCell(baseCursor, cursor) && equalBorderInCell(baseCursor,
                cursor) && equalFillInCell(baseCursor, cursor);
    }

    /**
     * What a number format is in every workbook: the {@code Short} id of a built-in format, or the {@code String} code
     * of a custom one.
     *
     * <p>The id of a custom format is local to a workbook. The code of a built-in one is not reliable: Excel writes
     * some by the regional settings, and others not at all. A custom format the workbook names and does not define is
     * the general one, as Excel shows it.
     */
    static Object numberFormatOf(CellStyle style) {
        var id = style.getDataFormat();
        if (id < BuiltinFormats.FIRST_USER_DEFINED_FORMAT_INDEX) {
            return id;
        }
        var code = style.getDataFormatString();
        var builtin = code == null ? 0 : BuiltinFormats.getBuiltinFormat(code);
        return builtin < 0 ? code : (short) builtin;
    }

    /**
     * Equals cell fonts
     *
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalFontInCell(Cursor baseCursor, Cursor cursor) {
        var baseFont = baseCursor.workbook.getFontAt(baseCursor.cellStyle.getFontIndex());
        var font = cursor.workbook.getFontAt(cursor.cellStyle.getFontIndex());

        if (differs(baseCursor, "FontName", baseFont.getFontName(), font.getFontName())
                || differs(baseCursor, "FontHeight", baseFont.getFontHeight(), font.getFontHeight())
                || differsInFontColor(baseCursor, baseFont, cursor, font)) {
            return false;
        }

        return !differs(baseCursor, "FontColor", baseFont.getColor(), font.getColor())
                && !differs(baseCursor, "font Bold", baseFont.getBold(), font.getBold())
                && !differs(baseCursor, "font Underline", baseFont.getUnderline(), font.getUnderline())
                && !differs(baseCursor, "font Italic", baseFont.getItalic(), font.getItalic())
                && !differs(baseCursor, "font Strikeout", baseFont.getStrikeout(), font.getStrikeout())
                && !differs(baseCursor, "font TypeOffset", baseFont.getTypeOffset(), font.getTypeOffset());
    }

    /**
     * Whether the fonts of two cells differ in the color of their own kind of workbook.
     */
    private static boolean differsInFontColor(Cursor baseCursor, Font baseFont, Cursor cursor, Font font) {
        if (baseFont instanceof XSSFFont baseXssfFont && font instanceof XSSFFont xssfFont) {
            return differsInColor(baseCursor, "XSSFColor", baseXssfFont.getXSSFColor(), xssfFont.getXSSFColor());
        }
        if (baseFont instanceof HSSFFont baseHssfFont && font instanceof HSSFFont hssfFont) {
            return differsInColor(baseCursor,
                    "HSSFColor",
                    baseHssfFont.getHSSFColor((HSSFWorkbook) baseCursor.originalWorkbook()),
                    hssfFont.getHSSFColor((HSSFWorkbook) cursor.originalWorkbook()));
        }
        return false;
    }

    /**
     * Equals cell borders
     *
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalBorderInCell(Cursor baseCursor, Cursor cursor) {
        if (differs(baseCursor, "BorderBottom",
                        baseCursor.cellStyle.getBorderBottom(), cursor.cellStyle.getBorderBottom())
                || differs(baseCursor, "BorderLeft",
                        baseCursor.cellStyle.getBorderLeft(), cursor.cellStyle.getBorderLeft())
                || differs(baseCursor, "BorderTop",
                        baseCursor.cellStyle.getBorderTop(), cursor.cellStyle.getBorderTop())
                || differs(baseCursor, "BorderRight",
                        baseCursor.cellStyle.getBorderRight(), cursor.cellStyle.getBorderRight())) {
            return false;
        }

        if (baseCursor.cellStyle instanceof XSSFCellStyle baseCellStyle) {
            return equalXSSFBorderColorInCell(baseCursor, cursor, baseCellStyle);
        }
        return equalBorderColorInCell(baseCursor, cursor);
    }

    private static boolean equalXSSFBorderColorInCell(Cursor baseCursor,
                                                      Cursor cursor,
                                                      XSSFCellStyle baseCellStyle) {
        var cellStyle = (XSSFCellStyle) cursor.cellStyle;

        return !differsInColor(baseCursor, "BottomBorderColor",
                        baseCellStyle.getBottomBorderXSSFColor(), cellStyle.getBottomBorderXSSFColor())
                && !differsInColor(baseCursor, "LeftBorderColor",
                        baseCellStyle.getLeftBorderXSSFColor(), cellStyle.getLeftBorderXSSFColor())
                && !differsInColor(baseCursor, "TopBorderColor",
                        baseCellStyle.getTopBorderXSSFColor(), cellStyle.getTopBorderXSSFColor())
                && !differsInColor(baseCursor, "RightBorderColor",
                        baseCellStyle.getRightBorderXSSFColor(), cellStyle.getRightBorderXSSFColor());
    }

    private static boolean equalBorderColorInCell(Cursor baseCursor, Cursor cursor) {
        return !differs(baseCursor, "BottomBorderColor",
                        baseCursor.cellStyle.getBottomBorderColor(), cursor.cellStyle.getBottomBorderColor())
                && !differs(baseCursor, "LeftBorderColor",
                        baseCursor.cellStyle.getLeftBorderColor(), cursor.cellStyle.getLeftBorderColor())
                && !differs(baseCursor, "TopBorderColor",
                        baseCursor.cellStyle.getTopBorderColor(), cursor.cellStyle.getTopBorderColor())
                && !differs(baseCursor, "RightBorderColor",
                        baseCursor.cellStyle.getRightBorderColor(), cursor.cellStyle.getRightBorderColor());
    }

    /**
     * Equals cell background
     *
     * @param cursor     second cursor
     * @return {@code true} if no changes is detected, otherwise {@code false}
     */
    private static boolean equalFillInCell(Cursor baseCursor, Cursor cursor) {
        if (baseCursor.cellStyle instanceof XSSFCellStyle baseCellStyle) {
            var cellStyle = (XSSFCellStyle) cursor.cellStyle;

            if (differsInColor(baseCursor, "FillBackgroundColor",
                            baseCellStyle.getFillBackgroundXSSFColor(), cellStyle.getFillBackgroundXSSFColor())
                    || differsInColor(baseCursor, "FillForegroundColor",
                            baseCellStyle.getFillForegroundXSSFColor(), cellStyle.getFillForegroundXSSFColor())) {
                return false;
            }
            // The colours are compared above, where a colour with no value is no colour
            return !differs(baseCursor, "FillPattern",
                    baseCursor.cellStyle.getFillPattern(), cursor.cellStyle.getFillPattern());
        }
        if (differs(baseCursor, "FillBackgroundColor",
                        baseCursor.cellStyle.getFillBackgroundColor(), cursor.cellStyle.getFillBackgroundColor())
                || differs(baseCursor, "FillForegroundColor",
                        baseCursor.cellStyle.getFillForegroundColor(), cursor.cellStyle.getFillForegroundColor())) {
            return false;
        }

        return !differs(baseCursor, "FillPattern",
                        baseCursor.cellStyle.getFillPattern(), cursor.cellStyle.getFillPattern())
                && !differs(baseCursor, "FillForegroundColorColor",
                        baseCursor.cellStyle.getFillForegroundColorColor(),
                        cursor.cellStyle.getFillForegroundColorColor())
                && !differs(baseCursor, "FillBackgroundColorColor",
                        baseCursor.cellStyle.getFillBackgroundColorColor(),
                        cursor.cellStyle.getFillBackgroundColorColor());
    }

    /**
     * Tells whether the current cell of the cursor is empty for the sheet comparison: no cell, or a blank one with the
     * default style and no comment that no merged region covers. The merged regions are those the cursor has read
     * once. The font of a blank cell is not looked at.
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
        if (!GENERAL_FORMAT.equals(numberFormatOf(cellStyle))) {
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
        return cellStyle.getBorderTop() == BorderStyle.NONE && cellStyle.getBorderRight() == BorderStyle.NONE
                && hasDefaultColors(cellStyle)
                && cellStyle.getFillPattern() == FillPatternType.NO_FILL;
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
        return cellStyle.getTopBorderColor() == 0 && cellStyle.getRightBorderColor() == 0
                && isDefaultFillColor(cellStyle.getFillBackgroundColor())
                && isDefaultFillColor(cellStyle.getFillForegroundColor());
    }

    /**
     * Tells whether an .xls fill color is the default one: the default style of an .xls workbook paints with the
     * automatic color.
     */
    private static boolean isDefaultFillColor(short color) {
        return color == 0 || color == HSSFColor.HSSFColorPredefined.AUTOMATIC.getIndex();
    }

    private static boolean hasDefaultXSSFColors(XSSFCellStyle xssfCellStyle) {
        if (!isNullOrEmpty(xssfCellStyle.getBottomBorderXSSFColor())) {
            return false;
        }
        if (!isNullOrEmpty(xssfCellStyle.getLeftBorderXSSFColor())) {
            return false;
        }
        return isNullOrEmpty(xssfCellStyle.getTopBorderXSSFColor())
                && isNullOrEmpty(xssfCellStyle.getRightBorderXSSFColor())
                && isNullOrEmpty(xssfCellStyle.getFillBackgroundXSSFColor())
                && isNullOrEmpty(xssfCellStyle.getFillForegroundXSSFColor());
    }

    private static boolean equalColor(@Nullable XSSFColor color1, @Nullable XSSFColor color2) {
        if (isNullOrEmpty(color1)) {
            return isNullOrEmpty(color2);
        }
        return !isNullOrEmpty(color2) && Objects.equals(color1, color2);
    }

    private static boolean isNullOrEmpty(@Nullable XSSFColor color) {
        return color == null || (color.getARGB() == null && color.getTheme() == 0 && color.getIndexed() == 0 && color
                .getTint() == 0.0d);
    }

    private static boolean equalColor(@Nullable HSSFColor color1, @Nullable HSSFColor color2) {
        if (isNullOrEmpty(color1)) {
            return isNullOrEmpty(color2);
        }
        return !isNullOrEmpty(color2) && Objects.equals(color1, color2);
    }

    private static boolean isNullOrEmpty(@Nullable HSSFColor color) {
        return color == null || color.getTriplet() == null;
    }

    private static @Nullable String toARGBHex(@Nullable XSSFColor color) {
        return color == null ? null : color.getARGBHex();
    }

    private static @Nullable String toARGBHex(@Nullable HSSFColor color) {
        return color == null ? null : color.getHexString();
    }

}
