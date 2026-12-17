package org.openl.rules.workspace.uw.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.common.ProjectException;
import org.openl.rules.lock.LockInfo;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.LockEngine;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.impl.local.LocalRepository;
import org.openl.rules.project.impl.local.MetainfoRegistry;
import org.openl.rules.project.impl.local.ProjectMetainfo;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.workspace.ProjectIds;
import org.openl.rules.workspace.ProjectKey;
import org.openl.rules.workspace.WorkspaceUserImpl;
import org.openl.rules.workspace.dtr.BranchedProject;
import org.openl.rules.workspace.dtr.BranchedProject.BranchEntry;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.DesignTimeRepositoryListener;
import org.openl.rules.workspace.dtr.FolderMapper;
import org.openl.rules.workspace.dtr.OutsideDefaultBranch;
import org.openl.rules.workspace.dtr.impl.FileMappingData;
import org.openl.rules.workspace.lw.LocalProjects;
import org.openl.rules.workspace.lw.LocalWorkspace;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.rules.workspace.uw.UserWorkspaceListener;

/**
 * The workspace refresh keeps an opened copy linked when its repository is temporarily unavailable.
 * When the repository is removed from the configuration or the project is deleted, the copy is
 * silently closed regardless of local changes.
 *
 * @author Yury Molchan
 */
class UserWorkspaceRefreshTest {

    private static final String PROJECT = "P1";
    private static final String SECOND_PROJECT = "P2";
    private static final String DESIGN_PATH = "DESIGN/rules/" + PROJECT;

    @TempDir
    Path userDir;

    private MetainfoRegistry registry;
    private LocalRepository localRepository;
    private LocalWorkspace localWorkspace;
    private DesignTimeRepository designTimeRepository;
    private LockEngine projectsLockEngine;
    private UserWorkspaceImpl userWorkspace;

    @BeforeEach
    void init() {
        registry = MetainfoRegistry.open(userDir);
        localRepository = new LocalRepository(userDir, registry);
        localRepository.setId("design");
        localRepository.initialize();

        designTimeRepository = mock(DesignTimeRepository.class);
        // The refresh reads the projects and the branches that hold them together; the interface composes
        // that view from the two the tests stub.
        lenient().when(designTimeRepository.getDesignProjects()).thenCallRealMethod();
        lenient().when(designTimeRepository.getRulesLocation()).thenReturn("DESIGN/rules/");
        projectsLockEngine = mock(LockEngine.class);
        lenient().when(projectsLockEngine.getLockInfo(anyString(), any(), anyString()))
                .thenReturn(LockInfo.NO_LOCK);

        localWorkspace = mock(LocalWorkspace.class);
        lenient().when(localWorkspace.getLocation()).thenReturn(userDir.toFile());
        lenient().when(localWorkspace.getRepository(anyString())).thenReturn(localRepository);
        lenient().when(localWorkspace.getMetainfoRegistry()).thenReturn(registry);
        lenient().when(localWorkspace.snapshot()).thenAnswer(invocation -> workspaceSnapshot());

        userWorkspace = new UserWorkspaceImpl(new WorkspaceUserImpl("jdoe", id -> new UserInfo("jdoe")),
                localWorkspace,
                designTimeRepository,
                projectsLockEngine);
    }

    @Test
    void unavailableRepositoryKeepsTheLink() throws IOException {
        var designRepository = mockEmptyDesign();
        // The repository cannot answer: an outage or an invalid URL is not a deletion.
        when(designRepository.check(anyString())).thenThrow(new IOException("The repository is unreachable."));
        seedOpenedCopy("design", null, false);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        var project = projects.getFirst();
        assertFalse(project.isLocalOnly(), "The copy must stay linked to the unavailable repository.");
        assertTrue(project.isOpened());
        assertEquals("design", registry.get(PROJECT).repositoryId(), "The record must not be rewritten.");
        assertTrue(Files.exists(userDir.resolve(PROJECT)), "The unchanged copy must not be closed.");
    }

    @Test
    void unchangedCopyOfProjectDeletedUpstreamIsClosed() throws IOException {
        // The repository answers, and the project is gone: a genuine deletion, not an outage.
        mockEmptyDesign();
        seedOpenedCopy("design", null, false);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertTrue(projects.isEmpty(), "The unchanged copy of the deleted project must be closed.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The unchanged copy must be deleted.");
        assertNull(registry.get(PROJECT), "The record must be removed together with the copy.");
    }

    @Test
    void modifiedCopyOfProjectDeletedUpstreamIsClosed() throws IOException {
        // The deletion is equivalent to a revoked access: local changes do not keep the copy alive.
        mockEmptyDesign();
        seedOpenedCopy("design", null, true);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertTrue(projects.isEmpty(), "The modified copy of the deleted project must be closed.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The copied data must not outlive the project.");
        assertNull(registry.get(PROJECT), "The record must be removed together with the copy.");
    }

    @Test
    void modifiedCopyOfUnavailableRepositoryStaysOpened() throws IOException {
        var designRepository = mockEmptyDesign();
        when(designRepository.check(anyString())).thenThrow(new IOException("The repository is unreachable."));
        seedOpenedCopy("design", null, true);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        var project = projects.getFirst();
        assertTrue(project.isOpened(), "The copy must stay opened: an outage is not a deletion.");
        assertTrue(project.isModified());
        assertTrue(Files.exists(userDir.resolve(PROJECT)), "The local changes must not be deleted.");
    }

    @Test
    void unchangedCopyOfArchivedProjectIsClosed() throws IOException {
        var designRepository = mockEmptyDesign();
        // The repository keeps the archived project as a deletion marker instead of a missing path.
        var archived = new FileData();
        archived.setName(DESIGN_PATH);
        archived.setVersion("rev-2");
        archived.setDeleted(true);
        when(designRepository.check(DESIGN_PATH)).thenReturn(archived);
        seedOpenedCopy("design", null, false);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertTrue(projects.isEmpty(), "The unchanged copy of the archived project must be closed.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The unchanged copy must be deleted.");
    }

    @Test
    void unchangedCopyExistingOnlyInSecondaryBranchStaysVisible() {
        mockDesignWithProjectInBranch("feature");
        seedOpenedCopy("design", "feature", false);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        assertEquals("feature", projects.getFirst().getBranch());
        assertTrue(projects.getFirst().isOpened());
        assertTrue(Files.exists(userDir.resolve(PROJECT)));
        assertNotNull(registry.get(PROJECT));
    }

    @Test
    void modifiedCopyExistingOnlyInSecondaryBranchStaysVisible() throws IOException {
        mockDesignWithProjectInBranch("feature");
        seedOpenedCopy("design", "feature", true);
        LockInfo lockInfo = mock(LockInfo.class);
        when(lockInfo.isLocked()).thenReturn(true);
        when(lockInfo.getLockedBy()).thenReturn("jdoe");
        when(projectsLockEngine.getLockInfo("design", "feature", DESIGN_PATH)).thenReturn(lockInfo);
        var history = userDir.resolve(".history").resolve(PROJECT).resolve("module");
        Files.createDirectories(history);
        Files.writeString(history.resolve("edit"), "unsaved");

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        assertEquals("feature", projects.getFirst().getBranch());
        assertTrue(projects.getFirst().isModified());
        assertTrue(Files.exists(userDir.resolve(PROJECT)));
        assertTrue(Files.exists(userDir.resolve(".history").resolve(PROJECT)));
    }

    @Test
    void lockFailureDoesNotKeepOrphanCopy() throws IOException {
        mockEmptyDesign();
        seedOpenedCopy("design", null, true);
        when(projectsLockEngine.getLockInfo("design", null, DESIGN_PATH))
                .thenThrow(new IllegalStateException("The lock storage is unavailable."));

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertTrue(projects.isEmpty());
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The lock failure must not prevent cleanup.");
        assertNull(registry.get(PROJECT));
    }

    /**
     * The main-branch listing misses the project, but a secondary branch still holds it.
     */
    private void mockDesignWithProjectInBranch(String branch) {
        mockBranchedEmptyDesign();
        BranchRepository forBranch = mock(BranchRepository.class);
        lenient().when(forBranch.getId()).thenReturn("design");
        lenient().when(forBranch.getBranch()).thenReturn(branch);
        lenient().when(forBranch.getBaseBranch()).thenReturn("work");
        lenient().when(forBranch.supports())
                .thenReturn(new FeaturesBuilder(forBranch).setVersions(true).setBranches(true).build());
        var existing = new FileData();
        existing.setName(DESIGN_PATH);
        existing.setVersion("rev-1");
        var project = new AProject(forBranch, existing);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(project));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(branchedProject("work", Map.of(branch, project))));
    }

    @Test
    void unchangedCopyOfRemovedBranchMissingUpstreamIsClosed() throws IOException {
        var branched = mockBranchedEmptyDesign();
        when(branched.branchExists("dead")).thenReturn(false);
        seedOpenedCopy("design", "dead", false);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertTrue(projects.isEmpty(), "The unchanged copy of the removed branch must be closed.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The unchanged copy must be deleted.");
    }

    @Test
    void versionlessLinkedRecordMissingFromMainBranchIsClosed() throws IOException {
        // A record migrated from the legacy layout still has the repository path needed to identify
        // an orphan, even when it has no revision details.
        mockEmptyDesign();
        seedOpenedCopy("design", null, false, null);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertTrue(projects.isEmpty());
        assertNull(registry.get(PROJECT), "The versionless record must be removed.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The versionless copy must be deleted.");
    }

    private Repository mockEmptyDesign() throws IOException {
        Repository designRepository = mock(Repository.class);
        lenient().when(designRepository.getId()).thenReturn("design");
        lenient().when(designRepository.supports()).thenReturn(new FeaturesBuilder(designRepository).build());
        lenient().when(designRepository.check(anyString())).thenReturn(null);
        when(designTimeRepository.getRepository("design")).thenReturn(designRepository);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of());
        return designRepository;
    }

    private BranchRepository mockBranchedEmptyDesign() {
        BranchRepository branched = mock(BranchRepository.class);
        lenient().when(branched.getId()).thenReturn("design");
        lenient().when(branched.supports())
                .thenReturn(new FeaturesBuilder(branched).setVersions(true).setBranches(true).build());
        lenient().when(branched.getBranch()).thenReturn("work");
        when(designTimeRepository.getRepository("design")).thenReturn(branched);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of());
        return branched;
    }

    @Test
    void removedRepositoryEvictsAllLinkedCopies() throws IOException {
        when(designTimeRepository.getRepository("design")).thenReturn(null);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of());
        seedOpenedCopy("design", null, true);
        seedOpenedCopy(SECOND_PROJECT, "design", null, false, "rev-1");
        LockInfo lockInfo = mock(LockInfo.class);
        when(lockInfo.isLocked()).thenReturn(true);
        when(lockInfo.getLockedBy()).thenReturn("jdoe");
        when(projectsLockEngine.getLockInfo("design", null, DESIGN_PATH)).thenReturn(lockInfo);
        var history = userDir.resolve(".history").resolve(PROJECT).resolve("module");
        Files.createDirectories(history);
        Files.writeString(history.resolve("edit"), "unsaved");

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertTrue(projects.isEmpty(), "A removed repository must not leave linked copies in the workspace.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The modified copy must be deleted.");
        assertFalse(Files.exists(userDir.resolve(SECOND_PROJECT)), "The unchanged copy must be deleted.");
        assertFalse(Files.exists(userDir.resolve(".history").resolve(PROJECT)),
                "The local edit history must be deleted with the copy.");
        assertNull(registry.get(PROJECT), "The record must be removed together with the copy.");
        assertNull(registry.get(SECOND_PROJECT), "Every record linked to the repository must be removed.");
        verify(projectsLockEngine).unlock("design", null, DESIGN_PATH);
    }

    @Test
    void versionlessCopyOfRemovedRepositoryIsEvicted() {
        when(designTimeRepository.getRepository("design")).thenReturn(null);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of());
        seedOpenedCopy("design", null, false, null);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertTrue(projects.isEmpty(), "A removed repository must evict versionless linked copies too.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The versionless copy must be deleted.");
        assertNull(registry.get(PROJECT), "The versionless record must be removed.");
    }

    @Test
    void genuineLocalProjectStaysLocal() {
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of());
        seedOpenedCopy("local", null, false);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        assertTrue(projects.getFirst().isLocalOnly());
        assertEquals("local", registry.get(PROJECT).repositoryId());
    }

    @Test
    void closedBranchPreferenceSurvivesWorkspaceRecreation() throws IOException, ProjectException {
        var main = branchProjectRepository("main");
        var feature = branchProjectRepository("feature/rates");
        var mainData = new FileData();
        mainData.setName(DESIGN_PATH);
        mainData.setVersion("main-revision");
        var featureData = new FileData();
        featureData.setName(DESIGN_PATH);
        featureData.setVersion("feature-revision");
        when(feature.check(DESIGN_PATH)).thenReturn(featureData);
        var mainProject = new AProject(main, mainData);
        var featureProject = new AProject(feature, featureData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(
                        branchedProject("main", Map.of("main", mainProject, "feature/rates", featureProject))));

        var selected = userWorkspace.getProject("design", PROJECT);
        userWorkspace.setProjectBranch(selected, "feature/rates");
        assertEquals("feature/rates", selected.getBranch());

        var recreated = new UserWorkspaceImpl(
                new WorkspaceUserImpl("jdoe", id -> new UserInfo("jdoe")),
                localWorkspace,
                designTimeRepository,
                projectsLockEngine);

        assertEquals("feature/rates", recreated.getProject("design", PROJECT).getBranch());
    }

    /**
     * A branch naming the project differently from its home branch keeps the switch to it, and the switch back:
     * the choice is kept under the name the project is listed by (EPBDS-17384).
     */
    @Test
    void closedBranchPreferenceHoldsWhenTheHomeBranchRenamedTheProject() throws IOException, ProjectException {
        var main = branchProjectRepository("main");
        var feature = branchProjectRepository("feature/rates");
        var mainData = new FileData();
        mainData.setName(DESIGN_PATH + " Renamed");
        mainData.setVersion("main-revision");
        var featureData = new FileData();
        featureData.setName(DESIGN_PATH);
        featureData.setVersion("feature-revision");
        when(feature.check(DESIGN_PATH)).thenReturn(featureData);
        when(main.check(DESIGN_PATH + " Renamed")).thenReturn(mainData);
        var mainProject = new AProject(main, mainData);
        var featureProject = new AProject(feature, featureData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        when(designTimeRepository.getBranchedProject(eq("design"), anyString()))
                .thenReturn(Optional.of(
                        branchedProject("main", Map.of("main", mainProject, "feature/rates", featureProject))));
        var listed = PROJECT + " Renamed";

        userWorkspace.setProjectBranch(userWorkspace.getProject("design", listed), "feature/rates");
        // The refresh lists the project on the branch it was switched to, by the name that branch gives it.
        var switched = userWorkspace.getProjects(true).iterator().next();
        assertEquals("feature/rates", switched.getBranch());
        assertEquals(PROJECT, switched.getDesignProjectName());

        userWorkspace.setProjectBranch(switched, "main");

        var back = userWorkspace.getProjects(true).iterator().next();
        assertEquals("main", back.getBranch());
        assertEquals(listed, back.getDesignProjectName());
    }

    @Test
    void switchSurvivesARefreshThatReplacedTheSwitchedProject() throws IOException, ProjectException {
        var main = branchProjectRepository("main");
        var feature = branchProjectRepository("feature/rates");
        var mainData = new FileData();
        mainData.setName(DESIGN_PATH);
        mainData.setVersion("main-revision");
        var featureData = new FileData();
        featureData.setName(DESIGN_PATH);
        featureData.setVersion("feature-revision");
        when(feature.check(DESIGN_PATH)).thenReturn(featureData);
        var mainProject = new AProject(main, mainData);
        var featureProject = new AProject(feature, featureData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(
                        branchedProject("main", Map.of("main", mainProject, "feature/rates", featureProject))));
        var switched = userWorkspace.getProject("design", PROJECT);
        // Another thread refreshes the workspace while the switch is under way, replacing the project in hand.
        userWorkspace.getProject("design", PROJECT);

        userWorkspace.setProjectBranch(switched, "feature/rates");

        assertEquals("feature/rates", userWorkspace.getProject("design", PROJECT).getBranch());
    }

    @Test
    void openedCopyUsesTheSelectedBranchesMappedPath() throws ProjectException {
        // Every branch keeps the project in the same folder, and each names that folder on its own.
        var main = mappedBranchProjectRepository("main", DESIGN_PATH);
        var feature = mappedBranchProjectRepository("feature/rates", DESIGN_PATH);
        var mainData = new FileData();
        mainData.setName("DESIGN/P1");
        var featureData = new FileData();
        featureData.setName("DESIGN/P1");
        var mainProject = new AProject(main, mainData);
        var featureProject = new AProject(feature, featureData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(
                        branchedProject("main", Map.of("main", mainProject, "feature/rates", featureProject))));
        seedOpenedCopy("design", "feature/rates", false);

        var project = userWorkspace.getProject("design", PROJECT);

        assertEquals("feature/rates", project.getBranch());
        assertEquals(DESIGN_PATH, project.getRealPath());
    }

    @Test
    void anOpenedCopyIsFoundByTheIdOfItsDesignFolderOnEveryBranch() {
        var main = mappedBranchProjectRepository("main", DESIGN_PATH);
        var feature = mappedBranchProjectRepository("feature/rates", DESIGN_PATH);
        var mainData = new FileData();
        mainData.setName("DESIGN/P1");
        var featureData = new FileData();
        featureData.setName("DESIGN/P1");
        var mainProject = new AProject(main, mainData);
        var featureProject = new AProject(feature, featureData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(
                        branchedProject("main", Map.of("main", mainProject, "feature/rates", featureProject))));
        seedOpenedCopy("design", "feature/rates", false);
        var id = ProjectIds.of("design", DESIGN_PATH);

        var project = userWorkspace.getProjectById(id, true).orElseThrow();

        assertEquals("feature/rates", project.getBranch());
        assertTrue(project.isOpened());
        assertEquals(id, project.getProjectId(), "The project answers the id it is found by.");
        assertTrue(userWorkspace.getProjectById(ProjectIds.of("design", "DESIGN/other"), false).isEmpty());
    }

    @Test
    void aLocalProjectIsFoundByTheIdItAnswers() {
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of());
        seedOpenedCopy("local", null, false);
        var listed = userWorkspace.getProjects(true).iterator().next();

        var project = userWorkspace.getProjectById(listed.getProjectId(), false).orElseThrow();

        assertSame(listed, project);
        assertTrue(project.isLocalOnly());
    }

    @Test
    void openedCopyIsMatchedByItsFolderBeforeItsLocalFolderName() throws ProjectException {
        var main = mappedBranchProjectRepository("main", DESIGN_PATH);
        var feature = mappedBranchProjectRepository("feature/rates", DESIGN_PATH);
        var mainData = new FileData();
        mainData.setName("DESIGN/P1");
        var featureData = new FileData();
        featureData.setName("DESIGN/P1");
        var mainProject = new AProject(main, mainData);
        var featureProject = new AProject(feature, featureData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(
                        branchedProject("main", Map.of("main", mainProject, "feature/rates", featureProject))));
        // The copy lives under a local name of its own, which no lookup by name finds: only its folder tells it.
        // Once matched, the copy is renamed after the project.
        seedOpenedCopy("P1-local", DESIGN_PATH, "design", "feature/rates", false, "rev-1");

        var project = userWorkspace.getProject("design", PROJECT);

        assertEquals("feature/rates", project.getBranch());
        assertTrue(project.isOpened());
    }

    @Test
    void aCopyOpenedWhileTheWorkspaceIsListedIsListedOnce() throws IOException {
        mockProjectListedUnderItsMappedName();
        // Another request opens the copy while the listing runs: a second look at the workspace would meet it.
        var beforeTheCopy = workspaceSnapshot();
        seedOpenedCopy("design", "main", false);
        // The listing looks at the workspace twice: to read the revisions before it locks, and to list under the lock
        when(localWorkspace.snapshot()).thenReturn(beforeTheCopy, beforeTheCopy)
                .thenAnswer(invocation -> workspaceSnapshot());
        var id = ProjectIds.of("design", DESIGN_PATH);

        var listed = userWorkspace.getProjects(true);

        assertEquals(1, listed.size(), "The folder is listed once.");
        assertFalse(listed.iterator().next().isOpened(), "The listing tells the project as it found the workspace.");
        var project = userWorkspace.getProjectById(id, true).orElseThrow();
        assertTrue(project.isOpened(), "The next listing finds the copy.");
        assertEquals(id, project.getProjectId());
        assertEquals(id, ProjectIds.of("design", DESIGN_PATH), "The folder keeps its id.");
    }

    @Test
    void aCopyOfTheFolderIsFoundByItsNameWhenTheFolderFindsNoCopy() throws IOException {
        mockProjectListedUnderItsMappedName();
        seedOpenedCopy("design", "main", false);
        // The workspace tells the copy under a key its folder does not match, so the folder finds no copy.
        whenTheWorkspaceTellsTheCopyElsewhere();

        var listed = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, listed.size(), "The folder of the design project is listed once.");
        assertTrue(listed.getFirst().isOpened(), "A copy of the folder is the copy of the project.");
    }

    @Test
    void aCopyOfAHeldFolderNoLookupFindsIsNeitherListedAgainNorClosed() throws IOException {
        var main = mockProjectListedUnderItsMappedName();
        // The project lives in another branch only, which closes a copy whose project is gone.
        when(main.check(DESIGN_PATH)).thenReturn(null);
        // A local name of its own and a key its folder does not match: neither lookup finds the copy.
        seedOpenedCopy("P1-local", DESIGN_PATH, "design", "main", false, "rev-1");
        whenTheWorkspaceTellsTheCopyElsewhere();

        var listed = userWorkspace.getProjects(true);

        assertEquals(1, listed.size(), "The folder of the design project is listed once.");
        assertTrue(Files.exists(userDir.resolve("P1-local")), "The copy is kept: its project exists.");
    }

    @Test
    void aFolderTwoDesignProjectsHoldIsListedOnce() {
        var main = mappedBranchProjectRepository("main", "DESIGN/P1:aaaa", DESIGN_PATH);
        var mapper = (FolderMapper) main;
        when(mapper.getBusinessName("DESIGN/P1:bbbb")).thenReturn("DESIGN/P1:bbbb");
        when(mapper.getRealPath("DESIGN/P1:bbbb")).thenReturn(DESIGN_PATH);
        var first = new FileData();
        first.setName("DESIGN/P1:aaaa");
        var second = new FileData();
        second.setName("DESIGN/P1:bbbb");
        var projects = List.of(new AProject(main, first), new AProject(main, second));
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> projects);

        assertEquals(1, userWorkspace.getProjects(true).size(), "A folder is listed once.");
    }

    @Test
    void theCopyOfAFolderTwoDesignProjectsHoldStaysWithTheFirst() {
        var main = mappedBranchProjectRepository("main", "DESIGN/P1:aaaa", DESIGN_PATH);
        var feature = mappedBranchProjectRepository("feature/rates", "DESIGN/P1:aaaa", DESIGN_PATH);
        var mapper = (FolderMapper) main;
        when(mapper.getBusinessName("DESIGN/P1:bbbb")).thenReturn("DESIGN/P1:bbbb");
        when(mapper.getRealPath("DESIGN/P1:bbbb")).thenReturn(DESIGN_PATH);
        var firstData = new FileData();
        firstData.setName("DESIGN/P1:aaaa");
        var secondData = new FileData();
        secondData.setName("DESIGN/P1:bbbb");
        var first = new AProject(main, firstData);
        var firstOnFeature = new AProject(feature, firstData);
        var second = new AProject(main, secondData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(first, second));
        when(designTimeRepository.getBranchedProject("design", "P1:aaaa")).thenReturn(Optional.of(
                branchedProject("main", Map.of("main", first, "feature/rates", firstOnFeature))));
        when(designTimeRepository.getBranchedProject("design", "P1:bbbb")).thenReturn(Optional.of(
                branchedProject("main", Map.of("main", second))));
        // The copy is on a branch only the first project holds: the second one would close it as a stranger.
        seedOpenedCopy("design", "feature/rates", true);

        var listed = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, listed.size(), "A folder is listed once.");
        assertTrue(listed.getFirst().isOpened(), "The first project keeps the copy.");
        assertTrue(Files.exists(userDir.resolve(PROJECT)), "The copy and its changes are kept.");
    }

    private void whenTheWorkspaceTellsTheCopyElsewhere() {
        var copy = workspaceSnapshot().projects().iterator().next();
        when(localWorkspace.snapshot()).thenReturn(new LocalProjects(Map.of(new ProjectKey("design", "elsewhere"),
                copy)));
    }

    /**
     * A mapped repository lists the project under a name that tells its folder, not under the name of the copy.
     */
    private BranchRepository mockProjectListedUnderItsMappedName() throws IOException {
        var externalPath = "DESIGN/P1:6370707b";
        var main = mappedBranchProjectRepository("main", externalPath, DESIGN_PATH);
        when(((FolderMapper) main).getBusinessName(externalPath)).thenReturn("DESIGN/" + PROJECT);
        var mainData = new FileData();
        mainData.setName(externalPath);
        mainData.setVersion("rev-1");
        when(main.check(DESIGN_PATH)).thenReturn(mainData);
        var mainProject = new AProject(main, mainData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        return main;
    }

    @Test
    void preferenceForMissingBranchIsDiscarded() throws ProjectException {
        var main = branchProjectRepository("main");
        var mainData = new FileData();
        mainData.setName(DESIGN_PATH);
        var mainProject = new AProject(main, mainData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(branchedProject("main", Map.of("main", mainProject))));
        ProjectBranchPreferenceStore.open(userDir).put("design", PROJECT, "removed");
        var recreated = new UserWorkspaceImpl(
                new WorkspaceUserImpl("jdoe", id -> new UserInfo("jdoe")),
                localWorkspace,
                designTimeRepository,
                projectsLockEngine);

        assertEquals("main", recreated.getProject("design", PROJECT).getBranch());
        assertTrue(ProjectBranchPreferenceStore.open(userDir).get("design", PROJECT).isEmpty());
    }

    @Test
    void projectHeldByTheDefaultBranchIsMarkedWhicheverBranchItIsOn() throws IOException, ProjectException {
        var main = branchProjectRepository("main");
        var feature = branchProjectRepository("feature/rates");
        var mainData = new FileData();
        mainData.setName(DESIGN_PATH);
        var featureData = new FileData();
        featureData.setName(DESIGN_PATH);
        featureData.setVersion("feature-revision");
        when(feature.check(DESIGN_PATH)).thenReturn(featureData);
        var mainProject = new AProject(main, mainData);
        var featureProject = new AProject(feature, featureData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(
                        branchedProject("main", Map.of("main", mainProject, "feature/rates", featureProject))));

        var project = userWorkspace.getProject("design", PROJECT);
        assertTrue(project.isInDefaultBranch());

        userWorkspace.setProjectBranch(project, "feature/rates");
        var switched = userWorkspace.getProject("design", PROJECT);

        assertEquals("feature/rates", switched.getBranch());
        assertTrue(switched.isInDefaultBranch(), "Switching a project to another branch keeps it in the default one.");
    }

    @Test
    void projectOutsideTheDefaultBranchIsNotMarked() {
        mockDesignWithProjectInBranch("feature");

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        assertFalse(projects.getFirst().isInDefaultBranch());
        assertNull(projects.getFirst().getOutsideDefaultBranch(), "No fork tells where the project comes from");
    }

    @Test
    void projectRemovedFromTheDefaultBranchIsMarked() throws ProjectException {
        mockDesignWithProjectInBranch("release");
        var data = new FileData();
        data.setName(DESIGN_PATH);
        data.setVersion("rev-1");
        var project = new AProject(branchProjectRepository("release"), data);
        var status = new BranchStatus(new UserInfo("author"), Instant.parse("2026-07-29T10:00:00Z"), "message",
                "release-revision", false);
        var entries = new LinkedHashMap<String, BranchEntry>();
        entries.put("release", new BranchEntry(project, status, true));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(BranchedProject.create(PROJECT, "work", entries)));

        var listed = userWorkspace.getProject("design", PROJECT);

        assertFalse(listed.isInDefaultBranch());
        assertEquals(new OutsideDefaultBranch("work", true), listed.getOutsideDefaultBranch(),
                "The release branch was created while main had it");
    }

    @Test
    void projectServedBeforeTheIndexIsPublishedIsHeldByTheDefaultBranch() throws ProjectException {
        // Until the index publishes, the projects come from the configured branch, which is the default one.
        var main = branchProjectRepository("main");
        var mainData = new FileData();
        mainData.setName(DESIGN_PATH);
        var mainProject = new AProject(main, mainData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));

        assertTrue(userWorkspace.getProject("design", PROJECT).isInDefaultBranch());
    }

    @Test
    void projectListedFromAnotherBranchWithoutTheIndexIsNotMarked() throws ProjectException {
        // Nothing tells which branches hold the project, so the branch it was listed on is all there is to go by.
        var feature = branchProjectRepository("feature/rates");
        var data = new FileData();
        data.setName(DESIGN_PATH);
        var project = new AProject(feature, data);
        when(designTimeRepository.getRepository("design")).thenReturn(feature);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(project));

        assertFalse(userWorkspace.getProject("design", PROJECT).isInDefaultBranch());
    }

    @Test
    void projectOfRepositoryWithoutBranchesIsNotMarked() throws ProjectException {
        // A mapped repository over a store without branches is a BranchRepository that has no branch to tell.
        BranchRepository flat = mock(BranchRepository.class);
        lenient().when(flat.getId()).thenReturn("design");
        lenient().when(flat.supports())
                .thenReturn(new FeaturesBuilder(flat).setVersions(true).setBranches(false).build());
        lenient().when(flat.getBranch()).thenThrow(new ClassCastException("The store has no branches."));
        var data = new FileData();
        data.setName(DESIGN_PATH);
        var project = new AProject(flat, data);
        when(designTimeRepository.getRepository("design")).thenReturn(flat);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(project));

        assertFalse(userWorkspace.getProject("design", PROJECT).isInDefaultBranch());
    }

    @Test
    void syncRenamesTheFolderTogetherWithItsRecord() throws IOException {
        mockMappedDesign();
        seedOpenedCopy("design", null, false);
        // The project was renamed on the design side: rules.xml carries the actual name.
        Files.writeString(userDir.resolve(PROJECT).resolve("rules.xml"),
                "<?xml version=\"1.0\"?><project><name>P1-renamed</name></project>");

        userWorkspace.syncProjects();
        userWorkspace.getProjects(true);

        assertNull(registry.get(PROJECT));
        assertNotNull(registry.get("P1-renamed"), "The record must be renamed together with the folder.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)));
        assertTrue(Files.isDirectory(userDir.resolve("P1-renamed")));
    }

    @Test
    void aRequestDuringTheRenameGetsTheProjectOfTheRenamedFolder() throws Exception {
        mockMappedDesign();
        seedOpenedCopy("design", null, false);
        userWorkspace.getProjects(true);
        // The project is renamed in rules.xml, and another request gets the projects while its folder is renamed.
        Files.writeString(userDir.resolve(PROJECT).resolve("rules.xml"),
                "<?xml version=\"1.0\"?><project><name>P1-renamed</name></project>");
        var otherRequest = new AtomicReference<Collection<RulesProject>>();
        var other = new Thread(() -> otherRequest.set(userWorkspace.getProjects(false)));
        var renaming = spy(registry);
        doAnswer(invocation -> {
            other.start();
            awaitBlockedOrDone(other);
            return invocation.callRealMethod();
        }).when(renaming).renameProjectFolder(anyString(), anyString());
        when(localWorkspace.getMetainfoRegistry()).thenReturn(renaming);
        userWorkspace.syncProjects();
        userWorkspace.refresh();

        userWorkspace.getProjects(false);
        other.join(TimeUnit.SECONDS.toMillis(10));

        var projects = new ArrayList<>(otherRequest.get());
        assertEquals(1, projects.size());
        assertEquals("P1-renamed", projects.getFirst().getFolderPath(),
                "A request never takes the copy listed in the folder renamed meanwhile.");
        assertTrue(Files.isDirectory(userDir.resolve("P1-renamed")));
    }

    /** Waits until the thread waits for the listing, or is done because it did not wait. */
    private static void awaitBlockedOrDone(Thread thread) {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        var state = thread.getState();
        while (state != Thread.State.BLOCKED && state != Thread.State.TERMINATED && System.nanoTime() < deadline) {
            Thread.onSpinWait();
            state = thread.getState();
        }
    }

    @Test
    void theLocalWorkspaceIsGivenWithTheFoldersRenamed() throws IOException {
        mockMappedDesign();
        seedOpenedCopy("design", null, false);
        userWorkspace.getProjects(true);
        Files.writeString(userDir.resolve(PROJECT).resolve("rules.xml"),
                "<?xml version=\"1.0\"?><project><name>P1-renamed</name></project>");

        // No change put the listing out of date: the sync alone renames the folder.
        userWorkspace.syncProjects();
        userWorkspace.getLocalWorkspace();

        assertTrue(Files.isDirectory(userDir.resolve("P1-renamed")));
        assertEquals(List.of("P1-renamed"),
                userWorkspace.getProjects(false).stream().map(RulesProject::getFolderPath).toList(),
                "The projects are listed with the renamed folder.");
    }

    @Test
    void syncRejectsActualNameEscapingTheWorkspace() throws IOException {
        mockMappedDesign();
        seedOpenedCopy("design", null, false);
        // rules.xml is user-editable content, so the actual name cannot be trusted as a folder name.
        Files.writeString(userDir.resolve(PROJECT).resolve("rules.xml"),
                "<?xml version=\"1.0\"?><project><name>../evil</name></project>");

        userWorkspace.syncProjects();
        userWorkspace.getProjects(true);

        assertNotNull(registry.get(PROJECT), "The record must keep its name.");
        assertTrue(Files.isDirectory(userDir.resolve(PROJECT)), "The folder must not move.");
        assertFalse(Files.exists(userDir.getParent().resolve("evil")),
                "Nothing must escape the workspace root.");
    }

    @Test
    void syncLeavesTheFolderOfANamelessProjectAsItIs() throws IOException, ProjectException {
        mockMappedDesign();
        seedOpenedCopy("design", null, false);
        // A project created from a workbook gets a rules.xml with no name: it asks for no rename.
        Files.writeString(userDir.resolve(PROJECT).resolve("rules.xml"), "<?xml version=\"1.0\"?><project/>");
        var renaming = spy(registry);
        when(localWorkspace.getMetainfoRegistry()).thenReturn(renaming);

        userWorkspace.syncProjects();
        userWorkspace.getProjects(true);

        verify(renaming, never()).renameProjectFolder(anyString(), anyString());
        assertEquals(PROJECT, userWorkspace.getActualName(userWorkspace.getProject("design", PROJECT)),
                "A project with no name in rules.xml is named by its folder.");
    }

    private void mockMappedDesign() throws IOException {
        Repository designRepository = mock(Repository.class);
        lenient().when(designRepository.getId()).thenReturn("design");
        lenient().when(designRepository.supports())
                .thenReturn(new FeaturesBuilder(designRepository).setMappedFolders(true).build());
        // The project still exists upstream: it was renamed, not deleted.
        var existing = new FileData();
        existing.setName(DESIGN_PATH);
        existing.setVersion("rev-1");
        lenient().when(designRepository.check(anyString())).thenReturn(existing);
        when(designTimeRepository.getRepository("design")).thenReturn(designRepository);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of());
    }

    @Test
    void modifiedCopyOfProjectDeletedInBranchIsClosed() throws IOException {
        // The deletion is equivalent to a revoked access: local changes do not keep the copy alive.
        mockBranchedDesign(true);
        seedOpenedCopy("design", "dead", true);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        assertFalse(projects.getFirst().isOpened(), "The modified copy must be closed.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The copied data must not outlive the project.");
        assertNull(registry.get(PROJECT), "The record must be removed together with the copy.");
    }

    @Test
    void unchangedCopyOfProjectDeletedInBranchIsClosed() throws IOException {
        mockBranchedDesign(true);
        seedOpenedCopy("design", "dead", false);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        assertFalse(projects.getFirst().isOpened(), "The unchanged copy must be closed.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The unchanged copy must be deleted.");
    }

    @Test
    void modifiedCopyOfRemovedBranchIsClosed() throws IOException {
        mockBranchedDesign(false);
        seedOpenedCopy("design", "dead", true);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        assertFalse(projects.getFirst().isOpened(), "The modified copy must be closed.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The copied data must not outlive the project.");
        assertNull(registry.get(PROJECT), "The record must be removed together with the copy.");
    }

    @Test
    void unchangedCopyOfRemovedBranchIsClosed() throws IOException {
        mockBranchedDesign(false);
        seedOpenedCopy("design", "dead", false);

        var projects = new ArrayList<>(userWorkspace.getProjects(true));

        assertEquals(1, projects.size());
        assertFalse(projects.getFirst().isOpened(), "The unchanged copy must be closed.");
        assertFalse(Files.exists(userDir.resolve(PROJECT)), "The unchanged copy must be deleted.");
    }

    private void mockBranchedDesign(boolean branchExists) throws IOException {
        BranchRepository branched = branchProjectRepository("master");
        when(branched.branchExists("dead")).thenReturn(branchExists);

        if (branchExists) {
            BranchRepository dead = mock(BranchRepository.class);
            lenient().when(dead.getId()).thenReturn("design");
            lenient().when(dead.supports())
                    .thenReturn(new FeaturesBuilder(dead).setVersions(true).setBranches(true).build());
            // The project was deleted in this branch.
            when(dead.check(DESIGN_PATH)).thenReturn(null);
            when(branched.forBranch("dead")).thenReturn(dead);
        }

        when(designTimeRepository.getRepository("design")).thenReturn(branched);
        var designFileData = new FileData();
        designFileData.setName(DESIGN_PATH);
        designFileData.setVersion("rev-2");
        var project = new AProject(branched, designFileData);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(project));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(branchedProject("master", Map.of("master", project))));
    }

    private static BranchRepository branchProjectRepository(String branch) {
        BranchRepository repository = mock(BranchRepository.class);
        lenient().when(repository.getId()).thenReturn("design");
        lenient().when(repository.supports())
                .thenReturn(new FeaturesBuilder(repository).setVersions(true).setBranches(true).build());
        lenient().when(repository.getBranch()).thenReturn(branch);
        lenient().when(repository.getBaseBranch()).thenReturn("main");
        return repository;
    }

    private static BranchRepository mappedBranchProjectRepository(String branch, String internalPath) {
        return mappedBranchProjectRepository(branch, "DESIGN/" + PROJECT, internalPath);
    }

    private static BranchRepository mappedBranchProjectRepository(String branch,
                                                                  String externalPath,
                                                                  String internalPath) {
        BranchRepository repository = mock(BranchRepository.class, withSettings().extraInterfaces(FolderMapper.class));
        lenient().when(repository.getId()).thenReturn("design");
        lenient().when(repository.supports()).thenReturn(new FeaturesBuilder(repository)
                .setVersions(true)
                .setBranches(true)
                .setMappedFolders(true)
                .build());
        lenient().when(repository.getBranch()).thenReturn(branch);
        lenient().when(repository.getBaseBranch()).thenReturn("main");
        var mapper = (FolderMapper) repository;
        lenient().when(mapper.getBusinessName(externalPath)).thenReturn(externalPath);
        lenient().when(mapper.getRealPath(externalPath)).thenReturn(internalPath);
        return repository;
    }

    private static BranchedProject branchedProject(String baseBranch, Map<String, AProject> projects) {
        var entries = new LinkedHashMap<String, BranchEntry>();
        projects.forEach((branch, project) -> entries.put(branch,
                new BranchEntry(project,
                        new BranchStatus(
                                new UserInfo("author"),
                                Instant.parse("2026-07-29T10:00:00Z"),
                                "message",
                                branch + "-revision",
                                false),
                        null)));
        return BranchedProject.create(PROJECT, baseBranch, entries);
    }

    private void seedOpenedCopy(String repositoryId, String branch, boolean modified) {
        seedOpenedCopy(repositoryId, branch, modified, "rev-1");
    }

    private void seedOpenedCopy(String repositoryId, String branch, boolean modified, String version) {
        seedOpenedCopy(PROJECT, repositoryId, branch, modified, version);
    }

    private void seedOpenedCopy(String projectName,
                                String repositoryId,
                                String branch,
                                boolean modified,
                                String version) {
        seedOpenedCopy(projectName, "DESIGN/rules/" + projectName, repositoryId, branch, modified, version);
    }

    private void seedOpenedCopy(String projectName,
                                String folder,
                                String repositoryId,
                                String branch,
                                boolean modified,
                                String version) {
        try {
            var projectDir = userDir.resolve(projectName);
            Files.createDirectories(projectDir);
            var mainFile = projectDir.resolve("Main.xlsx");
            Files.writeString(mainFile, "content");
            // The baseline matches the written file, so an unchanged fixture is genuinely unchanged
            // and survives the dirty-state reconstruction of a restarted workspace.
            var baseline = new ProjectMetainfo.FileBaseline(null, Files.size(mainFile),
                    Files.getLastModifiedTime(mainFile).toMillis());
            // A record without a version has no revision details at all, like a record migrated
            // from the legacy layout.
            registry.save(projectName,
                    new ProjectMetainfo(repositoryId, folder, branch, version, "jdoe",
                            version == null ? null : 1751980000000L, version == null ? null : 7L,
                            null, Map.of("/Main.xlsx", baseline)));
            if (modified) {
                registry.markDirty(projectName);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private LocalProjects workspaceSnapshot() {
        var projects = new HashMap<ProjectKey, AProject>();
        for (String name : registry.projects()) {
            var projectRepository = new LocalRepository(userDir, registry);
            ProjectMetainfo metainfo = Objects.requireNonNull(registry.get(name));
            projectRepository.setId(metainfo.repositoryId());
            projectRepository.initialize();
            var projectState = projectRepository.getProjectState(name);
            var fileData = projectState.getFileData();
            // Mirrors LocalWorkspaceImpl.loadProjects: a record without revision details serves
            // the project from the folder on disk, and a copy is keyed by the folder it was taken from.
            if (fileData == null) {
                projects.put(new ProjectKey(metainfo.repositoryId(), "<local-path>/" + name),
                        new AProject(projectRepository, name, projectState.getProjectVersion()));
            } else {
                var mapping = fileData.getAdditionalData(FileMappingData.class);
                var folder = mapping == null
                        ? designTimeRepository.getRulesLocation() + name
                        : mapping.getInternalPath();
                projects.put(new ProjectKey(metainfo.repositoryId(), folder), new AProject(projectRepository, fileData));
            }
        }
        return new LocalProjects(projects);
    }

    @Test
    void theRevisionsAreReadWhileOtherRequestsGetTheProjects() throws Exception {
        mockEmptyDesign();
        var firstRead = new AtomicBoolean(true);
        var otherRequest = new CompletableFuture<Integer>();
        var project = designProject(PROJECT, () -> {
            if (firstRead.getAndSet(false)) {
                // The first read may walk a long history: another request gets the projects meanwhile.
                otherRequest.complete(CompletableFuture.supplyAsync(() -> userWorkspace.getProjects(false).size())
                        .orTimeout(10, TimeUnit.SECONDS)
                        .join());
            }
        });
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(project));

        assertEquals(1, userWorkspace.getProjects(true).size());
        assertEquals(1, otherRequest.get(), "Another request is not kept waiting by the read of a revision.");
    }

    @Test
    void theRevisionOfTheChosenBranchIsReadWhileOtherRequestsGetTheProjects() throws Exception {
        var main = branchProjectRepository("main");
        var feature = branchProjectRepository("feature/rates");
        var mainData = new FileData();
        mainData.setName(DESIGN_PATH);
        mainData.setVersion("main-revision");
        var mainProject = new AProject(main, mainData);
        var firstRead = new AtomicBoolean(true);
        var otherRequest = new CompletableFuture<Integer>();
        var featureData = new FileData() {
            @Override
            public String getVersion() {
                if (firstRead.getAndSet(false)) {
                    // The branch the user works on is read before the listing is locked
                    otherRequest.complete(CompletableFuture.supplyAsync(() -> userWorkspace.getProjects(false).size())
                            .orTimeout(10, TimeUnit.SECONDS)
                            .join());
                }
                return "feature-revision";
            }
        };
        featureData.setName(DESIGN_PATH);
        var featureProject = new AProject(feature, featureData);
        when(designTimeRepository.getRepository("design")).thenReturn(main);
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(mainProject));
        when(designTimeRepository.getBranchedProject("design", PROJECT))
                .thenReturn(Optional.of(
                        branchedProject("main", Map.of("main", mainProject, "feature/rates", featureProject))));
        ProjectBranchPreferenceStore.open(userDir).put("design", PROJECT, "feature/rates");
        var recreated = new UserWorkspaceImpl(new WorkspaceUserImpl("jdoe", id -> new UserInfo("jdoe")),
                localWorkspace,
                designTimeRepository,
                projectsLockEngine);
        userWorkspace = recreated;

        var project = recreated.getProject("design", PROJECT);

        assertEquals("feature/rates", project.getBranch());
        assertEquals(1, otherRequest.get(), "Another request is not kept waiting by the read of a revision.");
    }

    @Test
    void aChangeDuringTheListingKeepsTheProjectsOutOfDate() throws IOException {
        mockEmptyDesign();
        var firstRead = new AtomicBoolean(true);
        var project = designProject(PROJECT, () -> {
            if (firstRead.getAndSet(false)) {
                userWorkspace.refresh();
            }
        });
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(project));

        userWorkspace.getProjects(true);
        userWorkspace.getProjects(false);

        verify(designTimeRepository, times(2)).getProjects();
        userWorkspace.getProjects(false);
        verify(designTimeRepository, times(2)).getProjects();
    }

    @Test
    void aListingOfEarlierChangesLeavesTheLaterOneAsItIs() throws IOException {
        mockEmptyDesign();
        var firstRead = new AtomicBoolean(true);
        var second = designProject(SECOND_PROJECT, () -> {
        });
        var first = designProject(PROJECT, () -> {
            if (firstRead.getAndSet(false)) {
                // A change, and a request that lists the projects after it, while this listing reads revisions.
                when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(second));
                userWorkspace.refresh();
                assertEquals(List.of(SECOND_PROJECT), names(userWorkspace.getProjects(true)));
            }
        });
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(first));

        assertEquals(List.of(SECOND_PROJECT), names(userWorkspace.getProjects(true)),
                "The listing built for the later change is kept.");
    }

    @Test
    void theProjectsAreOutOfDateWhileTheDesignRepositoryIsRefreshed() throws IOException {
        mockEmptyDesign();
        userWorkspace.getProjects(true);
        doAnswer(invocation -> userWorkspace.getProjects(false)).when(designTimeRepository).refresh();

        userWorkspace.refresh();
        userWorkspace.getProjects(false);

        // Listed again while the design repository is refreshed, and once more after it
        verify(designTimeRepository, times(3)).getProjects();
    }

    @Test
    void aFailedRefreshOfTheDesignRepositoryLeavesTheProjectsOutOfDate() throws IOException {
        mockEmptyDesign();
        userWorkspace.getProjects(true);
        doThrow(new IllegalStateException("The repository is unreachable.")).when(designTimeRepository).refresh();

        assertThrows(IllegalStateException.class, userWorkspace::refresh);
        userWorkspace.getProjects(false);

        verify(designTimeRepository, times(2)).getProjects();
    }

    @Test
    void aRefreshNotForcedLeavesTheProjectsListedForTheSameChanges() throws IOException {
        mockEmptyDesign();
        var reads = new AtomicInteger();
        var project = designProject(PROJECT, () -> {
            if (reads.incrementAndGet() == 1) {
                // Another request lists the projects for the same changes while this one reads the revisions
                userWorkspace.getProjects(false);
            }
        });
        when(designTimeRepository.getProjects()).thenAnswer(invocation -> List.of(project));

        userWorkspace.getProjects(false);

        // Read before each listing is locked, and once by the listing the other request builds
        assertEquals(3, reads.get(), "Only the other request builds the listing.");
    }

    /**
     * The design repository tells the workspace of its refresh from its own thread, while the sessions of the user
     * come and go. Neither fails the other, and a listener that stays is told of every refresh.
     */
    @Test
    void aRefreshOfTheDesignRepositoryWhileListenersComeAndGoFailsNothing() throws Exception {
        // Records no calls: the listeners are added and removed too many times for that
        var design = mock(DesignTimeRepository.class, withSettings().stubOnly());
        var designListener = new AtomicReference<DesignTimeRepositoryListener>();
        doAnswer(invocation -> {
            designListener.set(invocation.getArgument(0));
            return null;
        }).when(design).addListener(any());
        var workspace = new UserWorkspaceImpl(new WorkspaceUserImpl("jdoe", id -> new UserInfo("jdoe")),
                localWorkspace,
                design,
                projectsLockEngine);
        var told = new AtomicInteger();
        workspace.addWorkspaceListener(new UserWorkspaceListener() {
            @Override
            public void workspaceReleased(UserWorkspace released) {
                // Never released here
            }

            @Override
            public void workspaceRefreshed() {
                told.incrementAndGet();
            }
        });
        var done = new AtomicBoolean();
        var refreshes = CompletableFuture.supplyAsync(() -> {
            var count = 0;
            while (!done.get()) {
                designListener.get().onRepositoryModified();
                count++;
            }
            return count;
        });
        try {
            for (var i = 0; i < 20_000 && !refreshes.isDone(); i++) {
                UserWorkspaceListener other = released -> {
                };
                workspace.addWorkspaceListener(other);
                workspace.removeWorkspaceListener(other);
            }
        } finally {
            done.set(true);
        }

        int refreshCount = refreshes.get(10, TimeUnit.SECONDS);
        assertEquals(refreshCount, told.get(), "The listener that stays is told of every refresh.");
    }

    /**
     * A design project whose revision runs the action when it is read.
     */
    private AProject designProject(String name, Runnable onRead) {
        var data = new FileData() {
            @Override
            public String getVersion() {
                onRead.run();
                return "rev-1";
            }
        };
        data.setName("DESIGN/rules/" + name);
        return new AProject(designTimeRepository.getRepository("design"), data);
    }

    private static List<String> names(Collection<RulesProject> projects) {
        return projects.stream()
                .map(RulesProject::getName)
                .toList();
    }
}
