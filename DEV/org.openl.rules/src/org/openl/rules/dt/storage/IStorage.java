package org.openl.rules.dt.storage;

import java.util.function.Function;

import org.openl.rules.dt.Expr;
import org.openl.types.impl.CompositeMethod;

public interface IStorage {

    int size();

    StorageInfo getInfo();

    Object getValue(int index);

    boolean isSpace(int index);

    boolean isFormula(int index);

    Expr getExprValue(int index);

    void removeExprs();

    /** Replaces the expression of every formula with the one the binder gives for the formula. */
    void bindExprs(Function<CompositeMethod, Expr> binder);

    enum StorageType {
        VALUE,
        SPACE,
        ELSE,
        FORMULA
    }

}
