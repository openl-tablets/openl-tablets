package org.openl.rules.workspace.dtr.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchTreeRevision;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileChange;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Listener;
import org.openl.rules.repository.api.MergeOutcome;
import org.openl.rules.repository.api.MergeScope;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.RevisionChanges;
import org.openl.rules.repository.api.UnmergedChanges;
import org.openl.rules.repository.file.FileSystemRepository;
import org.openl.rules.workspace.dtr.FolderMapper;
import org.openl.rules.workspace.dtr.ProjectsChangedOutside;
import org.openl.util.FileUtils;

class MappedRepositoryTest {

    @TempDir
    Path root;

    /**
     * A project whose rules.xml has a blank name must be mapped under its folder name.
     *
     * An empty business name later resolves the local workspace path to "/", which escapes the
     * repository root on open. Such a descriptor cannot be produced through the UI, only on disk,
     * so the fallback is verified at the repository level. See {@code ProjectDescriptor#fillProjectName}.
     */
    @Test
    void blankRulesXmlNameFallsBackToFolderName() throws IOException {
        writeProject("no-name-project", "<project><name></name></project>");
        writeProject("absent-name-project", "<project></project>");
        writeProject("named-project", "<project><name>RealName</name></project>");

        var mapped = listMappedFolders("DESIGN/");

        assertEquals(3, mapped.size(), "All projects must be mapped: " + mapped);
        assertTrue(mapped.stream().anyMatch(name -> name.startsWith("DESIGN/no-name-project:")),
                "Blank rules.xml name must fall back to the folder name, but was: " + mapped);
        assertTrue(mapped.stream().anyMatch(name -> name.startsWith("DESIGN/absent-name-project:")),
                "Missing rules.xml name must fall back to the folder name, but was: " + mapped);
        assertTrue(mapped.stream().anyMatch(name -> name.startsWith("DESIGN/RealName:")),
                "Named project must keep its rules.xml name, but was: " + mapped);
    }

    /**
     * A project name with whitespace around or inside it is mapped as the engine reads rules.xml: trimmed, with
     * every run of whitespace collapsed to one space.
     *
     * The workspace finds the descriptor of an opened project by this name, so a name kept as written, such as
     * {@code "Claim PnC Case "}, leaves its modules unreachable.
     */
    @Test
    void rulesXmlNameIsCollapsedAsTheDescriptorReadsIt() throws IOException {
        writeProject("padded", "<project><name> Claim PnC Case </name></project>");
        writeProject("spread", "<project><name>Claim\n\t  Auto</name></project>");
        writeProject("blank", "<project><name>  \n </name></project>");

        var mapped = listMappedFolders("DESIGN/");

        assertEquals(3, mapped.size(), "All projects must be mapped: " + mapped);
        assertTrue(mapped.stream().anyMatch(name -> name.startsWith("DESIGN/Claim PnC Case:")),
                "Spaces around the name must be dropped, but was: " + mapped);
        assertTrue(mapped.stream().anyMatch(name -> name.startsWith("DESIGN/Claim Auto:")),
                "Whitespace inside the name must collapse to one space, but was: " + mapped);
        assertTrue(mapped.stream().anyMatch(name -> name.startsWith("DESIGN/blank:")),
                "A whitespace-only name must fall back to the folder name, but was: " + mapped);
    }

    /**
     * A rules.xml that is not well-formed, such as one still being copied, maps its project under its folder name.
     */
    @Test
    void aDescriptorStillBeingWrittenMapsTheFolderName() throws IOException {
        writeProject("copying", "<?xml version=\"1.0\"?>\n<project>\n    <name>Copied");
        writeProject("named-project", "<project><name>RealName</name></project>");

        var mapped = listMappedFolders("DESIGN/");

        assertEquals(2, mapped.size(), "Both projects must be mapped: " + mapped);
        assertTrue(mapped.stream().anyMatch(name -> name.startsWith("DESIGN/copying:")),
                "An unfinished rules.xml must fall back to the folder name, but was: " + mapped);
    }

    /**
     * A project folder deleted by another program while the mapping is built is left out, and the other projects
     * are still mapped (EPBDS-17364).
     */
    @Test
    void aFolderDeletedWhileTheMappingIsBuiltIsLeftOut() throws IOException {
        writeProject("beta/gone", "<project><name>Gone</name></project>");
        writeProject("alpha/stays", "<project><name>Stays</name></project>");
        var delegate = deletingOnRead("beta/gone/rules.xml", "beta/gone");

        var mapped = MappedRepository.create(delegate, "DESIGN/");
        try {
            var names = mapped.listFolders("DESIGN/").stream().map(FileData::getName).toList();

            assertEquals(1, names.size(), "Only the project that stays must be mapped: " + names);
            assertTrue(names.getFirst().startsWith("DESIGN/Stays:"), "The project that stays: " + names);
        } finally {
            ((Closeable) mapped).close();
        }
    }

    /**
     * A project another program adds to the repository or removes from it is told when the repository tells of the
     * change (EPBDS-17364). The projects of the first scan and a project saved through the mapping itself are not.
     */
    @Test
    void projectsAddedOrRemovedOutsideAreTold() throws Exception {
        writeProject("alpha/proj-a", "<project><name>proj-a</name></project>");
        writeProject("beta/proj-b", "<project><name>proj-b</name></project>");
        var listener = new AtomicReference<Listener>();
        var delegate = watchedRepository(listener);
        delegate.setId("design");
        var told = new ArrayList<ProjectsChangedOutside>();
        try (var mapped = MappedRepository.create(delegate, "DESIGN/", false, told::add)) {
            mapped.setListener(() -> {
            });
            assertEquals(2, mapped.listFolders("DESIGN/").size());
            var failure = new AtomicReference<Exception>();
            saveSecondProject(mapped, failure);
            assertNull(failure.get());
            writeProject("delta/proj-d", "<project><name>proj-d</name></project>");
            Files.delete(root.resolve("beta/proj-b/rules.xml"));
            Files.delete(root.resolve("beta/proj-b"));

            var onChange = Objects.requireNonNull(listener.get(), "The mapped repository listens to the repository");
            onChange.onChange();
            onChange.onChange();
        }

        assertEquals(List.of(new ProjectsChangedOutside("design",
                List.of(new ProjectsChangedOutside.Project("proj-d", "delta/proj-d")),
                List.of(new ProjectsChangedOutside.Project("proj-b", "beta/proj-b")))), told);
    }

    /**
     * A project saved or deleted through the mapping is no change from outside, though the repository tells of the
     * change and is scanned again before the mapping is updated, as a repository on the file system does.
     */
    @Test
    void projectsSavedOrDeletedThroughTheMappingAreNotToldAsChangedOutside() throws Exception {
        writeProject("rules/first", "<project><name>First</name></project>");
        var listener = new AtomicReference<Listener>();
        var delegate = watchedRepository(listener);
        doAnswer(invocation -> {
            var result = invocation.callRealMethod();
            listener.get().onChange();
            return result;
        }).when(delegate).delete(any(FileData.class));
        doAnswer(invocation -> {
            var result = invocation.callRealMethod();
            listener.get().onChange();
            return result;
        }).when(delegate).save(any(FileData.class), any(), any(ChangesetType.class));
        var told = new ArrayList<ProjectsChangedOutside>();
        try (var mapped = MappedRepository.create(delegate, "DESIGN/", false, told::add)) {
            mapped.setListener(() -> {
            });
            var first = mapped.listFolders("DESIGN/").getFirst();
            var failure = new AtomicReference<Exception>();
            saveSecondProject(mapped, failure);
            assertNull(failure.get());

            assertTrue(mapped.delete(first), "The project must be deleted");

            assertEquals(List.of("Second"), businessNames(mapped.listFolders("DESIGN/")));
        }
        assertEquals(List.of(), told);
    }

    /**
     * A project another program deletes right after OpenL Studio saves a file in it is told as removed: a save may
     * only add a project, so it hides no removal.
     */
    @Test
    void aProjectRemovedOutsideRightAfterASaveInItIsTold() throws Exception {
        writeProject("rules/first", "<project><name>First</name></project>");
        var listener = new AtomicReference<Listener>();
        var delegate = watchedRepository(listener);
        delegate.setId("design");
        doAnswer(invocation -> {
            var result = invocation.callRealMethod();
            listener.get().onChange();
            return result;
        }).when(delegate).save(any(FileData.class), any(), any(ChangesetType.class));
        var told = new ArrayList<ProjectsChangedOutside>();
        try (var mapped = MappedRepository.create(delegate, "DESIGN/", false, told::add)) {
            mapped.setListener(() -> {
            });
            var first = mapped.listFolders("DESIGN/").getFirst();
            var main = new FileItem(first.getName() + "/Main.xlsx",
                    new ByteArrayInputStream("edited".getBytes(StandardCharsets.UTF_8)));
            mapped.save(first, List.of(main), ChangesetType.DIFF);
            FileUtils.delete(root.resolve("rules/first"));

            Objects.requireNonNull(listener.get(), "The mapped repository listens to the repository").onChange();
        }

        assertEquals(List.of(new ProjectsChangedOutside("design",
                List.of(),
                List.of(new ProjectsChangedOutside.Project("First", "rules/first")))), told);
    }

    /**
     * A save that fails and a scan that fails are no change from outside: the project the save mapped before it failed
     * is not told as removed, and the scan after a failed one tells only what changed on disk.
     */
    @Test
    void aFailedSaveOrScanIsNoChangeFromOutside() throws Exception {
        writeProject("rules/first", "<project><name>First</name></project>");
        writeProject("rules/third", "<project><name>Third</name></project>");
        var listener = new AtomicReference<Listener>();
        var delegate = watchedRepository(listener);
        doThrow(new IOException("The disk is full")).when(delegate)
                .save(any(FileData.class), any(), any(ChangesetType.class));
        var told = new ArrayList<ProjectsChangedOutside>();
        try (var mapped = MappedRepository.create(delegate, "DESIGN/", false, told::add)) {
            mapped.setListener(() -> {
            });
            assertEquals(2, mapped.listFolders("DESIGN/").size());
            var failure = new AtomicReference<Exception>();
            saveSecondProject(mapped, failure);
            assertEquals("The disk is full", failure.get().getMessage());
            var onChange = Objects.requireNonNull(listener.get(), "The mapped repository listens to the repository");
            onChange.onChange();
            doThrow(new IOException("The repository cannot be read")).doCallRealMethod().when(delegate).listFolders("");
            onChange.onChange();
            Files.delete(root.resolve("rules/third/rules.xml"));
            Files.delete(root.resolve("rules/third"));

            onChange.onChange();
        }

        assertEquals(List.of(new ProjectsChangedOutside(null,
                List.of(),
                List.of(new ProjectsChangedOutside.Project("Third", "rules/third")))), told);
    }

    /**
     * Two folders may declare the same project name, and both must keep it.
     *
     * A suffix invented to tell them apart shows a project no descriptor declares, and hides which folder that
     * name stands for. The folder hash the mapped name carries already keeps the two apart.
     */
    @Test
    void foldersDeclaringTheSameNameKeepIt() throws IOException {
        writeProject("catalog/quoting-core", "<project><name>Quoting</name></project>");
        writeProject("catalog/quoting-legacy", "<project><name>Quoting</name></project>");

        var delegate = new FileSystemRepository();
        delegate.setRoot(root);
        delegate.initialize();

        var mapped = MappedRepository.create(delegate, "DESIGN/");
        try {
            var names = mapped.listFolders("DESIGN/").stream().map(FileData::getName).toList();

            assertEquals(2, names.size(), "Both folders must be mapped: " + names);
            assertTrue(names.stream().allMatch(name -> name.startsWith("DESIGN/Quoting:")),
                    "Both folders must keep the declared name, but were: " + names);
            assertEquals(List.of("catalog/quoting-core", "catalog/quoting-legacy"),
                    names.stream().map(((FolderMapper) mapped)::getRealPath).sorted().toList(),
                    "Each mapped name must lead back to its own folder");
        } finally {
            ((Closeable) mapped).close();
        }
    }

    /**
     * A folder moved or deleted outside OpenL Studio after the mapping was built is listed as the repository holds it,
     * though the repository never told of the change: the moved project at its new folder, the deleted one not at all.
     */
    @Test
    void foldersChangedOutsideStudioAreListedAsTheRepositoryHoldsThem() throws IOException {
        writeProject("catalog/quoting", "<project><name>Quoting</name></project>");
        writeProject("catalog/pricing", "<project><name>Pricing</name></project>");
        writeProject("catalog/rating", "<project><name>Rating</name></project>");

        var delegate = new FileSystemRepository();
        delegate.setRoot(root);
        delegate.initialize();

        var mapped = MappedRepository.create(delegate, "DESIGN/");
        try {
            assertEquals(3, mapped.listFolders("DESIGN/").size());
            Files.createDirectories(root.resolve("archive"));
            Files.move(root.resolve("catalog/quoting"), root.resolve("archive/quoting"));
            Files.delete(root.resolve("catalog/pricing/rules.xml"));
            Files.delete(root.resolve("catalog/pricing"));

            var folders = mapped.listFolders("DESIGN/").stream()
                    .map(FileData::getName)
                    .map(((FolderMapper) mapped)::getRealPath)
                    .sorted()
                    .toList();

            assertEquals(List.of("archive/quoting", "catalog/rating"), folders);
        } finally {
            ((Closeable) mapped).close();
        }
    }

    /** A folder that is gone is no longer one of the projects the repository maps. */
    @Test
    void aDeletedProjectIsNoLongerMapped() throws IOException {
        writeProject("catalog/quoting-core", "<project><name>Quoting</name></project>");
        writeProject("catalog/pricing", "<project><name>Pricing</name></project>");

        var delegate = new FileSystemRepository();
        delegate.setRoot(root);
        delegate.initialize();

        var mapped = MappedRepository.create(delegate, "DESIGN/");
        try {
            var quoting = mapped.listFolders("DESIGN/")
                    .stream()
                    .filter(data -> data.getName().startsWith("DESIGN/Quoting:"))
                    .findFirst()
                    .orElseThrow();

            assertTrue(mapped.delete(quoting), "The project must be deleted");

            assertNull(((FolderMapper) mapped).findMappedName("catalog/quoting-core"),
                    "The folder must be dropped from the mapping, not just left unreadable");
            var names = mapped.listFolders("DESIGN/").stream().map(FileData::getName).toList();
            assertEquals(1, names.size(), "Only the project that stays must be mapped: " + names);
            assertTrue(names.getFirst().startsWith("DESIGN/Pricing:"),
                    "The project that stays must keep its mapped name, but was: " + names);
        } finally {
            ((Closeable) mapped).close();
        }
    }

    @Test
    void branchViewBuildsMappingFromSelectedBranch() throws Exception {
        var main = branchRepository("main", "rules/main-project", "MainProject");
        var feature = branchRepository("feature/rates", "features/rates-project", "RatesProject");
        when(main.forBranch("feature/rates")).thenReturn(feature);

        try (var mapped = (BranchRepository) MappedRepository.create(main, "DESIGN/")) {
            assertEquals(List.of("MainProject"), businessNames(mapped.listFolders("DESIGN/")));

            try (var featureMapped = mapped.forBranch("feature/rates")) {
                assertEquals(List.of("RatesProject"), businessNames(featureMapped.listFolders("DESIGN/")));
            }
        }
    }

    @Test
    void nonBaseBranchUsesRequestedMappedFolderForANewProject() throws Exception {
        var feature = branchRepository("feature", "existing/project", "Existing");
        try (var mapped = MappedRepository.create(feature, "DESIGN/")) {
            var project = fileData("DESIGN/NewProject");
            project.addAdditionalData(FileMappingData.forProject(
                    "DESIGN/NewProject", "custom/path", "NewProject"));
            var descriptor = new FileItem(
                    "DESIGN/NewProject/rules.xml",
                    new ByteArrayInputStream("<project><name>NewProject</name></project>"
                            .getBytes(StandardCharsets.UTF_8)));

            mapped.save(project, List.of(descriptor), ChangesetType.FULL);

            var folderCaptor = ArgumentCaptor.forClass(FileData.class);
            verify(feature).save(folderCaptor.capture(), any(), eq(ChangesetType.FULL));
            assertEquals("custom/path/NewProject", folderCaptor.getValue().getName());
        }
    }

    @Test
    void savesTheFilesUnderTheirInternalPathsAndLeavesTheFilesOfTheCallerAsTheyAre() throws Exception {
        var repository = branchRepository("main", "rules/project", "Project");
        var names = new ArrayList<String>();
        when(repository.save(any(FileData.class), any(), eq(ChangesetType.DIFF))).thenAnswer(invocation -> {
            Iterable<FileItem> files = invocation.getArgument(1);
            // Read twice, as a repository that tries a save again does
            files.forEach(file -> names.add(file.getData().getName()));
            files.forEach(file -> names.add(file.getData().getName()));
            return invocation.getArgument(0);
        });

        try (var mapped = MappedRepository.create(repository, "DESIGN/")) {
            var project = fileData("DESIGN/NewProject");
            project.addAdditionalData(FileMappingData.forProject("DESIGN/NewProject", "custom/path", "NewProject"));
            var file = new FileItem("DESIGN/NewProject/rules.xml", new ByteArrayInputStream(new byte[0]));

            mapped.save(project, List.of(file), ChangesetType.DIFF);

            assertEquals(List.of("custom/path/NewProject/rules.xml", "custom/path/NewProject/rules.xml"), names);
            assertEquals("DESIGN/NewProject/rules.xml", file.getData().getName());
        }
    }

    @Test
    void tellsTheScopeAndTheOutcomeOfAMergeByThePathsOfTheRepositoryItself() throws Exception {
        var repository = mock(BranchRepository.class);
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setFolders(true).build());
        when(repository.listFolders("")).thenReturn(List.of());
        var change = new FileChange("project/rules.xml", FileChange.Kind.MODIFIED);
        var scope = new MergeScope(List.of(change), Set.of("project/rules.xml"), Set.of("project/rules.xml"));
        when(repository.getMergeScope("feature", "main")).thenReturn(scope);
        var unmerged = new UnmergedChanges("tip", Set.of("project/rules.xml"));
        when(repository.getUnmergedChanges("feature")).thenReturn(unmerged);
        var outcome = new MergeOutcome("before", "after", List.of(change), List.of());
        when(repository.merge("feature", null, null)).thenReturn(outcome);
        var changes = new RevisionChanges(new FileData(), new FileData(), List.of(change));
        when(repository.listChanges("project", null, "after")).thenReturn(changes);
        var revisions = List.of(new FileData());
        when(repository.listNewRevisions("project", List.of("known"), "after")).thenReturn(revisions);
        when(repository.findConflicts("project", "ours", "theirs")).thenReturn(Set.of("project/rules.xml"));

        try (var mapped = MappedRepository.create(repository, "DESIGN/")) {
            assertEquals(scope, ((BranchRepository) mapped).getMergeScope("feature", "main"));
            assertEquals(unmerged, ((BranchRepository) mapped).getUnmergedChanges("feature"));
            assertEquals(outcome, ((BranchRepository) mapped).merge("feature", null, null));
            assertEquals(changes, ((BranchRepository) mapped).listChanges("project", null, "after"));
            assertEquals(revisions,
                    ((BranchRepository) mapped).listNewRevisions("project", List.of("known"), "after"));
            assertEquals(Set.of("project/rules.xml"),
                    ((BranchRepository) mapped).findConflicts("project", "ours", "theirs"));
        }
    }

    @Test
    void createsAndDeletesABranchByItsCommit() throws Exception {
        var repository = mock(BranchRepository.class);
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setFolders(true).build());
        when(repository.listFolders("")).thenReturn(List.of());
        when(repository.createRepositoryBranch("feature", "main")).thenReturn("commit");

        try (var mapped = MappedRepository.create(repository, "DESIGN/")) {
            assertEquals("commit", ((BranchRepository) mapped).createRepositoryBranch("feature", "main"));
            ((BranchRepository) mapped).deleteRepositoryBranch("feature", "commit");
        }

        verify(repository).deleteRepositoryBranch("feature", "commit");
    }

    /**
     * A project is looked for in the folder it lives in, by the mapping of the branch the repository serves, and is
     * told by the path it was asked for.
     */
    @Test
    void tellsTheProjectsPresentInEachRevisionByTheirInternalFolders() throws Exception {
        var repository = branchRepository("main", "rules/project", "Project");
        when(repository.getPresentPaths(List.of("feature", "merge-base"), Set.of("rules/project", "")))
                .thenReturn(Map.of("feature", Set.of("rules/project", ""), "merge-base", Set.of("")));

        try (var mapped = (MappedRepository) MappedRepository.create(repository, "DESIGN/")) {
            var project = mapped.listFolders("DESIGN/").getFirst().getName();

            var present = mapped.getPresentPaths(List.of("feature", "merge-base"), List.of(project, ""));

            assertEquals(Map.of("feature", Set.of(project, ""), "merge-base", Set.of("")), present);
        }
    }

    @Test
    void tellsTheForkPointsOfTheRepository() throws Exception {
        var repository = branchRepository("main", "rules/project", "Project");
        when(repository.getForkPoints(List.of("tip"), "base")).thenReturn(Map.of("tip", "fork"));

        try (var mapped = (MappedRepository) MappedRepository.create(repository, "DESIGN/")) {
            assertEquals(Map.of("tip", "fork"), mapped.getForkPoints(List.of("tip"), "base"));
        }
    }

    /**
     * The root of the repository holds the projects, so no project maps it: a save of the files of several projects
     * writes the root as it is and answers it with the commit that holds them.
     */
    @Test
    void theRootOfTheRepositoryIsSavedAsItIs() throws Exception {
        var repository = branchRepository("main", "rules/project", "Project");
        var commit = fileData("");
        commit.setVersion("commit");
        var folders = ArgumentCaptor.forClass(FileData.class);
        when(repository.save(folders.capture(), any(), eq(ChangesetType.DIFF))).thenReturn(commit);

        try (var mapped = (MappedRepository) MappedRepository.create(repository, "DESIGN/")) {
            var saved = mapped.save(fileData(""),
                    List.of(new FileItem("DESIGN/Project/rules.xml", new ByteArrayInputStream(new byte[0]))),
                    ChangesetType.DIFF);

            assertEquals("", folders.getValue().getName());
            assertEquals("", saved.getName());
            assertEquals("commit", saved.getVersion());
        }
    }

    @Test
    void mappingScanDoesNotLoadDeletionOrAuditMetadata() throws Exception {
        var repository = mock(BranchRepository.class);
        var folder = mock(FileData.class);
        var descriptor = mock(FileData.class);
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setFolders(true).build());
        when(folder.getName()).thenReturn("project");
        when(repository.listFolders("")).thenReturn(List.of(folder));
        when(repository.check("project/rules.xml")).thenReturn(descriptor);
        when(repository.read("project/rules.xml")).thenReturn(new FileItem(
                descriptor,
                new ByteArrayInputStream(
                        "<project><name>Project</name></project>".getBytes(StandardCharsets.UTF_8))));

        try (var mapped = MappedRepository.create(repository, "DESIGN/")) {
            verify(folder, never()).isDeleted();
            verify(folder, never()).getModifiedAt();
            verify(descriptor, never()).isDeleted();
            verify(descriptor, never()).getModifiedAt();
        }
    }

    @Test
    void discoversExcelOnlyProjectsWhenEnabled() throws IOException {
        writeExcelFile("upload/rates.xlsx");

        var mapped = listMappedFolders("DESIGN/", true);

        assertEquals(1, mapped.size(), "The Excel-only folder must be discovered when enabled: " + mapped);
        assertTrue(mapped.getFirst().startsWith("DESIGN/upload:"),
                "The folder name must be used as the project name, but was: " + mapped);
    }

    @Test
    void skipsExcelOnlyProjectsByDefault() throws IOException {
        writeExcelFile("upload/rates.xlsx");
        writeProject("upload/real-project", "<project><name>Rates</name></project>");

        var mapped = listMappedFolders("DESIGN/");

        assertEquals(1, mapped.size(), "Only the project with rules.xml must be discovered: " + mapped);
        assertTrue(mapped.getFirst().startsWith("DESIGN/Rates:"),
                "The descriptor project nested under the skipped folder must still be found, but was: " + mapped);
    }

    @Test
    void identicalBranchTreesReuseMapping() throws Exception {
        var main = branchRepository("main", "rules/project", "Project", "descriptor-1", "tree-1");
        var feature = branchRepository("feature", "rules/project", "Project", "descriptor-1", "tree-1");
        when(main.forBranch("feature")).thenReturn(feature);

        try (var mapped = (BranchRepository) MappedRepository.create(main, "DESIGN/");
                var featureMapped = mapped.forBranch("feature")) {
            assertEquals(List.of("Project"), businessNames(featureMapped.listFolders("DESIGN/")));
            verify(feature, never()).listFolders("");
            verify(feature, never()).read("rules/project/rules.xml");
        }
    }

    @Test
    void descriptorRevisionIsParsedOnceAcrossDifferentBranchTrees() throws Exception {
        var main = branchRepository("main", "rules/project", "Project", "descriptor-1", "tree-1");
        var feature = branchRepository("feature", "rules/project", "Project", "descriptor-1", "tree-2");
        when(main.forBranch("feature")).thenReturn(feature);

        try (var mapped = (BranchRepository) MappedRepository.create(main, "DESIGN/");
                var featureMapped = mapped.forBranch("feature")) {
            assertEquals(List.of("Project"), businessNames(featureMapped.listFolders("DESIGN/")));
            verify(feature, never()).read("rules/project/rules.xml");
        }
    }

    @Test
    void blankDescriptorNameUsesEachBranchFolderWhenBlobIsReused() throws Exception {
        var main = branchRepository("main", "rules/project-one", "", "descriptor-1", "tree-1");
        var feature = branchRepository("feature", "rules/project-two", "", "descriptor-1", "tree-2");
        when(main.forBranch("feature")).thenReturn(feature);

        try (var mapped = (BranchRepository) MappedRepository.create(main, "DESIGN/");
                var featureMapped = mapped.forBranch("feature")) {
            assertEquals(List.of("project-two"), businessNames(featureMapped.listFolders("DESIGN/")));
            verify(feature, never()).read("rules/project-two/rules.xml");
        }
    }

    /**
     * A save holds the lock of the repository while it checks its files against the mapping, as the access check of
     * a secured repository does. Meanwhile the change listener of an earlier save rebuilds the mapping, which reads
     * the repository. Neither may wait for the other, or both requests hang with every request that needs them.
     */
    @Test
    void saveAndMappingRebuildDoNotWaitForEachOther() throws Exception {
        var repositoryLock = new ReentrantReadWriteLock();
        var repository = branchRepository("main", "rules/project", "Project", "descriptor-1", "tree-1");
        var listener = new AtomicReference<Listener>();
        doAnswer(invocation -> {
            listener.set(invocation.getArgument(0));
            return null;
        }).when(repository).setListener(any());
        var mapped = MappedRepository.create(repository, "DESIGN/");
        mapped.setListener(() -> {
        });
        var project = mapped.listFolders("DESIGN/").getFirst();

        var saving = new CountDownLatch(1);
        var rebuilding = new CountDownLatch(1);
        when(repository.getBranchTreeRevisions(List.of("main"), "")).thenAnswer(invocation -> {
            rebuilding.countDown();
            repositoryLock.readLock().lock();
            try {
                return Map.of("main", new BranchTreeRevision("main-tip", "tree-2"));
            } finally {
                repositoryLock.readLock().unlock();
            }
        });
        when(repository.save(any(FileData.class), any(), eq(ChangesetType.FULL))).thenAnswer(invocation -> {
            repositoryLock.writeLock().lock();
            try {
                saving.countDown();
                await(rebuilding);
                Iterable<FileItem> files = invocation.getArgument(1);
                files.forEach(file -> {
                });
                return invocation.getArgument(0);
            } finally {
                repositoryLock.writeLock().unlock();
            }
        });
        Iterable<FileItem> checkedFiles = () -> new Iterator<>() {
            @Override
            public boolean hasNext() {
                try {
                    mapped.check(project.getName());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return false;
            }

            @Override
            public FileItem next() {
                throw new NoSuchElementException();
            }
        };

        var failure = new AtomicReference<Exception>();
        var save = Thread.ofPlatform().daemon().start(() -> {
            try {
                mapped.save(project, checkedFiles, ChangesetType.FULL);
            } catch (IOException | RuntimeException e) {
                failure.set(e);
            }
        });
        await(saving);
        var onChange = Objects.requireNonNull(listener.get(), "The mapped repository listens to the repository");
        var rebuild = Thread.ofPlatform().daemon().start(onChange::onChange);
        save.join(Duration.ofSeconds(5));
        rebuild.join(Duration.ofSeconds(5));

        assertFalse(save.isAlive() || rebuild.isAlive(), "The save and the rebuild of the mapping wait for each other");
        assertNull(failure.get());
        ((Closeable) mapped).close();
    }

    /**
     * A project is added while the change listener of an earlier save scans the repository. The scan listed the
     * folders before the project was written, so its mapping is older than the one with the added project and must
     * not replace it.
     */
    @Test
    void aProjectAddedDuringARebuildStaysMapped() throws Exception {
        writeProject("rules/first", "<project><name>First</name></project>");
        var listener = new AtomicReference<Listener>();
        var delegate = watchedRepository(listener);
        var mapped = MappedRepository.create(delegate, "DESIGN/");
        try {
            mapped.setListener(() -> {
            });
            var scanned = new CountDownLatch(1);
            var added = new CountDownLatch(1);
            var firstScan = new AtomicBoolean(true);
            doAnswer(invocation -> {
                var folders = invocation.callRealMethod();
                if (firstScan.getAndSet(false)) {
                    scanned.countDown();
                    await(added);
                }
                return folders;
            }).when(delegate).listFolders("rules/");

            var onChange = Objects.requireNonNull(listener.get(), "The mapped repository listens to the repository");
            var rebuild = Thread.ofPlatform().daemon().start(onChange::onChange);
            await(scanned);
            writeProject("rules/second", "<project><name>Second</name></project>");
            ((FolderMapper) mapped).addMapping("rules/second");
            added.countDown();
            rebuild.join(Duration.ofSeconds(5));

            assertFalse(rebuild.isAlive(), "The rebuild of the mapping did not end");
            assertEquals(List.of("First", "Second"),
                    businessNames(mapped.listFolders("DESIGN/")).stream().sorted().toList());
        } finally {
            ((Closeable) mapped).close();
        }
    }

    /**
     * A new project is saved under a folder of its own choice. The change listener of an earlier save scans the
     * repository before the new folder is written, so the scan does not find it. The project must stay mapped while it
     * is saved, since the save and every other request translate its paths by the mapping.
     */
    @Test
    void aProjectBeingSavedStaysMappedWhileTheMappingIsRebuilt() throws Exception {
        writeProject("rules/first", "<project><name>First</name></project>");
        var listener = new AtomicReference<Listener>();
        var delegate = watchedRepository(listener);
        var mapped = MappedRepository.create(delegate, "DESIGN/");
        try {
            mapped.setListener(() -> {
            });
            var saving = new CountDownLatch(1);
            var rebuilt = new CountDownLatch(1);
            doAnswer(invocation -> {
                saving.countDown();
                await(rebuilt);
                return invocation.callRealMethod();
            }).when(delegate).save(any(FileData.class), any(), any(ChangesetType.class));
            var failure = new AtomicReference<Exception>();
            var save = Thread.ofPlatform().daemon().start(() -> saveSecondProject(mapped, failure));
            await(saving);
            Objects.requireNonNull(listener.get(), "The mapped repository listens to the repository").onChange();
            var mappedWhileSaving = ((FolderMapper) mapped).findMappedName("rules/second");
            rebuilt.countDown();
            save.join(Duration.ofSeconds(5));

            assertTrue(mappedWhileSaving != null && mappedWhileSaving.startsWith("DESIGN/Second:"),
                    "The rebuild dropped the project being saved, which is mapped as " + mappedWhileSaving);
            assertFalse(save.isAlive(), "The save did not end");
            assertNull(failure.get());
            assertEquals(List.of("First", "Second"),
                    businessNames(mapped.listFolders("DESIGN/")).stream().sorted().toList());
        } finally {
            ((Closeable) mapped).close();
        }
    }

    /**
     * The mapping is rebuilt while a new project is saved under a folder of its own choice. The scan does not find the
     * folder, which is written only after the scan has listed the folders, and the save ends before the scan does. The
     * project must stay mapped after the save.
     */
    @Test
    void aProjectSavedDuringARebuildStaysMapped() throws Exception {
        writeProject("rules/first", "<project><name>First</name></project>");
        var listener = new AtomicReference<Listener>();
        var delegate = watchedRepository(listener);
        var mapped = MappedRepository.create(delegate, "DESIGN/");
        try {
            mapped.setListener(() -> {
            });
            var saving = new CountDownLatch(1);
            var scanned = new CountDownLatch(1);
            var saved = new CountDownLatch(1);
            doAnswer(invocation -> {
                saving.countDown();
                await(scanned);
                return invocation.callRealMethod();
            }).when(delegate).save(any(FileData.class), any(), any(ChangesetType.class));
            var firstScan = new AtomicBoolean(true);
            doAnswer(invocation -> {
                var folders = invocation.callRealMethod();
                if (firstScan.getAndSet(false)) {
                    scanned.countDown();
                    await(saved);
                }
                return folders;
            }).when(delegate).listFolders("rules/");

            var failure = new AtomicReference<Exception>();
            var save = Thread.ofPlatform().daemon().start(() -> {
                saveSecondProject(mapped, failure);
                saved.countDown();
            });
            await(saving);
            var onChange = Objects.requireNonNull(listener.get(), "The mapped repository listens to the repository");
            var rebuild = Thread.ofPlatform().daemon().start(onChange::onChange);
            save.join(Duration.ofSeconds(5));
            rebuild.join(Duration.ofSeconds(5));

            assertFalse(save.isAlive() || rebuild.isAlive(), "The save or the rebuild of the mapping did not end");
            assertNull(failure.get());
            assertEquals(List.of("First", "Second"),
                    businessNames(mapped.listFolders("DESIGN/")).stream().sorted().toList());
        } finally {
            ((Closeable) mapped).close();
        }
    }

    @Test
    void addedFolderIsMappedByItsDescriptorOrItsName() throws IOException {
        var delegate = new FileSystemRepository();
        delegate.setRoot(root);
        delegate.initialize();
        var mapped = (FolderMapper) MappedRepository.create(delegate, "DESIGN/");
        try {
            // Written after the mapping was built, so only adding them maps them
            writeProject("rules/described", "<project><name>Described</name></project>");
            Files.createDirectories(root.resolve("rules/plain"));

            mapped.addMapping("rules/described/");
            mapped.addMapping("rules/plain");

            assertEquals(List.of("Described", "plain"), businessNames(((Repository) mapped).listFolders("DESIGN/")));
            assertThrows(IOException.class, () -> mapped.addMapping("rules/described"));
        } finally {
            ((Closeable) mapped).close();
        }
    }

    /** A folder whose descriptor another program deletes while it is added is named after the folder (EPBDS-17364). */
    @Test
    void addedFolderWhoseDescriptorIsDeletedMeanwhileIsMappedByItsName() throws IOException {
        var delegate = deletingOnRead("rules/vanishing/rules.xml", "rules/vanishing/rules.xml");
        var mapped = (FolderMapper) MappedRepository.create(delegate, "DESIGN/");
        try {
            writeProject("rules/vanishing", "<project><name>Vanishing</name></project>");

            mapped.addMapping("rules/vanishing");

            assertEquals(List.of("vanishing"), businessNames(((Repository) mapped).listFolders("DESIGN/")));
        } finally {
            ((Closeable) mapped).close();
        }
    }

    @Test
    void unreadableRepositoryIsMappedAsEmpty() throws Exception {
        var repository = branchRepository("main", "rules/project", "Project");
        when(repository.listFolders("")).thenThrow(new IOException("The repository cannot be read"));

        var mapped = MappedRepository.create(repository, "DESIGN/");
        try {
            assertTrue(mapped.listFolders("DESIGN/").isEmpty());
        } finally {
            ((Closeable) mapped).close();
        }
    }

    /**
     * An expired mapping that cannot be rebuilt, since the repository cannot be read for a moment, stays in use: the
     * projects are still listed until the next rebuild.
     */
    @Test
    void anExpiredMappingIsKeptWhenTheRepositoryCannotBeRead() throws Exception {
        var repository = branchRepository("main", "rules/project", "Project");
        var mapped = MappedRepository.create(repository, "DESIGN/", false);
        try {
            when(repository.listFolders("")).thenThrow(new IOException("The repository cannot be read"));
            var expired = mapped.indexCache.get();
            mapped.indexCache.set(new ProjectIndexCache(expired.index(), 0));

            assertEquals(List.of("Project"), businessNames(mapped.listFolders("DESIGN/")));
            assertFalse(mapped.indexCache.get().isExpired(), "The kept mapping waits for the next rebuild");
        } finally {
            mapped.close();
        }
    }

    private static void await(CountDownLatch latch) throws InterruptedException {
        assertTrue(latch.await(5, TimeUnit.SECONDS), "The other thread did not get there in time");
    }

    /**
     * A repository on the file system that deletes a file or a folder before it reads the file given, as another
     * program may meanwhile.
     */
    private FileSystemRepository deletingOnRead(String read, String deleted) {
        var delegate = new FileSystemRepository() {
            @Override
            public @Nullable FileItem read(String name) throws IOException {
                if (name.equals(read)) {
                    FileUtils.delete(root.resolve(deleted));
                }
                return super.read(name);
            }
        };
        delegate.setRoot(root);
        delegate.initialize();
        return delegate;
    }

    /** A repository of {@link #root}, whose change listener the test notifies itself. */
    private FileSystemRepository watchedRepository(AtomicReference<Listener> listener) {
        var delegate = spy(new FileSystemRepository());
        delegate.setRoot(root);
        delegate.initialize();
        doAnswer(invocation -> {
            listener.set(invocation.getArgument(0));
            return null;
        }).when(delegate).setListener(any());
        return delegate;
    }

    /** Saves the project Second into the rules/second folder, which the mapping does not know yet. */
    private static void saveSecondProject(Repository mapped, AtomicReference<Exception> failure) {
        var folder = fileData("DESIGN/Second");
        folder.addAdditionalData(new FileMappingData("DESIGN/Second", "rules/second"));
        var descriptor = new FileItem("DESIGN/Second/rules.xml",
                new ByteArrayInputStream("<project><name>Second</name></project>".getBytes(StandardCharsets.UTF_8)));
        try {
            mapped.save(folder, List.of(descriptor), ChangesetType.FULL);
        } catch (IOException | RuntimeException e) {
            failure.set(e);
        }
    }

    private static BranchRepository branchRepository(String branch, String path, String projectName)
            throws IOException {
        return branchRepository(branch, path, projectName, null, null);
    }

    private static BranchRepository branchRepository(String branch,
                                                      String path,
                                                      String projectName,
                                                      @Nullable String descriptorRevision,
                                                      @Nullable String treeRevision) throws IOException {
        var repository = mock(BranchRepository.class);
        var folder = fileData(path);
        var descriptor = fileData(path + "/rules.xml");
        descriptor.setUniqueId(descriptorRevision);
        when(repository.supports())
                .thenReturn(new FeaturesBuilder(repository).setFolders(true).setBranches(true).build());
        when(repository.getBranch()).thenReturn(branch);
        when(repository.getBaseBranch()).thenReturn("main");
        if (treeRevision != null) {
            when(repository.getBranchTreeRevisions(List.of(branch), ""))
                    .thenReturn(Map.of(branch, new BranchTreeRevision(branch + "-tip", treeRevision)));
        }
        when(repository.listFolders("")).thenReturn(List.of(folder));
        when(repository.check(path)).thenReturn(folder);
        when(repository.check(path + "/rules.xml")).thenReturn(descriptor);
        when(repository.read(path + "/rules.xml")).thenAnswer(invocation -> new FileItem(
                descriptor,
                new ByteArrayInputStream(
                        "<project><name>%s</name></project>".formatted(projectName)
                                .getBytes(StandardCharsets.UTF_8))));
        return repository;
    }

    private static FileData fileData(String name) {
        var data = new FileData();
        data.setName(name);
        return data;
    }

    private static List<String> businessNames(List<FileData> folders) {
        return folders.stream()
                .map(FileData::getName)
                .map(name -> name.substring("DESIGN/".length(), name.indexOf(':')))
                .toList();
    }

    private List<String> listMappedFolders(String baseFolder) throws IOException {
        return listMappedFolders(baseFolder, false);
    }

    private List<String> listMappedFolders(String baseFolder,
                                           boolean includeExcelFilesInProjectDiscovery) throws IOException {
        var delegate = new FileSystemRepository();
        delegate.setRoot(root);
        delegate.initialize();

        Repository mapped = MappedRepository.create(delegate, baseFolder, includeExcelFilesInProjectDiscovery);
        try {
            return mapped.listFolders(baseFolder).stream().map(FileData::getName).toList();
        } finally {
            if (mapped instanceof Closeable closeable) {
                closeable.close();
            }
        }
    }

    private void writeProject(String folder, String rulesXml) throws IOException {
        var projectFolder = root.resolve(folder);
        Files.createDirectories(projectFolder);
        Files.writeString(projectFolder.resolve("rules.xml"), rulesXml);
    }

    private void writeExcelFile(String file) throws IOException {
        var path = root.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, "test");
    }

}
