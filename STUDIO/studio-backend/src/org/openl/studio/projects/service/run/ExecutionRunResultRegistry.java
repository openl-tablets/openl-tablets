package org.openl.studio.projects.service.run;

import java.util.concurrent.CompletableFuture;

import org.springframework.stereotype.Component;

import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.workspace.ProjectId;
import org.openl.studio.projects.service.AbstractExecutionResultRegistry;
import org.openl.studio.projects.service.ResultFormat;
import org.openl.studio.session.ClientSessionScope;

/**
 * Client-scoped registry for managing run execution tasks.
 * <p>
 * This registry holds at most one run execution task per user session.
 * When a new run is started, any previously running task is automatically
 * cancelled to prevent resource exhaustion.
 * </p>
 */
@Component
@ClientSessionScope
public class ExecutionRunResultRegistry extends AbstractExecutionResultRegistry<TestUnitsResults> {

    /**
     * Register a new run task; cancels previous one if running.
     *
     * @param projectId the project identifier
     * @param task      the run execution future
     * @param format    how the project writes the results
     */
    public void setTask(ProjectId projectId, CompletableFuture<TestUnitsResults> task, ResultFormat format) {
        registerTask(projectId, task, format);
    }
}
