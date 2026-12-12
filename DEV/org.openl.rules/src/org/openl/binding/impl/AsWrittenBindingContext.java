package org.openl.binding.impl;

import org.openl.binding.IBindingContext;

/**
 * Binds the expressions as they are written: no constant of them is computed, converted or built when the rules
 * compile.
 *
 * <p>An expression bound for the code that reads it, as {@code $Expr} of a decision table lets, is bound this way,
 * so that code finds the operators and the literals the author wrote.
 *
 * @author Yury Molchan
 */
public final class AsWrittenBindingContext extends BindingContextDelegator {

    public AsWrittenBindingContext(IBindingContext delegate) {
        super(delegate);
    }

    @Override
    public boolean isBoundAsWritten() {
        return true;
    }
}
