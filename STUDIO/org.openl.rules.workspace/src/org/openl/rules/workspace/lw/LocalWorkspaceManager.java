package org.openl.rules.workspace.lw;

import java.nio.file.Path;

import org.openl.rules.project.abstraction.LockEngine;
import org.openl.rules.project.impl.local.LocalRepository;

public interface LocalWorkspaceManager {

    /**
     * The type of the locks of the projects of the design repositories.
     */
    String PROJECT_LOCKS = "projects";

    LocalWorkspace getWorkspace(String userId);

    /**
     * The repository over the workspace folder of a user, to work with the projects there while the user may not be
     * signed in.
     *
     * <p>No workspace is opened for it: a user who is not signed in gets none, and the workspace of a user who is
     * signed in is left as it is.
     *
     * @param userId       the user whose workspace folder is read
     * @param repositoryId the design repository whose projects the repository holds
     */
    LocalRepository getRepository(String userId, String repositoryId);

    /**
     * The root folder on disk holding the workspaces of all users, one subfolder per user.
     */
    Path getWorkspaceHome();

    /**
     * @param type projects type, used as a subfolder name. For example "rules" or "deployments"
     */
    LockEngine getLockEngine(String type);

    /**
     * Reconciles the metainfo registry of the user workspace with the disk state and recomputes
     * the local-changes state of the workspace projects. Called on user sign-in.
     *
     * <p>When the registry of the user is not loaded yet, it is loaded now; the load performs the
     * same reconciliation.
     */
    void refreshMetainfoRegistry(String userId);
}
