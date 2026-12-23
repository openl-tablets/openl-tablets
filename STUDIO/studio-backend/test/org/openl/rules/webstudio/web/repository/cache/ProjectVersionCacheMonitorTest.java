package org.openl.rules.webstudio.web.repository.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    @Test
    void aDeployedProjectWithoutVersionHasNoDesignVersion() throws IOException {
        var project = mock(AProject.class);

        assertNull(projectVersionCacheManager.getDesignVersionOfDeployedProject(project));
        projectVersionCacheDB.closeDb();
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
        projectVersionCacheDB.closeDb();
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
        projectVersionCacheDB.closeDb();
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
        projectVersionCacheDB.closeDb();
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
        projectVersionCacheDB.closeDb();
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
        when(branchRepository.listHistory("mapped/Pricing")).thenReturn(List.of(versionData));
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
                                new BranchedProject.BranchEntry(branchProject, mock(BranchStatus.class), null)))));
        when(designRepository.getProjectByPath("design", "feature/rates", "mapped/Pricing", "revision-1"))
                .thenReturn(historicProject);

        var monitor = spy(new ProjectVersionCacheMonitor(new SimpleGrantedAuthority("Administrators")));
        monitor.setProjectVersionCacheDB(cacheDB);
        monitor.setProjectVersionCacheManager(cacheManager);
        monitor.setDesignRepository(designRepository);
        monitor.setEnabled(true);
        doNothing().when(monitor)
                .cacheProjectVersion(eq(historicProject), eq(ProjectVersionH2CacheDB.RepoType.DESIGN), any());

        monitor.run();

        verify(branchProject, never()).getVersions();
        verify(branchRepository).listHistory("mapped/Pricing");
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
        projectVersionCacheMonitor.setDesignRepository(designRepositoryOf("Auto"));
        projectVersionCacheMonitor.setEnabled(true);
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
        projectVersionCacheDB.closeDb();
    }

    /** The index holds the revision of the project before the commit of another project becomes the head. */
    @Test
    void addsNoVersionOfTheProjectForACommitOfAnotherProject() throws IOException {
        projectVersionCacheMonitor.setDesignRepository(designRepositoryOf("Auto"));
        projectVersionCacheMonitor.setEnabled(true);
        var auto = save("Auto/rules", "1");
        projectVersionCacheMonitor.run();

        var home = save("Home/rules", "1");
        rebuildTheIndex();

        assertNotIndexed(home, auto);
        assertDesignVersion(auto, auto);
        projectVersionCacheDB.closeDb();
    }

    private FileData save(String path, String content) throws IOException {
        return repo.save(createFileData(path, content), IOUtils.toInputStream(content));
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

    /** The design repository with one project, read from the Git repository in its only branch. */
    private DesignTimeRepository designRepositoryOf(String name) throws IOException {
        var designRepository = mock(DesignTimeRepository.class);
        when(designRepository.getProjects()).thenAnswer(invocation -> List.of(new AProject(repo, name)));
        when(designRepository.getBranchedProject("design", name))
                .thenAnswer(invocation -> Optional.of(BranchedProject.create(name,
                        repo.getBranch(),
                        Map.of(repo.getBranch(),
                                new BranchedProject.BranchEntry(new AProject(repo, name),
                                        mock(BranchStatus.class),
                                        null)))));
        when(designRepository.getProjectByPath(eq("design"), anyString(), eq(name), anyString()))
                .thenAnswer(invocation -> new AProject(repo, name, invocation.getArgument(3)));
        return designRepository;
    }

    @Test
    void keepsTheIndexIncompleteWhenTheDesignRepositoryChangesWhileItIsBuilt() throws IOException {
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
        projectVersionCacheDB.closeDb();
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
