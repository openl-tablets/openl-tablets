package org.openl.rules.workspace.dtr;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import org.openl.rules.common.CommonVersion;
import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.StaleIds;
import org.openl.rules.workspace.abstracts.ProjectsContainer;

/**
 * Design Time Repository.
 * <p/>
 * Version Storage for development phase.
 * <p/>
 * Rules and Deployment projects are treated separately.
 *
 * @author Aleh Bykhavets
 */
public interface DesignTimeRepository extends ProjectsContainer {

    /**
     * Returns <code>true</code> if there is a project with given name.
     *
     * @param name name of a project whose presence in the container is to be tested
     * @return if there is a project with given name
     */
    boolean hasProject(String repositoryId, String name);

    /**
     * Returns a project by its name.
     *
     * @param name project name
     * @return project by name
     * @throws ProjectException if the repository does not hold a project with given name
     */
    AProject getProject(String repositoryId, String name) throws ProjectException;

    /**
     * Returns whether a logical project exists, including entries hidden from the current security view.
     *
     * <p>This method is intended for name-collision checks. Callers must report only a generic conflict and must not
     * expose the hidden branch or path.
     */
    default boolean hasProjectInAnyBranch(String repositoryId, String name) {
        return hasProject(repositoryId, name);
    }

    /**
     * Gets particular version of a rules project.
     *
     * @param name    name of rules project
     * @param version exact version of project
     * @return specified version of rules project
     * @deprecated This method is used for backward compatibility with old version of deploy configs. Use
     * getProjectByPath() instead.
     */
    @Deprecated(since = "5.24.0")
    AProject getProject(String repositoryId, String name, CommonVersion version);

    AProject getProjectByPath(String repositoryId, String branch, String path, String version) throws IOException;

    /**
     * Returns the project the given id names, as the home branch of the project shows it.
     *
     * @see org.openl.rules.workspace.ProjectIds
     */
    Optional<AProject> getProjectById(ProjectId id);

    /**
     * What became of the project an id named, for an id no project has.
     *
     * <p>A project whose folder moved outside OpenL Studio is known by the id of its new folder, and a deleted project
     * is known as deleted, while the server runs.
     *
     * @param id the id a request names a project by
     * @return the change, or nothing when no change of the id is known
     * @see org.openl.rules.workspace.StaleProjectIds
     */
    Optional<StaleIds.Change<ProjectId>> getProjectIdChange(ProjectId id);

    /**
     * Returns the project entry verified in the requested branch.
     *
     * @throws ProjectException when the project does not exist in that branch
     */
    default AProject getProject(String repositoryId, String name, String branch) throws ProjectException {
        return getBranchedProject(repositoryId, name)
                .flatMap(project -> project.entry(branch))
                .map(BranchedProject.BranchEntry::project)
                .orElseThrow(() -> new ProjectException(
                        "Project ''{0}'' is not found in branch ''{1}''.", null, name, branch));
    }

    /**
     * Returns the logical project with every branch entry visible through this repository view.
     *
     * <p>A repository without branches returns an empty value.
     */
    default Optional<BranchedProject> getBranchedProject(String repositoryId, String name) {
        return Optional.empty();
    }

    /**
     * Returns every project of every repository together with the branches that hold it.
     *
     * <p>Answers what {@link #getProjects()} answers, and pairs each project with the resolution its home
     * branch was chosen from. A caller that needs both reads them at once instead of resolving every project
     * a second time, which on a secured view means asking the permissions of every branch again.
     */
    default Collection<DesignProject> getDesignProjects() {
        return getProjects().stream()
                .map(project -> new DesignProject(project,
                        getBranchedProject(project.getRepository().getId(), project.getName()).orElse(null)))
                .toList();
    }

    /**
     * Whether the branch may be the only one holding the project, so deleting that branch would delete it.
     *
     * <p>A project the index does not know yet answers {@code true}: nothing proves another branch holds it, and
     * the caller is about to remove content. The answer describes the repository, not what the caller may see,
     * so it counts every branch holding the project.
     */
    default boolean isLastProjectBranch(String repositoryId, String name, String branch) {
        return getBranchedProject(repositoryId, name)
                .map(project -> project.heldOnlyBy(branch))
                .orElse(true);
    }

    /**
     * Whether the given branch holds the project.
     *
     * <p>The answer is membership in the repository, not the branch a workspace shows the project on: a project
     * is shown on one branch at a time while its content may live in several.
     *
     * <p>A project the index does not know yet answers {@code false}. Until the first snapshot is published every
     * project is served on the same fallback branch, so callers comparing against that branch never ask.
     */
    default boolean containsProject(String repositoryId, String name, String branch) {
        return getBranchedProject(repositoryId, name)
                .map(project -> project.entry(branch).isPresent())
                .orElse(false);
    }

    /**
     * Returns the projects that no branch other than the given one holds, so deleting that branch deletes them.
     *
     * <p>Deleting a branch is a repository-wide operation: it removes every such project, not only the one the
     * caller addressed. The answer describes the repository, not what the caller may see.
     */
    default List<AProject> getProjectsHeldOnlyBy(String repositoryId, String branch) {
        return List.of();
    }

    /**
     * Returns every project the given branch holds.
     *
     * <p>A merge changes whole branches, so telling what it changes means telling which project each changed file
     * belongs to. The answer describes the repository, not what the caller may see: the caller decides what of it
     * to show.
     */
    default List<AProject> getBranchProjects(String repositoryId, String branch) {
        return List.of();
    }

    /**
     * Returns every project of the repository, once for each branch that holds it.
     *
     * <p>The answer describes the repository, not what the caller may see.
     *
     * <p>The listing is not complete while the repository is not listed whole: while its index is still built, after
     * a branch failed to be read, or when the repository cannot be read. It then lists the projects known so far.
     */
    default RepositoryProjects getProjectsInAllBranches(String repositoryId) {
        return RepositoryProjects.UNKNOWN;
    }

    /**
     * Returns the current background-index health for a branch-capable repository.
     */
    default Optional<BranchedProjectIndexService.IndexHealth> getProjectIndexHealth(String repositoryId) {
        return Optional.empty();
    }

    void refresh();

    /**
     * Refreshes one branch and completes after its new project membership is published.
     *
     * <p>Repositories without branches use their normal synchronous refresh.
     */
    default CompletionStage<Void> refreshBranch(String repositoryId, String branch) {
        refresh();
        return CompletableFuture.completedFuture(null);
    }

    /**
     * Refreshes one repository and completes after its branch-wide project membership is published.
     *
     * <p>Repositories without branches use their normal synchronous refresh.
     */
    default CompletionStage<Void> refreshRepository(String repositoryId) {
        refresh();
        return CompletableFuture.completedFuture(null);
    }

    void addListener(DesignTimeRepositoryListener listener);

    void removeListener(DesignTimeRepositoryListener listener);

    Repository getRepository(String id);

    List<Repository> getRepositories();

    String getRulesLocation();
}
