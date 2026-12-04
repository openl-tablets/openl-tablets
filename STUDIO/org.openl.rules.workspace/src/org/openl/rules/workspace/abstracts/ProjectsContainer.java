package org.openl.rules.workspace.abstracts;

import java.util.Collection;

import org.openl.rules.project.abstraction.AProject;

/**
 * An interfaces to be implemented by containers of special types of {@link AProject}s;
 *
 * @author Aleh Bykhavets
 */
public interface ProjectsContainer {

    /**
     * Returns collection of projects in the container. The order of the projects returned depends on the specific
     * container. Never returns <code>null</code>.
     *
     * @return all projects in the container.
     */
    // Sub-interfaces narrow the type of the projects, as UserWorkspace does to RulesProject.
    @SuppressWarnings("java:S1452")
    Collection<? extends AProject> getProjects();

    // Sub-interfaces narrow the type of the projects, as UserWorkspace does to RulesProject.
    @SuppressWarnings("java:S1452")
    Collection<? extends AProject> getProjects(String repositoryId);
}
