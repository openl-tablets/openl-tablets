package org.openl.rules.dt.storage;

import org.openl.rules.dt.Expr;

public interface IStorage {

    int size();

    StorageInfo getInfo();

    Object getValue(int index);

    boolean isSpace(int index);

    boolean isFormula(int index);

    boolean isElse(int index);

    Expr getExprValue(int index);

    void removeExprs();

    enum StorageType {
        VALUE,
        SPACE,
        ELSE,
        FORMULA
    }

}
