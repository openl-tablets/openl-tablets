package org.openl.studio.projects.service.tables.read;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;

import org.springframework.stereotype.Component;

import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.model.tables.SmartRulesHeaderView;
import org.openl.studio.projects.model.tables.SmartRulesView;
import org.openl.studio.projects.service.tables.OpenLTableUtils;

/**
 * Reads {@code SmartRules} table to {@link SmartRulesView} model.
 *
 * @author Vladyslav Pikus
 */
@Component
public class SmartRulesTableReader extends ExecutableTableReader<SmartRulesView, SmartRulesView.Builder> {

    public static final String RANGE_RULE_MIN = "min";
    public static final String RANGE_RULE_MAX = "max";

    public SmartRulesTableReader() {
        super(SmartRulesView::builder);
    }

    /**
     * A SmartRules table is read as a grid when a column takes more than two sheet columns, when its titles leave a
     * column of values out, or when they title two columns alike.
     *
     * <p>Its model reads a column of one sheet column as a value, and one of two as a range. Writing the rules of
     * such a table back would take the column without a title out, or put the value of one column in both.
     */
    @Override
    protected boolean supportsShape(IOpenLTable table) {
        if (!OpenLTableUtils.isSmartRules(table)) {
            return false;
        }
        var body = table.getSyntaxNode().getTableBody();
        var headers = getConditionHeaders(body.getRow(0));
        return headers.stream().allMatch(header -> header.width <= 2)
                && headers.stream().mapToInt(header -> header.width).sum()
                        >= OpenLTableUtils.getWidthWithoutEmptyColumns(body.getSource())
                && hasDistinctTitles(headers.stream().map(header -> header.title).toList());
    }

    @Override
    protected void initialize(SmartRulesView.Builder builder, IOpenLTable openLTable) {
        super.initialize(builder, openLTable);

        var tsn = openLTable.getSyntaxNode();
        if (tsn.getHeader().isCollect()) {
            builder.collect(true);
        }
        var tableBody = tsn.getTableBody();

        var headers = getConditionHeaders(tableBody.getRow(0));
        builder.headers(headers);
        var cellValueReader = new CellValueReader(tsn.getMetaInfoReader());
        // A body that is its title row alone holds no rules yet.
        if (tableBody.getHeight() > 1) {
            processRules(builder, headers, tableBody.getRows(1), cellValueReader);
        }
    }

    private void processRules(SmartRulesView.Builder builder,
                              List<SmartRulesHeaderView> headers,
                              ILogicalTable rulesBody,
                              CellValueReader cellValueReader) {
        var list = new ArrayList<LinkedHashMap<String, Object>>();
        var sourceTable = rulesBody.getSource();
        var height = OpenLTableUtils.getHeightWithoutEmptyRows(sourceTable);
        for (var rowId = 0; rowId < height; rowId++) {
            var rule = new LinkedHashMap<String, Object>();
            var colId = 0;
            for (var header : headers) {
                Object value;
                if (header.width == 1) {
                    value = cellValueReader.apply(sourceTable.getCell(colId, rowId));
                    colId++;
                } else if (header.width == 2) {
                    var rangeRule = new HashMap<String, Object>();
                    rangeRule.put(RANGE_RULE_MIN, cellValueReader.apply(sourceTable.getCell(colId, rowId)));
                    rangeRule.put(RANGE_RULE_MAX, cellValueReader.apply(sourceTable.getCell(colId + 1, rowId)));
                    colId += 2;
                    value = rangeRule;
                } else {
                    throw new IllegalStateException("Unexpected header width: " + header.width);
                }
                rule.put(header.title, value);
            }
            list.add(rule);
        }
        builder.rules(list);
    }

    public static List<SmartRulesHeaderView> getConditionHeaders(ILogicalTable headerBody) {
        var headers = new ArrayList<SmartRulesHeaderView>();
        var width = OpenLTableUtils.getWidthWithoutEmptyColumns(headerBody);
        for (var col = 0; col < width; col++) {
            var cell = headerBody.getCell(col, 0);
            headers.add(SmartRulesHeaderView.builder().title(cell.getStringValue()).width(cell.getWidth()).build());
        }
        return headers;
    }
}
