package org.openl.rules.project.abstraction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.impl.local.LocalChanges;
import org.openl.rules.project.impl.local.LocalRepository;
import org.openl.rules.project.impl.local.MetainfoRegistry;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;

/**
 * The files of a project in one tree of folders, as a project read once and written to since keeps them: the files it
 * read under their paths, and the folders added since with the files written into them.
 */
class AProjectFolderTest {

    @TempDir
    private Path root;
    private LocalRepository repository;
    private AProject project;

    @BeforeEach
    void readTheProject() throws IOException {
        repository = new LocalRepository(root, MetainfoRegistry.open(root));
        repository.initialize();
        save("Project/rules/Main.xlsx");
        save("Project/rules/Model/Driver.md");
        project = new AProject(repository, "Project");
        project.getArtefacts();
    }

    /** A folder read while another thread refreshes it answers with its files, never fails. */
    @Test
    void aFolderReadWhileItIsRefreshedAnswers() throws Exception {
        var folder = new AProjectFolder(new HashMap<>(), project, repository, "Project") {
            @Override
            protected Map<String, AProjectArtefact> createInternalArtefacts() {
                return new HashMap<>();
            }
        };
        var refreshing = CompletableFuture.runAsync(() -> {
            for (var i = 0; i < 5_000_000; i++) {
                folder.refresh();
            }
        });
        while (!refreshing.isDone()) {
            assertFalse(folder.hasArtefact("absent"));
        }
        refreshing.get();
    }

    @Test
    void theFilesAreListedWhileOthersAreAdded() throws Exception {
        var folder = new AProjectFolder(new HashMap<>(), null, null, "project");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(4)) {
            var writer = executor.submit(() -> {
                start.await();
                for (var i = 0; i < 20_000; i++) {
                    folder.addArtefact(new AProjectFolder(new HashMap<>(), null, null, "project/folder" + i));
                }
                return null;
            });
            var readers = new ArrayList<Future<?>>();
            for (var r = 0; r < 3; r++) {
                readers.add(executor.submit(() -> {
                    start.await();
                    while (!writer.isDone()) {
                        folder.getArtefacts().forEach(AProjectArtefact::getName);
                    }
                    return null;
                }));
            }
            start.countDown();
            writer.get();
            for (var reader : readers) {
                reader.get();
            }
        }
        assertEquals(20_000, folder.getArtefacts().size());
    }

    @Test
    void aFileWrittenIntoANewFolderStandsBesideTheFilesRead() throws ProjectException {
        folder(project, "rules").addFolder("Rating").addResource("Environment.md", content());

        var tree = AProjectFolder.treeOf(project);

        var rules = (AProjectFolder) tree.getArtefact("rules");
        assertEquals(List.of("Main.xlsx", "Model", "Rating"), namesIn(rules));
        assertEquals(List.of("Driver.md"), namesIn((AProjectFolder) rules.getArtefact("Model")));
        assertEquals(List.of("Environment.md"), namesIn((AProjectFolder) rules.getArtefact("Rating")));
    }

    @Test
    void aNewFolderWithoutFilesIsInTheTree() throws ProjectException {
        folder(project, "rules").addFolder("Empty");

        var rules = (AProjectFolder) AProjectFolder.treeOf(project).getArtefact("rules");

        assertEquals(List.of("Empty", "Main.xlsx", "Model"), namesIn(rules));
        assertEquals(List.of(), namesIn((AProjectFolder) rules.getArtefact("Empty")));
    }

    @Test
    void theFoldersOfTheProjectAreNotChanged() throws ProjectException {
        var rules = folder(project, "rules");
        rules.addFolder("Rating").addResource("Environment.md", content());
        var before = namesIn(rules);

        AProjectFolder.treeOf(project);

        assertEquals(before, namesIn(rules));
    }

    @Test
    void theFilesUnderAProjectAreThoseOfAllItsFolders() {
        assertEquals(List.of("rules/Main.xlsx", "rules/Model/Driver.md"), pathsOf(project.filesUnder()));
        assertEquals(List.of("rules/Main.xlsx", "rules/Model/Driver.md"),
                pathsOf(AProjectFolder.treeOf(project).filesUnder()));
    }

    @Test
    void aFolderWithEmptyFoldersOnlyHoldsNoFiles() throws ProjectException {
        var folder = new AProjectFolder(new HashMap<>(), project, repository, "Project/docs");
        folder.addFolder("Empty").addFolder("Nested");

        assertEquals(List.of(), folder.filesUnder());
    }

    /** A changed file deleted before the save reads it fails the save as a file not found. */
    @Test
    void aChangedFileDeletedBeforeTheSaveIsNotFound() {
        var copy = new AProject(repository, "Copy");
        var changes = new LocalChanges(List.of("/gone.txt"), List.of(), List.of());

        assertNotFound(() -> copy.update(project, changes, null));
        copy.setResourceTransformer(new ResourceTransformer() {
            @Override
            public InputStream transform(AProjectResource resource) throws ProjectException {
                return resource.getContent();
            }

            @Override
            public List<FileItem> transformChangedFiles(String rootPath, List<FileItem> changes) {
                return changes;
            }
        });
        assertNotFound(() -> copy.update(project, changes, null));
    }

    private static void assertNotFound(Executable save) {
        var error = assertThrows(ProjectException.class, save);

        var cause = assertInstanceOf(FileNotFoundException.class, error.getCause());
        assertEquals("File 'Project/gone.txt' is not found.", cause.getMessage());
    }

    private static List<String> pathsOf(List<AProjectArtefact> files) {
        return files.stream().map(AProjectArtefact::getInternalPath).sorted().toList();
    }

    /** The folder of a project the files of the project write into, added when the project holds none of the name. */
    private static AProjectFolder folder(AProjectFolder parent, String name) throws ProjectException {
        return parent.hasArtefact(name) ? (AProjectFolder) parent.getArtefact(name) : parent.addFolder(name);
    }

    private static List<String> namesIn(AProjectFolder folder) {
        var names = new TreeSet<String>();
        folder.getArtefacts().forEach(artefact -> names.add(artefact.getName()));
        return List.copyOf(names);
    }

    private void save(String name) throws IOException {
        var data = new FileData();
        data.setName(name);
        repository.save(data, content());
    }

    private static ByteArrayInputStream content() {
        return new ByteArrayInputStream("text".getBytes(StandardCharsets.UTF_8));
    }
}
