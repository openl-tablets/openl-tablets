package org.openl.rules.workspace.dtr.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentMatchers;
import org.springframework.core.env.PropertyResolver;

import org.openl.rules.common.impl.CommonVersionImpl;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.BranchTreeRevision;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Listener;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.workspace.ProjectIds;
import org.openl.rules.workspace.StaleIds;
import org.openl.rules.workspace.dtr.BranchedProjectIndexService;
import org.openl.rules.workspace.dtr.DesignTimeRepositoryListener;
import org.openl.rules.workspace.dtr.FolderMapper;
import org.openl.rules.workspace.dtr.ProjectsChangedOutside;
import org.openl.rules.workspace.dtr.RepositoryProjects;

class DesignTimeRepositoryImplTest {

    @Test
    void appliesGlobalExcelFileProjectDiscoverySetting(@TempDir Path root) throws Exception {
        var project = root.resolve("upload/rates.xlsx");
        Files.createDirectories(project.getParent());
        Files.writeString(project, "test");

        var values = fileRepositorySettings(root);
        var designRepository = designRepositoryWith(values);

        try (var repository = designRepository.createRepo("design", "DESIGN/")) {
            assertTrue(repository.listFolders("DESIGN/").isEmpty(),
                    "Excel-only project discovery must be disabled by default");
        }

        values.put("repository.design.project.detect-by-excel-files", "true");
        try (var repository = designRepository.createRepo("design", "DESIGN/")) {
            assertTrue(repository.listFolders("DESIGN/").isEmpty(),
                    "A repository-specific setting must not enable Excel-only project discovery");
        }

        values.put("project.detect-by-excel-files", "true");
        try (var repository = designRepository.createRepo("design", "DESIGN/")) {
            assertEquals(1, repository.listFolders("DESIGN/").size(),
                    "The global setting must enable Excel-only project discovery");
        }
    }

    /** A project folder deleted on disk is told to the listeners once a listing scans the repository again. */
    @Test
    void tellsTheListenersOfAProjectRemovedOutside(@TempDir Path root) throws Exception {
        for (var project : List.of("alpha/proj-a", "beta/proj-b")) {
            Files.createDirectories(root.resolve(project));
            Files.writeString(root.resolve(project + "/rules.xml"), "<project/>");
        }
        var designRepository = designRepositoryWith(fileRepositorySettings(root));
        var told = new ArrayList<ProjectsChangedOutside>();
        designRepository.addListener(new DesignTimeRepositoryListener() {
            @Override
            public void onRepositoryModified() {
                // Only the projects changed outside are of interest here
            }

            @Override
            public void onProjectsChangedOutside(ProjectsChangedOutside changes) {
                told.add(changes);
            }
        });

        try (var repository = designRepository.createRepo("design", "DESIGN/")) {
            assertEquals(2, repository.listFolders("DESIGN/").size());
            Files.delete(root.resolve("beta/proj-b/rules.xml"));
            Files.delete(root.resolve("beta/proj-b"));

            assertEquals(1, repository.listFolders("DESIGN/").size());
        }

        assertEquals(List.of(new ProjectsChangedOutside("design",
                List.of(),
                List.of(new ProjectsChangedOutside.Project("proj-b", "beta/proj-b")))), told);
    }

    /** The settings of a design repository on the file system, in the folder given; the test may change them. */
    private static Map<String, String> fileRepositorySettings(Path root) {
        return new HashMap<>(Map.of("repository.design.factory", "repo-file",
                "repository.design.name", "Design",
                "repository.design.uri", root.toString()));
    }

    /** A design repository read with the settings given, as they are when it reads them. */
    private static DesignTimeRepositoryImpl designRepositoryWith(Map<String, String> settings) {
        var properties = mock(PropertyResolver.class);
        when(properties.getProperty(anyString())).thenAnswer(invocation -> settings.get(invocation.getArgument(0)));
        return new DesignTimeRepositoryImpl(properties);
    }

    @Test
    void resolvesListedProjectVersionOnlyOnDemand() {
        var repository = mock(Repository.class);
        var fileData = mock(FileData.class);
        when(fileData.getName()).thenReturn("DESIGN/Rates");
        when(fileData.getVersion()).thenReturn("revision");

        var project = new AProject(repository, fileData);

        verify(fileData, never()).getVersion();
        assertEquals("revision", project.getHistoryVersion());
        assertEquals("revision", project.getHistoryVersion());
        verify(fileData).getVersion();
    }

    @Test
    void listsAProjectThatExistsOnlyInANonBaseBranch() throws Exception {
        var root = branchRepository("main");
        var main = branchRepository("main");
        var feature = branchRepository("feature/rates");
        var branchOnly = mock(FileData.class);
        when(branchOnly.getName()).thenReturn("DESIGN/Rates");
        var created = fileData("DESIGN/Created");
        when(root.listFolders("DESIGN/")).thenReturn(List.of());
        when(root.listBranches()).thenReturn(List.of("main", "feature/rates"));
        when(root.getBranchStatuses(anyCollection())).thenAnswer(invocation -> statuses(invocation.getArgument(0)));
        var treeGeneration = new AtomicInteger();
        when(root.getBranchTreeRevisions(anyCollection(), anyString()))
                .thenAnswer(invocation -> revisions(invocation.getArgument(0), treeGeneration.incrementAndGet()));
        when(root.forBranch("main")).thenReturn(main);
        when(root.forBranch("feature/rates")).thenReturn(feature);
        when(main.listFolders("DESIGN/")).thenReturn(List.of());
        when(feature.listFolders("DESIGN/")).thenReturn(List.of(branchOnly), List.of(branchOnly, created));

        var properties = mock(PropertyResolver.class);
        when(properties.getProperty("design-repository-configs")).thenReturn("design");
        when(properties.getProperty("repository.design.base.path")).thenReturn("DESIGN");
        try (var index = new BranchedProjectIndexService()) {
            var repository = new TestDesignTimeRepository(properties, index, root);
            initAndAwaitIndex(repository);

            assertEquals(List.of("Rates"),
                    repository.getProjects().stream().map(AProject::getBusinessName).toList());
            // The paired view answers what the two reads answer, so a caller that needs both reads once.
            var listed = repository.getDesignProjects();
            assertEquals(repository.getProjects().stream().map(AProject::getName).toList(),
                    listed.stream().map(designProject -> designProject.project().getName()).toList());
            assertEquals(repository.getBranchedProject("design", "Rates").orElseThrow().entries().keySet(),
                    listed.iterator().next().branches().entries().keySet());
            var project = repository.getBranchedProject("design", "Rates").orElseThrow();
            assertEquals("feature/rates", project.homeBranch());
            assertEquals(List.of("feature/rates"), List.copyOf(project.entries().keySet()));
            assertEquals("feature/rates",
                    ((BranchRepository) repository.getProject("design", "Rates").getRepository()).getBranch());
            assertEquals("feature/rates",
                    ((BranchRepository) repository.getProject("design", "Rates", "feature/rates")
                            .getRepository()).getBranch());
            assertTrue(repository.hasProject("design", "Rates"));
            // The cached projects are found by their ids, which their folders tell.
            assertEquals("Rates", repository.getProjectById(ProjectIds.of("design", "DESIGN/Rates"))
                    .orElseThrow()
                    .getBusinessName());
            assertTrue(repository.getProjectById(ProjectIds.of("design", "DESIGN/Other")).isEmpty());
            // What a merge changes is told by the projects each branch holds.
            assertEquals(List.of("DESIGN/Rates"),
                    repository.getBranchProjects("design", "feature/rates").stream().map(AProject::getRealPath).toList());
            assertEquals(List.of(), repository.getBranchProjects("design", "main"));
            assertEquals(List.of(), repository.getBranchProjects("other", "feature/rates"));
            assertEquals(BranchedProjectIndexService.IndexState.READY,
                    repository.getProjectIndexHealth("design").orElseThrow().state());
            // A repository indexed whole lists every project once for each branch holding it.
            var inAllBranches = repository.getProjectsInAllBranches("design");
            assertTrue(inAllBranches.complete());
            assertEquals(List.of("DESIGN/Rates"),
                    inAllBranches.projects().stream().map(AProject::getRealPath).toList());
            assertEquals(RepositoryProjects.UNKNOWN, repository.getProjectsInAllBranches("other"));
            var historical = repository.getProjectByPath("design", "feature/rates", "DESIGN/Rates", "revision");
            assertEquals("feature/rates", ((BranchRepository) historical.getRepository()).getBranch());
            assertEquals("DESIGN/Rates", historical.getRealPath());
            repository.refreshBranch("design", "feature/rates").toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertEquals("Created", repository.getProject("design", "Created").getBusinessName());
            repository.refresh();

            verify(branchOnly, never()).getVersion();
            repository.destroy();
        }
    }

    @Test
    void keepsRequestedBranchWhenResolvingHistoryWithoutCurrentMembership() throws Exception {
        var root = branchRepository("main");
        var main = branchRepository("main");
        var feature = branchRepository("feature/rates");
        when(root.listFolders("DESIGN/")).thenReturn(List.of());
        when(root.listBranches()).thenReturn(List.of("main", "feature/rates"));
        when(root.getBranchStatuses(anyCollection())).thenAnswer(invocation -> statuses(invocation.getArgument(0)));
        when(root.getBranchTreeRevisions(anyCollection(), anyString()))
                .thenAnswer(invocation -> revisions(invocation.getArgument(0), 1));
        when(root.forBranch("main")).thenReturn(main);
        when(root.forBranch("feature/rates")).thenReturn(feature);
        when(main.listFolders("DESIGN/")).thenReturn(List.of(fileData("DESIGN/Rates")));
        when(main.forBranch("feature/rates")).thenReturn(feature);
        when(feature.listFolders("DESIGN/")).thenReturn(List.of());

        var properties = mock(PropertyResolver.class);
        when(properties.getProperty("design-repository-configs")).thenReturn("design");
        when(properties.getProperty("repository.design.base.path")).thenReturn("DESIGN");
        try (var index = new BranchedProjectIndexService()) {
            var repository = new TestDesignTimeRepository(properties, index, root);
            initAndAwaitIndex(repository);

            var historical = repository.getProjectByPath("design",
                    "feature/rates",
                    "DESIGN/Rates",
                    "revision");

            assertSame(feature, historical.getRepository());
            verify(main).forBranch("feature/rates");
            repository.destroy();
        }
    }

    @Test
    void resolvesBranchedMappedProjectByBusinessName() throws Exception {
        var root = mappedBranchRepository("main");
        var feature = mappedBranchRepository("feature/rates");
        when(root.listBranches()).thenReturn(List.of("feature/rates"));
        when(root.getBranchStatuses(anyCollection())).thenAnswer(invocation -> statuses(invocation.getArgument(0)));
        when(root.getBranchTreeRevisions(anyCollection(), anyString()))
                .thenAnswer(invocation -> revisions(invocation.getArgument(0), 1));
        when(root.forBranch("feature/rates")).thenReturn(feature);
        when(feature.listFolders("DESIGN/")).thenReturn(List.of(fileData("DESIGN/Rates:path-hash")));

        var properties = mock(PropertyResolver.class);
        when(properties.getProperty("design-repository-configs")).thenReturn("design");
        when(properties.getProperty("repository.design.base.path")).thenReturn("DESIGN");
        try (var index = new BranchedProjectIndexService()) {
            var repository = new TestDesignTimeRepository(properties, index, root);
            initAndAwaitIndex(repository);

            var project = repository.getBranchedProject("design", "rates").orElseThrow();

            assertEquals("Rates:path-hash", project.name());
            assertEquals("feature/rates", project.homeBranch());
            assertEquals("Rates", repository.getProject("design", "rates").getBusinessName());
            assertTrue(repository.hasProject("design", "rates"));
            repository.destroy();
        }
    }

    @Test
    void findsTheFolderByTheNameAnyOfItsBranchesShowsItUnder() throws Exception {
        // One folder, named differently per branch: its descriptor carries another name there, and a caller
        // holding the name of either branch must still reach the same project.
        var folder = "a".repeat(64);
        var homeName = "Quoting:" + folder;
        var sideName = "QuotingLegacy:" + folder;
        var root = mappedBranchRepository("main");
        var side = mappedBranchRepository("side");
        when(root.listBranches()).thenReturn(List.of("main", "side"));
        when(root.getBranchStatuses(anyCollection())).thenAnswer(invocation -> statuses(invocation.getArgument(0)));
        when(root.getBranchTreeRevisions(anyCollection(), anyString()))
                .thenAnswer(invocation -> revisions(invocation.getArgument(0), 1));
        when(root.forBranch("main")).thenReturn(root);
        when(root.forBranch("side")).thenReturn(side);
        when(root.listFolders("DESIGN/")).thenReturn(List.of(fileData("DESIGN/" + homeName)));
        when(side.listFolders("DESIGN/")).thenReturn(List.of(fileData("DESIGN/" + sideName)));

        var properties = mock(PropertyResolver.class);
        when(properties.getProperty("design-repository-configs")).thenReturn("design");
        when(properties.getProperty("repository.design.base.path")).thenReturn("DESIGN");
        try (var index = new BranchedProjectIndexService()) {
            var repository = new TestDesignTimeRepository(properties, index, root);
            initAndAwaitIndex(repository);

            var byHomeName = repository.getBranchedProject("design", homeName).orElseThrow();
            var bySideName = repository.getBranchedProject("design", sideName).orElseThrow();

            assertSame(byHomeName, bySideName, "One folder is one project, whatever a branch calls it.");
            assertEquals(Set.of("main", "side"), byHomeName.entries().keySet());
            // The plain project lookups answer the name of either branch as well.
            assertSame(byHomeName.homeEntry().project(), repository.getProject("design", sideName));
            assertTrue(repository.hasProject("design", sideName));
            // A name without a folder still resolves the way it always did.
            assertTrue(repository.getBranchedProject("design", "Quoting").isPresent());
            assertTrue(repository.hasProject("design", "Quoting"));
            // The folder decides, so a name carrying another folder is another project.
            assertTrue(repository.getBranchedProject("design", "Quoting:" + "b".repeat(64)).isEmpty());
            assertFalse(repository.hasProject("design", "Quoting:" + "b".repeat(64)));
            repository.destroy();
        }
    }

    @Test
    void keepsConfiguredBranchFallbackWhenInitialIndexingFails() throws Exception {
        var root = branchRepository("main");
        when(root.listFolders("DESIGN/")).thenReturn(List.of(fileData("DESIGN/Rates")));
        when(root.listBranches()).thenThrow(new IOException("Provider credentials leaked here"));

        var properties = mock(PropertyResolver.class);
        when(properties.getProperty("design-repository-configs")).thenReturn("design");
        when(properties.getProperty("repository.design.base.path")).thenReturn("DESIGN");
        try (var index = new BranchedProjectIndexService()) {
            var repository = new TestDesignTimeRepository(properties, index, root);
            initAndAwaitIndex(repository);

            assertEquals(List.of("Rates"),
                    repository.getProjects().stream().map(AProject::getBusinessName).toList());
            var health = repository.getProjectIndexHealth("design").orElseThrow();
            assertEquals(BranchedProjectIndexService.IndexState.DEGRADED, health.state());
            assertEquals("Repository branches cannot be indexed.", health.lastError());
            // A branch not read may hold a project the fallback does not list: the projects listed exist all the same.
            var listed = repository.getProjectsInAllBranches("design");
            assertFalse(listed.complete());
            assertEquals(List.of("DESIGN/Rates"), listed.projects().stream().map(AProject::getRealPath).toList());
            repository.destroy();
        }
    }

    @Test
    void keepsConfiguredBranchFallbackWhenTheFirstBuildIndexesNoBranch() throws Exception {
        var root = branchRepository("main");
        when(root.listFolders("DESIGN/")).thenReturn(List.of(fileData("DESIGN/Rates")));
        when(root.listBranches()).thenReturn(List.of("main", "feature/rates"));
        when(root.getBranchStatuses(anyCollection())).thenAnswer(invocation -> statuses(invocation.getArgument(0)));
        when(root.getBranchTreeRevisions(anyCollection(), anyString()))
                .thenThrow(new IOException("Provider credentials leaked here"));

        var properties = mock(PropertyResolver.class);
        when(properties.getProperty("design-repository-configs")).thenReturn("design");
        when(properties.getProperty("repository.design.base.path")).thenReturn("DESIGN");
        try (var index = new BranchedProjectIndexService()) {
            var repository = new TestDesignTimeRepository(properties, index, root);
            initAndAwaitIndex(repository);

            // The build published a snapshot holding no branch at all, so the configured-branch listing must
            // still be shown rather than an empty workspace.
            assertEquals(List.of("Rates"),
                    repository.getProjects().stream().map(AProject::getBusinessName).toList());
            assertEquals(BranchedProjectIndexService.IndexState.DEGRADED,
                    repository.getProjectIndexHealth("design").orElseThrow().state());
            repository.destroy();
        }
    }

    @Test
    void retainsNonBranchRepositoryBehaviourAndReportsRefreshFailure() throws Exception {
        var repositoryListener = new AtomicReference<Listener>();
        var root = repositoryWithoutBranches(repositoryListener);
        when(root.list("DESIGN/"))
                .thenReturn(List.of(fileData("DESIGN/Rates")))
                .thenThrow(new IOException("Repository unavailable"));
        var designRepository = designRepositoryOf(root);
        var notifications = new AtomicInteger();
        designRepository.addListener(notifications::incrementAndGet);
        designRepository.init();

        var listed = designRepository.getProject("design", "Rates");
        assertSame(listed, designRepository.getProjects("design").getFirst());
        assertTrue(designRepository.hasProject("design", "Rates"));
        assertFalse(designRepository.hasProject("design", "Missing"));
        assertTrue(designRepository.getBranchedProject("design", "Rates").isEmpty());
        // A repository without branches lists its projects with no branch entries behind them.
        var withoutBranches = designRepository.getDesignProjects().iterator().next();
        assertSame(listed, withoutBranches.project());
        assertNull(withoutBranches.branches());
        assertTrue(designRepository.getProjectIndexHealth("design").isEmpty());
        assertEquals(new RepositoryProjects(List.of(listed), true), designRepository.getProjectsInAllBranches("design"));
        assertEquals("DESIGN/Rates",
                designRepository.getProjectByPath("design", null, "DESIGN/Rates", "revision").getRealPath());
        assertNull(designRepository.getProjectByPath("design", null, "DESIGN/Missing", "revision"));
        // A version of a project is read once and kept, and none is read from a repository that is not set.
        var version = designRepository.getProject("design", "Rates", new CommonVersionImpl("revision"));
        assertEquals("revision", version.getHistoryVersion());
        assertSame(version, designRepository.getProject("design", "Rates", new CommonVersionImpl("revision")));
        assertNull(designRepository.getProject("absent", "Rates", new CommonVersionImpl("revision")));

        repositoryListener.get().onChange();
        assertEquals(1, notifications.get());
        assertTrue(designRepository.getProjects().isEmpty());
        // A repository that cannot be read is not listed whole.
        assertEquals(RepositoryProjects.UNKNOWN, designRepository.getProjectsInAllBranches("design"));

        designRepository.destroy();
        verify(root).setListener(isNull());
        verify(root).close();
    }

    @Test
    void learnsWhatBecameOfTheProjectsAListingNoLongerShows() throws Exception {
        var repositoryListener = new AtomicReference<Listener>();
        var root = repositoryWithoutBranches(repositoryListener);
        when(root.list("DESIGN/"))
                .thenReturn(List.of(fileData("DESIGN/Rates"), fileData("DESIGN/Auto")))
                .thenThrow(new IOException("Repository unavailable"))
                .thenReturn(List.of(fileData("DESIGN/archive/Rates")));
        var designRepository = designRepositoryOf(root);
        designRepository.init();
        var rates = designRepository.getProject("design", "Rates").getProjectId();
        var auto = designRepository.getProject("design", "Auto").getProjectId();

        // A listing that cannot be read tells of no deletion.
        repositoryListener.get().onChange();
        assertTrue(designRepository.getProjectIdChange(rates).isEmpty());
        assertTrue(designRepository.getProjectIdChange(auto).isEmpty());

        repositoryListener.get().onChange();
        var moved = designRepository.getProjects("design").getFirst().getProjectId();
        assertEquals(Optional.of(new StaleIds.Moved<>(moved)), designRepository.getProjectIdChange(rates));
        assertEquals(Optional.of(new StaleIds.Deleted<>()), designRepository.getProjectIdChange(auto));
        assertTrue(designRepository.getProjectIdChange(moved).isEmpty());

        designRepository.destroy();
    }

    /** A repository without branches or folders, which hands its listener to the test. */
    private static BranchRepository repositoryWithoutBranches(AtomicReference<Listener> listener) {
        var repository = mock(BranchRepository.class);
        when(repository.getId()).thenReturn("design");
        when(repository.getName()).thenReturn("Design");
        when(repository.supports())
                .thenReturn(new FeaturesBuilder(repository).setBranches(false).setVersions(true).build());
        doAnswer(invocation -> {
            listener.set(invocation.getArgument(0));
            return null;
        }).when(repository).setListener(ArgumentMatchers.nullable(Listener.class));
        return repository;
    }

    /** The design repositories of the one repository, whose projects lie under {@code DESIGN/}. */
    private static TestDesignTimeRepository designRepositoryOf(Repository repository) {
        var properties = mock(PropertyResolver.class);
        when(properties.getProperty("design-repository-configs")).thenReturn("design");
        when(properties.getProperty("repository.design.base.path")).thenReturn("DESIGN");
        return new TestDesignTimeRepository(properties, new BranchedProjectIndexService(), repository);
    }

    private static BranchRepository branchRepository(String branch) {
        var repository = mock(BranchRepository.class);
        when(repository.getId()).thenReturn("design");
        when(repository.getName()).thenReturn("Design");
        when(repository.getBranch()).thenReturn(branch);
        when(repository.getBaseBranch()).thenReturn("main");
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository)
                .setFolders(true)
                .setVersions(true)
                .setBranches(true)
                .build());
        return repository;
    }

    private static BranchRepository mappedBranchRepository(String branch) {
        var repository = mock(BranchRepository.class, withSettings().extraInterfaces(FolderMapper.class));
        when(repository.getId()).thenReturn("design");
        when(repository.getName()).thenReturn("Design");
        when(repository.getBranch()).thenReturn(branch);
        when(repository.getBaseBranch()).thenReturn("main");
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository)
                .setFolders(true)
                .setVersions(true)
                .setBranches(true)
                .setMappedFolders(true)
                .build());
        var mapper = (FolderMapper) repository;
        when(mapper.getRealPath(anyString())).thenAnswer(invocation -> {
            // A mapped name ends with the hash of the folder, so the name each branch shows a project under
            // leads to the one folder that holds it.
            String path = invocation.getArgument(0);
            var folder = path.lastIndexOf(':');
            return folder < 0 ? path : "physical/" + path.substring(folder + 1);
        });
        when(mapper.getBusinessName(anyString())).thenAnswer(invocation -> {
            String path = invocation.getArgument(0);
            var suffix = path.indexOf(':');
            return suffix < 0 ? path : path.substring(0, suffix);
        });
        return repository;
    }

    /**
     * Starts the repository and waits until its index build settles.
     *
     * <p>A build publishes twice: first the default branch's projects mapped across the branches that hold them,
     * then the complete snapshot, which also lists the projects living only on other branches and merges the name
     * each branch shows a folder under. Asserting on the first one reads a half-built index.
     *
     * <p>A build that cannot read the repository settles as degraded and publishes no further snapshot, so both
     * outcomes end the wait.
     */
    private static void initAndAwaitIndex(TestDesignTimeRepository repository) throws InterruptedException {
        var settled = new CountDownLatch(1);
        repository.addListener(() -> {
            if (repository.getProjectIndexHealth("design")
                    .filter(health -> health.state() != BranchedProjectIndexService.IndexState.INDEXING)
                    .isPresent()) {
                settled.countDown();
            }
        });
        repository.init();
        assertTrue(settled.await(5, TimeUnit.SECONDS), "The index build did not settle.");
    }

    private static FileData fileData(String path) {
        var fileData = new FileData();
        fileData.setName(path);
        return fileData;
    }

    private static Map<String, BranchStatus> statuses(Collection<String> branches) {
        return branches.stream().collect(Collectors.toMap(
                branch -> branch,
                branch -> new BranchStatus(
                        new UserInfo("author"),
                        Instant.parse("2026-07-29T10:00:00Z"),
                        "message",
                        branch + "-revision",
                        false)));
    }

    private static Map<String, BranchTreeRevision> revisions(Collection<String> branches, int generation) {
        return branches.stream().collect(Collectors.toMap(
                branch -> branch,
                branch -> new BranchTreeRevision(branch + "-revision", branch + "-tree-" + generation)));
    }

    private static final class TestDesignTimeRepository extends DesignTimeRepositoryImpl {
        private final Repository repository;

        private TestDesignTimeRepository(PropertyResolver properties,
                                         BranchedProjectIndexService index,
                                         Repository repository) {
            super(properties, index);
            this.repository = repository;
        }

        @Override
        protected Repository createRepo(String configName, String baseFolder) {
            return repository;
        }
    }
}
