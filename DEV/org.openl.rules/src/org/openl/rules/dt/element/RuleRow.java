package org.openl.rules.dt.element;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;

import org.openl.rules.dt.IDecisionTableConstants;
import org.openl.rules.table.ILogicalTable;

@RequiredArgsConstructor
public class RuleRow {

    private final int row;
    private final ILogicalTable table;

    private final Map<Integer, String> cache = new ConcurrentHashMap<>();

    public String getRuleName(int col) {
        var cached = cache.get(col);
        if (cached != null) {
            return cached;
        }
        var valueCell = table.getSubtable(col + IDecisionTableConstants.SERVICE_COLUMNS_NUMBER, row, 1, 1);
        var ruleName = valueCell.getSource().getCell(0, 0).getStringValue();
        if (ruleName == null) {
            ruleName = StringUtils.EMPTY;
        }
        cache.put(col, ruleName);
        return ruleName;
    }

}
