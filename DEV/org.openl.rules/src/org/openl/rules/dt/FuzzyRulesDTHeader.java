package org.openl.rules.dt;

import org.apache.commons.lang3.StringUtils;

public class FuzzyRulesDTHeader extends DTHeader {
    private static final int[] EMPTY_INDEXES = {};

    FuzzyRulesDTHeader(int column, int row, int width) {
        super(EMPTY_INDEXES, StringUtils.EMPTY, column, row, width, width, false);
    }

    @Override
    boolean isRule() {
        return true;
    }
}
