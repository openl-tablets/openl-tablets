package org.openl.security.acl.repository;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.security.acls.domain.BasePermission;

import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.BranchTreeRevision;
import org.openl.rules.repository.api.ConflictResolveData;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.MergeOutcome;
import org.openl.rules.repository.api.MergeScope;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.repository.api.RevisionChanges;
import org.openl.rules.repository.api.UnmergedChanges;
import org.openl.rules.repository.api.UserInfo;

public class SecureBranchRepository extends SecureRepository implements BranchRepository {
    private final BranchRepository branchRepository;

    public SecureBranchRepository(BranchRepository repository, SimpleRepositoryAclService simpleRepositoryAclService) {
        super(repository, simpleRepositoryAclService);
        this.branchRepository = Objects.requireNonNull(repository, "repository cannot be null");
    }

    @Override
    public boolean isMergedInto(String from, String to) throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.READ))) {
            return branchRepository.isMergedInto(from, to);
        }
        throw new AccessDeniedException("There is no permission for the action.");
    }

    @Override
    public MergeScope getMergeScope(String from, String to) throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.READ))) {
            return branchRepository.getMergeScope(from, to);
        }
        throw new AccessDeniedException("There is no permission for the action.");
    }

    @Override
    public UnmergedChanges getUnmergedChanges(String branch) throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.READ))) {
            return branchRepository.getUnmergedChanges(branch);
        }
        throw new AccessDeniedException("There is no permission for the action.");
    }

    /**
     * Tells the changes under a folder to a user who may read the folder, as its history is told. The folder is
     * named by its path from the root of the repository, which is the path its permissions are kept under.
     */
    @Override
    public RevisionChanges listChanges(String path, @Nullable String from, String to) throws IOException {
        requireRead(path);
        return branchRepository.listChanges(path, from, to);
    }

    @Override
    public List<FileData> listNewRevisions(String path,
                                           Collection<String> known,
                                           String revision) throws IOException {
        requireRead(path);
        return branchRepository.listNewRevisions(path, known, revision);
    }

    @Override
    public @Nullable FileData findCommonRevision(String path, String first, String second) throws IOException {
        requireRead(path);
        return branchRepository.findCommonRevision(path, first, second);
    }

    @Override
    public Set<String> findConflicts(String path, String first, String second) throws IOException {
        requireRead(path);
        return branchRepository.findConflicts(path, first, second);
    }

    /**
     * Lets on only a user who may read the folder.
     *
     * @throws AccessDeniedException when the user may not read the folder
     */
    private void requireRead(String path) throws AccessDeniedException {
        if (!simpleRepositoryAclService.isGranted(getId(), path, List.of(BasePermission.READ))) {
            throw new AccessDeniedException(
                    "There is no permission for reading '%s' from '%s' repository.".formatted(path, getName()));
        }
    }

    @Override
    public String getBranch() {
        return branchRepository.getBranch();
    }

    @Override
    public boolean isBranchProtected(String branch) {
        return branchRepository.isBranchProtected(branch);
    }

    @Override
    public @Nullable String createRepositoryBranch(String branch, @Nullable String startPoint) throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.WRITE))) {
            return branchRepository.createRepositoryBranch(branch, startPoint);
        }
        throw new AccessDeniedException("There is no permission for creating a branch.");
    }

    @Override
    public void deleteRepositoryBranch(String branch) throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.WRITE))) {
            branchRepository.deleteRepositoryBranch(branch);
        } else {
            throw new AccessDeniedException("There is no permission for deleting a branch.");
        }
    }

    @Override
    public void deleteRepositoryBranch(String branch, String tip) throws IOException {
        if (!simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.WRITE))) {
            throw new AccessDeniedException("There is no permission for deleting a branch.");
        }
        branchRepository.deleteRepositoryBranch(branch, tip);
    }

    @Override
    public List<String> listBranches() throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.READ))) {
            return branchRepository.listBranches();
        }
        return List.of();
    }

    @Override
    public Map<String, BranchStatus> getBranchStatuses(Collection<String> branches) throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.READ))) {
            return branchRepository.getBranchStatuses(branches);
        }
        return Map.of();
    }

    @Override
    public Map<String, BranchTreeRevision> getBranchTreeRevisions(Collection<String> branches,
                                                                  String path) throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.READ))) {
            return branchRepository.getBranchTreeRevisions(branches, path);
        }
        return Map.of();
    }

    @Override
    public Map<String, Set<String>> getPresentPaths(Collection<String> commits,
                                                    Collection<String> paths) throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.READ))) {
            return branchRepository.getPresentPaths(commits, paths);
        }
        return Map.of();
    }

    @Override
    public @NonNull Map<@NonNull String, @NonNull String> getForkPoints(@NonNull Collection<@NonNull String> commits,
                                                                        @NonNull String other) throws IOException {
        if (simpleRepositoryAclService.isGranted(getId(), null, List.of(BasePermission.READ))) {
            return branchRepository.getForkPoints(commits, other);
        }
        return Map.of();
    }

    @Override
    public BranchRepository forBranch(String branch) throws IOException {
        return (BranchRepository) SecuredRepositoryFactory
                .wrapToSecureRepo(branchRepository.forBranch(branch), simpleRepositoryAclService);
    }

    @Override
    public boolean isValidBranchName(String branch) {
        return branchRepository.isValidBranchName(branch);
    }

    @Override
    public boolean branchExists(String branch) throws IOException {
        return branchRepository.branchExists(branch);
    }

    @Override
    public MergeOutcome merge(String branchFrom,
                              UserInfo author,
                              ConflictResolveData conflictResolveData) throws IOException {
        if (conflictResolveData != null) {
            for (FileItem fileItem : conflictResolveData.getResolvedFiles()) {
                // A conflict names its files by the path they hold in the repository itself, which is the path
                // the permissions are kept under.
                if (!simpleRepositoryAclService
                        .isGranted(getId(), fileItem.getData().getName(), List.of(BasePermission.WRITE))) {
                    throw new AccessDeniedException("There is no permission for merging changes to a branch.");
                }
            }
        }
        return branchRepository.merge(branchFrom, author, conflictResolveData);
    }

    @Override
    public String getBaseBranch() {
        return branchRepository.getBaseBranch();
    }

    @Override
    public List<FileData> listHistory(String name,
                                      String globalFilter,
                                      boolean techRevs,
                                      Pageable pageable) throws IOException {
        checkReadPermission(name);
        return branchRepository.listHistory(name, globalFilter, techRevs, pageable);
    }
}
