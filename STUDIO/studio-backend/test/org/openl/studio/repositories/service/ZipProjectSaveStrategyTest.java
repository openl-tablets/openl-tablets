package org.openl.studio.repositories.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.security.SimpleUser;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.rules.webstudio.web.repository.upload.zip.ZipCharsetDetector;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.impl.FileMappingData;
import org.openl.rules.workspace.dtr.impl.MappedRepository;
import org.openl.rules.workspace.filter.PathFilter;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.projects.service.tables.TableFormatting;
import org.openl.studio.projects.service.tables.TableTestProjects;
import org.openl.studio.projects.service.tables.UploadFormatting;
import org.openl.studio.repositories.model.CreateUpdateProjectModel;
import org.openl.util.IOUtils;
import org.openl.util.ZipUtils;

class ZipProjectSaveStrategyTest {

    private static final String BASE_RULES_LOCATION = "DESIGN/";

    private ZipProjectSaveStrategy saveStrategy;
    private DesignTimeRepository designTimeRepositoryMock;
    private UserManagementService userManagementService;
    private ArgumentCaptor<FileData> fileDataCaptor;

    @BeforeEach
    void setUp() {
        this.fileDataCaptor = forClass(FileData.class);

        this.designTimeRepositoryMock = mock(DesignTimeRepository.class);
        this.userManagementService = mock(UserManagementService.class);
        when(designTimeRepositoryMock.getRulesLocation()).thenReturn(BASE_RULES_LOCATION);
        var user = new SimpleUser();
        user.setDisplayName("John Smith");
        user.setEmail("jsmith@email");
        when(userManagementService.getUser(anyString())).thenReturn(user);

        ZipCharsetDetector zipCharsetDetectorMock = mock(ZipCharsetDetector.class);
        when(zipCharsetDetectorMock.detectCharset(any())).thenReturn(StandardCharsets.UTF_8);

        PathFilter zipFilterMock = mock(PathFilter.class);
        when(zipFilterMock.accept(anyString())).thenReturn(Boolean.TRUE);

        saveStrategy = new ZipProjectSaveStrategy(designTimeRepositoryMock,
                zipFilterMock,
                zipCharsetDetectorMock,
                userManagementService, new UploadFormatting(mock(TableFormatting.class)), ProjectFiles.of(null, null));
    }

    @Test
    void testSaveMappedRepo() throws Exception {
        mockDesignRepository(MappedRepository.class, "design1", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design1",
                "jsmith",
                "Project 1",
                "foo/Project 1",
                "Bar",
                false);
        var repo = designTimeRepositoryMock.getRepository(model.getRepoName());
        var actualFileItems = captureFileItems(repo);

        Path expected = Path.of("test-resources/upload/zip/project.zip");
        saveStrategy.save(repo, model, expected);
        verify(repo, times(1)).save(fileDataCaptor.capture(), any(), eq(ChangesetType.FULL));
        assertSame(expected, BASE_RULES_LOCATION + "Project 1/", actualFileItems);

        var actualData = fileDataCaptor.getValue();
        assertEquals(BASE_RULES_LOCATION + "Project 1", actualData.getName());
        assertEquals("Bar", actualData.getComment());
        assertEquals("jsmith@email", actualData.getAuthor().getEmail());
        assertEquals("John Smith", actualData.getAuthor().getName());
        assertEquals(1, actualData.getAdditionalData().size());
        var actualAddData = (FileMappingData) actualData.getAdditionalData().values().iterator().next();
        assertEquals(BASE_RULES_LOCATION + "Project 1", actualAddData.getExternalPath());
        assertEquals("foo/Project 1", actualAddData.getInternalPath());
    }

    @Test
    void the_folder_of_a_project_is_its_internal_path_in_a_mapped_repository_and_its_key_otherwise()
            throws IOException {
        mockDesignRepository(MappedRepository.class, "design1", builder -> builder.setVersions(true));
        mockDesignRepository(Repository.class, "design2", builder -> builder.setVersions(true));
        var mapped = new CreateUpdateProjectModel("design1", "jsmith", "Project 1", "foo/Project 1", "Bar", false);
        var mappedNoPath = new CreateUpdateProjectModel("design1", "jsmith", "Project 1", null, "Bar", false);
        var flat = new CreateUpdateProjectModel("design2", "jsmith", "Project 1", null, "Bar", false);

        // The folder an access list is kept at is the folder the project is saved to.
        assertEquals("foo/Project 1", saveStrategy.folderOf(designTimeRepositoryMock.getRepository("design1"), mapped));
        assertEquals("Project 1",
                saveStrategy.folderOf(designTimeRepositoryMock.getRepository("design1"), mappedNoPath));
        assertEquals(BASE_RULES_LOCATION + "Project 1",
                saveStrategy.folderOf(designTimeRepositoryMock.getRepository("design2"), flat));
    }

    @Test
    void testSaveMappedRepo2() throws Exception {
        mockDesignRepository(MappedRepository.class, "design1", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design1",
                "jsmith",
                "Project 1",
                null,
                "Bar",
                false);
        var repo = designTimeRepositoryMock.getRepository(model.getRepoName());
        var actualFileItems = captureFileItems(repo);

        Path expected = Path.of("test-resources/upload/zip/project.zip");
        saveStrategy.save(repo, model, expected);
        verify(repo, times(1)).save(fileDataCaptor.capture(), any(), eq(ChangesetType.FULL));
        assertSame(expected, BASE_RULES_LOCATION + "Project 1/", actualFileItems);

        var actualData = fileDataCaptor.getValue();
        assertEquals(BASE_RULES_LOCATION + "Project 1", actualData.getName());
        assertEquals("Bar", actualData.getComment());
        assertEquals("jsmith@email", actualData.getAuthor().getEmail());
        assertEquals("John Smith", actualData.getAuthor().getName());
        assertEquals(1, actualData.getAdditionalData().size());
        var actualAddData = (FileMappingData) actualData.getAdditionalData().values().iterator().next();
        assertEquals(BASE_RULES_LOCATION + "Project 1", actualAddData.getExternalPath());
        assertEquals("Project 1", actualAddData.getInternalPath());
    }

    @Test
    void testSaveNotFolderRepo() throws Exception {
        mockDesignRepository(Repository.class, "design2", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design2",
                "jsmith",
                "Project 1",
                null,
                null,
                false);
        var repo = designTimeRepositoryMock.getRepository(model.getRepoName());
        var actualStream = captureStream(repo);

        Path expected = Path.of("test-resources/upload/zip/project.zip");
        saveStrategy.save(repo, model, expected);
        verify(repo, times(1)).save(fileDataCaptor.capture(), any());
        assertSame(expected, actualStream.get());

        var actualData = fileDataCaptor.getValue();
        assertEquals(BASE_RULES_LOCATION + "Project 1", actualData.getName());
        assertEquals("", actualData.getComment());
        assertEquals("jsmith@email", actualData.getAuthor().getEmail());
        assertEquals("John Smith", actualData.getAuthor().getName());
        assertEquals(0, actualData.getAdditionalData().size());
    }

    @Test
    void testSaveNotFolderRepoAddsDescriptorWithoutMovingFiles() throws Exception {
        mockDesignRepository(Repository.class, "design2", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design2",
                "jsmith",
                "Project 2",
                null,
                null,
                false);
        var repo = designTimeRepositoryMock.getRepository(model.getRepoName());
        var actualStream = captureStream(repo);

        var source = Path.of("test-resources/upload/zip/excel-only-project.zip");
        saveStrategy.save(repo, model, source);

        assertDescriptorAddedWithoutMovingFiles(source, actualStream.get());
    }

    @Test
    void testSaveNotFolderRepoKeepsLegacyExcelModules(@TempDir Path tempFolder) throws Exception {
        mockDesignRepository(Repository.class, "design2", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design2",
                "jsmith",
                "Project 2",
                null,
                null,
                false);
        var repo = designTimeRepositoryMock.getRepository(model.getRepoName());
        var actualStream = captureStream(repo);

        var source = tempFolder.resolve("legacy-project.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(source))) {
            zip.putNextEntry(new ZipEntry("Main.xlsx"));
            zip.putNextEntry(new ZipEntry("Legacy.xls"));
            zip.putNextEntry(new ZipEntry("Macro.xlsm"));
        }
        saveStrategy.save(repo, model, source);

        var descriptor = descriptor(actualStream.get());
        var modulePaths = descriptor.getModules().stream().map(Module::getRulesRootPath).toList();
        assertEquals(3, modulePaths.size());
        assertEquals("*.xlsx", modulePaths.getFirst());
        assertTrue(modulePaths.contains("Legacy.xls"));
        assertTrue(modulePaths.contains("Macro.xlsm"));
    }

    @Test
    void testSaveMappedRepoCustomPath() throws Exception {
        mockDesignRepository(MappedRepository.class, "design1", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design1",
                "jsmith",
                "Project 1",
                "custom-name",
                "Bar",
                false);
        var repo = designTimeRepositoryMock.getRepository(model.getRepoName());
        var actualFileItems = captureFileItems(repo);

        Path expected = Path.of("test-resources/upload/zip/project.zip");
        saveStrategy.save(repo, model, expected);
        verify(repo, times(1)).save(fileDataCaptor.capture(), any(), eq(ChangesetType.FULL));
        final var expectedRootFolder = BASE_RULES_LOCATION + "Project 1/";
        assertSame(expected, expectedRootFolder, actualFileItems);

        var actualData = fileDataCaptor.getValue();
        assertEquals(BASE_RULES_LOCATION + "Project 1", actualData.getName());
        assertEquals("Bar", actualData.getComment());
        assertEquals("jsmith@email", actualData.getAuthor().getEmail());
        assertEquals("John Smith", actualData.getAuthor().getName());
        assertEquals(1, actualData.getAdditionalData().size());
        var actualAddData = (FileMappingData) actualData.getAdditionalData().values().iterator().next();
        assertEquals(BASE_RULES_LOCATION + "Project 1", actualAddData.getExternalPath());
        assertEquals("custom-name", actualAddData.getInternalPath());

        var descriptor = actualFileItems
                .get(expectedRootFolder + ProjectDescriptor.FILE_NAME);
        ((ByteArrayInputStream) descriptor.getStream()).reset();
        assertProjectDescriptor(expectedRootFolder, "Project 1", descriptor);
    }

    @Test
    void testSaveMappedRepoCustomPathExtraProjectDescriptor() throws Exception {
        mockDesignRepository(MappedRepository.class, "design1", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design1",
                "jsmith",
                "Project 2",
                "custom-name",
                "Bar",
                false);
        var repo = designTimeRepositoryMock.getRepository(model.getRepoName());
        var actualFileItems = captureFileItems(repo);

        Path expected = Path.of("test-resources/upload/zip/excel-only-project.zip");
        saveStrategy.save(repo, model, expected);
        verify(repo, times(1)).save(fileDataCaptor.capture(), any(), eq(ChangesetType.FULL));

        final var expectedRootFolder = BASE_RULES_LOCATION + "Project 2/";
        var descriptor = actualFileItems
                .remove(expectedRootFolder + ProjectDescriptor.FILE_NAME);
        var projectDescriptor = assertProjectDescriptor(expectedRootFolder, "Project 2", descriptor);
        assertRootXlsxModule(projectDescriptor);
        var workbook = actualFileItems.remove(expectedRootFolder + "Main.xlsx");
        assertNotNull(workbook);
        try (FileSystem fs = FileSystems.newFileSystem(ZipUtils.toJarURI(expected), Map.of());
             var expectedStream = Files.newInputStream(fs.getPath("/Main.xlsx"));
             var actualStream = workbook.getStream()) {
            assertTrue(org.apache.commons.io.IOUtils.contentEquals(expectedStream, actualStream));
        }
        assertTrue(actualFileItems.isEmpty());

        var actualData = fileDataCaptor.getValue();
        assertEquals(BASE_RULES_LOCATION + "Project 2", actualData.getName());
        assertEquals("Bar", actualData.getComment());
        assertEquals("jsmith@email", actualData.getAuthor().getEmail());
        assertEquals("John Smith", actualData.getAuthor().getName());
        assertEquals(1, actualData.getAdditionalData().size());
        var actualAddData = (FileMappingData) actualData.getAdditionalData().values().iterator().next();
        assertEquals(BASE_RULES_LOCATION + "Project 2", actualAddData.getExternalPath());
        assertEquals("custom-name", actualAddData.getInternalPath());
    }

    /**
     * An archive that declares more than its checksums are verified for is saved unchecked, so a file of it is read
     * no further than the size the archive records for it.
     */
    @Test
    void anArchiveWithAFileUnpackingToMoreThanItRecordsIsRefused(@TempDir Path tempFolder) throws Exception {
        var archive = understatedArchive(tempFolder);
        mockDesignRepository(MappedRepository.class, "design1", builder -> builder.setVersions(true));
        var folders = designTimeRepositoryMock.getRepository("design1");
        captureFileItems(folders);
        mockDesignRepository(Repository.class, "design2", builder -> builder.setVersions(true));
        var flat = designTimeRepositoryMock.getRepository("design2");
        captureStream(flat);

        for (var repository : List.of(folders, flat)) {
            var model = new CreateUpdateProjectModel("design", "jsmith", "Project 1", null, "Bar", false);
            var refused = assertThrows(BadRequestException.class, () -> saveStrategy.save(repository, model, archive));

            assertEquals("openl.error.400.file.archive.invalid.message", refused.getErrorCode());
            assertArrayEquals(new Object[]{
                    "The archive entry '/Main.xlsx' unpacks to more than the 2 bytes the archive records for it."},
                    refused.getArgs());
        }
        verify(flat, times(0)).save(any(FileData.class), any(InputStream.class));
    }

    /** An archive whose directory records 2 bytes for a file that unpacks to more. */
    private static Path understatedArchive(Path folder) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("Main.xlsx"));
            zip.write(new byte[64 * 1024]);
            zip.closeEntry();
        }
        var buffer = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        // The record of the file in the central directory, and the size it unpacks to in that record.
        var entry = buffer.limit() - 22 - 46 - "Main.xlsx".length();
        assertEquals(0x02014b50, buffer.getInt(entry));
        buffer.putInt(entry + 24, 2);
        return Files.write(folder.resolve("understated.zip"), buffer.array());
    }

    private ProjectDescriptor assertProjectDescriptor(String expectedRootFolder,
                                                      String expectedName,
                                                      FileItem descriptor) {
        assertNotNull(descriptor);
        assertEquals(expectedRootFolder + ProjectDescriptor.FILE_NAME,
                descriptor.getData().getName());
        var projectDescriptor = ProjectDescriptor.read(descriptor.getStream());
        assertNotNull(projectDescriptor);
        assertEquals(expectedName, projectDescriptor.getName());
        return projectDescriptor;
    }

    private static void assertDescriptorAddedWithoutMovingFiles(Path source, InputStream actual) throws IOException {
        var actualEntries = new HashMap<String, byte[]>();
        try (var actualZipStream = new ZipInputStream(actual)) {
            ZipEntry entry;
            while ((entry = actualZipStream.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    actualEntries.put(entry.getName(), actualZipStream.readAllBytes());
                }
            }
        }
        var descriptor = ProjectDescriptor
                .read(new ByteArrayInputStream(actualEntries.remove(ProjectDescriptor.FILE_NAME)));
        assertNotNull(descriptor);
        assertEquals("Project 2", descriptor.getName());
        assertRootXlsxModule(descriptor);
        try (FileSystem fs = FileSystems.newFileSystem(ZipUtils.toJarURI(source), Map.of())) {
            assertFalse(Files.exists(fs.getPath("/" + ProjectDescriptor.FILE_NAME)));
            assertArrayEquals(Files.readAllBytes(fs.getPath("/Main.xlsx")),
                    actualEntries.remove("Main.xlsx"));
        }
        assertTrue(actualEntries.isEmpty());
    }

    private static ProjectDescriptor descriptor(InputStream projectArchive) throws IOException {
        try (var zipStream = new ZipInputStream(projectArchive)) {
            ZipEntry entry;
            while ((entry = zipStream.getNextEntry()) != null) {
                if (ProjectDescriptor.FILE_NAME.equals(entry.getName())) {
                    return ProjectDescriptor.read(zipStream);
                }
            }
        }
        throw new AssertionError("Project descriptor is missing");
    }

    private static void assertRootXlsxModule(ProjectDescriptor descriptor) {
        assertEquals(List.of("*.xlsx"), descriptor.getModules().stream().map(Module::getRulesRootPath).toList());
    }

    private static void assertSame(Path expectedArchive, InputStream actualStream) throws IOException {
        try (FileSystem fs = FileSystems.newFileSystem(ZipUtils.toJarURI(expectedArchive),
                Map.of("encoding", StandardCharsets.UTF_8.displayName()))) {
            var root = fs.getPath("/");
            try (var actualZipStream = new ZipInputStream(actualStream)) {
                ZipEntry ze;
                while ((ze = actualZipStream.getNextEntry()) != null) {
                    if (!ze.isDirectory()) {
                        var expected = root.resolve(ze.getName());
                        try (InputStream expectedStream = Files.newInputStream(expected)) {
                            if (!"rules.xml".equals(ze.getName())) {
                                assertTrue(
                                        org.apache.commons.io.IOUtils.contentEquals(expectedStream, actualZipStream));
                            } else {
                                // rules xml must be modified
                                assertFalse(
                                        org.apache.commons.io.IOUtils.contentEquals(expectedStream, actualZipStream));
                            }
                        }
                    }
                }
            }
        }
    }

    private static void assertSame(Path expectedArchive,
                                   String expectedPrefix,
                                   Map<String, FileItem> actualFileItems) throws IOException {
        try (FileSystem fs = FileSystems.newFileSystem(ZipUtils.toJarURI(expectedArchive),
                Map.of("encoding", StandardCharsets.UTF_8.displayName()))) {
            var root = fs.getPath("/");
            actualFileItems.forEach((actualName, actualItem) -> {
                assertTrue(actualName.startsWith(expectedPrefix));
                var actualFileName = actualName.substring(expectedPrefix.length());
                var expected = root.resolve(actualFileName);
                assertTrue(Files.exists(expected));
                try (InputStream expectedStream = Files.newInputStream(expected);
                     var actualStream = actualItem.getStream()) {
                    if (!"rules.xml".equals(actualFileName)) {
                        assertTrue(org.apache.commons.io.IOUtils.contentEquals(expectedStream, actualStream));
                    } else {
                        // rules xml must be modified
                        assertFalse(org.apache.commons.io.IOUtils.contentEquals(expectedStream, actualStream));
                    }
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }

    @Test
    void testOverwriteFormatsTheWorkbooksOfTheArchive(@TempDir Path tempFolder) throws Exception {
        var saved = saveFormatting(tempFolder, true);

        assertEquals(Set.of(BASE_RULES_LOCATION + "Project 1/Main.xlsx",
                BASE_RULES_LOCATION + "Project 1/rules.xml"), saved.keySet(), "One descriptor, generated");
        assertEquals("Title", headerStyle(tempFolder, saved.get(BASE_RULES_LOCATION + "Project 1/Main.xlsx")));
        assertEquals("Project 1", ProjectDescriptor.read(saved.get(BASE_RULES_LOCATION + "Project 1/rules.xml")
                .getStream()).getName());
    }

    @Test
    void testOverwriteNamesTheDescriptorOfTheArchiveAfterTheProject(@TempDir Path tempFolder) throws Exception {
        var saved = saveFormatting(tempFolder, true, """
                <project>
                    <name>Other</name>
                    <modules>
                        <module>
                            <rules-root path="Main.xlsx"/>
                        </module>
                    </modules>
                </project>
                """);

        assertEquals("Title", headerStyle(tempFolder, saved.get(BASE_RULES_LOCATION + "Project 1/Main.xlsx")));
        assertEquals("Project 1", ProjectDescriptor.read(saved.get(BASE_RULES_LOCATION + "Project 1/rules.xml")
                .getStream()).getName());
    }

    @Test
    void testNewProjectKeepsTheWorkbooksOfTheArchiveAsUploaded(@TempDir Path tempFolder) throws Exception {
        var saved = saveFormatting(tempFolder, false);

        assertNull(headerStyle(tempFolder, saved.get(BASE_RULES_LOCATION + "Project 1/Main.xlsx")));
    }

    /** Saves an archive of one workbook while tables are formatted on save, as an overwrite or a new project. */
    private Map<String, FileItem> saveFormatting(Path tempFolder, boolean overwrite) throws IOException {
        return saveFormatting(tempFolder, overwrite, null);
    }

    /** The same, the archive holding the given descriptor. */
    private Map<String, FileItem> saveFormatting(Path tempFolder, boolean overwrite, @Nullable String descriptor)
            throws IOException {
        mockDesignRepository(MappedRepository.class, "design1", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design1", "jsmith", "Project 1", "foo/Project 1", "Bar", overwrite);
        var repo = designTimeRepositoryMock.getRepository(model.getRepoName());
        var saved = captureFileItems(repo);
        var archive = tempFolder.resolve("project.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive));
             var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Main");
            sheet.createRow(1).createCell(1).setCellValue("Datatype Person");
            var field = sheet.createRow(2);
            field.createCell(1).setCellValue("String");
            field.createCell(2).setCellValue("name");
            zip.putNextEntry(new ZipEntry("Main.xlsx"));
            workbook.write(zip);
            if (descriptor != null) {
                zip.putNextEntry(new ZipEntry("rules.xml"));
                zip.write(descriptor.getBytes(StandardCharsets.UTF_8));
            }
        }
        var formatting = mock(TableFormatting.class);
        when(formatting.onSave()).thenReturn(true);
        var studio = mock(WebStudio.class);
        var uploads = new UploadFormatting(formatting) {
            @Override
            public WebStudio getWebStudio() {
                return studio;
            }
        };
        PathFilter zipFilter = mock(PathFilter.class);
        when(zipFilter.accept(anyString())).thenReturn(Boolean.TRUE);
        var charsets = mock(ZipCharsetDetector.class);
        when(charsets.detectCharset(any())).thenReturn(StandardCharsets.UTF_8);

        new ZipProjectSaveStrategy(designTimeRepositoryMock, zipFilter, charsets, userManagementService, uploads,
                ProjectFiles.of(null, null)).save(repo, model, archive);
        return saved;
    }

    @Test
    void testOverwriteKeepsTheProtectedFilesOfTheProjectInPlaceOfTheArchiveOnes(@TempDir Path tempFolder)
            throws Exception {
        mockDesignRepository(MappedRepository.class, "design1", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design1", "jsmith", "Project 1", "foo/Project 1", "Bar", true);
        var repo = designTimeRepositoryMock.getRepository(model.getRepoName());
        var saved = captureFileItems(repo);
        var folder = BASE_RULES_LOCATION + "Project 1/";
        var pom = new FileData();
        pom.setName(folder + "pom.xml");
        var descriptor = new FileData();
        descriptor.setName(folder + "rules.xml");
        when(repo.list(folder)).thenReturn(List.of(pom, descriptor));
        when(repo.read(folder + "pom.xml")).thenReturn(new FileItem(pom,
                new ByteArrayInputStream("<kept/>".getBytes(StandardCharsets.UTF_8))));
        var archive = tempFolder.resolve("project.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("rules.xml"));
            zip.write("<project><name>Project 1</name></project>".getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("pom.xml"));
            zip.write("<uploaded/>".getBytes(StandardCharsets.UTF_8));
        }
        var projectFiles = ProjectFiles.of("pom.xml", null);
        PathFilter zipFilter = path -> !projectFiles.isProtected(path);
        var charsets = mock(ZipCharsetDetector.class);
        when(charsets.detectCharset(any())).thenReturn(StandardCharsets.UTF_8);

        new ZipProjectSaveStrategy(designTimeRepositoryMock, zipFilter, charsets, userManagementService,
                new UploadFormatting(mock(TableFormatting.class)), projectFiles).save(repo, model, archive);

        assertEquals(Set.of(folder + "rules.xml", folder + "pom.xml"), saved.keySet());
        assertEquals("<kept/>", new String(saved.get(folder + "pom.xml").getStream().readAllBytes(),
                StandardCharsets.UTF_8));
    }

    private static String headerStyle(Path tempFolder, FileItem workbook) throws IOException {
        var file = tempFolder.resolve("saved.xlsx");
        Files.write(file, workbook.getStream().readAllBytes());
        return TableTestProjects.styleNameAt(file, "Main", 1, 1);
    }

    private Map<String, FileItem> captureFileItems(Repository repo) throws IOException {
        var actualFileItems = new HashMap<String, FileItem>();
        when(repo.save(any(FileData.class), any(), eq(ChangesetType.FULL))).thenAnswer(a -> {
            // noinspection unchecked
            for (FileItem fileItem : (Iterable<FileItem>) a.getArguments()[1]) {
                if (actualFileItems.containsKey(fileItem.getData().getName())) {
                    throw new RuntimeException("Unexpected entry!");
                }
                var os = new ByteArrayOutputStream();
                IOUtils.copyAndClose(fileItem.getStream(), os);
                actualFileItems.put(fileItem.getData().getName(),
                        new FileItem(fileItem.getData(), new ByteArrayInputStream(os.toByteArray())));
            }
            return null;
        });
        return actualFileItems;
    }

    private AtomicReference<InputStream> captureStream(Repository repo) throws IOException {
        var holder = new AtomicReference<InputStream>();
        when(repo.save(any(FileData.class), any())).thenAnswer(a -> {
            var os = new ByteArrayOutputStream();
            IOUtils.copyAndClose((InputStream) a.getArguments()[1], os);
            holder.set(new ByteArrayInputStream(os.toByteArray()));
            return null;
        });
        return holder;
    }

    private <T extends Repository> T mockDesignRepository(Class<T> tClass,
                                                          String repoName,
                                                          Consumer<FeaturesBuilder> featureConfig) throws IOException {
        T mockedRepo = mock(tClass);
        when(designTimeRepositoryMock.getRepository(repoName)).thenReturn(mockedRepo);

        when(mockedRepo.check(anyString())).thenReturn(null);

        var featuresBuilder = new FeaturesBuilder(mockedRepo);
        if (MappedRepository.class.isAssignableFrom(tClass)) {
            when(((MappedRepository) mockedRepo).getDelegate()).thenReturn(mockedRepo);
            featuresBuilder.setMappedFolders(true);
            featuresBuilder.setFolders(true);
        }
        featureConfig.accept(featuresBuilder);
        when(mockedRepo.supports()).thenReturn(featuresBuilder.build());

        return mockedRepo;
    }
}
