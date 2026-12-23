package org.openl.studio.projects.service.project.compile;

import java.util.concurrent.Executor;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import org.openl.rules.ui.WebStudio;
import org.openl.rules.workspace.ProjectId;

/**
 * Starts a module's compilation away from the request that asked for it.
 *
 * <p>Opening a module compiles it, which on a large project takes minutes. The caller is answered as soon as the
 * work is handed over and follows the compilation on the project's status channel, instead of holding a request
 * open for the whole of it.
 *
 * <p>The work arrives as a task rather than as a module to open, because the client-scoped collaborators it needs
 * can only be resolved by the request thread.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModuleCompilationLauncher {

    @Qualifier("moduleCompileExecutor")
    private final Executor moduleCompileExecutor;

    /**
     * Runs the given work on a background thread, in the turn of the project.
     *
     * <p>The threads are shared by all users, so the work takes one only when its turn has come. When all of them are
     * busy, the work waits for one, and another project of the client does not wait for it.
     *
     * <p>A failure is logged and goes no further. The caller has already been answered, and what the compilation
     * ended as is what the project's status channel reports.
     *
     * @param studio     session the module is opened in
     * @param project    project owning the module
     * @param moduleName module being opened, which names the work until it begins
     * @param open       opens the module, and with it compiles it
     */
    public void launch(WebStudio studio, ProjectId project, String moduleName, Runnable open) {
        studio.launchInTurn(project, moduleName, moduleCompileExecutor, () -> {
            try {
                open.run();
            } catch (RuntimeException | LinkageError e) {
                log.warn("Failed to compile module '{}'", moduleName, e);
            }
        });
    }

}
