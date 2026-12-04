package org.openl.rules.lang.xls.binding.wrapper;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;

import org.openl.rules.constants.ConstantOpenField;
import org.openl.rules.lang.xls.binding.wrapper.base.WrapperValidation;
import org.openl.types.IOpenClass;

@RequiredArgsConstructor
public class ConstantOpenFieldWrapper extends ConstantOpenField {
    static {
        WrapperValidation.validateWrapperClass(ConstantOpenFieldWrapper.class,
                ConstantOpenFieldWrapper.class.getSuperclass());
    }

    @Delegate
    @Getter
    private final ConstantOpenField delegate;
    @Getter
    private final IOpenClass type;

    @Override
    public String toString() {
        return delegate.toString();
    }
}
