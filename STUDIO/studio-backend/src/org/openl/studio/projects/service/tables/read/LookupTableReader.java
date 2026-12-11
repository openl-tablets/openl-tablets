package org.openl.studio.projects.service.tables.read;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.stereotype.Component;

import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.ITable;
import org.openl.studio.projects.model.tables.LookupHeaderView;
import org.openl.studio.projects.model.tables.LookupView;
import org.openl.studio.projects.service.tables.OpenLTableUtils;

/**
 * Reads {@code SmartLookup} table to {@link LookupView} model.
 *
 * @author Vladyslav Pikus
 */
@Component
public class LookupTableReader extends ExecutableTableReader<LookupView, LookupView.Builder> {

    public LookupTableReader() {
        super(LookupView::builder);
    }

    @Override
    protected boolean supportsShape(IOpenLTable table) {
        return (OpenLTableUtils.isSmartLookup(table) || OpenLTableUtils.isSimpleLookup(table))
                && !hasWideColumn(table)
                && readsEachColumnOnce(table)
                && areTitledApart(buildHeaders(table.getSyntaxNode().getTableBody().getRow(0)));
    }

    /**
     * Whether the titles name each column of the body once. Rows of values under one title would read as more
     * columns than the sheet has, and a column of values under no title would be left out. Such a table is read as a
     * grid instead: writing its rows back would add a column or take one out.
     */
    private static boolean readsEachColumnOnce(IOpenLTable table) {
        var body = table.getSyntaxNode().getTableBody();
        var columns = buildHeaders(body.getRow(0)).stream().mapToInt(LookupTableReader::getHeaderColumnCount).sum();
        return columns == OpenLTableUtils.getWidthWithoutEmptyColumns(body.getSource());
    }

    /** Whether no two columns under one parent, or at the top, are titled alike. */
    private static boolean areTitledApart(List<LookupHeaderView> headers) {
        return hasDistinctTitles(headers.stream().map(header -> header.title).toList())
                && headers.stream().allMatch(header -> areTitledApart(header.children));
    }

    /**
     * Whether a column of values of the lookup takes more than one column of the sheet.
     *
     * <p>Its model gives each column of values one column of the sheet. Such a table is read as a grid instead: its
     * rows would read values under the wrong columns, and writing them back would take a column out.
     */
    private static boolean hasWideColumn(IOpenLTable table) {
        var body = table.getSyntaxNode().getTableBody();
        return body != null && hasWideColumn(body.getRow(0), true);
    }

    /** Whether a column under the header, as {@link #buildHeaders} walks it, takes more than one sheet column. */
    private static boolean hasWideColumn(ILogicalTable headerTable, boolean trimEmptyColumns) {
        var width = trimEmptyColumns
                ? OpenLTableUtils.getWidthWithoutEmptyColumns(headerTable)
                : headerTable.getWidth();
        return IntStream.range(0, width).mapToObj(headerTable::getColumn).anyMatch(column -> column.getHeight() > 1
                ? IntStream.range(1, column.getHeight()).anyMatch(row -> hasWideColumn(column.getRow(row), false))
                : column.getSource().getWidth() > 1);
    }

    @Override
    protected void initialize(LookupView.Builder builder, IOpenLTable openLTable) {
        super.initialize(builder, openLTable);

        var tsn = openLTable.getSyntaxNode();
        if (tsn.getHeader().isCollect()) {
            builder.collect(true);
        }
        var tableBody = tsn.getTableBody();

        var headerTable = tableBody.getRow(0);
        var cellValueReader = new CellValueReader(tsn.getMetaInfoReader());
        var headers = buildHeaders(headerTable);
        builder.headers(headers);

        // A body that is its header rows alone holds no rows to look up by yet.
        if (tableBody.getHeight() > 1) {
            processRows(builder, headers, tableBody.getRows(1), cellValueReader);
        }
    }

    /**
     * Builds hierarchical header structure from the header row(s).
     * The header may span multiple rows if there are hierarchical child headers.
     */
    public static List<LookupHeaderView> buildHeaders(ILogicalTable headerTable) {
        return buildHeaders(headerTable, true);
    }

    private static List<LookupHeaderView> buildHeaders(ILogicalTable headerTable, boolean trimEmptyColumns) {
        var headers = new ArrayList<LookupHeaderView>();
        var width = trimEmptyColumns
                ? OpenLTableUtils.getWidthWithoutEmptyColumns(headerTable)
                : headerTable.getWidth();
        for (var colNum = 0; colNum < width; colNum++) {
            var column = headerTable.getColumn(colNum);
            var title = column.getCell(0, 0).getStringValue();
            var headerBuilder = LookupHeaderView.builder()
                    .title(title != null ? title : "");
            var colHeight = column.getHeight();
            if (colHeight > 1) {
                var subHeaders = new ArrayList<LookupHeaderView>();
                for (var rowNum = 1; rowNum < colHeight; rowNum++) {
                    var subHeader = column.getRow(rowNum);
                    subHeaders.addAll(buildHeaders(subHeader, false));
                }
                headerBuilder.children(subHeaders);
            }
            headers.add(headerBuilder.build());
        }
        return headers;
    }

    /**
     * Processes data rows and builds the nested structure matching the header hierarchy.
     */
    private void processRows(LookupView.Builder builder,
                             List<LookupHeaderView> headers,
                             ILogicalTable rowsTable,
                             CellValueReader cellValueReader) {
        var list = new ArrayList<LinkedHashMap<String, Object>>();
        var sourceTable = rowsTable.getSource();
        var height = OpenLTableUtils.getHeightWithoutEmptyRows(sourceTable);

        for (var rowId = 0; rowId < height; rowId++) {
            var row = new LinkedHashMap<String, Object>();
            var colId = 0;

            for (var header : headers) {
                var value = readHeaderValue(sourceTable, header, colId, rowId, cellValueReader);
                row.put(header.title, value);
                colId += getHeaderColumnCount(header);
            }

            list.add(row);
        }

        builder.rows(list);
    }

    /**
     * Reads a value for a header, building nested structure if the header has children.
     */
    private Object readHeaderValue(ITable<?> sourceTable,
                                   LookupHeaderView header,
                                   int startCol,
                                   int rowId,
                                   CellValueReader cellValueReader) {
        if (header.children.isEmpty()) {
            // Leaf header - read single cell
            var cell = sourceTable.getCell(startCol, rowId);
            return cellValueReader.apply(cell);
        }
        // Parent header - build nested map from children
        var nestedMap = new LinkedHashMap<String, Object>();
        var col = startCol;

        for (var child : header.children) {
            var childValue = readHeaderValue(sourceTable, child, col, rowId, cellValueReader);
            nestedMap.put(child.title, childValue);
            col += getHeaderColumnCount(child);
        }

        return nestedMap;
    }

    /**
     * Gets the total column count for a header and all its descendants.
     */
    private static int getHeaderColumnCount(LookupHeaderView header) {
        if (header.children.isEmpty()) {
            return 1;
        }
        return header.children.stream().mapToInt(LookupTableReader::getHeaderColumnCount).sum();
    }
}
