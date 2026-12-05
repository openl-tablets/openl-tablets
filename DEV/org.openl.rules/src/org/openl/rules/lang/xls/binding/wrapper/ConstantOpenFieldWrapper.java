package org.openl.rules.lang.xls.binding.wrapper;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;

import org.openl.rules.constants.ConstantOpenField;
import org.openl.rules.lang.xls.binding.wrapper.base.WrapperValidation;
import org.openl.types.IOpenClass;

@Getter
@RequiredArgsConstructor
public class ConstantOpenFieldWrapper extends ConstantOpenField {
    static {
        WrapperValidation.validateWrapperClass(ConstantOpenFieldWrapper.class,
                ConstantOpenFieldWrapper.class.getSuperclass());
    }

    @Delegate
    private final ConstantOpenField delegate;
    private final IOpenClass type;

    @Override
    public String toString() {
        return delegate.toString();
    }
}
