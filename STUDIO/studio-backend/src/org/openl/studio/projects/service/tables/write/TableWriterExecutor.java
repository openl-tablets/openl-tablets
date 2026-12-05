package org.openl.studio.projects.service.tables.write;

import java.util.List;

import org.springframework.stereotype.Component;

import org.openl.studio.projects.model.tables.AppendTableView;
import org.openl.studio.projects.model.tables.DataAppend;
import org.openl.studio.projects.model.tables.DatatypeAppend;
import org.openl.studio.projects.model.tables.EditableTableView;
import org.openl.studio.projects.model.tables.LookupAppend;
import org.openl.studio.projects.model.tables.RawTableAppend;
import org.openl.studio.projects.model.tables.RawTableSourceAction;
import org.openl.studio.projects.model.tables.SimpleRulesAppend;
import org.openl.studio.projects.model.tables.SimpleSpreadsheetAppend;
import org.openl.studio.projects.model.tables.SmartRulesAppend;
import org.openl.studio.projects.model.tables.SpreadsheetAppend;
import org.openl.studio.projects.model.tables.TableView;
import org.openl.studio.projects.model.tables.TestAppend;
import org.openl.studio.projects.model.tables.VocabularyAppend;

@Component
public class TableWriterExecutor {

    @SuppressWarnings("unchecked")
    public String executeWrite(TableWriter<? extends TableView> writer, EditableTableView tableView) {
        ((TableWriter<TableView>) writer).write((TableView) tableView);
        return writer.getTableId();
    }

    public String executeAppend(TableWriter<? extends TableView> writer, AppendTableView tableView) {
        switch (writer) {
            case VocabularyTableWriter vocabularyTableWriter ->
                    vocabularyTableWriter.append((VocabularyAppend) tableView);
            case DatatypeTableWriter datatypeTableWriter -> datatypeTableWriter.append((DatatypeAppend) tableView);
            case SimpleSpreadsheetTableWriter simpleSpreadsheetTableWriter ->
                    simpleSpreadsheetTableWriter.append((SimpleSpreadsheetAppend) tableView);
            case SpreadsheetTableWriter spreadsheetTableWriter ->
                    spreadsheetTableWriter.append((SpreadsheetAppend) tableView);
            case SimpleRulesWriter simpleRulesWriter -> simpleRulesWriter.append((SimpleRulesAppend) tableView);
            case SmartRulesWriter smartRulesWriter -> smartRulesWriter.append((SmartRulesAppend) tableView);
            case LookupWriter smartLookupWriter -> smartLookupWriter.append((LookupAppend) tableView);
            case DataTableWriter dataTableWriter -> dataTableWriter.append((DataAppend) tableView);
            case TestTableWriter testTableWriter -> testTableWriter.append((TestAppend) tableView);
            case RawTableWriter rawTableWriter -> rawTableWriter.append((RawTableAppend) tableView);
            default -> throw new UnsupportedOperationException("Unsupported writer: " + writer);
        }
        return writer.getTableId();
    }

    public String executeSourceAction(TableWriter<? extends TableView> writer, List<RawTableSourceAction> actions) {
        if (writer instanceof RawTableWriter rawTableWriter) {
            rawTableWriter.apply(actions);
            return writer.getTableId();
        }
        throw new UnsupportedOperationException("Source actions are supported only for the raw table format");
    }

}
