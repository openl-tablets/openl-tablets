package org.openl.rules.excel.builder.export;

import lombok.Value;

@Value
public class Cursor {

    int column;
    int row;

    public Cursor moveLeft(int x) {
        return new Cursor(column - x, row);
    }

    public Cursor moveRight(int x) {
        return new Cursor(column + x, row);
    }

    public Cursor moveDown(int y) {
        return new Cursor(column, row + y);
    }

    public Cursor moveUp(int y) {
        return new Cursor(column, row - y);
    }

    public Cursor setColumn(int x) {
        return new Cursor(x, row);
    }
}
