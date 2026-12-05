package org.openl.rules.dt;

class SimpleDTHeader extends DTHeader {

    SimpleDTHeader(int methodParameterIndex, String statement, int column, int row, int width) {
        super(new int[]{methodParameterIndex}, statement, column, row, width, width, false);
    }

    SimpleDTHeader(int methodParameterIndex, String statement, int column, int row) {
        super(new int[]{methodParameterIndex}, statement, column, row, 1, 1, true);
    }

    @Override
    boolean isCondition() {
        return true;
    }
}
