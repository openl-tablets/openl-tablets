package org.openl.studio.projects.service.tables.write;

import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.model.tables.TestAppend;
import org.openl.studio.projects.model.tables.TestView;
import org.openl.util.StringUtils;

/**
 * Writes {@link TestView} to {@code Test} table.
 * <p>
 * Structure:
 * - updateHeader(): Writes table header ("Test <testedTableName> <testName>")
 * - updateTableHeaders(): Inherited from AbstractDataTableWriter - writes field names (row 0) and foreign keys (row 1)
 * - updateBusinessBody(): Inherited from AbstractDataTableWriter - writes display names and data rows
 *
 * @author Vladyslav Pikus
 */
class TestTableWriter extends AbstractDataTableWriter<TestView> {

    public TestTableWriter(IOpenLTable table) {
        super(table);
    }

    public TestTableWriter(IGridTable gridTable, MetaInfoWriter metaInfoWriter) {
        super(gridTable, metaInfoWriter);
    }

    @Override
    protected void updateHeader(TestView tableView) {
        var header = new StringBuilder(getBusinessTableType(tableView));
        if (StringUtils.isNotBlank(tableView.testedTableName)) {
            header.append(' ').append(tableView.testedTableName);
        }
        if (StringUtils.isNotBlank(tableView.name) && !keepsNoName(tableView)) {
            header.append(' ').append(tableView.name);
        }
        createOrUpdateCell(getGridTable(), buildCellKey(0, 0), header.toString());
        mergeHeader(tableView);
    }

    /**
     * Whether the table written over gives no name of its own, and the view keeps the name read for it. Such a table
     * reads as named after the table it tests, and stays without a name.
     */
    private boolean keepsNoName(TestView tableView) {
        return isUpdateMode() && tableView.name.equals(tableView.testedTableName)
                && table.getSyntaxNode().getHeader().getSourceString().strip().split("\\s+").length < 3;
    }

    /**
     * Append new rows to the Test table
     */
    public void append(TestAppend testAppend) {
        appendRows(testAppend.getRows());
    }

}
