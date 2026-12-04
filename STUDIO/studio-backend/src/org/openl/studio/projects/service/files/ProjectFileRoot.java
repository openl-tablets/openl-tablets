package org.openl.studio.projects.service.files;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.security.acls.domain.BasePermission;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.AProjectFolder;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.projects.model.files.FsNode;
import org.openl.studio.projects.service.ProjectIndex;
import org.openl.studio.projects.validator.ModifyRestrictedException;
import org.openl.studio.projects.validator.ProjectStateValidator;
import org.openl.util.StringUtils;

/**
 * {@link FileRoot} backed by a project's working copy.
 *
 * <p>Reads of the current state use the workspace copy; historical reads and the ancestor walk use
 * the design repository. Authorization and modifiability follow the workspace project's rules.
 *
 * <p>A modification reserves the project for editing with its per-branch lock, as table edits do.
 * An opened project stays locked until it is saved or closed. A closed project is committed
 * directly to the design repository: it is reserved before its state is resolved and the lock is
 * released as soon as the modification ends.
 *
 * <p>Every commit a modification makes to a closed project kept in folders is the current user's and
 * carries a message naming the modification, whoever changed the file before.
 *
 * <p>A modification of a closed project answers only once the project index publishes the commit, so
 * the next read of the project sees it.
 *
 * @author Yury Molchan
 */
@RequiredArgsConstructor
public class ProjectFileRoot implements FileRoot {

    @Getter
    private final RulesProject project;
    private final AclProjectsHelper aclProjectsHelper;
    private final ProjectStateValidator projectStateValidator;
    private final ProjectFileLookupService fileLookupService;
    /**
     * Resolved lazily: only a write needs the author, while the mount is built for reads too.
     */
    private final Supplier<UserInfo> author;
    private final DesignTimeRepository designTimeRepository;
    /**
     * The current state of the project, which the mount both reads and writes, so a file it writes is read
     * back by it. Built on first use.
     */
    private @Nullable AProject current;

    @Override
    public AProjectFolder readFolder(String version) {
        if (StringUtils.isBlank(version)) {
            return AProjectFolder.treeOf(current());
        }
        var historical = new AProject(project.getDesignRepository(), project.getDesignFolderName(), version);
        try {
            if (historical.getFileData() == null) {
                throw new NotFoundException("file.version.not.found.message");
            }
            return AProjectFolder.treeOf(historical);
        } catch (NotFoundException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new NotFoundException("file.version.not.found.message");
        }
    }

    @Override
    public AProjectFolder writeFolder() {
        return current();
    }

    /**
     * {@inheritDoc}
     *
     * <p>The project forgets its files, and so does a closed project written through another repository, which takes
     * its files from the project.
     */
    @Override
    public synchronized void forgetFiles() {
        project.refresh();
        if (current != null && current != project) {
            current.refresh();
        }
    }

    /**
     * The current state of the project, as it is read and written, built on first use.
     *
     * <p>An opened project is written to its working copy, and the user names the change when the project
     * is saved. A closed project is committed straight to the design repository, so each of its writes becomes a
     * commit of the current user, with a message naming the write. A closed project kept as an archive is written
     * through its archive: each write is a commit of the whole archive.
     */
    private synchronized AProject current() {
        if (current == null) {
            current = writtenAs();
        }
        return current;
    }

    private AProject writtenAs() {
        if (project.isOpened()) {
            return project;
        }
        var repository = project.getRepository();
        if (!project.isFolder()) {
            return new AuthoredProject(project,
                    new ArchivedProjectRepository(repository, project.getFolderPath(), author));
        }
        return repository instanceof BranchRepository design
                ? new AuthoredProject(project, new AuthoringRepository(design, author))
                : project;
    }

    @Override
    public void requireReadable() {
        if (!aclProjectsHelper.hasPermission(project, BasePermission.READ)) {
            throw new ForbiddenException("default.message");
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>A project whose state does not let it be changed now is refused with a {@link ModifyRestrictedException}
     * that says why, and one the user may not write to with a {@link ForbiddenException}.
     */
    @Override
    public void requireModifiable() {
        var restriction = projectStateValidator.modifyRestriction(project);
        if (restriction.isPresent()) {
            throw new ModifyRestrictedException(project, restriction.get());
        }
        if (!aclProjectsHelper.hasPermission(project, BasePermission.WRITE)) {
            throw new ForbiddenException("default.message");
        }
    }

    @Override
    public boolean isProject() {
        return true;
    }

    /**
     * Whether a change of the files reaches the design repository at once.
     *
     * <p>It does for a closed project and for a project edited in place. An opened project is changed in its working
     * copy, which reaches the design repository when the project is saved.
     */
    boolean writesThrough() {
        return !project.isOpened() || project.isInPlace();
    }

    /**
     * {@inheritDoc}
     *
     * <p>A project with no design repository has the path it has in the mount.
     */
    @Override
    public String repositoryPathOf(String path) {
        var folder = project.getDesignFolderName();
        return folder == null ? path : folder + "/" + path;
    }

    // The finally block releases the project lock, which is not an AutoCloseable resource.
    @SuppressWarnings("java:S2093")
    @Override
    public void writeBatch(String basePath, List<FileItem> items, ChangesetType changesetType, String comment) {
        // The save bypasses the artefact tree, whose mutations lock the project themselves.
        lockForEditing();
        try {
            // The mount is rooted at the project folder, so the base path and the item names are
            // translated into the paths of the project's backing repository — the working copy for an
            // open project. The staged changes are committed to the design repository on check-in.
            var projectPath = project.getFolderPath();
            List<FileItem> repoItems = items.stream()
                    .map(item -> new FileItem(inProject(projectPath, item.getData().getName()), item.getStream()))
                    .toList();
            var folderData = new FileData();
            folderData.setName(basePath.isEmpty() ? projectPath : projectPath + "/" + basePath);
            folderData.setComment(comment);
            // The direct commit of a closed project is attributed to the current user; the working
            // copy of an opened project ignores the author and stamps it on check-in instead.
            folderData.setAuthor(author.get());
            try {
                current().getRepository().save(folderData, repoItems, changesetType);
            } catch (IOException e) {
                // The cause says why the repository refused the commit, for a caller that logs the conflict.
                var conflict = new ConflictException("file.archive.upload.failed.message");
                conflict.initCause(e);
                throw conflict;
            }
            // The save bypasses the artefact tree, so drop its cached state.
            forgetFiles();
            awaitIndex();
        } finally {
            unlockIfClosed();
        }
    }

    private static FileData inProject(String projectPath, String name) {
        var data = new FileData();
        data.setName(projectPath + "/" + name);
        return data;
    }

    /**
     * Reserves the project for editing by the current user, as table edits do.
     *
     * <p>The lock is per branch. Without it, another user could stage changes for the same branch
     * in parallel.
     *
     * @throws ConflictException when the project is locked by another user
     */
    void lockForEditing() {
        try {
            project.tryLockOrThrow();
        } catch (ProjectException e) {
            throw new ConflictException("project.locked.message");
        }
    }

    /**
     * Reserves a closed project before its state is resolved for a modification.
     *
     * <p>A closed project is modified directly in the design repository, which other users change
     * in parallel, so it is reserved before the modified artefacts are resolved and stays reserved
     * until the modification ends. An opened project is modified in the user's own working copy
     * that nobody else writes to, so it is locked after validation instead — a rejected request
     * then leaves no lock behind.
     *
     * @throws ConflictException when the project is locked by another user
     */
    void lockIfClosed() {
        if (!project.isOpened()) {
            lockForEditing();
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>A closed project is committed directly to the design repository. An opened project keeps its
     * changes in its working copy until check-in, so there is nothing to wait for. Neither is there for
     * a repository without branches: it reports its commits as it makes them.
     */
    @Override
    public void awaitIndex() {
        if (!project.isOpened() && project.isSupportsBranches()
                && !ProjectIndex.awaitBranch(designTimeRepository, project.getDesignRepository(), project.getBranch())) {
            throw new ConflictException("project.indexing.incomplete.message");
        }
    }

    /**
     * Releases the edit lock when nothing is left for it to guard.
     *
     * <p>A modification of an opened project stays staged in the working copy until check-in, so
     * the lock is kept until the project is saved or closed. A closed project is committed
     * directly to the design repository, so the lock taken for the modification is released right
     * away. A lock held by another user is never touched.
     */
    void unlockIfClosed() {
        if (!project.isOpened() && project.isLockedByMe()) {
            project.unlock();
        }
    }

    @Override
    public List<FsNode> searchAncestors(String lookupPath) {
        // The project's artefact tree covers files inside it (working copy, flat projects included).
        // Outside the project the search spans the whole design repository, not just this project, so
        // resolve the design repository explicitly: getRepository() is the local working copy for an
        // open-for-editing project. A local-only project has no design repository (null), so the search
        // stays within the project. getRealPath() is the project's matching repository-internal path,
        // so the anchor lands in the same namespace the search walks.
        String real = FilePaths.trimSlashes(project.getRealPath());
        String anchor = FilePaths.join(real, lookupPath);
        try {
            return fileLookupService.lookup(project, project.getDesignRepository(), anchor, true);
        } catch (IOException e) {
            throw new ConflictException("file.read.failed.message");
        }
    }

    /**
     * A closed project written through another repository, over the files the project has already read.
     *
     * <p>The files keep the data they were read with, so the project is not read again. The project is known by
     * the data of the source, so permissions are asked about the same project.
     */
    private static final class AuthoredProject extends AProject {

        private final AProject source;

        AuthoredProject(AProject source, Repository repository) {
            super(repository, source.getFolderPath());
            this.source = source;
        }

        @Override
        public FileData getFileData() {
            return source.getFileData();
        }

        @Override
        protected Map<String, AProjectArtefact> createInternalArtefacts() {
            var artefacts = new HashMap<String, AProjectArtefact>();
            var start = getFolderPath().length() + 1;
            for (var artefact : source.getArtefacts()) {
                if (artefact instanceof AProjectFolder folder) {
                    // A folder held only in memory is listed anew, so its files are written the same way.
                    artefacts.put(folder.getName(),
                            new AProjectFolder(this, getRepository(), folder.getFolderPath(), null));
                } else {
                    var data = artefact.getFileData();
                    artefacts.put(data.getName().substring(start), new AProjectResource(this, getRepository(), data));
                }
            }
            return artefacts;
        }
    }
}
