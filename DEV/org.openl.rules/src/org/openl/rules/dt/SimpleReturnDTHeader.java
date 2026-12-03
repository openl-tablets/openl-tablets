package org.openl.rules.dt;

class SimpleReturnDTHeader extends DTHeader {

    SimpleReturnDTHeader(String statement, int column, int row, int width) {
        super(new int[]{}, statement, column, row, width, width, false);
    }

    @Override
    boolean isCondition() {
        return false;
    }

    @Override
    boolean isAction() {
        return false;
    }

    @Override
    boolean isReturn() {
        return true;
    }

    @Override
    boolean isRule() {
        return false;
    }
}
