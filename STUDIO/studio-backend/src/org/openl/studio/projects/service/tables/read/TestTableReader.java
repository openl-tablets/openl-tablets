package org.openl.studio.projects.service.tables.read;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.model.tables.TestView;
import org.openl.studio.projects.service.tables.OpenLTableUtils;

/**
 * Reads {@code Test} table to {@link TestView} model.
 * <p>
 * Header format: "Test <testedTableName> <testName>"
 * Example: "Test BankLimitIndex BankLimitIndexTest"
 *
 * @author Vladyslav Pikus
 */
@Component
public class TestTableReader extends AbstractDataTableReader<TestView, TestView.Builder> {

    public TestTableReader() {
        super(TestView::builder);
    }

    @Override
    public boolean supports(IOpenLTable table) {
        return OpenLTableUtils.isTestTable(table) && holdsARowPerRecord(table);
    }

    @Override
    protected void readHeader(TestView.Builder builder, @Nullable String secondToken) {
        builder.testedTableName(secondToken);
    }
}
