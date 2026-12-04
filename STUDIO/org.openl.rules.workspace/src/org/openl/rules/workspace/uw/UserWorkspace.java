package org.openl.rules.workspace.uw;

import java.io.IOException;
import java.util.Collection;
import java.util.Optional;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.LockEngine;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.WorkspaceUser;
import org.openl.rules.workspace.abstracts.ProjectsContainer;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.lw.LocalWorkspace;

public interface UserWorkspace extends ProjectsContainer {
    void activate();

    void addWorkspaceListener(UserWorkspaceListener listener);

    DesignTimeRepository getDesignTimeRepository();

    LocalWorkspace getLocalWorkspace();

    void refresh();

    void syncProjects();

    String getActualName(AProject project) throws ProjectException, IOException;

    void release();

    void removeWorkspaceListener(UserWorkspaceListener listener);

    Optional<RulesProject> getProjectByPath(String repositoryId, String realPath);

    /**
     * The project the given id names, when the workspace holds it.
     *
     * @param id            the id the project is addressed by
     * @param refreshBefore whether the projects are to be listed again first; they are when nothing listed them yet
     * @see org.openl.rules.workspace.ProjectIds
     */
    Optional<RulesProject> getProjectById(ProjectId id, boolean refreshBefore);

    WorkspaceUser getUser();

    /**
     * Returns a project by its name.
     *
     * @param name project name
     * @return project by name
     * @throws ProjectException if the workspace does not hold a project with given name
     */
    RulesProject getProject(String repositoryId, String name) throws ProjectException;

    RulesProject getProject(String repositoryId, String name, boolean refreshBefore) throws ProjectException;

    /**
     * Switches a project to an indexed branch entry and persists the user's selection.
     *
     * <p>A refresh of the workspace takes the branch of a closed project from the persisted selection, so the switch
     * holds even when another request refreshed the workspace and replaced the project in the meantime.
     */
    void setProjectBranch(RulesProject project, String branch) throws ProjectException;

    @Override
    Collection<RulesProject> getProjects();

    Collection<RulesProject> getProjects(boolean refreshBefore);

    /**
     * Returns all projects in the workspace whose business name matches the given name (case-insensitive). Since project
     * names are unique only within a single design repository, multiple projects with the same business name may exist
     * across repositories and are all returned.
     *
     * @param name           project business name to match (case-insensitive)
     * @param refreshBefore  if {@code true}, the workspace is refreshed before the lookup; if {@code false}, the cached
     *                       state is used (a refresh still happens when one was previously scheduled)
     * @return matching projects, sorted by business name, repository id, then real path; empty if none found
     */
    Collection<RulesProject> getProjectsByName(String name, boolean refreshBefore);

    LockEngine getProjectsLockEngine();

    boolean isOpenedOtherProject(AProject project);

    @Override
    Collection<RulesProject> getProjects(String repositoryId);
}
