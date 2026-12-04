package org.openl.rules.lang.xls.binding.wrapper.base;

import java.util.Map;
import java.util.Objects;

import lombok.experimental.Delegate;

import org.openl.rules.tbasic.AlgorithmSubroutineMethod;
import org.openl.rules.tbasic.runtime.operations.RuntimeOperation;
import org.openl.types.IOpenMethod;
import org.openl.types.IOpenMethodHeader;

// A wrapper is the table method it wraps, and the hierarchy of the engine methods is that deep already.
@SuppressWarnings("java:S110")
public abstract class AbstractAlgorithmSubroutineMethodWrapper extends AlgorithmSubroutineMethod {
    static {
        WrapperValidation.validateWrapperClass(AbstractAlgorithmSubroutineMethodWrapper.class,
                AbstractAlgorithmSubroutineMethodWrapper.class.getSuperclass());
    }

    @Delegate
    protected final AlgorithmSubroutineMethod delegate;

    protected AbstractAlgorithmSubroutineMethodWrapper(AlgorithmSubroutineMethod delegate) {
        super(null);
        this.delegate = Objects.requireNonNull(delegate, "delegate cannot be null");
    }

    @Override
    public void setLabels(Map<String, RuntimeOperation> localLabelsRegister) {
        delegate.setLabels(localLabelsRegister);
    }

    @Override
    public String toString() {
        return delegate.toString();
    }

    @Override
    public IOpenMethodHeader getHeader() {
        return this;
    }

    @Override
    public IOpenMethod getMethod() {
        return this;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        var that = (AbstractAlgorithmSubroutineMethodWrapper) o;
        return delegate.equals(that.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
