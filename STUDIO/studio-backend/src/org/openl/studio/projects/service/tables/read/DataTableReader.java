package org.openl.studio.projects.service.tables.read;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.model.tables.DataView;
import org.openl.studio.projects.service.tables.OpenLTableUtils;

/**
 * Reads {@code Data} table to {@link DataView} model.
 * <p>
 * Header format: "Data <dataType> tableName"
 * Example: "Data Bank bankData" where dataType="Bank", name="bankData"
 *
 * @author Vladyslav Pikus
 */
@Component
public class DataTableReader extends AbstractDataTableReader<DataView, DataView.Builder> {

    public DataTableReader() {
        super(DataView::builder);
    }

    @Override
    public boolean supports(IOpenLTable table) {
        return OpenLTableUtils.isDataTable(table) && holdsARowPerRecord(table);
    }

    @Override
    protected void readHeader(DataView.Builder builder, @Nullable String secondToken) {
        builder.dataType(secondToken);
    }
}
