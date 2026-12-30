package org.openl.studio.projects.service.files;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.acls.domain.BasePermission;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.impl.local.LocalRepository;
import org.openl.rules.project.impl.local.LockEngineImpl;
import org.openl.rules.project.impl.local.MetainfoRegistry;
import org.openl.rules.project.impl.local.ProjectMetainfo.FileBaseline;
import org.openl.rules.repository.IgnoredPaths;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.workspace.WorkspaceUserImpl;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.projects.model.files.FsNode;
import org.openl.studio.projects.service.files.ProjectFilesService.UploadedFile;
import org.openl.studio.projects.service.protection.ProtectedBranchBypassService;
import org.openl.studio.projects.service.tables.TableFormatting;
import org.openl.studio.projects.service.tables.UploadFormatting;
import org.openl.studio.projects.validator.ProjectStateValidatorImpl;

/**
 * The files of a project opened in a working copy, written and deleted through the files of the project: each read
 * finds the files as they are now, with no file written or deleted before left out or kept.
 */
class ProjectFilesWorkingCopyTest {

    private static final String PROJECT = "Rating";

    @TempDir
    private Path userDir;
    @TempDir
    private File workspacesRoot;
    private ProjectFileRoot root;
    private ProjectFilesServiceImpl service;
    private FileSearchSupport search;
    private final AclProjectsHelper acl = mock(AclProjectsHelper.class);
    private final TableFormatting formatting = mock(TableFormatting.class);

    @BeforeEach
    void openTheProject() throws IOException {
        var local = new LocalRepository(userDir, MetainfoRegistry.open(userDir));
        local.setId("design");
        local.initialize();
        save(local, PROJECT + "/rules.xml", "<project><name>Rating</name></project>");
        save(local, PROJECT + "/rules/Main.xlsx", "workbook");
        when(acl.hasPermission(any(AProject.class), any())).thenReturn(true);
        when(acl.hasPermission(any(AProjectArtefact.class), any())).thenReturn(true);
        var project = new RulesProject(new WorkspaceUserImpl("admin", UserInfo::new), local, local.check(PROJECT),
                null, null, LockEngineImpl.create(workspacesRoot, "rules"));
        project.getArtefacts();
        root = new ProjectFileRoot(project, acl, new ProjectStateValidatorImpl(mock(ProtectedBranchBypassService.class)),
                mock(ProjectFileLookupService.class), () -> new UserInfo("admin", "admin@example.com", "Admin"),
                mock(DesignTimeRepository.class));
        var mapper = new FileNodeMapperImpl(ProjectFiles.of(null, null));
        search = new FileSearchSupport(acl, mapper);
        service = new ProjectFilesServiceImpl(acl, mapper, mock(FileSearchSupport.class),
                new FileArchiveSupport(acl), new ProjectDescriptorCleaner(acl), new BeanValidationProvider(List.of()),
                new UploadFormatting(formatting), IgnoredPaths.of(null), ProjectFiles.of(null, null), false);
    }

    private byte[] storeWorkbook() throws IOException {
        var bytes = Files.readAllBytes(Path.of("test-resources/unused-styles.xlsx"));
        Files.write(userDir.resolve(PROJECT).resolve("rules/Main.xlsx"), bytes);
        return bytes;
    }

    @Test
    void identicalWorkbookIsReplacedOnlyWhenFormattingIsEnabled() throws IOException {
        var bytes = storeWorkbook();
        var path = "rules/Main.xlsx";
        assertEquals(FileWriteOutcome.KEPT,
                service.updateResource(root, path, new ByteArrayInputStream(bytes), null));

        when(formatting.onSave()).thenReturn(true);
        assertEquals(FileWriteOutcome.REPLACED,
                service.updateResource(root, path, new ByteArrayInputStream(bytes), null));
    }

    @Test
    void updateRestoresAnExternallyDeletedFile() throws IOException {
        var descriptor = userDir.resolve(PROJECT).resolve("rules.xml");
        var original = Files.readString(descriptor);
        Files.delete(descriptor);

        var result = service.updateResource(root, "rules.xml", content(original), null);

        assertEquals(FileWriteOutcome.REPLACED, result);
        assertEquals(original, Files.readString(descriptor));
    }

    @Test
    void evenIdenticalBytesMustPassWorkbookValidation() {
        var invalid = content("workbook");

        var error = assertThrows(BadRequestException.class,
                () -> service.updateResource(root, "rules/Main.xlsx", invalid));

        assertEquals("openl.error.400.file.content.damaged.message", error.getErrorCode());
    }

    private UploadedFile storedDescriptor() throws IOException {
        return new UploadedFile("rules.xml", Files.readAllBytes(userDir.resolve(PROJECT).resolve("rules.xml")));
    }

    private void saveBaseline() throws IOException {
        var project = root.getProject();
        var local = project.getLocalRepository();
        var revision = local.check(PROJECT);
        revision.setVersion("rev-1");
        local.getProjectState(PROJECT).saveSnapshot("design", revision, Map.of(
                "/rules.xml", baseline("rules.xml"), "/rules/Main.xlsx", baseline("rules/Main.xlsx")));
    }

    @ParameterizedTest
    @EnumSource(value = ConflictPolicy.class, names = {"OVERWRITE", "REPLACE"})
    void folderUploadRestoresAnExternallyDeletedFile(ConflictPolicy policy) throws IOException {
        var descriptor = storedDescriptor();
        var folder = userDir.resolve(PROJECT);
        Files.delete(folder.resolve("rules.xml"));
        var note = new UploadedFile("notes.txt", "new".getBytes(StandardCharsets.UTF_8));

        var result = service.uploadFiles(root, "", List.of(descriptor, note), policy);

        assertEquals(List.of("rules.xml", "notes.txt"), result.written());
        assertArrayEquals(descriptor.content(), Files.readAllBytes(folder.resolve("rules.xml")));
        assertEquals("new", Files.readString(folder.resolve("notes.txt")));
    }

    @Test
    void mixedUploadKeepsOnlyTheWorkbookForFormattingWhenAllFilesMatch() throws IOException {
        var workbook = new UploadedFile("rules/Main.xlsx", storeWorkbook());
        var files = List.of(storedDescriptor(), workbook);
        assertTrue(service.uploadFiles(root, "", files, ConflictPolicy.OVERWRITE).written().isEmpty());

        when(formatting.onSave()).thenReturn(true);
        var result = service.uploadFiles(root, "", files, ConflictPolicy.OVERWRITE);

        assertEquals(List.of("rules/Main.xlsx"), result.written());
        assertTrue(result.deleted().isEmpty());
    }

    @Test
    void mixedUploadWritesOnlyChangedFilesAndPreservesUnsavedEdits() throws Exception {
        saveBaseline();
        var descriptor = storedDescriptor();
        var note = new UploadedFile("notes.txt", "edited".getBytes(StandardCharsets.UTF_8));
        service.createResource(root, "other.txt", content("local"), false);

        var result = service.uploadFiles(root, "", List.of(descriptor, note), ConflictPolicy.OVERWRITE);

        assertEquals(List.of("notes.txt"), result.written());
        assertTrue(result.deleted().isEmpty());
        var changes = root.getProject().getLocalChanges();
        assertEquals(List.of("/notes.txt", "/other.txt"), changes.added());
        assertTrue(changes.modified().isEmpty());
        assertEquals("edited", Files.readString(userDir.resolve(PROJECT).resolve("notes.txt")));
        assertTrue(service.uploadFiles(root, "", List.of(note), ConflictPolicy.OVERWRITE).written().isEmpty());
    }

    @Test
    void replaceRejectsLinkedFoldersBeforeItChangesTheWorkingCopy() throws IOException {
        var project = userDir.resolve(PROJECT);
        var outside = Files.createDirectory(userDir.resolve("outside"));
        try {
            Files.createSymbolicLink(project.resolve("linked"), outside);
        } catch (IOException | UnsupportedOperationException e) {
            abort("Cannot create a symbolic link: " + e.getMessage());
        }
        var note = new UploadedFile("linked/new.txt", "new".getBytes(StandardCharsets.UTF_8));

        var files = List.of(note);
        var error = assertThrows(BadRequestException.class,
                () -> service.uploadFiles(root, "", files, ConflictPolicy.REPLACE));

        assertEquals("openl.error.400.file.path.invalid.message", error.getErrorCode());
        assertFalse(Files.exists(outside.resolve("new.txt")));
        assertTrue(Files.exists(project.resolve("rules/Main.xlsx")));
    }

    @Test
    void replaceUsesTheStoredFolderNameWhenTheFileSystemIgnoresCase() throws IOException {
        service.createResource(root, "rules/notes.txt", content("same"), false);
        var project = userDir.resolve(PROJECT);
        var sameFolder = Files.exists(project.resolve("Rules"));
        var note = new UploadedFile("notes.txt", "same".getBytes(StandardCharsets.UTF_8));
        var added = new UploadedFile("new.txt", "new".getBytes(StandardCharsets.UTF_8));

        var result = service.uploadFiles(root, "Rules", List.of(note, added), ConflictPolicy.REPLACE);

        assertEquals(sameFolder ? List.of("rules/Main.xlsx") : List.of(), result.deleted());
        assertEquals(!sameFolder, Files.exists(project.resolve("rules/Main.xlsx")));
        assertEquals(sameFolder ? List.of("rules/new.txt") : List.of("Rules/notes.txt", "Rules/new.txt"),
                result.written());
        assertEquals("same", Files.readString(project.resolve("Rules/notes.txt")));
    }

    @Test
    void replaceDeletesFilesAddedAfterTheFolderWasRead() throws IOException {
        service.createResource(root, "data/notes.txt", content("same"), true);
        assertEquals(List.of("notes.txt"), namesUnder("data"));
        var other = Files.writeString(userDir.resolve(PROJECT).resolve("data/other.txt"), "external");
        var note = new UploadedFile("notes.txt", "same".getBytes(StandardCharsets.UTF_8));

        var result = service.uploadFiles(root, "data", List.of(note), ConflictPolicy.REPLACE);

        assertTrue(result.written().isEmpty());
        assertEquals(List.of("data/other.txt"), result.deleted());
        assertFalse(Files.exists(other));
    }

    @Test
    void replaceChecksDeletePermissionForFilesAddedAfterTheFolderWasRead() throws IOException {
        service.createResource(root, "data/notes.txt", content("same"), true);
        assertEquals(List.of("notes.txt"), namesUnder("data"));
        var other = Files.writeString(userDir.resolve(PROJECT).resolve("data/other.txt"), "external");
        when(acl.hasPermission(any(AProjectArtefact.class), eq(BasePermission.DELETE))).thenReturn(false);
        var files = List.of(new UploadedFile("notes.txt", "changed".getBytes(StandardCharsets.UTF_8)));

        assertThrows(ForbiddenException.class, () -> service.uploadFiles(root, "data", files, ConflictPolicy.REPLACE));

        assertEquals("external", Files.readString(other));
        assertEquals("same", Files.readString(other.resolveSibling("notes.txt")));
    }

    @Test
    void replaceKeepsTheUploadedFileWhenOnlyTheNameCaseDiffers() throws IOException {
        service.createResource(root, "notes.txt", content("old"), false);
        var original = userDir.resolve(PROJECT).resolve("notes.txt");
        var target = original.resolveSibling("Notes.txt");
        var sameFile = Files.exists(target) && Files.isSameFile(original, target);
        var upload = new UploadedFile("Notes.txt", "new".getBytes(StandardCharsets.UTF_8));

        var result = service.uploadFiles(root, "", List.of(upload), ConflictPolicy.REPLACE);

        assertEquals("new", Files.readString(target));
        assertEquals(sameFile, Files.exists(original));
        assertEquals(!sameFile, result.deleted().contains("notes.txt"));
    }

    @Test
    void replaceComparesTheStoredFileAndWritesNewFiles() throws IOException {
        service.createResource(root, "rules/notes.txt", content("same"), false);
        var folder = userDir.resolve(PROJECT).resolve("rules");
        var target = folder.resolve("Notes.txt");
        var sameFile = Files.exists(target);
        var note = new UploadedFile("Notes.txt", "same".getBytes(StandardCharsets.UTF_8));
        var added = new UploadedFile("new.txt", "new".getBytes(StandardCharsets.UTF_8));

        var result = service.uploadFiles(root, "rules", List.of(note, added), ConflictPolicy.REPLACE);

        assertEquals("same", Files.readString(target));
        assertEquals("new", Files.readString(folder.resolve("new.txt")));
        assertEquals(sameFile ? List.of("rules/new.txt") : List.of("rules/Notes.txt", "rules/new.txt"),
                result.written());
        assertTrue(result.deleted().contains("rules/Main.xlsx"));
    }

    @Test
    void replaceDeletesOmittedFilesEvenWhenEveryUploadedFileIsUnchanged() throws Exception {
        saveBaseline();
        var descriptor = storedDescriptor();

        var result = service.uploadFiles(root, "", List.of(descriptor), ConflictPolicy.REPLACE);

        assertTrue(result.written().isEmpty());
        assertEquals(List.of("rules/Main.xlsx"), result.deleted());
        var changes = root.getProject().getLocalChanges();
        assertEquals(List.of("/rules/Main.xlsx"), changes.deleted());
        assertTrue(changes.modified().isEmpty());
        assertFalse(Files.exists(userDir.resolve(PROJECT).resolve("rules/Main.xlsx")));
    }

    @Test
    void identicalReplacementLeavesTheWorkingCopyCleanAndKeepsOtherEdits() throws Exception {
        saveBaseline();
        var project = root.getProject();
        var descriptor = Files.readString(userDir.resolve(PROJECT).resolve("rules.xml"));

        service.updateResource(root, "rules.xml", content(descriptor));

        assertFalse(project.isModified());
        assertTrue(project.getLocalChanges().isEmpty());

        service.createResource(root, "notes.txt", content("first"), false);
        service.updateResource(root, "notes.txt", content("other"));
        service.updateResource(root, "rules.xml", content(descriptor));

        assertTrue(project.isModified());
        assertEquals(List.of("/notes.txt"), project.getLocalChanges().added());
        assertTrue(project.getLocalChanges().modified().isEmpty());
        assertEquals("other", Files.readString(userDir.resolve(PROJECT).resolve("notes.txt")));
    }

    private FileBaseline baseline(String name) throws IOException {
        var path = userDir.resolve(PROJECT).resolve(name);
        return new FileBaseline(null, Files.size(path), Files.getLastModifiedTime(path).toMillis());
    }

    @Test
    void aFileOfANewFolderIsFoundUnderItsFolder() {
        service.createResource(root, "rules/Model/Driver.md", content("driver"), true);
        service.createResource(root, "rules/Rating/Environment.md", content("environment"), true);

        assertEquals(List.of("Environment.md"), namesUnder("rules/Rating"));
        assertEquals(List.of("Driver.md"), namesUnder("rules/Model"));
    }

    @Test
    void aDeletedFileIsFoundNoMore() {
        service.createResource(root, "rules/Rating/Archive/rate.md", content("rate"), true);
        service.createResource(root, "rules/Rating/premium.md", content("premium"), true);

        service.deleteResource(root, "rules/Rating/Archive/rate.md", null);

        assertThrows(NotFoundException.class, () -> service.getResource(root, "rules/Rating/Archive/rate.md", null));
        assertEquals(List.of("premium.md"), namesUnder("rules/Rating"));
    }

    @Test
    void aMovedFileIsFoundAtItsNewPathAlone() {
        service.createResource(root, "rules/Rating/rate.md", content("rate"), true);

        service.moveResource(root, "rules/Rating/rate.md", "rules/Rating/Factors/rate.md");

        assertThrows(NotFoundException.class, () -> service.getResource(root, "rules/Rating/rate.md", null));
        assertEquals(List.of("rate.md"), namesUnder("rules/Rating/Factors"));
        assertEquals(List.of("rate.md"), namesUnder("rules/Rating"));
    }

    /** A folder copied onto a path that holds something already is refused, and neither folder changes. */
    @Test
    void aFolderIsNotCopiedOntoAnExistingFolder() {
        service.createResource(root, "rules/Source/one.md", content("one"), true);
        service.createResource(root, "rules/Target/two.md", content("two"), true);

        var refused = assertThrows(ConflictException.class,
                () -> service.copyResource(root, "rules/Source", "rules/Target"));

        assertEquals("openl.error.409.file.copy.failed.message", refused.getErrorCode());
        assertEquals(List.of("two.md"), namesUnder("rules/Target"));
        assertEquals(List.of("one.md"), namesUnder("rules/Source"));
    }

    /** A folder moved onto a path that holds something already is refused, and stays where it is. */
    @Test
    void aFolderIsNotMovedOntoAnExistingFolder() {
        service.createResource(root, "rules/Source/one.md", content("one"), true);
        service.createResource(root, "rules/Target/two.md", content("two"), true);

        var refused = assertThrows(ConflictException.class,
                () -> service.moveResource(root, "rules/Source", "rules/Target"));

        assertEquals("openl.error.409.file.move.failed.message", refused.getErrorCode());
        assertEquals(List.of("two.md"), namesUnder("rules/Target"));
        assertEquals(List.of("one.md"), namesUnder("rules/Source"));
    }

    /** An extension is matched regardless of its case, whatever language the server runs in. */
    @Test
    void filtersByAnExtensionInCapitalsUnderTheTurkishLocale() {
        service.createResource(root, "rules/Config/app.ini", content("[app]"), true);
        var locale = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr"));
        try {
            var query = FileCriteriaQuery.builder().extension("INI").build();
            var listed = service.getResources(root, query, true, FileViewMode.FLAT, null)
                    .stream()
                    .filter(node -> "file".equals(node.getType()))
                    .map(FsNode::getName)
                    .toList();
            var found = search.search(root, FileSearchQuery.builder().extension("INI").recursive(true).build())
                    .stream()
                    .map(FsNode::getName)
                    .toList();

            assertEquals(List.of("app.ini"), listed);
            assertEquals(List.of("app.ini"), found);
        } finally {
            Locale.setDefault(locale);
        }
    }

    /** The names of the files under a folder of the project, at any depth. */
    private List<String> namesUnder(String folder) {
        var query = FileCriteriaQuery.builder().basePath(folder).build();
        return service.getResources(root, query, true, FileViewMode.FLAT, null)
                .stream()
                .filter(node -> "file".equals(node.getType()))
                .map(FsNode::getName)
                .sorted()
                .toList();
    }

    private static ByteArrayInputStream content(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void save(LocalRepository repository, String name, String text) throws IOException {
        var data = new FileData();
        data.setName(name);
        repository.save(data, content(text));
    }
}
