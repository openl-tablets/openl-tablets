package org.openl.rules.lang.xls.binding.wrapper;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;

import org.openl.rules.data.DataOpenField;
import org.openl.rules.lang.xls.binding.wrapper.base.WrapperValidation;
import org.openl.types.IOpenClass;

@RequiredArgsConstructor
public class DataOpenFieldWrapper extends DataOpenField {
    static {
        WrapperValidation.validateWrapperClass(DataOpenFieldWrapper.class, DataOpenFieldWrapper.class.getSuperclass());
    }

    @Delegate
    @Getter
    private final DataOpenField delegate;
    @Getter
    private final IOpenClass type;

    @Override
    public String toString() {
        return delegate.toString();
    }
}
