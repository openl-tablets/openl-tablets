package org.openl.studio.projects.lock;

import java.util.stream.IntStream;

import lombok.experimental.UtilityClass;
import org.aopalliance.intercept.MethodInvocation;

import org.openl.rules.project.abstraction.RulesProject;

/** Finds the project an intercepted operation is called about. */
@UtilityClass
class ProjectArgument {

    /**
     * The {@link RulesProject} argument of the call.
     *
     * @throws IllegalStateException when the operation names no project
     */
    static RulesProject of(MethodInvocation invocation) {
        return (RulesProject) invocation.getArguments()[indexIn(invocation)];
    }

    /** Has the operation work with the project as it was read again. */
    static void replace(MethodInvocation invocation, RulesProject project) {
        invocation.getArguments()[indexIn(invocation)] = project;
    }

    private static int indexIn(MethodInvocation invocation) {
        var arguments = invocation.getArguments();
        return IntStream.range(0, arguments.length)
                .filter(i -> arguments[i] instanceof RulesProject)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(invocation.getMethod() + " names no project to hold"));
    }
}
