package org.openl.rules.xls.merge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFShape;
import org.jspecify.annotations.Nullable;

/**
 * Internal cursor, that points to current iteration state
 */
@RequiredArgsConstructor
class Cursor {

    /** A merged region over this many rows or more is looked through for every row, not listed for each of them. */
    private static final int TALL_MERGED_REGION_ROWS = 1024;

    /**
     * Excel workbook
     */
    public final Workbook workbook;
    /**
     * Sheet of current {@code workbook}
     */
    public final Sheet sheet;
    /**
     * Row of current {@code sheet}
     */
    public @Nullable Row row;
    /**
     * Cell of current {@code row}
     */
    public @Nullable Cell cell;
    /**
     * CellStyle of current {@code cell}
     */
    public @Nullable CellStyle cellStyle;
    /**
     * Comment of current {@code cell}
     */
    public @Nullable Comment comment;
    /**
     * Picture of current {@code sheet}
     */
    public @Nullable XSSFPicture picture;

    /**
     * The results of the formulas of current {@code workbook}, which note the formulas copied into it
     */
    private final @Nullable FormulaResults formulas;

    /**
     * The cells of {@code sheet} that array formulas copied into it span. Each is written as plain formulas, cell by
     * cell, and made an array formula again once all of its cells are written.
     */
    public final List<CellRangeAddress> arrayFormulas = new ArrayList<>();

    /**
     * Merged regions of current {@code sheet}, read on the first question about them and kept: ask only once the
     * merged regions of the sheet do not change any more
     */
    private @Nullable List<CellRangeAddress> mergedRegions;

    /**
     * The merged regions of {@code sheet} of a few rows, by each row they cover; built on the first look for a merged
     * region.
     */
    private @Nullable Map<Integer, List<CellRangeAddress>> mergedRegionsByRow;

    /** The merged regions of {@code sheet} over many rows, such as a whole column, looked through for every row. */
    private List<CellRangeAddress> tallMergedRegions = List.of();

    /**
     * The styles of {@code workbook} that cells copied into it took, by the workbook copied from and the index of the
     * style there. A style of {@code workbook} is never changed, so a style is looked for once.
     */
    private final Map<Workbook, Map<Short, CellStyle>> styleCopies = new IdentityHashMap<>();

    /**
     * Whether the styles of {@code workbook} look as the styles of another workbook do, by the workbook and by the
     * indexes of the two styles. A style is never changed once compared, so two styles are compared once.
     */
    private final Map<Workbook, Map<Integer, Boolean>> equalStyles = new IdentityHashMap<>();

    public Cursor(Workbook workbook, Sheet sheet) {
        this.workbook = workbook;
        this.sheet = sheet;
        formulas = null;
    }

    /**
     * Get merged region of current {@code cell}
     *
     * @return merged region of {@code null}
     */
    public @Nullable CellRangeAddress getCellMergedRegion() {
        return getMergedRegion(cell.getRowIndex(), cell.getColumnIndex());
    }

    /**
     * Get the merged region of a cell of current {@code sheet}
     *
     * @return merged region or {@code null}
     */
    public @Nullable CellRangeAddress getMergedRegion(int row, int column) {
        if (mergedRegionsByRow == null) {
            indexMergedRegions();
        }
        var range = findMergedRegion(mergedRegionsByRow.getOrDefault(row, List.of()), row, column);
        return range == null ? findMergedRegion(tallMergedRegions, row, column) : range;
    }

    private void indexMergedRegions() {
        var byRow = new HashMap<Integer, List<CellRangeAddress>>();
        var tall = new ArrayList<CellRangeAddress>();
        for (var range : getMergedRegions()) {
            if (range.getLastRow() - range.getFirstRow() < TALL_MERGED_REGION_ROWS) {
                for (var rowIndex = range.getFirstRow(); rowIndex <= range.getLastRow(); rowIndex++) {
                    byRow.computeIfAbsent(rowIndex, key -> new ArrayList<>()).add(range);
                }
            } else {
                tall.add(range);
            }
        }
        mergedRegionsByRow = byRow;
        tallMergedRegions = tall;
    }

    private static @Nullable CellRangeAddress findMergedRegion(List<CellRangeAddress> ranges, int row, int column) {
        for (var range : ranges) {
            if (range.isInRange(row, column)) {
                return range;
            }
        }
        return null;
    }

    /**
     * Get the merged regions of current {@code sheet}, read on the first call and kept
     *
     * @return merged regions of the sheet
     */
    public List<CellRangeAddress> getMergedRegions() {
        if (mergedRegions == null) {
            mergedRegions = sheet.getMergedRegions();
        }
        return mergedRegions;
    }

    /**
     * The styles of {@code workbook} that cells copied from another workbook took, by the index of the style there.
     */
    Map<Short, CellStyle> styleCopies(Workbook from) {
        return styleCopies.computeIfAbsent(from, key -> new HashMap<>());
    }

    /**
     * Whether the current style of this cursor looks as the current style of the other one does, as the comparison
     * tells it the first time the two styles are compared.
     */
    boolean equalStyles(Cursor other, BooleanSupplier comparison) {
        var styles = (cellStyle.getIndex() & 0xFFFF) << 16 | other.cellStyle.getIndex() & 0xFFFF;
        return equalStyles.computeIfAbsent(other.workbook, key -> new HashMap<>())
                .computeIfAbsent(styles, key -> comparison.getAsBoolean());
    }

    /**
     * Get hidden flag of current {@code sheet}
     *
     * @return {@code true} or {@code false}
     */
    public boolean isSheetHidden() {
        return workbook.isSheetHidden(getSheetIndex());
    }

    /**
     * Get index of current {@code sheet}
     *
     * @return index of the sheet (0 based)
     */
    public int getSheetIndex() {
        return workbook.getSheetIndex(sheet.getSheetName());
    }

    /**
     * Get shapes of current {@code sheet}
     *
     * @return shapes collection or empty
     */
    public List<XSSFShape> getSheetShapes() {
        return Optional.ofNullable(sheet.getDrawingPatriarch())
                .filter(XSSFDrawing.class::isInstance)
                .map(XSSFDrawing.class::cast)
                .map(XSSFDrawing::getShapes)
                .orElse(List.of());
    }

    /**
     * Get pictures of current {@code sheet}
     *
     * @return pictures collection or empty
     */
    public List<XSSFPicture> getSheetPictures() {
        return getSheetShapes().stream()
                .filter(XSSFPicture.class::isInstance)
                .map(XSSFPicture.class::cast)
                .toList();
    }

    /**
     * Notes that current {@code cell} got a formula, with its stored result, of a cell of a revision as it was
     * before the merge.
     */
    public void formulaCopied(Cell from) {
        if (formulas != null) {
            formulas.copied(from, cell);
        }
    }

    /**
     * Notes that a typed value was written into current {@code cell}.
     */
    public void valueTyped() {
        if (formulas != null) {
            formulas.written(cell);
        }
    }

    public Workbook originalWorkbook() {
        if (workbook instanceof StreamWorkbook streamWorkbook) {
            return streamWorkbook.unwrap();
        }
        return workbook;
    }
}
