package org.openl.studio.projects.service.tables.write;


import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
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
     */
    @Override
    protected void updateBusinessBody(SimpleSpreadsheetView tableView) {
        var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
        var across = isAcross(tableBody);

        var line = 0;
        write(tableBody, across, line, "Steps", "Value");
        line++;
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
        createOrUpdateCell(tableBody, across ? buildCellKey(line, STEP_NAME_COLUMN)
                : buildCellKey(STEP_NAME_COLUMN, line), name);
        createOrUpdateCell(tableBody, across ? buildCellKey(line, STEP_VALUE_COLUMN)
                : buildCellKey(STEP_VALUE_COLUMN, line), value);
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
