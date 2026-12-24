package org.openl.rules.ruleservice.deployer;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import org.openl.rules.dataformat.yaml.YamlMapperFactory;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.folder.FileChangesFromFolder;
import org.openl.util.IOUtils;

class RulesDeployerServiceTest {

    private static final String MULTIPLE_DEPLOYMENT = "multiple-deployment.zip";
    private static final String SINGLE_DEPLOYMENT = "single-deployment.zip";
    private static final String NO_NAME_DEPLOYMENT = "no-name-deployment.zip";
    private static final String DEPLOY_PATH = "deploy/";

    private Repository mockedDeployRepo;
    private RulesDeployerService deployer;
    private ArgumentCaptor<FileData> fileDataCaptor;
    private ArgumentCaptor<InputStream> streamCaptor;
    private ArgumentCaptor<Iterable<FileItem>> fileChangesCaptor;

    @BeforeEach
    void setUp() {
        fileDataCaptor = forClass(FileData.class);
        streamCaptor = forClass(InputStream.class);
        fileChangesCaptor = ArgumentCaptor.captor();
    }

    /** A repository that keeps a deployed project as one archive. */
    private void init(boolean local) throws IOException {
        init(false, local);
    }

    /** A repository that keeps a deployed project as a folder of its files. */
    private void initWithFolders(boolean local) throws IOException {
        init(true, local);
    }

    private void init(boolean folders, boolean local) throws IOException {
        mockedDeployRepo = mock(Repository.class);
        when(mockedDeployRepo.supports())
                .thenReturn(new FeaturesBuilder(mockedDeployRepo).setFolders(folders).setLocal(local).build());
        when(mockedDeployRepo.list(anyString())).thenReturn(List.of());
        deployer = new RulesDeployerService(mockedDeployRepo, DEPLOY_PATH);
    }

    @Test
    void test_deploy_singleDeployment() throws Exception {
        init(false);
        try (var is = getResourceAsStream(SINGLE_DEPLOYMENT)) {
            deployer.deploy(is, true);
        }
        assertSingleDeployment(DEPLOY_PATH + "project2/project2");
    }

    @Test
    void test_deploy_singleDeployment_whenFoldersSupports() throws Exception {
        initWithFolders(false);
        try (var is = getResourceAsStream(SINGLE_DEPLOYMENT)) {
            deployer.deploy(is, true);
        }
        verify(mockedDeployRepo, never()).save(any(FileData.class), any(InputStream.class));
        verify(mockedDeployRepo, times(1))
                .save(fileDataCaptor.capture(), fileChangesCaptor.capture(), eq(ChangesetType.FULL));
        assertInstanceOf(FileChangesFromFolder.class, fileChangesCaptor.getValue());
        assertEquals(DEPLOY_PATH + "project2/project2", fileDataCaptor.getValue().getName());
    }

    @Test
    void test_deploy_singleDeployment_with_custom_name() throws Exception {
        init(false);
        try (var is = getResourceAsStream(SINGLE_DEPLOYMENT)) {
            deployer.deploy("customName", is, true);
        }
        assertSingleDeployment(DEPLOY_PATH + "project2/project2");
    }

    @Test
    void test_deploy_without_description() throws Exception {
        init(false);
        try (var is = getResourceAsStream(NO_NAME_DEPLOYMENT)) {
            deployer.deploy("customName", is, true);
        }
        verify(mockedDeployRepo, times(1)).save(fileDataCaptor.capture(), any(InputStream.class));
        final var actualFileData = fileDataCaptor.getValue();
        assertEquals("deploy/customName/customName", actualFileData.getName());
    }

    @Test
    void test_multideploy_without_name() throws Exception {
        init(false);
        try (var is = getResourceAsStream("noname-multiple-deployment.zip")) {
            deployer.deploy("customName-deployment", is, true);
        }
        List<FileItem> actualFileItems = catchDeployFileItems();
        final var baseDeploymentPath = DEPLOY_PATH + "customName-deployment/";
        assertMultipleDeployment(toSet(baseDeploymentPath + "project1", baseDeploymentPath + "project2"),
                actualFileItems);
    }

    @Test
    void test_deploy_singleDeployment_whenNotOverridable() throws Exception {
        init(false);
        try (var is = getResourceAsStream(SINGLE_DEPLOYMENT)) {
            deployer.deploy(is, false);
        }
        assertSingleDeployment(DEPLOY_PATH + "project2/project2");
    }

    @Test
    void test_deploy_singleDeployment_whenNotOverridableAndDeployedAlready() throws Exception {
        init(false);
        when(mockedDeployRepo.list(DEPLOY_PATH + "project2/")).thenReturn(List.of(new FileData()));
        try (var is = getResourceAsStream(SINGLE_DEPLOYMENT)) {
            deployer.deploy(is, false);
        }
        verify(mockedDeployRepo, never()).save(any(FileData.class), any(InputStream.class));
    }

    @Test
    void deploymentThatWasDeletedIsDeployedAgainWhenNotOverridable() throws Exception {
        init(false);
        var deleted = new FileData();
        deleted.setName(DEPLOY_PATH + "project2/project2");
        deleted.setDeleted(true);
        when(mockedDeployRepo.list(DEPLOY_PATH + "project2/")).thenReturn(List.of(deleted));
        try (var is = getResourceAsStream(SINGLE_DEPLOYMENT)) {
            deployer.deploy(is, false);
        }
        assertSingleDeployment(DEPLOY_PATH + "project2/project2");
    }

    @Test
    void test_deploy_singleDeployment_whenOverridableAndDeployedAlready() throws Exception {
        init(false);
        when(mockedDeployRepo.list(DEPLOY_PATH + "project2/")).thenReturn(List.of(new FileData()));
        try (var is = getResourceAsStream(SINGLE_DEPLOYMENT)) {
            deployer.deploy(is, true);
        }
        assertSingleDeployment(DEPLOY_PATH + "project2/project2");
    }

    private void assertSingleDeployment(String expectedName) throws IOException {
        verify(mockedDeployRepo, times(1)).save(fileDataCaptor.capture(), streamCaptor.capture());
        final var actualFileData = fileDataCaptor.getValue();
        assertNotNull(actualFileData);
        assertEquals(RulesDeployerService.DEFAULT_AUTHOR_NAME, actualFileData.getAuthor().getUsername());
        assertTrue(actualFileData.getSize() > 0, "Content size must be greater thar 0");
        assertEquals(expectedName, actualFileData.getName());
    }

    @Test
    void test_deploy_multipleDeployment() throws Exception {
        init(false);
        try (var is = getResourceAsStream(MULTIPLE_DEPLOYMENT)) {
            deployer.deploy(is, true);
        }
        List<FileItem> actualFileItems = catchDeployFileItems();
        final var baseDeploymentPath = DEPLOY_PATH + "yaml_project/";
        assertMultipleDeployment(toSet(baseDeploymentPath + "project1", baseDeploymentPath + "project2"),
                actualFileItems);
    }

    @Test
    void testRead() throws IOException {
        init(false);
        final var baseDeploymentPath = DEPLOY_PATH + "yaml_project/";
        when(mockedDeployRepo.read(baseDeploymentPath + "project1"))
                .thenReturn(createFileItem(baseDeploymentPath + "project1", "single-deployment.zip"));
        when(mockedDeployRepo.read(baseDeploymentPath + "project2"))
                .thenReturn(createFileItem(baseDeploymentPath + "project2", "no-name-deployment.zip"));
        var output = new ByteArrayOutputStream();
        deployer.read("yaml_project", toSet("yaml_project/project1", "yaml_project/project2"), output);
        Map<String, byte[]> entries = unzip(new ByteArrayInputStream(output.toByteArray()));
        assertEquals(5, entries.size());
        assertEquals("name: yaml_project\n", new String(entries.get("deployment.yaml"), StandardCharsets.UTF_8));
        assertNotNull(entries.get("project2/no-name-deployment.xlsx"));
        assertNotNull(entries.get("project1/rules.xml"));
        assertNotNull(entries.get("project1/rules/Project2-Main.xlsx"));
        assertNotNull(entries.get("project1/rules-deploy.xml"));
    }

    @Test
    void readNamesDeploymentOfYamlSyntaxInDescriptor() throws IOException {
        init(false);
        var name = "a #1: b";
        when(mockedDeployRepo.read(DEPLOY_PATH + name + "/project1"))
                .thenReturn(createFileItem(DEPLOY_PATH + name + "/project1", "single-deployment.zip"));
        when(mockedDeployRepo.read(DEPLOY_PATH + name + "/project2"))
                .thenReturn(createFileItem(DEPLOY_PATH + name + "/project2", "no-name-deployment.zip"));
        var output = new ByteArrayOutputStream();
        deployer.read(name, toSet(name + "/project1", name + "/project2"), output);

        var descriptor = unzip(new ByteArrayInputStream(output.toByteArray())).get("deployment.yaml");
        assertEquals(Map.of("name", name), YamlMapperFactory.getYamlMapper().readValue(descriptor, Map.class));
    }

    @Test
    void testRead2() throws IOException {
        init(false);
        when(mockedDeployRepo.read(DEPLOY_PATH + "project2/project2"))
                .thenReturn(createFileItem(DEPLOY_PATH + "project2/project2", "single-deployment.zip"));
        var output = new ByteArrayOutputStream();
        deployer.read("project2", toSet("project2/project2"), output);
        final var actualBytes = output.toByteArray();
        final byte[] expectedBytes = toByteArray(getResourceAsStream("single-deployment.zip"));
        assertEquals(expectedBytes.length, actualBytes.length);
        for (var i = 0; i < expectedBytes.length; i++) {
            assertEquals(expectedBytes[i], actualBytes[i]);
        }
    }

    private FileItem createFileItem(String projectName, String pathToArchive) {
        var data = new FileData();
        data.setName(projectName);
        return new FileItem(data, getResourceAsStream(pathToArchive));
    }

    @Test
    void test_EPBDS_10894() throws Exception {
        init(false);
        try (var is = getResourceAsStream("EPBDS-10894.zip")) {
            deployer.deploy(is, true);
        }
        assertEPBDS_10894();
    }

    @Test
    void test_EPBDS_10894_CustomName_mustNotApplied() throws Exception {
        init(false);
        try (var is = getResourceAsStream("EPBDS-10894.zip")) {
            deployer.deploy("EPBDS-10894.zip", is, true);
        }
        assertEPBDS_10894();
    }

    @Test
    void testMultiDeploymentFolderSupport_CustomName_mustNotApplied() throws Exception {
        initWithFolders(true);
        try (var is = getResourceAsStream("EPBDS-10894.zip")) {
            deployer.deploy("EPBDS-10894.zip", is, true);
        }
        var folderData = catchDeployFolders();
        assertEquals("EPBDS-10894_yaml_project", folderData.getName());
        assertEquals(13251, folderData.getSize());
    }

    @Test
    void testMultiDeploymentFolderSupport_NoDeploymentName() throws Exception {
        initWithFolders(true);
        try (var is = getResourceAsStream("noname-multiple-deployment.zip")) {
            deployer.deploy("customName-deployment", is, true);
        }
        var folderData = catchDeployFolders();
        assertEquals("customName-deployment", folderData.getName());
        assertEquals(13770, folderData.getSize());
    }

    @Test
    void testWrongFile() throws Exception {
        init(true);
        var notArchive = new ByteArrayInputStream("foo".getBytes(StandardCharsets.UTF_8));
        var e = assertThrows(Exception.class, () -> deployer.deploy("customName-deployment", notArchive, true));
        assertEquals("Provided file is not an archive!", e.getMessage());
        var baos = new ByteArrayOutputStream();
        IOUtils.closeQuietly(new ZipOutputStream(baos)); // make it empty
        var emptyArchive = new ByteArrayInputStream(baos.toByteArray());
        e = assertThrows(Exception.class, () -> deployer.deploy("customName-deployment", emptyArchive, true));
        assertEquals("Cannot create a project from the given file. Zip file is empty.", e.getMessage());
    }

    @Test
    void testDescriptorsDoNotResolveExternalEntities(@TempDir Path tempDir) throws Exception {
        init(false);
        var secret = Files.writeString(tempDir.resolve("secret.txt"), "leaked");
        var doctype = "<!DOCTYPE %s [<!ENTITY x SYSTEM \"" + secret.toUri() + "\">]>";
        var archive = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(archive)) {
            zip.putNextEntry(new ZipEntry("rules.xml"));
            zip.write((doctype.formatted("project") + "<project><name>&x;</name></project>").getBytes(UTF_8));
            zip.putNextEntry(new ZipEntry("rules-deploy.xml"));
            zip.write((doctype.formatted("rules-deploy") + "<rules-deploy><version>&x;</version></rules-deploy>")
                    .getBytes(UTF_8));
            zip.putNextEntry(new ZipEntry("Rules.xlsx"));
            zip.write(new byte[]{1});
        }

        deployer.deploy("customName", new ByteArrayInputStream(archive.toByteArray()), true);

        verify(mockedDeployRepo, times(1)).save(fileDataCaptor.capture(), any(InputStream.class));
        assertEquals("deploy/customName/customName", fileDataCaptor.getValue().getName());
    }

    @Test
    void namesThatLeaveTheDeploymentFolderAreRefused() throws Exception {
        init(false);
        for (var descriptor : List.of("<project><name>../escaped</name></project>",
                "<project><name>a/b</name></project>",
                "<project><name>..</name></project>")) {
            var archive = archive("rules.xml", descriptor);
            var e = assertThrows(IllegalArgumentException.class, () -> deployer.deploy("customName", archive, true));
            assertTrue(e.getMessage().startsWith("Invalid deployment or project name"), e.getMessage());
        }
        var versioned = archive("rules-deploy.xml", "<rules-deploy><version>1/../../escaped</version></rules-deploy>");
        assertThrows(IllegalArgumentException.class, () -> deployer.deploy("customName", versioned, true));
        verify(mockedDeployRepo, never()).save(any(FileData.class), any(InputStream.class));
    }

    @Test
    void nameOfTheRequestIsNotATemporaryFileName() throws Exception {
        init(false);
        try (var is = getResourceAsStream(SINGLE_DEPLOYMENT)) {
            deployer.deploy("a/b", is, true);
        }
        assertSingleDeployment(DEPLOY_PATH + "project2/project2");

        try (var is = getResourceAsStream(NO_NAME_DEPLOYMENT)) {
            var e = assertThrows(IllegalArgumentException.class, () -> deployer.deploy("a/b", is, true));
            assertEquals("Invalid deployment or project name 'a/b'.", e.getMessage());
        }
    }

    @Test
    void deploymentNameThatLeavesTheDeploymentFolderIsRefused() throws Exception {
        initWithFolders(false);
        var archive = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(archive)) {
            zip.putNextEntry(new ZipEntry("deployment.yaml"));
            zip.write("name: ../escaped".getBytes(UTF_8));
            zip.putNextEntry(new ZipEntry("project1/Rules.xlsx"));
            zip.write(new byte[]{1});
        }
        var in = new ByteArrayInputStream(archive.toByteArray());

        assertThrows(IllegalArgumentException.class, () -> deployer.deploy("customName", in, true));
        verify(mockedDeployRepo, never()).save(any(FileData.class), any(), any());
    }

    @Test
    void leftoversOfAMacArchiveAreNotRulesFiles() throws Exception {
        init(false);
        var archive = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(archive)) {
            zip.putNextEntry(new ZipEntry("deployment.yaml"));
            zip.write("name: mac".getBytes(UTF_8));
            for (var file : List.of("._Notes.xlsx", "project1/Rules.xlsx", "project1/._Rules.xlsx",
                    "project2/._Rules.xlsx", "project2/readme.txt", "__MACOSX/._Rules.xlsx", "__MACOSX/Rules.xlsx")) {
                zip.putNextEntry(new ZipEntry(file));
                zip.write(new byte[]{1});
            }
        }

        deployer.deploy(new ByteArrayInputStream(archive.toByteArray()), true);

        assertMultipleDeployment(Set.of(DEPLOY_PATH + "mac/project1"), catchDeployFileItems());
    }

    /** An archive of a project of one rules file and the given descriptor. */
    private static InputStream archive(String descriptorName, String descriptor) throws IOException {
        var archive = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(archive)) {
            zip.putNextEntry(new ZipEntry(descriptorName));
            zip.write(descriptor.getBytes(UTF_8));
            zip.putNextEntry(new ZipEntry("Rules.xlsx"));
            zip.write(new byte[]{1});
        }
        return new ByteArrayInputStream(archive.toByteArray());
    }

    private void assertEPBDS_10894() throws IOException {
        List<FileItem> actualFileItems = catchDeployFileItems();
        final var baseDeploymentPath = DEPLOY_PATH + "EPBDS-10894_yaml_project/";
        assertMultipleDeployment(toSet(baseDeploymentPath + "project1", baseDeploymentPath + "project2"),
                actualFileItems);
    }

    private List<FileItem> catchDeployFileItems() throws IOException {
        Class<List<FileItem>> listClass = (Class) List.class;
        var captor = forClass(listClass);

        verify(mockedDeployRepo, times(1)).save(captor.capture());
        return captor.getValue();
    }

    private FileData catchDeployFolders() throws IOException {
        verify(mockedDeployRepo, times(1))
                .save(fileDataCaptor.capture(), fileChangesCaptor.capture(), eq(ChangesetType.FULL));
        assertInstanceOf(FileChangesFromFolder.class, fileChangesCaptor.getValue());
        return fileDataCaptor.getValue();
    }

    private void assertMultipleDeployment(Set<String> expectedNames, List<FileItem> actualFileDatas) {
        assertFalse(actualFileDatas.isEmpty());
        var namesToVerify = new HashSet<>(expectedNames);
        var unexpectedNames = new HashSet<String>();
        for (FileItem actualFileItem : actualFileDatas) {
            final var actualFileData = actualFileItem.getData();
            assertNotNull(actualFileData);
            assertEquals(RulesDeployerService.DEFAULT_AUTHOR_NAME, actualFileData.getAuthor().getUsername());
            assertTrue(actualFileData.getSize() > 0, "Content size must be greater than 0");
            if (namesToVerify.contains(actualFileData.getName())) {
                namesToVerify.remove(actualFileData.getName());
            } else {
                unexpectedNames.add(actualFileData.getName());
            }
        }
        if (!unexpectedNames.isEmpty()) {
            fail("Unexpected deployment names: %s".formatted(String.join(", ", unexpectedNames)));
        }
        if (!namesToVerify.isEmpty()) {
            fail("Missed expected deployment names: %s".formatted(String.join(", ", namesToVerify)));
        }
    }

    private InputStream getResourceAsStream(String name) {
        return RulesDeployerServiceTest.class.getClassLoader().getResourceAsStream(name);
    }

    private Set<String> toSet(String... args) {
        return Stream.of(args).collect(Collectors.toSet());
    }

    static Map<String, byte[]> unzip(InputStream in) throws IOException {
        var entries = new HashMap<String, byte[]>();
        try (var zipStream = new ZipInputStream(in)) {
            ZipEntry zipEntry;
            while ((zipEntry = zipStream.getNextEntry()) != null) {
                if (zipEntry.isDirectory()) {
                    continue;
                }
                var name = zipEntry.getName();
                var outputStream = new ByteArrayOutputStream();
                IOUtils.copyAndClose(new ZippedFileInputStream(zipStream), outputStream);
                entries.put(name, outputStream.toByteArray());
            }
        }
        return entries;
    }

    private static byte[] toByteArray(InputStream source) throws IOException {
        var target = new ByteArrayOutputStream();
        IOUtils.copyAndClose(source, target);
        return target.toByteArray();
    }
}
