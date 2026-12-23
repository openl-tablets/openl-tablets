package org.openl.studio.projects.lock;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.stereotype.Component;

import org.openl.rules.ui.WebStudio;

/**
 * Interceptor that takes the turn of the project for the current request before an {@link InProjectTurn} operation.
 * The operation gets the project as it is once the turn has come.
 *
 * @see InProjectTurn
 * @see ProjectTurnPostProcessor
 */
@Component
public class ProjectTurnInterceptor implements MethodInterceptor {

    /** The session of the caller, which holds one project open. */
    @Lookup
    protected WebStudio getWebStudio() {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    @Override
    public @Nullable Object invoke(@NonNull MethodInvocation invocation) throws Throwable {
        ProjectArgument.replace(invocation, getWebStudio().takeTurn(ProjectArgument.of(invocation)));
        return invocation.proceed();
    }
}
