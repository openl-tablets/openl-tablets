package org.openl.excel.grid;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.excel.parser.AlignedValue;
import org.openl.excel.parser.ExcelReaderFactory;
import org.openl.excel.parser.ExtendedValue;
import org.openl.excel.parser.MergedCell;
import org.openl.excel.parser.SheetDescriptor;
import org.openl.excel.parser.TableStyles;
import org.openl.excel.parser.markdown.MarkdownGrid;
import org.openl.rules.lang.xls.XlsSheetSourceCodeModule;
import org.openl.rules.lang.xls.XlsWorkbookListener;
import org.openl.rules.lang.xls.XlsWorkbookSourceCodeModule;
import org.openl.rules.table.AGrid;
import org.openl.rules.table.GridRegion;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IWritableGrid;
import org.openl.rules.table.RegionsPool;
import org.openl.rules.table.ui.ICellStyle;
import org.openl.rules.table.xls.XlsSheetGridModel;
import org.openl.util.FileTypeHelper;
import org.openl.util.StringUtils;

@Slf4j
public class ParsedGrid extends AGrid {

    private final String workbookPath;
    private final Object[][] cells;
    /** The number of columns of the sheet as it is read, the empty cells ending its rows included. */
    private final int width;
    @Getter
    private final String uri;
    private final XlsSheetSourceCodeModule sheetSource;
    private final SheetDescriptor sheetDescriptor;
    @Getter(AccessLevel.PROTECTED)
    private final boolean use1904Windowing;
    /** The sheet is read from a Markdown file: text, which keeps no formatting and is written as text. */
    private final boolean markdown;
    private final List<IGridRegion> regions = new ArrayList<>();
    private final RegionsPool regionsPool = new RegionsPool();

    /**
     * The sheet taken up to be written, and by whom — read by every thread that reads a cell, so held as one
     * value that changes at once.
     */
    private final AtomicReference<Editing> editing = new AtomicReference<>();

    /**
     * Told of the saves of the workbook once the sheet is first written. A sheet only read is not known to the
     * workbook, so that a table kept after the compilation keeps its own sheet only, not every sheet of the file.
     */
    private final AtomicBoolean toldOfSaves = new AtomicBoolean();

    private IGridTable[] tables;
    private TableStyles currentTableStyles;

    ParsedGrid(String workbookPath,
               XlsSheetSourceCodeModule sheetSource,
               SheetDescriptor sheet,
               Object[][] cells,
               boolean use1904Windowing) {
        this.workbookPath = workbookPath;
        this.width = Arrays.stream(cells).mapToInt(row -> row.length).max().orElse(0);
        this.cells = withoutEmptyEnds(cells);
        this.sheetSource = sheetSource;
        this.uri = sheetSource.getUri();
        this.sheetDescriptor = sheet;
        this.use1904Windowing = use1904Windowing;
        this.markdown = FileTypeHelper.isMarkdownFile(sheetSource.getWorkbookSource().getUri());

        findRegions();
    }

    /**
     * Shortens each row to its last cell that holds anything. A sheet is read as a rectangle as wide as its widest
     * row, so a narrow table under a wide one would keep and scan the blank cells beside it.
     */
    private static Object[][] withoutEmptyEnds(Object[][] cells) {
        for (var i = 0; i < cells.length; i++) {
            var row = cells[i];
            var length = row.length;
            while (length > 0 && row[length - 1] == null) {
                length--;
            }
            if (length < row.length) {
                cells[i] = Arrays.copyOf(row, length);
            }
        }
        return cells;
    }

    /** The content of a cell, or {@code null} for a cell beyond the end of its row. */
    private @Nullable Object cellAt(int internalRow, int internalCol) {
        var row = cells[internalRow];
        return internalCol < row.length ? row[internalCol] : null;
    }

    @Override
    public ICell getCell(int column, int row) {
        return new ParsedCell(row, column, this);
    }

    @Override
    public int getMaxColumnIndex(int row) {
        var internalRow = row - getFirstRowNum();

        if (cells.length <= internalRow) {
            return 0;
        }
        return getFirstColNum() + cells[internalRow].length - 1;
    }

    @Override
    public int getMaxRowIndex() {
        return getFirstRowNum() + cells.length - 1;
    }

    @Override
    public IGridRegion getMergedRegion(int i) {
        return regions.get(i);
    }

    @Override
    public int getMinColumnIndex(int row) {
        return getFirstColNum();
    }

    @Override
    public int getMinRowIndex() {
        return getFirstRowNum();
    }

    @Override
    public int getNumberOfMergedRegions() {
        return regions.size();
    }

    @Override
    public boolean isEmpty(int col, int row) {
        var value = getCellValue(row, col);
        return value == null || value instanceof String s && StringUtils.isBlank(s);
    }

    @Override
    public IGridTable[] getTables() {
        tables = super.getTables();
        for (var t = 0; t < tables.length; t++) {
            tables[t] = new EditableGridTable(tables[t]);
        }
        return tables;
    }

    /**
     * Finds the merged regions in the order their first merged cells stand in the sheet, row by row.
     *
     * <p>The top left cell of a merged cell is taken from the cell before it in the row or in the column, so the time
     * depends on the number of the cells only, however large the merged regions are.
     */
    private void findRegions() {
        // For each column, the row its cells merged upwards begin with, and the last row a region begins with
        var tops = new int[width];
        var lastStarts = new int[width];
        Arrays.fill(lastStarts, -1);
        for (var i = 0; i < cells.length; i++) {
            var row = cells[i];
            var left = 0;
            for (var j = 0; j < row.length; j++) {
                if (row[j] != MergedCell.MERGE_WITH_LEFT) {
                    left = j;
                    tops[j] = findTop(i, j, tops[j]);
                }
                if (row[j] instanceof MergedCell) {
                    var top = row[left] == MergedCell.MERGE_WITH_UP ? tops[left] : i;
                    addRegion(top, left, lastStarts);
                }
            }
        }
    }

    /**
     * The row the cells merged upwards begin with.
     *
     * @param topOfCellAbove the row found for the cell above, taken when that cell is merged upwards too
     */
    private int findTop(int internalRow, int internalCol, int topOfCellAbove) {
        if (internalRow == 0 || cellAt(internalRow, internalCol) != MergedCell.MERGE_WITH_UP) {
            return internalRow;
        }
        return cellAt(internalRow - 1, internalCol) == MergedCell.MERGE_WITH_UP ? topOfCellAbove : internalRow - 1;
    }

    /**
     * Adds the region with the given top left cell, unless it is there already.
     *
     * @param lastStarts for each column, the last row a region begins with
     */
    private void addRegion(int top, int left, int[] lastStarts) {
        if (top <= lastStarts[left]) {
            return;
        }
        lastStarts[left] = top;
        var end = findBottomRight(top, left);
        var region = new GridRegion(getFirstRowNum() + top,
                getFirstColNum() + left,
                getFirstRowNum() + end.row,
                getFirstColNum() + end.col);
        regions.add(region);
        regionsPool.add(region);
    }

    private CellRowCol findTopLeft(int internalRow, int internalCol) {
        while (cellAt(internalRow, internalCol) == MergedCell.MERGE_WITH_LEFT) {
            if (internalCol == 0) {
                break;
            }
            internalCol--;
        }
        while (cellAt(internalRow, internalCol) == MergedCell.MERGE_WITH_UP) {
            if (internalRow == 0) {
                break;
            }
            internalRow--;
        }
        return new CellRowCol(internalRow, internalCol);
    }

    private CellRowCol findBottomRight(int internalRow, int internalCol) {
        var endRow = internalRow;
        var endCol = internalCol;
        while (endRow < cells.length - 1 && cellAt(endRow + 1, endCol) == MergedCell.MERGE_WITH_UP) {
            endRow++;
        }
        while (cellAt(endRow, endCol + 1) == MergedCell.MERGE_WITH_LEFT) {
            endCol++;
        }

        return new CellRowCol(endRow, endCol);
    }

    // Methods used in ParsedCell

    protected Object getCellValue(int row, int column) {
        var internalRow = row - getFirstRowNum();
        var internalCol = column - getFirstColNum();

        if (internalRow < 0 || internalCol < 0 || cells.length <= internalRow || cells[internalRow].length <= internalCol) {
            return null;
        }

        var value = cells[internalRow][internalCol];
        if (value instanceof MergedCell) {
            var topLeft = findTopLeft(internalRow, internalCol);
            value = cellAt(topLeft.row, topLeft.col);
        }
        if (value instanceof ExtendedValue extendedValue) {
            value = extendedValue.getValue();
        }

        return value;
    }

    protected ICellStyle getCellStyle(int row, int column) {
        var internalRow = row - getFirstRowNum();
        var internalCol = column - getFirstColNum();

        if (internalRow < 0 || internalCol < 0 || cells.length <= internalRow || width <= internalCol) {
            return null;
        }

        var value = cellAt(internalRow, internalCol);
        short indent = value instanceof AlignedValue av ? av.getIndent() : 0;
        return new IndentedStyle(indent, this, row, column);
    }

    protected TableStyles getTableStyles(int row, int column) {
        var internalRow = row - getFirstRowNum();
        var internalCol = column - getFirstColNum();

        if (internalRow >= 0 && internalCol >= 0 && cells.length > internalRow && cells[internalRow].length > internalCol) {
            var topLeft = findTopLeft(internalRow, internalCol);
            row -= internalRow - topLeft.row;
            column -= internalCol - topLeft.col;
        }

        if (currentTableStyles == null || !GridRegionUtils.contains(currentTableStyles.getRegion(), column, row)) {
            currentTableStyles = readTableStyles(row, column);
        }

        return currentTableStyles;
    }

    private TableStyles readTableStyles(int row, int column) {
        if (workbookPath == null) {
            // No need to show styles in read only mode (when access workbook through stream)
            return null;
        }

        TableStyles styles = null;
        for (IGridTable table : tables) {
            var region = table.getRegion();

            // Sometimes we need extra column and row to show the border of a table.
            // We need to know the styles of the cells lefter, above, righter and below the table.
            int left = region.getLeft() == 0 ? 0 : region.getLeft() - 1;
            int top = region.getTop() == 0 ? 0 : region.getTop() - 1;
            var extendedRegion = new GridRegion(top, left, region.getBottom() + 1, region.getRight() + 1);

            if (GridRegionUtils.contains(extendedRegion, column, row)) {
                styles = markdown ? TableStyles.empty(extendedRegion) : readStyles(extendedRegion);
                break;
            }
        }
        return styles;
    }

    private TableStyles readStyles(IGridRegion extendedRegion) {
        try (var excelReader = ExcelReaderFactory.sequentialFactory().create(workbookPath)) {
            return excelReader.getTableStyles(sheetDescriptor, extendedRegion);
        } catch (Exception e) {
            // Fallback to empty style
            log.error("Cannot read styles for sheet '{}' of '{}'", sheetDescriptor.getName(), workbookPath, e);
            return TableStyles.empty(extendedRegion);
        }
    }

    protected IGridRegion getRegion(int row, int col) {
        return regionsPool.getRegionContaining(col, row);
    }

    private int getFirstRowNum() {
        return sheetDescriptor.getFirstRowNum();
    }

    private int getFirstColNum() {
        return sheetDescriptor.getFirstColNum();
    }

    /**
     * Takes this sheet up to be written, and answers with the grid that writes into the workbook itself.
     *
     * <p>Whoever asks last is the one writing. Writers do not meet here: Studio runs them one at a time, and
     * asking again is how the next one takes over a sheet a failed write never said it had finished with.
     */
    protected IWritableGrid getWritableGrid() {
        var held = editing.get();
        var mine = Thread.currentThread().threadId();
        if (held != null && held.editor() == mine) {
            return held.grid();
        }
        if (toldOfSaves.compareAndSet(false, true)) {
            sheetSource.getWorkbookSource().addListener(new WorkbookSaveListener());
        }
        var grid = held == null ? openForWriting() : held.grid();
        editing.set(new Editing(grid, mine));
        return grid;
    }

    private IWritableGrid openForWriting() {
        if (markdown) {
            // The file is read as it stands, rather than as parsed: an earlier write may have saved it since
            return MarkdownGrid.open(sheetSource);
        }
        sheetSource.getWorkbookSource().getWorkbookLoader().setCanUnload(false);
        var grid = new XlsSheetGridModel(sheetSource);
        // Prepare workbook for edit (load it to memory before editing starts)
        sheetSource.getSheet();
        return grid;
    }

    /**
     * The write has finished: the workbook may be unloaded again, and the sheet is read from what was parsed.
     *
     * <p>Let go of whoever was writing, not only of the caller: a save of the workbook says this of every sheet
     * in it, and a write left behind by a request that failed would otherwise keep the workbook in memory for
     * as long as the module lives.
     */
    protected void stopEditing() {
        if (editing.getAndSet(null) != null) {
            sheetSource.getWorkbookSource().getWorkbookLoader().setCanUnload(true);
        }
    }

    /**
     * The grid the thread asking is writing this sheet through, or {@code null} when it is not writing it.
     *
     * <p>Only the writer reads through the workbook, where its own unsaved cells are. Everybody else is answered
     * with nothing and reads the sheet as it was parsed: what is in the workbook is half of somebody's write,
     * and a POI workbook read while it is being written into corrupts the store both of them are on.
     */
    protected @Nullable IWritableGrid writableGridIfWriting() {
        var held = editing.get();
        return held != null && held.editor() == Thread.currentThread().threadId() ? held.grid() : null;
    }

    /**
     * A sheet taken up to be written, and the thread writing it.
     *
     * <p>The writer is named by its id rather than by the thread itself, so that a write which never said it had
     * finished keeps nothing alive.
     */
    private record Editing(IWritableGrid grid, long editor) {
    }

    private record CellRowCol(int row, int col) {
    }

    private final class WorkbookSaveListener implements XlsWorkbookListener {
        @Override
        public void beforeSave(XlsWorkbookSourceCodeModule workbookSourceCodeModule) {
            // Do nothing
        }

        @Override
        public void afterSave(XlsWorkbookSourceCodeModule workbookSourceCodeModule) {
            stopEditing();
        }
    }
}
