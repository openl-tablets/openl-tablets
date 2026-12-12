package org.openl.rules.dt.storage;

import java.util.function.Function;

import org.openl.rules.dt.DTScale.RowScale;
import org.openl.rules.dt.Expr;
import org.openl.types.impl.CompositeMethod;

public class ScaledStorage extends ReadOnlyStorage {

    private final RowScale scale;
    private final IStorage s;

    ScaledStorage(RowScale scale, IStorage s, StorageInfo info) {
        super(info);
        this.scale = scale;
        this.s = s;
    }

    @Override
    public int size() {
        return s.size() * scale.getMultiplier();
    }

    @Override
    public Object getValue(int index) {
        return s.getValue(actualIndex(index));
    }

    @Override
    public boolean isSpace(int index) {
        return s.isSpace(actualIndex(index));
    }

    @Override
    public boolean isFormula(int index) {
        return s.isFormula(actualIndex(index));
    }

    @Override
    public Expr getExprValue(int index) {
        return s.getExprValue(actualIndex(index));
    }

    private int actualIndex(int index) {
        return scale.getActualIndex(index);
    }

    @Override
    public void bindExprs(Function<CompositeMethod, Expr> binder) {
        s.bindExprs(binder);
    }

    @Override
    public void removeExprs() {
        this.s.removeExprs();
    }
}
