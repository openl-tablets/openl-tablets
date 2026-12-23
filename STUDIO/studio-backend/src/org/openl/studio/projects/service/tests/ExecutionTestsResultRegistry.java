package org.openl.studio.projects.service.tests;

import java.util.concurrent.CompletableFuture;

import org.springframework.stereotype.Component;

import org.openl.rules.workspace.ProjectId;
import org.openl.studio.projects.service.AbstractExecutionResultRegistry;
import org.openl.studio.projects.service.ResultFormat;
import org.openl.studio.session.ClientSessionScope;

/**
 * Client-scoped registry for managing test execution tasks.
 * <p>
 * This registry holds at most one test execution task per user session.
 * When a new test run is started, any previously running task is automatically
 * cancelled to prevent resource exhaustion.
 * </p>
 */
@Component
@ClientSessionScope
public class ExecutionTestsResultRegistry extends AbstractExecutionResultRegistry<TestRun> {

    /**
     * Register a new task; cancels previous one if running.
     *
     * @param projectId the project identifier
     * @param task      the test execution future
     * @param format    how the project writes the results
     */
    public void setTask(ProjectId projectId, CompletableFuture<TestRun> task, ResultFormat format) {
        registerTask(projectId, task, format);
    }
}
