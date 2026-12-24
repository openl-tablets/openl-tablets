package org.openl.security.acl.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.AccessDeniedException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.acls.domain.BasePermission;

import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.BranchTreeRevision;
import org.openl.rules.repository.api.ConflictResolveData;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.MergeScope;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.repository.api.RevisionChanges;
import org.openl.rules.repository.api.UnmergedChanges;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.workspace.dtr.impl.MappedRepository;

class SecureBranchRepositoryTest {

    private static final String REPOSITORY_ID = "design";

    private BranchRepository delegate;
    private SimpleRepositoryAclService aclService;
    private SecureBranchRepository repository;

    @BeforeEach
    void setUp() {
        delegate = mock(BranchRepository.class);
        aclService = mock(SimpleRepositoryAclService.class);
        when(delegate.getId()).thenReturn(REPOSITORY_ID);
        repository = new SecureBranchRepository(delegate, aclService);
    }

    @Test
    void listsRepositoryBranchesWithReadPermission() throws Exception {
        var branches = List.of("main", "feature");
        when(aclService.isGranted(REPOSITORY_ID, null, List.of(BasePermission.READ))).thenReturn(true);
        when(delegate.listBranches()).thenReturn(branches);

        assertEquals(branches, repository.listBranches());
        verify(delegate).listBranches();
    }

    @Test
    void tellsTheScopeOfAMergeWithRepositoryReadPermission() throws Exception {
        var scope = new MergeScope(List.of(), Set.of(), Set.of());
        when(aclService.isGranted(REPOSITORY_ID, null, List.of(BasePermission.READ))).thenReturn(true);
        when(delegate.getMergeScope("feature", "main")).thenReturn(scope);

        assertSame(scope, repository.getMergeScope("feature", "main"));
    }

    @Test
    void refusesTheScopeOfAMergeWithoutRepositoryReadPermission() throws Exception {
        assertThrows(AccessDeniedException.class, () -> repository.getMergeScope("feature", "main"));
        verify(delegate, never()).getMergeScope("feature", "main");
    }

    @Test
    void tellsTheUnmergedChangesWithRepositoryReadPermissionOnly() throws Exception {
        var unmerged = new UnmergedChanges("tip", Set.of());
        when(delegate.getUnmergedChanges("feature")).thenReturn(unmerged);

        assertThrows(AccessDeniedException.class, () -> repository.getUnmergedChanges("feature"));

        when(aclService.isGranted(REPOSITORY_ID, null, List.of(BasePermission.READ))).thenReturn(true);
        assertSame(unmerged, repository.getUnmergedChanges("feature"));
    }

    @Test
    void deletesABranchByItsCommitWithRepositoryWritePermissionOnly() throws Exception {
        assertThrows(AccessDeniedException.class, () -> repository.deleteRepositoryBranch("feature", "tip"));
        verify(delegate, never()).deleteRepositoryBranch("feature", "tip");

        when(aclService.isGranted(REPOSITORY_ID, null, List.of(BasePermission.WRITE))).thenReturn(true);
        repository.deleteRepositoryBranch("feature", "tip");
        verify(delegate).deleteRepositoryBranch("feature", "tip");
    }

    @Test
    void tellsTheChangesUnderAFolderTheUserMayRead() throws Exception {
        var changes = new RevisionChanges(new FileData(), new FileData(), List.of());
        when(aclService.isGranted(REPOSITORY_ID, "DESIGN/rules/Project", List.of(BasePermission.READ)))
                .thenReturn(true);
        when(delegate.listChanges("DESIGN/rules/Project", null, "after")).thenReturn(changes);

        assertSame(changes, repository.listChanges("DESIGN/rules/Project", null, "after"));
    }

    @Test
    void refusesTheChangesUnderAFolderTheUserMayNotRead() throws Exception {
        assertThrows(AccessDeniedException.class, () -> repository.listChanges("DESIGN/rules/Project", null, "after"));
        verify(delegate, never()).listChanges("DESIGN/rules/Project", null, "after");
    }

    @Test
    void tellsTheNewRevisionsOnlyOfAFolderTheUserMayRead() throws Exception {
        var revisions = List.of(new FileData());
        when(delegate.listNewRevisions("DESIGN/rules/Project", List.of("known"), "tip")).thenReturn(revisions);

        assertThrows(AccessDeniedException.class,
                () -> repository.listNewRevisions("DESIGN/rules/Project", List.of("known"), "tip"));

        when(aclService.isGranted(REPOSITORY_ID, "DESIGN/rules/Project", List.of(BasePermission.READ)))
                .thenReturn(true);
        assertSame(revisions, repository.listNewRevisions("DESIGN/rules/Project", List.of("known"), "tip"));
    }

    @Test
    void tellsTheConflictsUnderAFolderTheUserMayRead() throws Exception {
        when(aclService.isGranted(REPOSITORY_ID, "DESIGN/rules/Project", List.of(BasePermission.READ)))
                .thenReturn(true);
        when(delegate.findConflicts("DESIGN/rules/Project", "ours", "theirs"))
                .thenReturn(Set.of("DESIGN/rules/Project/Rules.xlsx"));

        assertEquals(Set.of("DESIGN/rules/Project/Rules.xlsx"),
                repository.findConflicts("DESIGN/rules/Project", "ours", "theirs"));
    }

    @Test
    void refusesTheConflictsUnderAFolderTheUserMayNotRead() throws Exception {
        assertThrows(AccessDeniedException.class,
                () -> repository.findConflicts("DESIGN/rules/Project", "ours", "theirs"));
        verify(delegate, never()).findConflicts("DESIGN/rules/Project", "ours", "theirs");
    }

    @Test
    void hidesRepositoryBranchesWithoutReadPermission() throws Exception {
        assertEquals(List.of(), repository.listBranches());
        verify(delegate, never()).listBranches();
    }

    @Test
    void readsTreeRevisionsWithRepositoryReadPermission() throws Exception {
        var branches = List.of("main");
        var revisions = Map.of("main", new BranchTreeRevision("commit", "tree"));
        when(aclService.isGranted(REPOSITORY_ID, null, List.of(BasePermission.READ))).thenReturn(true);
        when(delegate.getBranchTreeRevisions(branches, "")).thenReturn(revisions);

        assertEquals(revisions, repository.getBranchTreeRevisions(branches, ""));
    }

    @Test
    void tellsThePresentPathsOnlyWithRepositoryReadPermission() throws Exception {
        var revisions = List.of("main");
        var paths = List.of("DESIGN/rules/Project");
        var present = Map.of("main", Set.of("DESIGN/rules/Project"));
        when(delegate.getPresentPaths(revisions, paths)).thenReturn(present);

        assertEquals(Map.of(), repository.getPresentPaths(revisions, paths));
        verify(delegate, never()).getPresentPaths(revisions, paths);

        when(aclService.isGranted(REPOSITORY_ID, null, List.of(BasePermission.READ))).thenReturn(true);
        assertEquals(present, repository.getPresentPaths(revisions, paths));
    }

    @Test
    void tellsTheForkPointsOnlyWithRepositoryReadPermission() throws Exception {
        var tips = List.of("tip");
        when(delegate.getForkPoints(tips, "base")).thenReturn(Map.of("tip", "fork"));

        assertEquals(Map.of(), repository.getForkPoints(tips, "base"));
        verify(delegate, never()).getForkPoints(tips, "base");

        when(aclService.isGranted(REPOSITORY_ID, null, List.of(BasePermission.READ))).thenReturn(true);
        assertEquals(Map.of("tip", "fork"), repository.getForkPoints(tips, "base"));
    }

    @Test
    void createsAndDeletesRepositoryBranchesWithWritePermission() throws Exception {
        when(aclService.isGranted(REPOSITORY_ID, null, List.of(BasePermission.WRITE))).thenReturn(true);

        repository.createRepositoryBranch("feature", "main");
        repository.deleteRepositoryBranch("feature");

        verify(delegate).createRepositoryBranch("feature", "main");
        verify(delegate).deleteRepositoryBranch("feature");
    }

    @Test
    void rejectsRepositoryBranchChangesWithoutWritePermission() throws Exception {
        assertThrows(AccessDeniedException.class, () -> repository.createRepositoryBranch("feature", "main"));
        assertThrows(AccessDeniedException.class, () -> repository.deleteRepositoryBranch("feature"));
        verify(delegate, never()).createRepositoryBranch("feature", "main");
        verify(delegate, never()).deleteRepositoryBranch("feature");
    }

    @Test
    void keepsBranchViewsSecured() throws Exception {
        var target = mock(BranchRepository.class);
        when(target.getId()).thenReturn(REPOSITORY_ID);
        when(delegate.forBranch("feature")).thenReturn(target);

        var branchView = repository.forBranch("feature");

        assertInstanceOf(SecureBranchRepository.class, branchView);
        assertSame(target, ((SecureRepository) branchView).getOriginal());
        assertThrows(AccessDeniedException.class, () -> branchView.read("Project/rules.xml"));
        verify(target, never()).read("Project/rules.xml");
    }

    @Test
    void keepsMappedBranchViewsMappedAndSecured() throws Exception {
        var mapped = mock(MappedRepository.class);
        var target = mock(MappedRepository.class);
        when(mapped.getId()).thenReturn(REPOSITORY_ID);
        when(mapped.forBranch("feature")).thenReturn(target);
        var mappedRepository = new SecureMappedRepository(mapped, aclService);

        var branchView = mappedRepository.forBranch("feature");

        assertInstanceOf(SecureMappedRepository.class, branchView);
        assertSame(target, ((SecureRepository) branchView).getOriginal());
    }

    @Test
    void delegatesMergeWithoutConflictResolutions() throws Exception {
        var author = mock(UserInfo.class);

        repository.merge("feature", author, null);

        verify(delegate).merge("feature", author, null);
    }

    @Test
    void mergesConflictResolutionsWithWritePermission() throws Exception {
        var author = mock(UserInfo.class);
        var conflictData = new ConflictResolveData(
                "revision",
                List.of(new FileItem("Project/rules.xml", null)),
                "Resolve conflict");
        when(aclService.isGranted(REPOSITORY_ID,
                "Project/rules.xml",
                List.of(BasePermission.WRITE))).thenReturn(true);

        repository.merge("feature", author, conflictData);

        verify(delegate).merge("feature", author, conflictData);
    }

    @Test
    void rejectsConflictResolutionsWithoutWritePermission() throws Exception {
        var author = mock(UserInfo.class);
        var conflictData = new ConflictResolveData(
                "revision",
                List.of(new FileItem("Project/rules.xml", null)),
                "Resolve conflict");

        assertThrows(AccessDeniedException.class, () -> repository.merge("feature", author, conflictData));
        verify(delegate, never()).merge("feature", author, conflictData);
    }

    @Test
    void tellsBranchStatusesWithRepositoryReadPermission() throws Exception {
        var statuses = Map.of("feature", mock(BranchStatus.class));
        when(aclService.isGranted(REPOSITORY_ID, null, List.of(BasePermission.READ))).thenReturn(true);
        when(delegate.getBranchStatuses(List.of("feature"))).thenReturn(statuses);

        assertEquals(statuses, repository.getBranchStatuses(List.of("feature")));
    }

    @Test
    void tellsNoBranchStatusesWithoutRepositoryReadPermission() throws Exception {
        assertEquals(Map.of(), repository.getBranchStatuses(List.of("feature")));

        verify(delegate, never()).getBranchStatuses(any());
    }

    @Test
    void searchesTheHistoryOfAReadableFolder() throws Exception {
        var history = List.of(new FileData());
        var page = Pageable.unpaged();
        when(aclService.isGranted(REPOSITORY_ID, "Project", List.of(BasePermission.READ))).thenReturn(true);
        when(delegate.listHistory("Project", "fix", false, page)).thenReturn(history);

        assertEquals(history, repository.listHistory("Project", "fix", false, page));
    }

    @Test
    void refusesToSearchTheHistoryOfAFolderWithoutReadPermission() throws Exception {
        var page = Pageable.unpaged();

        assertThrows(AccessDeniedException.class, () -> repository.listHistory("Project", "fix", false, page));

        verify(delegate, never()).listHistory(any(), any(), anyBoolean(), any());
    }
}
