package org.openl.rules.dt;

import org.apache.commons.lang3.StringUtils;

public class FuzzyRulesDTHeader extends DTHeader {
    private static final int[] EMPTY_INDEXES = new int[]{};

    FuzzyRulesDTHeader(int column, int row, int width) {
        super(EMPTY_INDEXES, StringUtils.EMPTY, column, row, width, width, false);
    }

    @Override
    boolean isCondition() {
        return false;
    }

    @Override
    boolean isReturn() {
        return false;
    }

    @Override
    boolean isAction() {
        return false;
    }

    @Override
    boolean isRule() {
        return true;
    }

    @Override
    boolean isMethodParameterUsed() {
        return false;
    }

    @Override
    int getMethodParameterIndex() {
        throw new IllegalStateException();
    }

    @Override
    int[] getMethodParameterIndexes() {
        return EMPTY_INDEXES;
    }
}
