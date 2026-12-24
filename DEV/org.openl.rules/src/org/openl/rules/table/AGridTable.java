package org.openl.rules.table;


import java.util.concurrent.atomic.AtomicReference;

import org.openl.rules.table.xls.XlsUrlParser;

/**
 * Default implementation for grid tables.
 *
 * @author snshor
 */
public abstract class AGridTable implements IGridTable {

    private final AtomicReference<XlsUrlParser> urlParser = new AtomicReference<>();
    private volatile String uri;

    @Override
    public IGridRegion getRegion() {
        var left = getGridColumn(0, 0);
        var top = getGridRow(0, 0);

        int right;
        int bottom;

        if (isNormalOrientation()) {
            right = getGridColumn(getWidth() - 1, 0);
            bottom = getGridRow(0, getHeight() - 1);
        } else {
            right = getGridColumn(0, getHeight() - 1);
            bottom = getGridRow(getWidth() - 1, 0);
        }

        return new GridRegion(top, left, bottom, right);
    }

    @Override
    public String getUri() {
        // Read once: another thread may reset the URI between two reads
        var result = uri;
        if (result == null) {
            synchronized (this) {
                var w = getWidth();
                var h = getHeight();
                result = getGrid().getRangeUri(getGridColumn(0, 0),
                        getGridRow(0, 0),
                        getGridColumn(w - 1, h - 1),
                        getGridRow(w - 1, h - 1));
                uri = result;
            }
        }
        return result;
    }

    // Under the lock of getUriParser(): a parser being built from the URI reset here is not kept after the reset
    @Override
    public synchronized void resetUri() {
        uri = null;
        urlParser.set(null);
    }

    @Override
    public XlsUrlParser getUriParser() {
        var parser = urlParser.get();
        if (parser == null) {
            synchronized (this) {
                parser = urlParser.get();
                if (parser == null) {
                    parser = new XlsUrlParser(getUri());
                    urlParser.set(parser);
                }
            }
        }
        return parser;
    }

    @Override
    public String getUri(int col, int row) {
        var colStart = getGridColumn(col, row);
        var rowStart = getGridRow(col, row);
        return getGrid().getRangeUri(colStart, rowStart, colStart, rowStart);
    }

    @Override
    public IGridTable transpose() {
        return new TransposedGridTable(this);
    }

    @Override
    public ICell getCell(int column, int row) {
        return new GridTableCell(column, row, this);
    }

    @Override
    public IGridTable getColumn(int column) {
        return getColumns(column, column);
    }

    @Override
    public IGridTable getColumns(int from) {
        return getColumns(from, getWidth() - 1);
    }

    @Override
    public IGridTable getColumns(int from, int to) {
        var colsNum = to - from + 1;
        return getSubtable(from, 0, colsNum, getHeight());
    }

    @Override
    public IGridTable getRow(int row) {
        return getRows(row, row);
    }

    @Override
    public IGridTable getRows(int from) {
        return getRows(from, getHeight() - 1);
    }

    @Override
    public IGridTable getRows(int from, int to) {
        var rowsNum = to - from + 1;
        return getSubtable(0, from, getWidth(), rowsNum);
    }

    @Override
    public IGridTable getSubtable(int column, int row, int width, int height) {
        if (width == 0 || height == 0) {
            return null;
        }
        if (getWidth() == width && getHeight() == height) {
            return this;
        }

        if (width == 1 && height == 1) {
            return new SingleCellGridTable(this, column, row);
        }

        return new SubGridTable(this, column, row, width, height);
    }

    @Override
    public String toString() {
        var tableVisualization = new StringBuilder();
        tableVisualization.append(super.toString())
                .append(isNormalOrientation() ? "[N]" : "[T]")
                .append('(')
                .append(getWidth())
                .append(" x ")
                .append(getHeight())
                .append(')')
                .append(getRegion().toString())
                .append('\n');
        for (var i = 0; i < getHeight(); i++) {
            var length = 0;
            for (var j = 0; j < getWidth(); j++) {
                var strValue = getCell(j, i).getStringValue();
                if (strValue == null) {
                    strValue = "EMPTY";
                }
                length += strValue.length();
                tableVisualization.append(strValue);
                tableVisualization.append('|');
            }
            tableVisualization.append('\n');
            tableVisualization.repeat('-', length + 1);
            tableVisualization.append('\n');
        }

        return tableVisualization.toString();
    }

}
