package org.openl.dependency;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import org.openl.binding.IBindingContext;
import org.openl.syntax.impl.ISyntaxConstants;

/**
 * @author Yury Molchan
 */
class DependencyBindingContextTest {

    private final IDependencyManager dependencies = mock(IDependencyManager.class);
    private final DependencyBindingContext context = new DependencyBindingContext(mock(IBindingContext.class),
            dependencies);

    @Test
    void asksOnceWhetherANameIsADependency() throws Exception {
        when(dependencies.resolveDependency(any(), eq(false)))
                .thenThrow(new DependencyNotFoundException("No such dependency", null, null, null));

        assertNull(context.findVar(ISyntaxConstants.THIS_NAMESPACE, "Math", true));
        assertNull(context.findVar(ISyntaxConstants.THIS_NAMESPACE, "Math", true));
        assertNull(context.findType("Math.PI"));
        assertNull(context.findType("Integer.MAX_VALUE"));

        // A project and a module are looked for, for each of the two names
        verify(dependencies, times(4)).resolveDependency(any(), eq(false));
    }

    /** A name that failed to resolve is not remembered as no dependency. */
    @Test
    void asksAgainAboutANameOfTwoDependencies() throws Exception {
        when(dependencies.resolveDependency(any(), eq(false)))
                .thenThrow(new AmbiguousDependencyException("Two dependencies", null, null, null));

        assertThrows(RuntimeException.class, () -> context.findVar(ISyntaxConstants.THIS_NAMESPACE, "Rates", true));
        assertThrows(RuntimeException.class, () -> context.findVar(ISyntaxConstants.THIS_NAMESPACE, "Rates", true));

        verify(dependencies, times(2)).resolveDependency(any(), eq(false));
    }
}
