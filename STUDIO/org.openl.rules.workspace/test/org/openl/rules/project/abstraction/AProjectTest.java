package org.openl.rules.project.abstraction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.impl.local.LocalRepository;
import org.openl.rules.project.impl.local.MetainfoRegistry;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;

class AProjectTest {

    @TempDir
    Path sourceRoot;

    @TempDir
    Path targetRoot;

    @Test
    void requiresTheFileDataItIsReadFrom() {
        assertThrows(NullPointerException.class, () -> new AProject(null, (FileData) null));
    }

    /**
     * A file of a user workspace that was never saved has no file id, as an edit not saved yet. A copy writes it as
     * the transformer of the target makes it too, so the descriptor of the copy gets its own name (EPBDS-16232).
     */
    @Test
    void transformsTheFilesTheSourceChangedWhenItCopiesThem() throws Exception {
        var source = workspace(sourceRoot);
        save(source, "Source/rules.xml", "<project><name>Renamed, not saved</name></project>");
        save(source, "Source/rules/Main.xlsx", "workbook");
        var target = workspace(targetRoot);
        var copyData = new FileData();
        copyData.setName("Copy");
        var copy = new AProject(target, copyData);
        copy.setResourceTransformer(new RenamingTransformer("Copy"));

        copy.update(new AProject(source, "Source"), null);

        assertEquals("<project><name>Copy</name></project>", Files.readString(targetRoot.resolve("Copy/rules.xml")));
        assertEquals("workbook", Files.readString(targetRoot.resolve("Copy/rules/Main.xlsx")));
    }

    /**
     * A broken archive is not the whole project: unpacking it fails, and the files of the project are kept.
     */
    @Test
    void aBrokenArchiveFailsTheUpdateAndKeepsTheFiles() throws Exception {
        var archived = new FileData();
        archived.setName("Archived");
        var source = mock(Repository.class);
        when(source.supports()).thenReturn(new FeaturesBuilder(source).build());
        when(source.check("Archived")).thenReturn(archived);
        when(source.read("Archived")).thenReturn(new FileItem(archived, new ByteArrayInputStream(brokenArchive())));
        var target = workspace(targetRoot);
        save(target, "Project/kept.txt", "kept");
        var projectData = new FileData();
        projectData.setName("Project");

        assertThrows(ProjectException.class,
                () -> new AProject(target, projectData).update(new AProject(source, "Archived"), null));

        assertEquals("kept", Files.readString(targetRoot.resolve("Project/kept.txt")));
    }

    /** An archive the source no longer holds is not copied: the copy fails and names the project. */
    @Test
    void aMissingArchiveFailsTheCopy() throws Exception {
        var archived = new FileData();
        archived.setName("Archived");
        var source = mock(Repository.class);
        when(source.supports()).thenReturn(new FeaturesBuilder(source).build());
        when(source.check("Archived")).thenReturn(archived);
        var target = mock(Repository.class);
        when(target.supports()).thenReturn(new FeaturesBuilder(target).build());
        var copyData = new FileData();
        copyData.setName("Copy");

        var error = assertThrows(ProjectException.class,
                () -> new AProject(target, copyData).update(new AProject(source, "Archived"), null));

        assertEquals("The archive of the project 'Archived' is not found.", error.getMessage());
    }

    /** A file of a folder project that fails to be read for its archive leaves no file of the project open. */
    @Test
    void aFileThatCannotBeArchivedLeavesNoFileOpen() throws Exception {
        var source = workspace(sourceRoot);
        save(source, "Source/first.txt", "first");
        save(source, "Source/second.txt", "second");
        var target = mock(Repository.class);
        when(target.supports()).thenReturn(new FeaturesBuilder(target).build());
        var archiveData = new FileData();
        archiveData.setName("Archive");
        var archive = new AProject(target, archiveData);
        var opened = new ArrayList<CloseTracking>();
        archive.setResourceTransformer(new ResourceTransformer() {
            @Override
            public InputStream transform(AProjectResource resource) throws ProjectException {
                if (!opened.isEmpty()) {
                    throw new ProjectException("The file cannot be read");
                }
                var content = new CloseTracking(resource.getContent());
                opened.add(content);
                return content;
            }

            @Override
            public List<FileItem> transformChangedFiles(String rootPath, List<FileItem> changes) {
                return changes;
            }
        });

        assertThrows(ProjectException.class, () -> archive.update(new AProject(source, "Source"), null));

        assertEquals(1, opened.size());
        assertTrue(opened.getFirst().closed, "The file read before the failure is left open");
    }

    /** A folder project copied into a repository of archives is stored as one archive of its files, of its size. */
    @Test
    void aFolderProjectIsArchivedWithItsSize() throws Exception {
        var source = workspace(sourceRoot);
        save(source, "Source/first.txt", "first");
        save(source, "Source/nested/second.txt", "second");
        var target = mock(Repository.class);
        when(target.supports()).thenReturn(new FeaturesBuilder(target).build());
        var stored = new ByteArrayOutputStream();
        var storedSize = new long[1];
        when(target.save(any(FileData.class), any(InputStream.class))).thenAnswer(invocation -> {
            FileData data = invocation.getArgument(0);
            storedSize[0] = data.getSize();
            invocation.<InputStream>getArgument(1).transferTo(stored);
            return data;
        });
        var archiveData = new FileData();
        archiveData.setName("Archive");

        new AProject(target, archiveData).update(new AProject(source, "Source"), null);

        assertEquals(stored.size(), storedSize[0]);
        var entries = new HashMap<String, String>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(stored.toByteArray()))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                entries.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        assertEquals(Map.of("first.txt", "first", "nested/second.txt", "second"), entries);
    }

    /** A stream that tells whether it was closed. */
    private static final class CloseTracking extends FilterInputStream {
        private boolean closed;

        CloseTracking(InputStream in) {
            super(in);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }

    /** The files of an archived project are listed and read from its archive. */
    @Test
    void theFilesOfAnArchivedProjectAreReadFromItsArchive() throws Exception {
        var archived = new FileData();
        archived.setName("Archived");
        var source = mock(Repository.class);
        when(source.supports()).thenReturn(new FeaturesBuilder(source).build());
        when(source.check("Archived")).thenReturn(archived);
        when(source.read("Archived")).thenAnswer(
                invocation -> new FileItem(archived, new ByteArrayInputStream(archive("first.txt", "second.txt"))));
        var project = new AProject(source, "Archived");

        var files = project.getArtefacts().stream().map(AProjectArtefact::getName).sorted().toList();
        var second = (AProjectResource) project.getArtefact("second.txt");

        assertEquals(List.of("first.txt", "second.txt"), files);
        try (var content = second.getContent()) {
            assertEquals("second.txt", new String(content.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /** The files of an older revision of an archived project are listed and read from the archive of that revision. */
    @Test
    void theFilesOfAnOlderArchiveAreReadFromThatRevision() throws Exception {
        var archived = new FileData();
        archived.setName("Archived");
        archived.setVersion("v1");
        var source = mock(Repository.class);
        var latest = new FileData();
        latest.setName("Archived");
        latest.setVersion("v2");
        when(source.supports()).thenReturn(new FeaturesBuilder(source).setVersions(true).build());
        when(source.check("Archived")).thenReturn(latest);
        when(source.checkHistory("Archived", "v1")).thenReturn(archived);
        when(source.readHistory("Archived", "v1")).thenAnswer(
                invocation -> new FileItem(archived, new ByteArrayInputStream(archive("old.txt"))));
        var project = new AProject(source, "Archived", "v1");

        var old = (AProjectResource) project.getArtefact("old.txt");

        try (var content = old.getContent()) {
            assertEquals("old.txt", new String(content.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /** An archive of the files given, each holding its own name. */
    private static byte[] archive(String... names) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zos = new ZipOutputStream(bytes)) {
            for (var name : names) {
                zos.putNextEntry(new ZipEntry(name));
                zos.write(name.getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    /** An archive of two files, cut in the name of the second one. */
    private static byte[] brokenArchive() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zos = new ZipOutputStream(bytes)) {
            zos.putNextEntry(new ZipEntry("first.txt"));
            zos.write("first".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("second.txt"));
            zos.closeEntry();
        }
        var archive = bytes.toByteArray();
        var second = -1;
        for (var i = 1; i < archive.length - 3 && second < 0; i++) {
            if (archive[i] == 'P' && archive[i + 1] == 'K' && archive[i + 2] == 3 && archive[i + 3] == 4) {
                second = i;
            }
        }
        // The fixed part of a header takes 30 bytes, the name of the entry follows it.
        return Arrays.copyOf(archive, second + 33);
    }

    /**
     * A project opened at an older revision stays at its latest version while that revision holds the project as the
     * latest one does, as an older head of a Git branch that only other projects changed since.
     */
    @Test
    void anOlderRevisionThatHoldsTheProjectAlikeIsTheLatestVersion() throws Exception {
        var repository = versioned(folder("head", "tree-1"), folder("opened", "tree-1"));

        assertTrue(new AProject(repository, "Project", "opened").isLastVersion());
    }

    /**
     * A project asked at an older revision tells that revision, not the latest one, though both hold the project alike:
     * the latest one may be a commit of another project.
     */
    @Test
    void anOlderRevisionThatHoldsTheProjectAlikeIsReadAsItself() throws Exception {
        var repository = versioned(folder("head", "tree-1"), folder("asked", "tree-1"));

        assertEquals("asked", new AProject(repository, "Project", "asked").getVersion().getVersionName());
        assertEquals("head", new AProject(repository, "Project", "head").getVersion().getVersionName());
        assertEquals("head", new AProject(repository, "Project").getVersion().getVersionName());
    }

    /** The answer is kept for the two revisions it compared: the repository is asked once. */
    @Test
    void theAnswerIsKeptForTheRevisionsItCompared() throws Exception {
        var repository = versioned(folder("head", "tree-1"), folder("opened", "tree-1"));
        var project = new AProject(repository, "Project", "opened");

        assertTrue(project.isLastVersion());
        assertTrue(project.isLastVersion());

        verify(repository, times(1)).checkHistory("Project", "opened");
    }

    /** A commit that changes the project makes the revision it was opened at an older one. */
    @Test
    void anOlderRevisionThatHoldsTheProjectOtherwiseIsNotTheLatestVersion() throws Exception {
        var repository = versioned(folder("head", "tree-2"), folder("opened", "tree-1"));

        assertFalse(new AProject(repository, "Project", "opened").isLastVersion());
    }

    /** A repository that gives a folder no unique id tells the latest version by the revision alone. */
    @Test
    void aFolderWithoutAUniqueIdIsTheLatestVersionAtTheLatestRevisionOnly() throws Exception {
        var repository = versioned(folder("head", null), folder("opened", null));

        assertFalse(new AProject(repository, "Project", "opened").isLastVersion());
        assertTrue(new AProject(repository, "Project", "head").isLastVersion());
    }

    /** A versioned repository whose project folder is at the given revisions: the latest, and the one opened. */
    private static Repository versioned(FileData latest, FileData opened) throws IOException {
        var repository = mock(Repository.class);
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setVersions(true).build());
        when(repository.check("Project")).thenReturn(latest);
        when(repository.checkHistory("Project", opened.getVersion())).thenReturn(opened);
        when(repository.checkHistory("Project", latest.getVersion())).thenReturn(latest);
        return repository;
    }

    private static FileData folder(String version, String uniqueId) {
        var data = new FileData();
        data.setName("Project");
        data.setVersion(version);
        data.setUniqueId(uniqueId);
        return data;
    }

    /** A user workspace: a folder repository with file ids, which has none for a file it never saved. */
    private static LocalRepository workspace(Path root) {
        var repository = new LocalRepository(root, MetainfoRegistry.open(root));
        repository.initialize();
        return repository;
    }

    private static void save(LocalRepository repository, String name, String content) throws IOException {
        var data = new FileData();
        data.setName(name);
        repository.save(data, new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    /** Writes the given name into the descriptor and every other file as it is. */
    private record RenamingTransformer(String name) implements ResourceTransformer {

        @Override
        public InputStream transform(AProjectResource resource) throws ProjectException {
            if ("rules.xml".equals(resource.getInternalPath())) {
                var descriptor = "<project><name>" + name + "</name></project>";
                return new ByteArrayInputStream(descriptor.getBytes(StandardCharsets.UTF_8));
            }
            return resource.getContent();
        }

        @Override
        public List<FileItem> transformChangedFiles(String rootPath, List<FileItem> changes) {
            return changes;
        }
    }
}
