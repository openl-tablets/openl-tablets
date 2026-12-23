package org.openl.rules.webstudio.web.repository.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.git.GitRepositoryFactory;
import org.openl.rules.workspace.dtr.BranchedProject;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.DesignTimeRepositoryListener;
import org.openl.util.IOUtils;

class ProjectVersionCacheMonitorTest {

    @TempDir
    private File root;
    @TempDir
    private File localRepositoriesFolder;

    @AutoClose
    private BranchRepository repo;
    private ProjectVersionCacheMonitor projectVersionCacheMonitor;
    private ProjectVersionCacheManager projectVersionCacheManager;
    private ProjectVersionH2CacheDB projectVersionCacheDB;

    @BeforeEach
    void setUp() {
        repo = (BranchRepository) createRepository(new File(root, "design-repository"));
        projectVersionCacheMonitor = new ProjectVersionCacheMonitor(new SimpleGrantedAuthority("Administrators"));
        projectVersionCacheManager = new ProjectVersionCacheManager();
        projectVersionCacheDB = new ProjectVersionH2CacheDB();
        projectVersionCacheDB.setOpenLHome(root.getAbsolutePath());
        projectVersionCacheMonitor.setProjectVersionCacheDB(projectVersionCacheDB);
        projectVersionCacheManager.setProjectVersionCacheDB(projectVersionCacheDB);
        projectVersionCacheMonitor.setProjectVersionCacheManager(projectVersionCacheManager);
    }

    @AfterEach
    void closeDb() throws IOException {
        projectVersionCacheDB.closeDb();
    }

    @Test
    void aDeployedProjectWithoutVersionHasNoDesignVersion() throws IOException {
        var project = mock(AProject.class);

        assertNull(projectVersionCacheManager.getDesignVersionOfDeployedProject(project));
    }

    @Test
    void testCacheProjects() throws IOException {
        var path = "project/test";
        var data = repo.save(createFileData(path, path), IOUtils.toInputStream(path + "1"));
        var data2 = repo.save(createFileData(path, path), IOUtils.toInputStream(path + "2"));
        var data3 = repo.save(createFileData(path, path), IOUtils.toInputStream(path + "3"));
        var project = new AProject(repo, "project", data.getVersion());
        var project2 = new AProject(repo, "project", data2.getVersion());
        var project3 = new AProject(repo, "project", data3.getVersion());
        var fileHashCache = new HashMap<String, String>();
        projectVersionCacheMonitor.cacheProjectVersion(project, ProjectVersionH2CacheDB.RepoType.DESIGN, fileHashCache);
        projectVersionCacheMonitor.cacheProjectVersion(project2, ProjectVersionH2CacheDB.RepoType.DESIGN, fileHashCache);
        projectVersionCacheMonitor.cacheProjectVersion(project2, ProjectVersionH2CacheDB.RepoType.DEPLOY, fileHashCache);
        projectVersionCacheMonitor.cacheProjectVersion(project3, ProjectVersionH2CacheDB.RepoType.DESIGN, fileHashCache);
        var designVersion = projectVersionCacheManager.getDesignVersionOfDeployedProject(project2);
        assertEquals(data2.getVersion(), designVersion.version());
        assertEquals("Default", designVersion.createdBy());
    }

    @Test
    void nothingIsLookedUpWhileTheDesignRepositoryIsNotIndexed() throws IOException {
        var path = "project/test";
        var data = repo.save(createFileData(path, path), IOUtils.toInputStream(path + "1"));
        var project = new AProject(repo, "project", data.getVersion());
        projectVersionCacheMonitor.cacheProjectVersion(project,
                ProjectVersionH2CacheDB.RepoType.DESIGN,
                new HashMap<>());

        // Without the indexer nothing can ever match, so hashing the deployed project would be pure loss.
        projectVersionCacheManager.setEnabled(false);

        assertNull(projectVersionCacheManager.getDesignVersionOfDeployedProject(project));
    }

    @Test
    void cachesEachVersionOfAProjectSharingTheHashOfAnUnchangedFile() throws IOException {
        var versions = twoVersionsSharingAnUntouchedFile();
        var projectV2 = versions.getFirst();
        var projectV3 = versions.getLast();

        // Index both design versions through one file-hash cache, the way the monitor indexes a project.
        var fileHashCache = new HashMap<String, String>();
        projectVersionCacheMonitor.cacheProjectVersion(projectV2, ProjectVersionH2CacheDB.RepoType.DESIGN, fileHashCache);
        projectVersionCacheMonitor.cacheProjectVersion(projectV3, ProjectVersionH2CacheDB.RepoType.DESIGN, fileHashCache);

        // Each content still resolves to its own design version, despite the shared file b.
        assertEquals(projectV3.getVersion().getVersionName(),
                projectVersionCacheManager.getDesignVersionOfDeployedProject(projectV3).version());
        assertEquals(projectV2.getVersion().getVersionName(),
                projectVersionCacheManager.getDesignVersionOfDeployedProject(projectV2).version());
    }

    @Test
    void computesTheSameHashWithAWarmCacheAndAColdOne() throws IOException {
        var versions = twoVersionsSharingAnUntouchedFile();
        var projectV2 = versions.getFirst();
        var projectV3 = versions.getLast();

        // A cache warmed by an earlier version must not change the hash of a later one.
        var warmCache = new HashMap<String, String>();
        projectVersionCacheManager.computeHash(projectV2, warmCache);
        assertEquals(2, warmCache.size(), "both files of the earlier version are memoized");

        var hashWarm = projectVersionCacheManager.computeHash(projectV3, warmCache);       // b taken from the cache
        var hashCold = projectVersionCacheManager.computeHash(projectV3, new HashMap<>()); // b read again

        assertEquals(3, warmCache.size(), "only the changed file is read and memoized again");
        assertNotNull(hashCold);
        assertTrue(hashCold.matches("[0-9a-f]{64}"), "a SHA-256 digest in hex: " + hashCold);
        assertEquals(hashCold, hashWarm);
    }

    @Test
    void findsTheDesignVersionOfADeploymentThatLeftOutTheProtectedFiles() throws IOException {
        var deployed = repo.save(createFileData("project/a", "a"), IOUtils.toInputStream("a1"));
        var design = repo.save(createFileData("project/pom.xml", "pom"), IOUtils.toInputStream("<project/>"));
        projectVersionCacheManager.setProjectFiles(ProjectFiles.of("pom.xml", null));
        projectVersionCacheMonitor.cacheProjectVersion(new AProject(repo, "project", design.getVersion()),
                ProjectVersionH2CacheDB.RepoType.DESIGN,
                new HashMap<>());

        var found = projectVersionCacheManager
                .getDesignVersionOfDeployedProject(new AProject(repo, "project", deployed.getVersion()));

        assertEquals(design.getVersion(), found.version());
    }

    /**
     * Two consecutive versions of a two-file project in which only file a changes, so file b is untouched
     * between them. Returned earlier version first.
     */
    private List<AProject> twoVersionsSharingAnUntouchedFile() throws IOException {
        repo.save(createFileData("project/a", "a"), IOUtils.toInputStream("a1"));
        var v2 = repo.save(createFileData("project/b", "b"), IOUtils.toInputStream("b1"));
        var v3 = repo.save(createFileData("project/a", "a"), IOUtils.toInputStream("a2"));
        return List.of(new AProject(repo, "project", v2.getVersion()),  // a1, b1
                new AProject(repo, "project", v3.getVersion()));        // a2, b1
    }

    @Test
    void cachesVersionUsingItsIndexedBranchAndPath() throws Exception {
        var designRepository = mock(DesignTimeRepository.class);
        var cacheManager = mock(ProjectVersionCacheManager.class);
        var cacheDB = mock(ProjectVersionH2CacheDB.class);
        var baseRepository = mock(BranchRepository.class);
        var branchRepository = mock(BranchRepository.class);
        var homeProject = mock(AProject.class);
        var branchProject = mock(AProject.class);
        var historicProject = mock(AProject.class);
        var createdAt = new Date(1_721_000_000_000L);
        var versionData = new FileData();
        versionData.setName("mapped/Pricing");
        versionData.setVersion("revision-1");
        versionData.setModifiedAt(createdAt);
        versionData.setAuthor(new UserInfo("author"));

        when(cacheManager.isCacheCalculated()).thenReturn(false);
        when(baseRepository.getId()).thenReturn("design");
        when(baseRepository.supports()).thenReturn(new FeaturesBuilder(baseRepository).setBranches(true).build());
        when(branchRepository.getId()).thenReturn("design");
        when(branchRepository.getBranch()).thenReturn("feature/rates");
        when(branchRepository.supports())
                .thenReturn(new FeaturesBuilder(branchRepository).setBranches(true).setVersions(true).build());
        when(branchRepository.listNewRevisions("mapped/Pricing", List.of(), "head")).thenReturn(List.of(versionData));
        var status = mock(BranchStatus.class);
        when(status.lastCommitRevision()).thenReturn("head");
        when(homeProject.getRepository()).thenReturn(baseRepository);
        when(homeProject.getName()).thenReturn("Pricing");
        when(homeProject.isDeleted()).thenReturn(false);
        when(branchProject.getRepository()).thenReturn(branchRepository);
        when(branchProject.getBusinessName()).thenReturn("Pricing");
        when(branchProject.getFolderPath()).thenReturn("mapped/Pricing");
        when(branchProject.getRealPath()).thenReturn("mapped/Pricing");
        doReturn(List.of(homeProject)).when(designRepository).getProjects();
        when(designRepository.getBranchedProject("design", "Pricing"))
                .thenReturn(Optional.of(BranchedProject.create(
                        "Pricing",
                        "main",
                        Map.of("feature/rates",
                                new BranchedProject.BranchEntry(branchProject, status, null)))));
        when(designRepository.getProjectByPath("design", "feature/rates", "mapped/Pricing", "revision-1"))
                .thenReturn(historicProject);

        var monitor = spy(new ProjectVersionCacheMonitor(new SimpleGrantedAuthority("Administrators")));
        monitor.setProjectVersionCacheDB(cacheDB);
        monitor.setProjectVersionCacheManager(cacheManager);
        monitor.setDesignRepository(designRepository);
        monitor.setEnabled(true);
        doReturn(true).when(monitor)
                .cacheProjectVersion(eq(historicProject), eq(ProjectVersionH2CacheDB.RepoType.DESIGN), any());

        monitor.run();

        verify(branchProject, never()).getVersions();
        verify(designRepository).getProjectByPath("design", "feature/rates", "mapped/Pricing", "revision-1");
        verify(monitor).cacheProjectVersion(eq(historicProject), eq(ProjectVersionH2CacheDB.RepoType.DESIGN), any());
        verify(cacheManager).markCalculated(0);
    }

    /**
     * A project stands on the head of its branch, which may be a commit of another project. A deployment of it is
     * built from its own revision all the same.
     */
    @Test
    void findsTheRevisionOfTheProjectWhenTheHeadIsACommitOfAnotherProject() throws IOException {
        monitor("Auto");
        var auto = save("Auto/rules", "1");
        var home = save("Home/rules", "1");

        projectVersionCacheMonitor.run();
        assertDesignVersion(auto, auto);
        assertNotIndexed(home, auto);

        // The project changes, and the revision deployed is no longer the latest one
        var changed = save("Auto/rules", "2");
        rebuildTheIndex();
        assertDesignVersion(auto, auto);
        assertDesignVersion(changed, changed);
    }

    /** The index holds the revision of the project before the commit of another project becomes the head. */
    @Test
    void addsNoVersionOfTheProjectForACommitOfAnotherProject() throws IOException {
        monitor("Auto");
        var auto = save("Auto/rules", "1");
        projectVersionCacheMonitor.run();

        var home = save("Home/rules", "1");
        rebuildTheIndex();

        assertNotIndexed(home, auto);
        assertDesignVersion(auto, auto);
    }

    /** A design repository tells of a change also when it found none, as when a project is opened. */
    @Test
    void readsOnlyTheNewRevisionsOfAProject() throws IOException {
        repo = spy(repo);
        var designRepository = monitor("Auto");
        var first = save("Auto/rules", "1");
        projectVersionCacheMonitor.run();
        assertRevisionsRead(1, designRepository, repo.getBranch());

        rebuildTheIndex();
        var home = save("Home/rules", "1").getVersion();
        rebuildTheIndex();
        assertRevisionsRead(1, designRepository, repo.getBranch());

        var second = save("Auto/rules", "2");
        rebuildTheIndex();
        var head = second.getVersion();
        verify(repo).listNewRevisions("Auto", List.of(home), head);
        assertRevisionsRead(2, designRepository, repo.getBranch());
        verify(repo, never()).listHistory(any());
        assertDesignVersion(first, first);
        assertDesignVersion(second, second);
    }

    /** The files of a revision are read once: when it is hashed. */
    private void assertRevisionsRead(int count,
                                     DesignTimeRepository designRepository,
                                     String branch) throws IOException {
        verify(designRepository, times(count)).getProjectByPath(eq("design"), eq(branch), eq("Auto"), anyString());
    }

    /** A project of protected files only has nothing to hash, and is not read again and again to find that out. */
    @Test
    void aRevisionWithoutAFileToHashIsIndexedWithoutAHash() throws IOException {
        var designRepository = monitor("Auto");
        projectVersionCacheManager.setProjectFiles(ProjectFiles.of("pom.xml", null));
        var auto = save("Auto/pom.xml", "<project/>");

        projectVersionCacheMonitor.run();
        rebuildTheIndex();

        assertRevisionsRead(1, designRepository, repo.getBranch());
        assertNotIndexed(auto, auto);
        assertNull(projectVersionCacheManager
                .getDesignVersionOfDeployedProject(new AProject(repo, "Auto", auto.getVersion())));
    }

    /** A repository without branches tells only its whole history, which is read when the project has a new version. */
    @Test
    void readsTheHistoryOfAProjectWithoutBranchesOnlyWhenItsVersionChanges() throws IOException {
        var repository = mock(Repository.class);
        when(repository.getId()).thenReturn("db");
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setVersions(true).build());
        var project = mock(AProject.class);
        when(project.getRepository()).thenReturn(repository);
        when(project.getBusinessName()).thenReturn("Auto");
        when(project.getFolderPath()).thenReturn("Auto");
        when(project.getRealPath()).thenReturn("Auto");
        var version = createFileData("Auto", "1");
        version.setVersion("1");
        version.setModifiedAt(new Date(1_000));
        when(project.getFileData()).thenReturn(version);
        when(repository.listHistory("Auto")).thenReturn(List.of(version));
        var designRepository = mock(DesignTimeRepository.class);
        doReturn(List.of(project)).when(designRepository).getProjects();
        var historic = mock(AProject.class);
        when(designRepository.getProjectByPath("db", "", "Auto", "1")).thenReturn(historic);
        var monitor = spy(projectVersionCacheMonitor);
        monitor.setDesignRepository(designRepository);
        monitor.setEnabled(true);
        doReturn(true).when(monitor).cacheProjectVersion(eq(historic), any(), any());

        monitor.run();
        projectVersionCacheDB.setCacheCalculatedState(false);
        monitor.run();

        verify(repository, times(1)).listHistory("Auto");
        verify(monitor, times(1)).cacheProjectVersion(eq(historic), any(), any());
    }

    /**
     * The project has the content it had when it was indexed, and two more revisions. The three commits can have the
     * same time, as Git keeps it in seconds.
     */
    @Test
    void cachesAChangeThatWasRevertedBeforeTheIndexWasBuilt() throws IOException {
        monitor("Auto");
        save("Auto/rules", "1");
        projectVersionCacheMonitor.run();

        var changed = save("Auto/rules", "2");
        save("Auto/rules", "1");
        // The project list still tells the state before the change: the projects folder is the same
        save("notes.txt", "1");
        rebuildTheIndex();

        assertDesignVersion(changed, changed);
    }

    /** A new branch has the content of the home branch, and a change and its revert that the home branch lacks. */
    @Test
    void cachesAChangeThatABranchReverted() throws IOException {
        var auto = save("Auto/rules", "1");
        repo.createRepositoryBranch("feature", auto.getVersion());
        var feature = repo.forBranch("feature");
        var changed = save(feature, "Auto/rules", "2");
        save(feature, "Auto/rules", "1");
        monitor("Auto", feature);

        projectVersionCacheMonitor.run();

        assertDesignVersion(changed, changed);
    }

    /** A branch that leaves the project as it is has no revision of it that the home branch lacks. */
    @Test
    void readsNoRevisionOfAProjectThatABranchLeavesAsItIs() throws IOException {
        var auto = save("Auto/rules", "1");
        repo.createRepositoryBranch("feature", auto.getVersion());
        var feature = spy(repo.forBranch("feature"));
        var other = save(feature, "Home/rules", "1").getVersion();
        var main = save("Auto/rules", "2").getVersion();
        var designRepository = monitor("Auto", feature);

        projectVersionCacheMonitor.run();
        verify(feature).listNewRevisions("Auto", List.of(main), other);
        assertRevisionsRead(2, designRepository, repo.getBranch());
        assertRevisionsRead(0, designRepository, "feature");

        var changed = save(feature, "Auto/rules", "3").getVersion();
        rebuildTheIndex();
        verify(feature).listNewRevisions("Auto", List.of(other, main), changed);
        assertRevisionsRead(2, designRepository, repo.getBranch());
        assertRevisionsRead(1, designRepository, "feature");
        var found = projectVersionCacheManager
                .getDesignVersionOfDeployedProject(new AProject(feature, "Auto", changed));
        assertEquals(changed, found.version());
    }

    /** A history that could not be read is not taken for one without revisions. */
    @Test
    void readsTheHistoryAgainAfterItCouldNotBeRead() throws IOException {
        repo = spy(repo);
        monitor("Auto");
        var auto = save("Auto/rules", "1");
        doThrow(new IOException("The repository is not reachable")).doCallRealMethod()
                .when(repo)
                .listNewRevisions(eq("Auto"), any(), any());

        projectVersionCacheMonitor.run();
        rebuildTheIndex();

        assertDesignVersion(auto, auto);
    }

    private FileData save(String path, String content) throws IOException {
        return save(repo, path, content);
    }

    private FileData save(Repository repository, String path, String content) throws IOException {
        return repository.save(createFileData(path, content), IOUtils.toInputStream(content));
    }

    /** Lets the monitor index the project held by the base branch of the Git repository and the given ones. */
    private DesignTimeRepository monitor(String name, BranchRepository... others) throws IOException {
        var designRepository = designRepositoryOf(name, others);
        projectVersionCacheMonitor.setDesignRepository(designRepository);
        projectVersionCacheMonitor.setEnabled(true);
        return designRepository;
    }

    private void rebuildTheIndex() throws IOException {
        projectVersionCacheDB.setCacheCalculatedState(false);
        projectVersionCacheMonitor.run();
    }

    /** A deployment of the project as the deployed revision holds it is found built from the expected one. */
    private void assertDesignVersion(FileData expected, FileData deployed) throws IOException {
        var found = projectVersionCacheManager
                .getDesignVersionOfDeployedProject(new AProject(repo, "Auto", deployed.getVersion()));
        assertEquals(expected.getVersion(), found.version());
        assertEquals(expected.getModifiedAt(), new Date(found.createdAt().getTime()));
    }

    /** The commit is no version of the project, neither with its own date nor with the one of the latest change. */
    private void assertNotIndexed(FileData commit, FileData latestChange) throws IOException {
        for (var date : List.of(commit.getModifiedAt(), latestChange.getModifiedAt())) {
            assertNull(projectVersionCacheDB
                    .getHash("Auto", commit.getVersion(), date, ProjectVersionH2CacheDB.RepoType.DESIGN));
        }
    }

    /** The design repository with one project, held by the base branch of the Git repository and the given ones. */
    private DesignTimeRepository designRepositoryOf(String name, BranchRepository... others) throws IOException {
        var branches = new HashMap<String, BranchRepository>();
        branches.put(repo.getBranch(), repo);
        for (var other : others) {
            branches.put(other.getBranch(), other);
        }
        // The project list keeps its projects while the projects folder stays the same
        var projects = new HashMap<String, AProject>();
        branches.forEach((branch, repository) -> projects.put(branch, new AProject(repository, name)));
        var designRepository = mock(DesignTimeRepository.class);
        when(designRepository.getProjects()).thenAnswer(invocation -> List.of(new AProject(repo, name)));
        when(designRepository.getBranchedProject("design", name)).thenAnswer(invocation -> {
            var entries = new HashMap<String, BranchedProject.BranchEntry>();
            repo.getBranchStatuses(branches.keySet()).forEach((branch, status) -> entries.put(branch,
                    new BranchedProject.BranchEntry(projects.get(branch), status, null)));
            return Optional.of(BranchedProject.create(name, repo.getBranch(), entries));
        });
        when(designRepository.getProjectByPath(eq("design"), anyString(), eq(name), anyString()))
                .thenAnswer(invocation -> new AProject(branches.get(invocation.<String>getArgument(1)),
                        name,
                        invocation.getArgument(3)));
        return designRepository;
    }

    @Test
    void keepsTheIndexIncompleteWhenTheDesignRepositoryChangesWhileItIsBuilt() {
        var designRepository = mock(DesignTimeRepository.class);
        var listener = ArgumentCaptor.forClass(DesignTimeRepositoryListener.class);
        projectVersionCacheManager.setDesignRepository(designRepository);
        projectVersionCacheManager.afterPropertiesSet();
        verify(designRepository).addListener(listener.capture());
        // A commit lands while the monitor reads the projects
        when(designRepository.getProjects()).thenAnswer(invocation -> {
            listener.getValue().onRepositoryModified();
            return List.of();
        });
        projectVersionCacheMonitor.setDesignRepository(designRepository);
        projectVersionCacheMonitor.setEnabled(true);

        projectVersionCacheMonitor.run();
        assertFalse(projectVersionCacheManager.isCacheCalculated(), "a revision of the change may be missing");

        when(designRepository.getProjects()).thenReturn(List.of());
        projectVersionCacheMonitor.run();
        assertTrue(projectVersionCacheManager.isCacheCalculated(), "built again with no change meanwhile");
    }

    private Repository createRepository(File local) {
        return new GitRepositoryFactory().create(s -> switch (s) {
            case "id" -> "design";
            case "uri" -> local.toURI().toString();
            case "local-repositories-folder" -> localRepositoriesFolder.getAbsolutePath();
            default -> null;
        });
    }

    private FileData createFileData(String path, String text) {
        var fileData = new FileData();
        fileData.setName(path);
        fileData.setSize(text.length());
        fileData.setComment(text + "-comment");
        fileData.setAuthor(new UserInfo("DEFAULT", "DEFAULT@email", "Default"));
        return fileData;
    }
}
