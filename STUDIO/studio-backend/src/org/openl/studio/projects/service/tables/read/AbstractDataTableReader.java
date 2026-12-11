package org.openl.studio.projects.service.tables.read;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.jspecify.annotations.Nullable;

import org.openl.rules.data.DataOpenField;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.ITable;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.studio.projects.model.tables.AbstractDataView;
import org.openl.studio.projects.model.tables.DataHeaderView;
import org.openl.studio.projects.model.tables.DataRowView;
import org.openl.util.StringUtils;

/**
 * Abstract base class for reading table structures similar to Data/Test tables.
 * Provides common logic for parsing headers and rows with optional foreign keys.
 *
 * @author Vladyslav Pikus
 */
public abstract class AbstractDataTableReader<T extends AbstractDataView, R extends AbstractDataView.Builder<R>>
        extends EditableTableReader<T, R> {

    protected AbstractDataTableReader(java.util.function.Supplier<R> builderCreator) {
        super(builderCreator);
    }

    @Override
    protected void initialize(R builder, IOpenLTable openLTable) {
        super.initialize(builder, openLTable);

        var tsn = openLTable.getSyntaxNode();
        readHeader(builder, secondToken(tsn.getHeader().getSourceString()));
        var tableBody = tsn.getTableBody();
        if (tableBody != null) {
            readAndSetTableBody(builder, tableBody, new CellValueReader(tsn.getMetaInfoReader()));
        }
    }

    /**
     * Whether the table holds a row for each record and a cell for each value, the way its records are read.
     *
     * <p>A table with a merged cell under its header, such as a record whose array values take several rows, or one
     * written transposed, is not. Read as records it would lose values, and writing them back would overwrite the
     * records below, so such a table is read as the grid it is.
     */
    protected static boolean holdsARowPerRecord(IOpenLTable table) {
        var node = table.getSyntaxNode();
        var body = node.getTableBody();
        return body == null || !hasMergedCell(body.getSource()) && !isTransposed(node);
    }

    /** Whether a merged cell of the sheet reaches into the cells; the sheet is asked once, not cell by cell. */
    private static boolean hasMergedCell(IGridTable cells) {
        var region = cells.getRegion();
        var grid = cells.getGrid();
        return IntStream.range(0, grid.getNumberOfMergedRegions())
                .anyMatch(i -> GridRegionUtils.intersects(region, grid.getMergedRegion(i)));
    }

    /** Whether the compiler read the records across the columns; a table it could not read is taken as not. */
    private static boolean isTransposed(TableSyntaxNode node) {
        var data = switch (node.getMember()) {
            case DataOpenField field -> field.getTable();
            case TestSuiteMethod test -> test.getBoundNode() == null ? null : test.getBoundNode().getTable();
            case null, default -> null;
        };
        var header = data == null ? null : data.getHeaderTable();
        return header != null && !header.isNormalOrientation();
    }

    /**
     * Sets what the second word of the table header names: the type of a Data table in {@code Data Bank bankData},
     * the tested table of a Test table in {@code Test BankLimitIndex BankLimitIndexTest}.
     *
     * @param secondToken the second word of the header, or {@code null} when the header has none
     */
    protected abstract void readHeader(R builder, @Nullable String secondToken);

    private static @Nullable String secondToken(String headerSource) {
        if (StringUtils.isBlank(headerSource)) {
            return null;
        }
        var tokens = headerSource.trim().split("\\s+");
        return tokens.length >= 2 ? StringUtils.trimToNull(tokens[1]) : null;
    }

    /**
     * Determines where data rows start based on table structure.
     * Row 0: Field names
     * Row 1: Either foreign keys (if any cell starts with >) or display names
     * Row 2: Either display names (if row 1 has foreign keys) or first data row
     * Row 3+: Data rows
     *
     * @return row index where data starts
     */
    private int determineDataStartRow(ITable<?> tableBody) {
        if (tableBody.getHeight() < 2) {
            return 2; // Not enough rows, assume data starts at row 2
        }

        // Check row 1 for foreign keys
        var hasForeignKeys = hasForeignKeysInRow(tableBody);

        // If row 1 has foreign keys: display names in row 2, data starts at row 3
        // Otherwise: display names in row 1, data starts at row 2
        return hasForeignKeys ? 3 : 2;
    }

    /**
     * Check if any cell in the given row starts with '>' (indicates foreign key)
     */
    protected boolean hasForeignKeysInRow(ITable<?> tableBody) {
        var width = tableBody.getWidth();
        for (var col = 0; col < width; col++) {
            var cell = tableBody.getCell(col, 1);
            var value = cell.getStringValue();
            if (value != null && value.startsWith(">")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Read column headers with field names, optional foreign keys, and display names.
     * <p>
     * Row 0: Field names
     * Row 1: Either foreign keys (starts with >) or display names
     * Row 2: Display names if row 1 has foreign keys
     */
    protected List<DataHeaderView> readHeaders(ITable<?> tableBody) {
        var headers = new ArrayList<DataHeaderView>();
        var width = tableBody.getWidth();

        var hasForeignKeys = hasForeignKeysInRow(tableBody);

        for (var col = 0; col < width; col++) {
            var fieldNameCell = tableBody.getCell(col, 0);
            var fieldName = fieldNameCell.getStringValue();

            String foreignKey = null;
            String displayName = null;

            if (hasForeignKeys) {
                // Row 1 contains foreign keys
                var foreignKeyCell = tableBody.getCell(col, 1);
                var foreignKeyValue = foreignKeyCell.getStringValue();
                if (foreignKeyValue != null && foreignKeyValue.startsWith(">")) {
                    foreignKey = foreignKeyValue.substring(1).trim(); // Remove '>' prefix
                }

                // Row 2 contains display names
                if (tableBody.getHeight() > 2) {
                    var displayNameCell = tableBody.getCell(col, 2);
                    displayName = displayNameCell.getStringValue();
                }
            } else {
                // Row 1 contains display names
                var displayNameCell = tableBody.getCell(col, 1);
                displayName = displayNameCell.getStringValue();
            }

            headers.add(DataHeaderView.builder()
                    .fieldName(StringUtils.trimToNull(fieldName))
                    .foreignKey(StringUtils.trimToNull(foreignKey))
                    .displayName(StringUtils.trimToNull(displayName))
                    .build());
        }

        return headers;
    }

    /**
     * Read data rows starting from the determined row
     */
    protected List<DataRowView> readRows(ITable<?> tableBody, int startRow, Function<ICell, Object> cellValueReader) {
        var rows = new ArrayList<DataRowView>();
        var height = tableBody.getHeight();
        var width = tableBody.getWidth();

        for (var row = startRow; row < height; row++) {
            var values = new ArrayList<>();
            for (var col = 0; col < width; col++) {
                var cell = tableBody.getCell(col, row);
                values.add(cellValueReader.apply(cell));
            }
            rows.add(DataRowView.builder().values(values).build());
        }

        return rows;
    }

    /**
     * Read table body structure (headers and rows) and set them to builder
     * This is the common logic used by both DataTableReader and TestTableReader
     */
    private void readAndSetTableBody(R builder, ITable<?> tableBody, CellValueReader cellValueReader) {
        var headers = readHeaders(tableBody);
        var dataStartRow = determineDataStartRow(tableBody);
        var rows = readRows(tableBody, dataStartRow, cellValueReader);

        builder.headers(headers);
        builder.rows(rows);
    }

}
