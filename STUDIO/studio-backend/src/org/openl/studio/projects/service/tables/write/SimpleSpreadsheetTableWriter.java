package org.openl.studio.projects.service.tables.write;


import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.table.CellKey;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.studio.projects.model.tables.SimpleSpreadsheetAppend;
import org.openl.studio.projects.model.tables.SimpleSpreadsheetView;
import org.openl.studio.projects.model.tables.SpreadsheetStepView;
import org.openl.studio.projects.service.tables.OpenLTableUtils;
import org.openl.util.StringUtils;

/**
 * Writes {@link SimpleSpreadsheetView} model to simple {@code Spreadsheet} table.
 *
 * @author Vladyslav Pikus
 */
class SimpleSpreadsheetTableWriter extends ExecutableTableWriter<SimpleSpreadsheetView> {

    private static final char TYPE_DELIM = ':';

    private static final int STEP_NAME_COLUMN = 0;
    private static final int STEP_VALUE_COLUMN = 1;

    public SimpleSpreadsheetTableWriter(IOpenLTable table) {
        super(table);
    }

    public SimpleSpreadsheetTableWriter(IGridTable gridTable, MetaInfoWriter metaInfoWriter) {
        super(gridTable, metaInfoWriter);
    }

    @Override
    protected void mergeHeaderCells(SimpleSpreadsheetView tableView) {
        mergeTitle(tableView, STEP_VALUE_COLUMN + 1);
    }

    /**
     * Writes the steps one to a row, or one to a column in a table that already lays them out across the columns.
     *
     * <p>The titles of the names and of the values are kept as the table gives them; a table that gives none is
     * titled {@code Steps} and {@code Value}.
     */
    @Override
    protected void updateBusinessBody(SimpleSpreadsheetView tableView) {
        var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
        var across = isAcross(tableBody);

        writeTitle(tableBody, across, STEP_NAME_COLUMN, "Steps");
        writeTitle(tableBody, across, STEP_VALUE_COLUMN, "Value");
        var line = 1;
        for (var step : tableView.steps) {
            write(tableBody, across, line, step);
            line++;
        }

        if (isUpdateMode()) {
            // clean up the lines beside the names and the values, then the removed steps
            removeAcross(tableBody, across, 2);
            removeAlong(tableBody, across, line);
        }
    }

    /** Whether the table lays its steps out across the columns, as a table written before may. */
    private boolean isAcross(IGridTable tableBody) {
        return isUpdateMode()
                && OpenLTableUtils.isSimpleSpreadsheetAcross(LogicalTableHelper.logicalTable(tableBody));
    }

    private void removeAcross(IGridTable tableBody, boolean across, int from) {
        if (across) {
            removeRowsFrom(tableBody, from);
        } else {
            removeColumnsFrom(tableBody, from);
        }
    }

    private void removeAlong(IGridTable tableBody, boolean across, int from) {
        if (across) {
            removeColumnsFrom(tableBody, from);
        } else {
            removeRowsFrom(tableBody, from);
        }
    }

    private void write(IGridTable tableBody, boolean across, int line, SpreadsheetStepView stepView) {
        write(tableBody, across, line, createStep(stepView.name, stepView.type), stepView.value);
    }

    /** Writes the name and the value of a line: a row, or a column when the steps stand across the columns. */
    private void write(IGridTable tableBody, boolean across, int line, String name, Object value) {
        createOrUpdateCell(tableBody, keyOf(across, line, STEP_NAME_COLUMN), name);
        createOrUpdateCell(tableBody, keyOf(across, line, STEP_VALUE_COLUMN), value);
    }

    /** Writes the title of the names or of the values, unless the table already gives it a title of its own. */
    private void writeTitle(IGridTable tableBody, boolean across, int column, String title) {
        var key = keyOf(across, 0, column);
        var titled = isUpdateMode() && key.getRow() < tableBody.getHeight() && key.getColumn() < tableBody.getWidth()
                && StringUtils.isNotBlank(tableBody.getCell(key.getColumn(), key.getRow()).getStringValue());
        if (!titled) {
            createOrUpdateCell(tableBody, key, title);
        }
    }

    /** Where a line keeps its name or its value: a row, or a column when the steps stand across the columns. */
    private CellKey keyOf(boolean across, int line, int column) {
        return across ? buildCellKey(line, column) : buildCellKey(column, line);
    }

    public static String createStep(String name, String type) {
        var stepDeclaration = name;
        if (StringUtils.isNotBlank(type)) {
            stepDeclaration += TYPE_DELIM + type;
        }
        return stepDeclaration;
    }

    public void append(SimpleSpreadsheetAppend appendTable) {
        requireUpdateModeToAppend();
        editing(() -> {
            var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
            var across = isAcross(tableBody);
            var line = across ? GridRegionUtils.width(tableBody.getRegion())
                    : GridRegionUtils.height(tableBody.getRegion());
            for (var step : appendTable.getSteps()) {
                write(tableBody, across, line, step);
                line++;
            }
        });
    }

    @Override
    protected String getBusinessTableType(SimpleSpreadsheetView tableView) {
        return OpenLTableUtils.getTableTypeItems().get(XlsNodeTypes.XLS_SPREADSHEET.toString());
    }
}
