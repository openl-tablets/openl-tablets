package org.openl.rules.repository.zip;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.util.CollectionUtils;
import org.openl.util.IOUtils;

class ZippedLocalRepositoryTest {

    @TempDir
    private File repositoryRoot;
    @AutoClose
    private Repository repository;
    private Map<String, byte[]> singleDeployment;
    private Map<String, byte[]> multiDeployment;

    @BeforeEach
    void setUp() throws IOException {
        setUpZipRepository();
        configureZipRepository();
    }

    private void configureZipRepository(String... archives) {
        this.repository = new ZippedLocalRepository(repositoryRoot.getPath(), archives);
    }

    private void setUpZipRepository() throws IOException {
        var singleDeploymentEntries = new HashMap<String, byte[]>();
        singleDeploymentEntries.put("rules.xml", "foo".getBytes());
        singleDeploymentEntries.put("rules/Algorithm.xlsx", "bar".getBytes());
        singleDeploymentEntries.put("rules/dir/", null);
        generateZipFile("", "singleDeployment", singleDeploymentEntries);
        this.singleDeployment = Collections.unmodifiableMap(singleDeploymentEntries);

        var multiDeploymentEntries = new HashMap<String, byte[]>();
        multiDeploymentEntries.put("project1/rules.xml", "project1-foo".getBytes());
        multiDeploymentEntries.put("project1/rules/Algorithm1.xlsx", "project1-bar".getBytes());
        multiDeploymentEntries.put("project2/rules.xml", "project2-foo".getBytes());
        multiDeploymentEntries.put("project2/Algorithm2.xlsx", "project2-bar".getBytes());
        generateZipFile("", "multiDeployment.zip", multiDeploymentEntries);
        this.multiDeployment = Collections.unmodifiableMap(multiDeploymentEntries);
    }

    private void generateZipFile(String dirs, String name, Map<String, byte[]> entries) throws IOException {
        var zipFilePath = repositoryRoot.toPath().resolve(dirs);
        if (!Files.exists(zipFilePath)) {
            Files.createDirectories(zipFilePath);
        }
        zipFilePath = zipFilePath.resolve(name);
        if (Files.exists(zipFilePath)) {
            throw new IOException("Duplicated file " + name);
        }
        try (var zos = new ZipOutputStream(Files.newOutputStream(zipFilePath))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                var zipPath = entry.getKey();
                var zipEntry = new ZipEntry(zipPath);
                zos.putNextEntry(zipEntry);
                var bytes = entry.getValue();
                if (bytes != null) {
                    zos.write(bytes);
                }
                zos.closeEntry();
            }
        }
    }

    @Test
    void listFoldersTest() throws IOException {
        //test deployment folders
        var fileDataRoot = repository.listFolders("/");
        assertEquals(2, fileDataRoot.size());
        var fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFolderFileData(fileMap.get("singleDeployment"));
        assertExistsFolderFileData(fileMap.get("multiDeployment"));

        //test project folders
        fileDataRoot = repository.listFolders("/singleDeployment");
        assertEquals(1, fileDataRoot.size());
        fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFolderFileData(fileMap.get("singleDeployment/rules"));

        fileDataRoot = repository.listFolders("/multiDeployment");
        assertEquals(2, fileDataRoot.size());
        fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFolderFileData(fileMap.get("multiDeployment/project1"));
        assertExistsFolderFileData(fileMap.get("multiDeployment/project2"));
    }

    @Test
    void listFilesTest() throws IOException {
        //test folder files
        var fileDataRoot = repository.listFiles("/singleDeployment", null);
        assertEquals(2, fileDataRoot.size());
        var fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFileData(fileMap.get("singleDeployment/rules.xml"));
        assertExistsFileData(fileMap.get("singleDeployment/rules/Algorithm.xlsx"));

        fileDataRoot = repository.listFiles("/multiDeployment/project1", null);
        assertEquals(2, fileDataRoot.size());
        fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFileData(fileMap.get("multiDeployment/project1/rules.xml"));
        assertExistsFileData(fileMap.get("multiDeployment/project1/rules/Algorithm1.xlsx"));

        fileDataRoot = repository.listFiles("/multiDeployment/project2", null);
        assertEquals(2, fileDataRoot.size());
        fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFileData(fileMap.get("multiDeployment/project2/rules.xml"));
        assertExistsFileData(fileMap.get("multiDeployment/project2/Algorithm2.xlsx"));
    }

    @Test
    void listTest() throws IOException {
        var fileDataRoot = repository.list("/");
        assertEquals(6, fileDataRoot.size());
        var fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFileData(fileMap.get("singleDeployment/rules.xml"));
        assertExistsFileData(fileMap.get("singleDeployment/rules/Algorithm.xlsx"));
        assertExistsFileData(fileMap.get("multiDeployment/project1/rules.xml"));
        assertExistsFileData(fileMap.get("multiDeployment/project1/rules/Algorithm1.xlsx"));
        assertExistsFileData(fileMap.get("multiDeployment/project2/rules.xml"));
        assertExistsFileData(fileMap.get("multiDeployment/project2/Algorithm2.xlsx"));
    }

    @Test
    void readTest() throws IOException {
        assertSingleDeployment("/singleDeployment/rules.xml", "rules.xml");
        assertSingleDeployment("/singleDeployment/rules/Algorithm.xlsx", "rules/Algorithm.xlsx");
        assertMultiDeployment("/multiDeployment/project1/rules.xml", "project1/rules.xml");
        assertMultiDeployment("/multiDeployment/project1/rules/Algorithm1.xlsx", "project1/rules/Algorithm1.xlsx");
        assertMultiDeployment("/multiDeployment/project2/rules.xml", "project2/rules.xml");
        assertMultiDeployment("/multiDeployment/project2/Algorithm2.xlsx", "project2/Algorithm2.xlsx");
        //An archive must be returned as stream
        var zipArchive = repository.read("/multiDeployment");
        assertNotNull(zipArchive);
        read(zipArchive.getStream());
        zipArchive = repository.read("multiDeployment");
        assertNotNull(zipArchive);
        read(zipArchive.getStream());
    }

    @Test
    void initializationTest() throws IOException {
        assertDoesNotThrow(() -> {
            configureZipRepository("", null);
            configureZipRepository(repositoryRoot.getPath() + "\\singleDeployment", null);
        });

        var e = assertThrows(IllegalStateException.class,
                () -> configureZipRepository("multiDeployment.zip", "multiDeployment.zip"));
        assertEquals("An archive name [multiDeployment] is duplicated!", e.getMessage());

        e = assertThrows(IllegalStateException.class, () -> configureZipRepository("/multiDeployment.zip"));
        assertEquals("The path [/multiDeployment.zip] does not exist.", e.getMessage());

        e = assertThrows(IllegalStateException.class, () -> configureZipRepository("foo.zip"));
        assertEquals("The path [foo.zip] does not exist.", e.getMessage());

        Files.createDirectories(repositoryRoot.toPath().resolve("bar"));
        e = assertThrows(IllegalStateException.class, () -> configureZipRepository("bar"));
        assertEquals("[bar] is not archive.", e.getMessage());
    }

    @Test
    void specificArchiveConfiguredTest() throws IOException {
        configureZipRepository("multiDeployment.zip");
        assertMultiDeployment("/multiDeployment/project1/rules.xml", "project1/rules.xml");
        assertMultiDeployment("/multiDeployment/project1/rules/Algorithm1.xlsx", "project1/rules/Algorithm1.xlsx");
        assertMultiDeployment("/multiDeployment/project2/rules.xml", "project2/rules.xml");
        assertMultiDeployment("/multiDeployment/project2/Algorithm2.xlsx", "project2/Algorithm2.xlsx");

        var fileDataRoot = repository.list("/");
        assertEquals(4, fileDataRoot.size());
        var fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFileData(fileMap.get("multiDeployment/project1/rules.xml"));
        assertExistsFileData(fileMap.get("multiDeployment/project1/rules/Algorithm1.xlsx"));
        assertExistsFileData(fileMap.get("multiDeployment/project2/rules.xml"));
        assertExistsFileData(fileMap.get("multiDeployment/project2/Algorithm2.xlsx"));

        fileDataRoot = repository.listFiles("/multiDeployment/project1", null);
        assertEquals(2, fileDataRoot.size());
        fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFileData(fileMap.get("multiDeployment/project1/rules.xml"));
        assertExistsFileData(fileMap.get("multiDeployment/project1/rules/Algorithm1.xlsx"));

        fileDataRoot = repository.listFiles("/multiDeployment/project2", null);
        assertEquals(2, fileDataRoot.size());
        fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFileData(fileMap.get("multiDeployment/project2/rules.xml"));
        assertExistsFileData(fileMap.get("multiDeployment/project2/Algorithm2.xlsx"));

        fileDataRoot = repository.listFolders("/");
        assertEquals(1, fileDataRoot.size());
        fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFolderFileData(fileMap.get("multiDeployment"));

        fileDataRoot = repository.listFolders("/multiDeployment");
        assertEquals(2, fileDataRoot.size());
        fileMap = flatMap(fileDataRoot, FileData::getName);
        assertExistsFolderFileData(fileMap.get("multiDeployment/project1"));
        assertExistsFolderFileData(fileMap.get("multiDeployment/project2"));

        var e = assertThrows(IOException.class, () -> repository.listFiles("/singleDeployment", null));
        assertEquals("Unable to resolve the path [/singleDeployment].", e.getMessage());
    }

    @Test
    void pathNeverLeavesItsFolder() {
        var e = assertThrows(IOException.class,
                () -> repository.read("/singleDeployment/../multiDeployment/project1/rules.xml"));
        assertEquals("Unable to resolve the path [/singleDeployment/../multiDeployment/project1/rules.xml].",
                e.getMessage());
        assertThrows(IOException.class, () -> repository.list("/multiDeployment/./project1"));
    }

    @Test
    void archiveInsideArchiveIsAFile() throws IOException {
        var inner = new ByteArrayOutputStream();
        try (var zos = new ZipOutputStream(inner)) {
            zos.putNextEntry(new ZipEntry("rules.xml"));
            zos.write("inner".getBytes());
            zos.closeEntry();
        }
        generateZipFile("",
                "withInnerZip.zip",
                Map.of("project/rules.xml", "foo".getBytes(), "docs.zip", inner.toByteArray()));
        configureZipRepository("withInnerZip.zip");

        var folders = flatMap(repository.listFolders("/withInnerZip"), FileData::getName);
        assertEquals(List.of("withInnerZip/project"), List.copyOf(folders.keySet()));
        var files = flatMap(repository.list("/withInnerZip"), FileData::getName);
        assertExistsFileData(files.get("withInnerZip/docs.zip"));
        assertArrayEquals(inner.toByteArray(), read(repository.read("/withInnerZip/docs.zip").getStream()));
    }

    /** A close waits for an archive being opened, so it closes that archive too. */
    @Test
    void aCloseWaitsForTheOtherWorkOnTheOpenArchives() throws IOException, InterruptedException {
        assertNotNull(repository.check("singleDeployment/rules.xml"));
        Thread close;

        // The monitor of the repository guards the archives it keeps open
        synchronized (repository) {
            close = Thread.ofPlatform().start(() -> IOUtils.closeQuietly(repository));

            assertEquals(Thread.State.BLOCKED, blockedOrTerminated(close), "the close waits");
            assertNotNull(repository.check("singleDeployment/rules.xml"), "the archive is still open");
        }
        close.join(10_000);

        assertEquals(Thread.State.TERMINATED, close.getState());
    }

    /** The state of a thread once it waits for a monitor or ends, whichever comes first. */
    private static Thread.State blockedOrTerminated(Thread thread) {
        return await().atMost(Duration.ofSeconds(10))
                .pollDelay(Duration.ZERO)
                .pollInterval(Duration.ofMillis(1))
                .until(thread::getState, state -> state == Thread.State.BLOCKED || state == Thread.State.TERMINATED);
    }

    @Test
    void factoryReadsTheSettings() throws IOException {
        var settings = Map.of("uri", repositoryRoot.getPath(), "archives", " multiDeployment.zip , ", "id", "zipped");
        try (var zipRepository = (ZippedLocalRepository) new ZipRepositoryFactory().create(settings::get)) {
            assertEquals("zipped", zipRepository.getId());
            var folders = zipRepository.listFolders("/");
            assertEquals(1, folders.size());
            assertEquals("multiDeployment", folders.getFirst().getName());
        }
    }

    @Test
    void testNoUri() throws IOException {
        try (var noUriRepository = new ZippedLocalRepository(null)) {
            assertEquals(0, noUriRepository.list("/").size());
            assertEquals(0, noUriRepository.listFolders("").size());
            assertNull(noUriRepository.check("/"));
            assertNull(noUriRepository.read(""));
        }
    }

    private void assertSingleDeployment(String repositoryPath, String name) throws IOException {
        var actualFileItem = repository.read(repositoryPath);
        assertNotNull(actualFileItem);
        assertExistsFileData(actualFileItem.getData());
        assertArrayEquals(singleDeployment.get(name), read(actualFileItem.getStream()));
    }

    private void assertMultiDeployment(String repositoryPath, String name) throws IOException {
        var actualFileItem = repository.read(repositoryPath);
        assertNotNull(actualFileItem);
        assertExistsFileData(actualFileItem.getData());
        assertArrayEquals(multiDeployment.get(name), read(actualFileItem.getStream()));
    }

    private byte[] read(InputStream is) throws IOException {
        try {
            byte[] array = new byte[is.available()];
            is.read(array);
            return array;
        } finally {
            IOUtils.closeQuietly(is);
        }
    }

    private static void assertExistsFolderFileData(FileData actual) {
        assertNotNull(actual);
        assertNotNull(actual.getModifiedAt());
        assertNotNull(actual.getVersion());
    }

    private static void assertExistsFileData(FileData actual) {
        assertNotNull(actual);
        assertNotNull(actual.getModifiedAt());
        assertNull(actual.getVersion());
        assertNotEquals(0L, actual.getSize());
    }

    private static <T, K> Map<K, T> flatMap(List<T> list, Function<T, K> key) {
        if (CollectionUtils.isEmpty(list)) {
            return Map.of();
        }
        return list.stream().collect(Collectors.toMap(key, it -> it));
    }
}
