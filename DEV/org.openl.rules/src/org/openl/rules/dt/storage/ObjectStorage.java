package org.openl.rules.dt.storage;

import java.util.function.Function;

import lombok.Getter;
import lombok.Setter;

import org.openl.rules.dt.Expr;
import org.openl.types.impl.CompositeMethod;

public class ObjectStorage implements IStorage {

    private final Object[] values;
    private Expr[] exprValues;
    @Getter
    @Setter
    private StorageInfo info;

    ObjectStorage(int size) {
        values = new Object[size];
        exprValues = new Expr[size];
    }

    @Override
    public int size() {
        return values.length;
    }

    @Override
    public Object getValue(int index) {
        return values[index];
    }

    @Override
    public boolean isSpace(int index) {
        return values[index] == null;
    }

    @Override
    public boolean isFormula(int index) {
        return StorageUtils.isFormula(values[index]);
    }

    void setValue(int index, Object o) {
        values[index] = o;
    }

    void setSpace(int index) {
        values[index] = null;
    }

    void setFormula(int index, Object formula) {
        values[index] = formula;
        if (formula instanceof CompositeMethod method) {
            exprValues[index] = new Expr(method.getMethodBodyBoundNode());
        }
    }

    @Override
    public Expr getExprValue(int index) {
        return exprValues[index];
    }

    @Override
    public void bindExprs(Function<CompositeMethod, Expr> binder) {
        for (var i = 0; i < values.length; i++) {
            if (values[i] instanceof CompositeMethod method) {
                exprValues[i] = binder.apply(method);
            }
        }
    }

    @Override
    public void removeExprs() {
        this.exprValues = null;
    }

}
