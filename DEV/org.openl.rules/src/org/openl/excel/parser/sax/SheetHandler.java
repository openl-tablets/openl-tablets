package org.openl.excel.parser.sax;

import java.io.Serial;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.model.SharedStrings;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import org.openl.excel.parser.AlignedValue;
import org.openl.excel.parser.ExcelParseException;
import org.openl.excel.parser.MergedCell;
import org.openl.excel.parser.ParserDateUtil;
import org.openl.util.NumberUtils;
import org.openl.util.StringUtils;

/**
 * Reads the cells of one sheet of an {@code .xlsx} workbook into a grid that spans only the cells holding a value.
 *
 * <p>The grid starts at the first value, grows for a value, and spans a merged region starting with a value. An empty
 * cell, one holding only spaces, an empty merged region and the used range the sheet records add nothing, wherever
 * they stand: Excel often keeps such cells, or a stale used range, long after their content is gone.
 *
 * <p>It takes the names of the elements as they are written, from an XML parser that resolves no namespaces.
 */
@Slf4j
public class SheetHandler extends DefaultHandler {

    private final SharedStrings sharedStringsTable;
    private final ParserDateUtil parserDateUtil;
    private final boolean use1904Windowing;
    private final MinimalStyleTable stylesTable;

    private final LruCache<Integer, String> lruCache = new LruCache<>(50);
    @Getter
    private Object[][] cells = new Object[0][];

    @Getter
    private CellAddress start = CellAddress.A1;
    private CellAddress effectiveStart;
    private CellAddress effectiveEnd;
    // The place of the cell being read. It is asked for every cell of a sheet, so no object is made for it.
    private int currentRow;
    private int currentColumn;

    // Set when V start element is seen
    private boolean vIsOpen;
    // Set when an Inline String "is" is seen
    private boolean isInlineStringOpen;

    private final StringBuilder value = new StringBuilder();

    // Set when cell start element is seen;
    // used when cell close element is seen.
    private XmlCellType nextDataType;

    // Used to format numeric cell values.
    private int formatIndex;
    private String formatString;

    // Cell indent
    private Short indent;

    private final SpreadsheetNames names = new SpreadsheetNames();

    private final List<CellRangeAddress> mergedCells = new ArrayList<>();

    SheetHandler(SharedStrings sharedStringsTable,
                 boolean use1904Windowing,
                 MinimalStyleTable stylesTable,
                 ParserDateUtil parserDateUtil) {
        this.sharedStringsTable = sharedStringsTable;
        this.use1904Windowing = use1904Windowing;
        this.stylesTable = stylesTable;
        this.parserDateUtil = parserDateUtil;
    }

    @Override
    public void startElement(String uri, String localName, String qName, Attributes attributes) {
        var name = names.start(qName, attributes);
        if (name == null) {
            return;
        }

        if (isTextTag(name)) {
            vIsOpen = true;
            // Clear contents cache
            value.setLength(0);
        } else if ("is".equals(name)) {
            // Inline string outer tag
            isInlineStringOpen = true;
        } else if ("c".equals(name)) {
            // c => cell
            startCell(attributes);
        } else if ("mergeCell".equals(name)) {
            addMergedCell(attributes);
        }
    }

    private void startCell(Attributes attributes) {
        // Set up defaults.
        this.nextDataType = XmlCellType.NUMBER;
        this.formatIndex = -1;
        this.formatString = null;

        readPlace(attributes.getValue("r"));

        var cellStyleStr = attributes.getValue("s");
        int styleIndex = cellStyleStr != null ? Integer.parseInt(cellStyleStr) : 0;
        indent = stylesTable == null ? null : stylesTable.getIndent(styleIndex);

        var cellType = attributes.getValue("t");
        if ("b".equals(cellType)) {
            nextDataType = XmlCellType.BOOLEAN;
        } else if ("e".equals(cellType)) {
            nextDataType = XmlCellType.ERROR;
        } else if ("inlineStr".equals(cellType)) {
            nextDataType = XmlCellType.INLINE_STRING;
        } else if ("s".equals(cellType)) {
            nextDataType = XmlCellType.SHARED_STRING_TABLE_STRING;
        } else if ("str".equals(cellType)) {
            nextDataType = XmlCellType.FORMULA;
        } else if (stylesTable != null) {
            // Number. We must get retrieve format to determine if it's a date.
            var numberFormat = stylesTable.getFormat(styleIndex);
            if (numberFormat != null) {
                formatIndex = numberFormat.getFormatIndex();
                formatString = numberFormat.getFormatString();
            }
        }
    }

    /** Reads the place of a cell from its reference, such as {@code AB12}. */
    private void readPlace(String cellRef) {
        var length = cellRef.length();
        var column = 0;
        var i = 0;
        while (i < length && cellRef.charAt(i) >= 'A' && cellRef.charAt(i) <= 'Z') {
            column = column * 26 + cellRef.charAt(i) - 'A' + 1;
            i++;
        }
        var row = 0;
        // Nine digits never overflow
        if (i > 0 && length - i <= 9) {
            while (i < length && cellRef.charAt(i) >= '0' && cellRef.charAt(i) <= '9') {
                row = row * 10 + cellRef.charAt(i) - '0';
                i++;
            }
        }
        if (i == length && row > 0) {
            currentRow = row - 1;
            currentColumn = column - 1;
        } else {
            // Not as Excel writes it: POI tells what it stands for, or fails
            var address = new CellAddress(cellRef);
            currentRow = address.getRow();
            currentColumn = address.getColumn();
        }
    }

    private void addMergedCell(Attributes attributes) {
        var region = CellRangeAddress.valueOf(attributes.getValue("ref"));
        // No need to mark the cell as merged if it's merged with itself.
        if (region.getFirstRow() != region.getLastRow() || region.getFirstColumn() != region.getLastColumn()) {
            mergedCells.add(region);
        }
    }

    private boolean startsWithValue(CellRangeAddress region) {
        var row = region.getFirstRow() - start.getRow();
        var col = region.getFirstColumn() - start.getColumn();
        return row >= 0 && col >= 0 && row < cells.length && col < cells[row].length && cells[row][col] != null;
    }

    /**
     * Marks the cells of a merged region that are in the grid: those of its first column as merged with the cell
     * above, the others as merged with the cell on their left.
     */
    private void markMerged(CellRangeAddress region) {
        var top = region.getFirstRow() - start.getRow();
        var left = region.getFirstColumn() - start.getColumn();
        var bottom = Math.min(region.getLastRow() - start.getRow(), cells.length - 1);
        var right = Math.min(region.getLastColumn() - start.getColumn(), cells[0].length - 1);
        for (var row = Math.max(top, 0); row <= bottom; row++) {
            for (var col = Math.max(left + 1, 0); col <= right; col++) {
                cells[row][col] = MergedCell.MERGE_WITH_LEFT;
            }
            if (row > top && left >= 0 && left <= right) {
                cells[row][left] = MergedCell.MERGE_WITH_UP;
            }
        }
    }

    @Override
    public void endElement(String uri, String localName, String qName) {
        var name = names.end(qName);
        if (name == null) {
            return;
        }

        if (isTextTag(name)) {
            vIsOpen = false;

            // Process the value contents as required, now we have it all
            var parsedValue = switch (nextDataType) {
                case BOOLEAN -> value.charAt(0) != '0';
                // A FORMULA is a formula with a text result, and an ERROR the text Excel shows for the error, such
                // as #DIV/0!: only the value counts, stored as inline text is
                case FORMULA, INLINE_STRING, ERROR -> StringUtils.trimToNull(value.toString());
                case SHARED_STRING_TABLE_STRING -> parseSharedString();
                case NUMBER -> parseNumber();
            };

            var row = currentRow - start.getRow();
            var col = currentColumn - start.getColumn();

            // An empty cell is empty already: it must not stretch the grid
            if (parsedValue != null) {
                setCell(row, col, indent != null && indent != 0 ? new AlignedValue(parsedValue, indent) : parsedValue);
            }
        } else if ("is".equals(name)) {
            isInlineStringOpen = false;
        }
    }

    private String parseSharedString() {
        var sstIndex = value.toString();
        try {
            var idx = Integer.parseInt(sstIndex);
            var strValue = lruCache.get(idx);
            if (strValue == null && !lruCache.containsKey(idx)) {
                strValue = sharedStringsTable.getItemAt(idx).toString();
                lruCache.put(idx, strValue);
            }
            return StringUtils.trimToNull(strValue);
        } catch (NumberFormatException ex) {
            throw new ExcelParseException("Failed to parse SST index '" + sstIndex, ex);
        }
    }

    private Object parseNumber() {
        var n = value.toString();
        try {
            if (n.isEmpty()) {
                return null;
            }
            var d = Double.parseDouble(n);
            if (DateUtil.isValidExcelDate(d) && parserDateUtil.isADateFormat(formatIndex,
                    formatString)) {
                return DateUtil.getJavaDate(d, use1904Windowing);
            }
            return NumberUtils.intOrDouble(d);
        } catch (NumberFormatException e) {
            throw new ExcelParseException("Cannot get a number from string " + n, e);
        }
    }

    private void setCell(int row, int col, Object parsedValue) {
        if (cells.length == 0) {
            // The grid starts at the first value: the rows come in order, so no value lies above it
            start = new CellAddress(row + start.getRow(), col + start.getColumn());
            row = 0;
            col = 0;
        }
        // A value left of those read so far shifts the grid
        var rowShift = 0;
        var colShift = 0;

        if (row < 0) {
            rowShift = -row;
            row = 0;
        }

        if (col < 0) {
            colShift = -col;
            col = 0;
        }

        // The grid grows with the values read, from nothing
        var rowCount = cells.length;
        var maxRows = Math.max(row + 1, rowCount + rowShift);

        int columnCount = rowCount == 0 ? 0 : cells[0].length;
        var maxCols = Math.max(col + 1, columnCount + colShift);

        if (rowShift > 0 || colShift > 0) {
            start = new CellAddress(start.getRow() - rowShift, start.getColumn() - colShift);
        }

        if (maxRows > rowCount || maxCols > columnCount) {
            // Increase the size in advance (1.5 times) to reduce too many array copy operations during parsing.
            // In endDocument() the size will be reduced to effective size.
            int newRows = maxRows > rowCount ? Math.max(maxRows, rowCount + (rowCount >> 1)) : rowCount;
            int newCols = maxCols > columnCount ? Math.max(maxCols, columnCount + (columnCount >> 1)) : columnCount;
            log.debug("Extend cells array. Current: {}:{}, new: {}:{}", rowCount, columnCount, newRows, newCols);
            Object[][] copy = new Object[newRows][newCols];
            arrayCopy(cells, copy, rowShift, colShift);
            cells = copy;
        }

        cells[row][col] = parsedValue;
        expandEffectiveArea(row + start.getRow(), col + start.getColumn());
    }

    private void expandEffectiveArea(int curRow, int curCol) {
        if (effectiveStart == null) {
            effectiveStart = new CellAddress(curRow, curCol);
            effectiveEnd = effectiveStart;
        } else {
            if (curRow < effectiveStart.getRow() || curCol < effectiveStart.getColumn()) {
                var minRow = Math.min(curRow, effectiveStart.getRow());
                var minCol = Math.min(curCol, effectiveStart.getColumn());
                effectiveStart = new CellAddress(minRow, minCol);
            }
            if (curRow > effectiveEnd.getRow() || curCol > effectiveEnd.getColumn()) {
                var maxRow = Math.max(curRow, effectiveEnd.getRow());
                var maxCol = Math.max(curCol, effectiveEnd.getColumn());
                effectiveEnd = new CellAddress(maxRow, maxCol);
            }
        }
    }

    private boolean isTextTag(String name) {
        return "v".equals(name) || "inlineStr".equals(name) || "t".equals(name) && isInlineStringOpen;
    }

    @Override
    public void characters(char[] ch, int start, int length) {
        if (vIsOpen) {
            value.append(ch, start, length);
        }
    }

    @Override
    public void endDocument() {
        if (effectiveStart == null) {
            cells = new Object[0][];
            return;
        }

        // A merged region starting with a value spans its cells
        mergedCells.stream()
                .filter(this::startsWithValue)
                .forEach(region -> expandEffectiveArea(region.getLastRow(), region.getLastColumn()));

        var rows = effectiveEnd.getRow() - effectiveStart.getRow() + 1;
        var cols = effectiveEnd.getColumn() - effectiveStart.getColumn() + 1;
        var fromRow = effectiveStart.getRow() - start.getRow();
        var fromCol = effectiveStart.getColumn() - start.getColumn();
        if (fromRow != 0 || fromCol != 0 || rows != cells.length || cols != cells[0].length) {
            log.debug("Optimize cells array. Current: {}:{}, new: {}:{}", cells.length, cells[0].length, rows, cols);
            var copy = new Object[rows][cols];
            // A merged region can reach past the cells read
            var copiedRows = Math.min(rows, cells.length - fromRow);
            var copiedCols = Math.min(cols, cells[0].length - fromCol);
            for (var i = 0; i < copiedRows; i++) {
                System.arraycopy(cells[fromRow + i], fromCol, copy[i], 0, copiedCols);
            }
            cells = copy;
            start = effectiveStart;
        }

        // Only the part of a merged region inside the grid is marked: an empty one far away adds nothing
        mergedCells.forEach(this::markMerged);
    }

    private void arrayCopy(Object[][] from, Object[][] to, int toRow, int toCol) {
        for (var i = 0; i < from.length; i++) {
            System.arraycopy(from[i], 0, to[toRow + i], toCol, from[i].length);
        }
    }

    // A map is equal by its entries as the Map contract requires; the size limit is not content.
    @SuppressWarnings("java:S2160")
    private static class LruCache<A, B> extends LinkedHashMap<A, B> {
        @Serial
        private static final long serialVersionUID = -6937158218983475882L;
        private final int maxEntries;

        LruCache(final int maxEntries) {
            super(maxEntries + 1, 1.0f, true);
            this.maxEntries = maxEntries;
        }

        @Override
        protected boolean removeEldestEntry(final Map.Entry<A, B> eldest) {
            return super.size() > maxEntries;
        }
    }

    private enum XmlCellType {
        BOOLEAN,
        ERROR,
        FORMULA,
        INLINE_STRING,
        SHARED_STRING_TABLE_STRING,
        NUMBER,
    }

}
