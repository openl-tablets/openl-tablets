package org.openl.rules.repository.azure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import com.azure.core.http.rest.PagedIterable;
import com.azure.core.http.rest.Response;
import com.azure.core.util.BinaryData;
import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.models.BlobItem;
import com.azure.storage.blob.models.BlobProperties;
import com.azure.storage.blob.models.BlockBlobItem;
import com.azure.storage.blob.models.ListBlobsOptions;
import com.azure.storage.blob.options.BlobParallelUploadOptions;
import com.azure.storage.blob.specialized.BlobInputStream;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.dataformat.yaml.YamlMapperFactory;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.folder.FileChangesFromZip;
import org.openl.util.IOUtils;

class AzureBlobRepositoryTest {
    private AzureBlobRepository repo;
    private final YAMLMapper mapper = YamlMapperFactory.getYamlMapper();
    private final Map<String, List<BlobEmulation>> blobs = new HashMap<>();

    @BeforeEach
    void setUp() throws IOException {
        var client = mockContainerClient();

        repo = new AzureBlobRepository();
        repo.setBlobContainerClient(client);
        repo.initialize();
    }

    @AfterEach
    void tearDown() {
        blobs.clear();
        repo.close();
    }

    @Test
    void listFolders() throws IOException {
        // Find projects in the rules folder
        var folders = repo.listFolders("rules/");
        assertNotNull(folders);
        assertEquals(2, folders.size());

        assertContains(folders, "rules/project1");
        assertContains(folders, "rules/project2");

        // Finding folders inside the projects
        var subFolders = repo.listFolders("rules/project2/");
        assertNotNull(subFolders);
        assertEquals(2, subFolders.size());
        assertContains(subFolders, "rules/project2/folder1");
        assertContains(subFolders, "rules/project2/folder2");
    }

    @Test
    void listFoldersListsAFolderOfSeveralProjectsOnce() throws IOException {
        addBlobsForProject("rules/group/project3", "version31", "rules/group/project3/file31");
        addBlobsForProject("rules/group/project4", "version41", "rules/group/project4/file41");

        var folders = repo.listFolders("rules/");
        assertEquals(3, folders.size());
        assertContains(folders, "rules/project1");
        assertContains(folders, "rules/project2");
        assertContains(folders, "rules/group");
    }

    @Test
    void listFiles() throws IOException {
        var files1 = repo.listFiles("rules/project1/", "version11");
        assertNotNull(files1);
        assertEquals(2, files1.size());
        assertContains(files1, "rules/project1/file11");
        assertContains(files1, "rules/project1/file12");

        var files2 = repo.listFiles("rules/project2/", "version21");
        assertNotNull(files2);
        assertEquals(2, files2.size());
        assertContains(files2, "rules/project2/folder1/file23");
        assertContains(files2, "rules/project2/folder2/file24");
    }

    @Test
    void saveFolder() throws IOException {
        var changes = Arrays.asList(
                new FileItem("rules/project1/new-path/file14", IOUtils.toInputStream("Added")),
                new FileItem("rules/project1/file11", IOUtils.toInputStream("Modified")));

        var folderData = createFileData("rules/project1");

        var savedData = repo.save(folderData, changes, ChangesetType.DIFF);
        assertNotNull(savedData);
        var files = repo.list("rules/project1/");
        assertContains(files, "rules/project1/new-path/file14");
        assertContains(files, "rules/project1/file11");
        assertContains(files, "rules/project1/file12");
        assertEquals(3, files.size());
    }

    @Test
    void saveFolderKeepsTheFilesOfTheEarlierVersion() throws IOException {
        var changes = List.of(new FileItem("rules/project1/file11", IOUtils.toInputStream("Modified")));
        repo.save(createFileData("rules/project1"), changes, ChangesetType.DIFF);

        try (var input = repo.readHistory("rules/project1/file11", "version11").getStream()) {
            assertEquals(createFileContent("rules/project1/file11"),
                    new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void list() throws IOException {
        assertEquals(4, repo.list("").size());
        assertEquals(2, repo.list("rules/project1/").size());
        assertEquals(0, repo.list("rules/project1/folder1").size());
        assertEquals(2, repo.list("rules/project2/").size());
        assertEquals(1, repo.list("rules/project2/folder1").size());
    }

    @Test
    void check() throws IOException {
        assertNull(repo.check("rules/project1/absent-file"));

        var file1 = repo.check("rules/project1/file11");
        assertNotNull(file1);
        assertEquals(createFileContent(file1.getName()).length(), file1.getSize());

        var file2 = repo.check("rules/project2/folder2/file24");
        assertNotNull(file2);
        assertEquals(createFileContent(file2.getName()).length(), file2.getSize());
    }

    @Test
    void read() throws IOException {
        assertNull(repo.read("rules/project1/absent-file"));

        var file1 = "rules/project1/file11";
        assertEquals(createFileContent(file1), readFile(file1));
        var file2 = "rules/project2/folder1/file23";
        assertEquals(createFileContent(file2), readFile(file2));
    }

    @Test
    void saveFolderReadsEveryFileOfOneArchive() throws IOException {
        var archive = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(archive)) {
            for (var name : List.of("file1", "folder/file2")) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(("content of " + name).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }

        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive.toByteArray()))) {
            repo.save(createFileData("rules/zipped"),
                    new FileChangesFromZip(zip, "rules/zipped"),
                    ChangesetType.FULL);
        }

        assertEquals("content of file1", readFile("rules/zipped/file1"));
        assertEquals("content of folder/file2", readFile("rules/zipped/folder/file2"));
    }

    private String readFile(String file1) throws IOException {
        try (var input = repo.read(file1).getStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void delete() throws IOException {
        var projectPath = "rules/project1";
        // Archive the project
        var projectData = new FileData();
        projectData.setName(projectPath);
        projectData.setComment("Delete project1");
        projectData.setAuthor(new UserInfo("john_smith"));
        assertTrue(repo.delete(projectData), "'project1' has not been deleted");

        var deletedProject = repo.check(projectPath);
        assertTrue(deletedProject.isDeleted(), "'project1' is not deleted");

        // Restore the project
        var toDelete = new FileData();
        toDelete.setAuthor(new UserInfo("john_smith"));
        toDelete.setName(projectPath);
        toDelete.setVersion(deletedProject.getVersion());
        toDelete.setComment("Delete project1.");
        assertTrue(repo.deleteHistory(toDelete));
        deletedProject = repo.check(projectPath);
        assertFalse(deletedProject.isDeleted(), "'project1' is not restored");
        assertEquals("Delete project1.", deletedProject.getComment());

        // Count actual changes in history
        assertEquals(3, repo.listHistory(projectPath).size(), "Actual project changes must be 3.");

        // Erase the project
        toDelete.setName(projectPath);
        toDelete.setVersion(null);
        toDelete.setComment("Erase project1");
        assertTrue(repo.deleteHistory(toDelete));
        deletedProject = repo.check(projectPath);
        assertNull(deletedProject, "'project1' is not erased");
    }

    @Test
    void erasingAProjectKeepsTheProjectsWhoseNamesStartWithItsName() throws IOException {
        addBlobsForProject("rules/project10", "version101", "rules/project10/file101");
        var toErase = createFileData("rules/project1");

        assertTrue(repo.deleteHistory(toErase));

        assertNull(repo.check("rules/project1"));
        assertNotNull(repo.check("rules/project10"));
        assertNotNull(repo.read("rules/project10/file101"));
    }

    @Test
    void listHistory() throws IOException {
        var project2History = repo.listHistory("rules/project2");
        assertEquals(1, project2History.size());
        assertEquals("version21", project2History.getFirst().getVersion());

        final var newVersion = addFileToProject2AndSave().getVersion();

        project2History = repo.listHistory("rules/project2");
        assertEquals(2, project2History.size());
        assertEquals("version21", project2History.getFirst().getVersion());
        assertEquals(newVersion, project2History.get(1).getVersion());
    }

    @Test
    void checkHistory() throws IOException {
        assertEquals("version11", repo.checkHistory("rules/project1/file11", "version11").getVersion());
        assertNull(repo.checkHistory("rules/project1/file11", "absent"));

        assertEquals("version11", repo.checkHistory("rules/project1", "version11").getVersion());

        final var newVersion = addFileToProject2AndSave().getVersion();
        assertEquals("version21", repo.checkHistory("rules/project2", "version21").getVersion());
        assertEquals(newVersion, repo.checkHistory("rules/project2", newVersion).getVersion());

        assertNull(repo.checkHistory("rules/project2", "absent"));
    }

    @Test
    void readHistory() throws IOException {
        addFileToProject2AndSave();

        final var fileInProject2 = "rules/project2/folder1/file23";
        final var content = createFileContent(fileInProject2);
        try (var input = repo.readHistory(fileInProject2, "version21").getStream()) {
            var actual = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(content, actual);
        }

        assertNull(repo.readHistory(fileInProject2, "absent"));
    }

    @Test
    void copyHistory() throws IOException {
        var destProject = new FileData();
        destProject.setName("rules/project-copy");
        destProject.setComment("Copy of project1");
        destProject.setAuthor(new UserInfo("john_smith"));
        var projectCopy = repo.copyHistory("rules/project1", destProject, "version11");
        assertNotNull(projectCopy);
        assertEquals("rules/project-copy", projectCopy.getName());
        assertEquals("john_smith", projectCopy.getAuthor().getName());
        assertEquals("Copy of project1", projectCopy.getComment());
        assertEquals(FileData.UNDEFINED_SIZE, projectCopy.getSize());
        var projectCopyFiles = repo.list("rules/project-copy/");
        assertEquals(2, projectCopyFiles.size());
        assertContains(projectCopyFiles, "rules/project-copy/file11");
        assertContains(projectCopyFiles, "rules/project-copy/file12");
    }

    private BlobContainerClient mockContainerClient() throws IOException {
        BlobContainerClient client = mock(BlobContainerClient.class);
        when(client.listBlobs(any(), any())).thenAnswer(invocation -> mockListBlobs(invocation.getArgument(0)));
        when(client.getBlobVersionClient(any(), any()))
                .thenAnswer(invocation -> mockGetBlobVersionClient(invocation.getArgument(0), invocation.getArgument(1)));
        when(client.getBlobClient(any()))
                .thenAnswer(invocation -> mockGetBlobVersionClient(invocation.getArgument(0), null));

        addBlobsForProject("rules/project1", "version11", "rules/project1/file11", "rules/project1/file12");
        addBlobsForProject("rules/project2",
                "version21",
                "rules/project2/folder1/file23",
                "rules/project2/folder2/file24");

        return client;
    }

    @SuppressWarnings("unchecked")
    private PagedIterable<BlobItem> mockPagedIterable(List<BlobItem> items) {
        var pagedIterable = mock(PagedIterable.class);
        when(pagedIterable.iterator()).thenReturn(items.iterator());
        when(pagedIterable.stream()).thenAnswer(invocation -> items.stream());
        return pagedIterable;
    }

    private PagedIterable<BlobItem> mockListBlobs(ListBlobsOptions options) {
        if (options.getDetails().getRetrieveVersions()) {
            List<BlobEmulation> versions = blobs.get(options.getPrefix());
            final var list = new ArrayList<BlobItem>(
                    versions == null ? List.of()
                            : versions.stream().map(BlobEmulation::getBlobItem).toList());
            // To conform behavior of Azure Blob Storage
            Collections.reverse(list);
            return mockPagedIterable(list);
        }
        return mockPagedIterable(blobs.entrySet()
                .stream()
                .filter(entry -> entry.getKey().startsWith(options.getPrefix()))
                .map(entry -> entry.getValue().getFirst().getBlobItem())
                .toList());
    }

    private BlobClient mockGetBlobVersionClient(String blobName, String versionId) throws IOException {
        final List<BlobEmulation> versions = blobs.get(blobName);
        if (versions != null) {
            for (BlobEmulation blob : versions) {
                if (versionId == null || versionId.equals(blob.getBlobItem().getVersionId())) {
                    return mockBlobClient(blob, blobName, versionId);
                }
            }
        }

        return mockBlobClient(null, blobName, versionId);
    }

    private BlobClient mockBlobClient(BlobEmulation blob, String blobName, String versionId) throws IOException {
        BlobClient client = mock(BlobClient.class);
        when(client.exists()).thenReturn(blob != null);
        if (blob != null) {
            blobName = blob.getBlobItem().getName();
            versionId = blob.getBlobItem().getVersionId();

            var stream = mockBlobInputStream(new ByteArrayInputStream(blob.getContent()));
            when(client.openInputStream()).thenReturn(stream);
        }
        when(client.getBlobName()).thenReturn(blobName);
        when(client.getVersionId()).thenReturn(versionId);
        when(client.uploadWithResponse(any(), any(), any()))
                .thenAnswer(invocation -> mockUploadWithResponse(client, invocation.getArgument(0)));
        var properties = mockBlobProperties(versionId, blob);
        when(client.getProperties()).thenReturn(properties);

        doAnswer(invocation -> mockDelete(Objects.requireNonNull(blob))).when(client).delete();

        when(client.downloadContent()).thenAnswer(invocation -> BinaryData.fromBytes(Objects.requireNonNull(blob)
                .getContent()));
        return client;
    }

    private Object mockDelete(BlobEmulation blob) {
        blobs.remove(blob.getBlobItem().getName());

        return null;
    }

    private BlobProperties mockBlobProperties(String versionId, BlobEmulation blob) {
        BlobProperties properties = mock(BlobProperties.class);
        when(properties.getVersionId()).thenReturn(versionId);
        when(properties.getCreationTime()).thenReturn(new Date().toInstant().atOffset(ZoneOffset.UTC));
        if (blob != null) {
            when(properties.getBlobSize()).thenReturn((long) blob.getContent().length);
        }
        return properties;
    }

    private BlobInputStream mockBlobInputStream(ByteArrayInputStream byteStream) throws IOException {
        BlobInputStream stream = mock(BlobInputStream.class);
        when(stream.read()).thenAnswer(delegatesTo(byteStream));
        when(stream.readAllBytes()).thenAnswer(delegatesTo(byteStream));
        when(stream.read(any())).thenAnswer(delegatesTo(byteStream));
        when(stream.read(any(), anyInt(), anyInt())).thenAnswer(delegatesTo(byteStream));
        return stream;
    }

    private Response<BlockBlobItem> mockUploadWithResponse(BlobClient client, BlobParallelUploadOptions options) {
        var versionId = UUID.randomUUID().toString();

        final List<ByteBuffer> block = options.getDataFlux().collectList().block();
        final var byteBuffer = Objects.requireNonNull(block).getFirst();
        byte[] content = new byte[byteBuffer.remaining()];
        byteBuffer.get(content);
        addBlob(client.getBlobName(), versionId, content);

        return mockResponse(versionId);
    }

    @SuppressWarnings("unchecked")
    private Response<BlockBlobItem> mockResponse(String versionId) {
        var response = mock(Response.class);
        final var blockBlobItem = mockBlockBlobItem(versionId);
        when(response.getValue()).thenReturn(blockBlobItem);
        return response;
    }

    private BlockBlobItem mockBlockBlobItem(String versionId) {
        BlockBlobItem blockBlobItem = mock(BlockBlobItem.class);
        when(blockBlobItem.getVersionId()).thenReturn(versionId);
        return blockBlobItem;
    }

    private void addBlobsForProject(String projectName,
                                    String versionId,
                                    String... fileNamesInProject) throws IOException {
        var commit = new AzureCommit();
        final var files = new ArrayList<FileInfo>();
        for (String fileName : fileNamesInProject) {
            var fileContent = createFileContent(fileName);
            final var revision = UUID.randomUUID().toString();

            addBlob(AzureBlobRepository.CONTENT_PREFIX + fileName,
                    revision,
                    fileContent.getBytes(StandardCharsets.UTF_8));

            var fileInfo = new FileInfo();
            fileInfo.setPath(fileName);
            fileInfo.setRevision(revision);
            files.add(fileInfo);
        }
        commit.setFiles(files);
        commit.setComment("Edit " + projectName);
        commit.setAuthor("john_smith");

        var commitFile = AzureBlobRepository.VERSIONS_PREFIX + projectName + "/" + AzureBlobRepository.VERSION_FILE;
        addBlob(commitFile, versionId, mapper.writeValueAsBytes(commit));
    }

    private String createFileContent(String fileName) {
        return "Hello " + fileName;
    }

    private void addBlob(String name, String versionId, byte[] content) {
        final var blobItem = new BlobItem();
        blobItem.setName(name);
        blobItem.setVersionId(versionId);
        final var versions = blobs.computeIfAbsent(name, k -> new ArrayList<>());
        // Newest version will be first.
        versions.addFirst(new BlobEmulation(blobItem, content));
    }

    private static void assertContains(List<FileData> files, String fileName) {
        var contains = false;
        for (FileData file : files) {
            if (fileName.equals(file.getName())) {
                contains = true;
                break;
            }
        }

        assertTrue(contains, "Files list does not contain the file '" + fileName + "'");
    }

    private FileData createFileData(String project) {
        var folderData = new FileData();
        folderData.setName(project);
        folderData.setAuthor(new UserInfo("john_smith"));
        folderData.setComment("Bulk change");
        return folderData;
    }

    private FileData addFileToProject2AndSave() throws IOException {
        var changes = List
                .of(new FileItem("rules/project2/new-path/new-file", IOUtils.toInputStream("Added")));
        var folderData = createFileData("rules/project2");

        return repo.save(folderData, changes, ChangesetType.DIFF);
    }
}
