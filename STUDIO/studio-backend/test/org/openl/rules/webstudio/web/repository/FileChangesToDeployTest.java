package org.openl.rules.webstudio.web.repository;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.common.impl.CommonVersionImpl;
import org.openl.rules.common.impl.ProjectDescriptorImpl;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.FolderMapper;
import org.openl.rules.workspace.dtr.impl.FileMappingData;

/**
 * The files a deployment carries. A project of a deployment that cannot be read from the design repository stops the
 * deployment, instead of being left out of it without a word.
 *
 * @author Yury Molchan
 */
class FileChangesToDeployTest {

    private final DesignTimeRepository designRepository = mock(DesignTimeRepository.class);
    private final Repository repository = mock(Repository.class);

    private FileChangesToDeploy changes() {
        return changes(DeploymentExtras.NONE);
    }

    private FileChangesToDeploy changes(DeploymentExtras extras) {
        when(designRepository.getRepository("design")).thenReturn(repository);
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setFolders(true).build());
        var descriptor = ProjectDescriptorImpl.builder()
                .repositoryId("design")
                .projectName("P16638")
                .path("P16638")
                .projectVersion(new CommonVersionImpl("1"))
                .build();
        return new FileChangesToDeploy(List.of(descriptor), designRepository, "", "deployment/", "admin",
                ProjectFiles.of("pom.xml", "rules.xml"), extras);
    }

    /** A project whose every file is left out deploys its manifest, and the deployment goes on with the next one. */
    @Test
    void aProjectOfProtectedFilesOnlyDeploysItsManifest() throws Exception {
        var project = mock(AProject.class);
        when(project.getName()).thenReturn("P16638");
        var projectData = new FileData();
        projectData.setModifiedAt(new Date());
        when(project.getFileData()).thenReturn(projectData);
        when(designRepository.getProjectByPath(any(), any(), any(), any())).thenReturn(project);
        var pom = new FileData();
        pom.setName("P16638/pom.xml");
        when(repository.listFiles("P16638/", "1")).thenReturn(List.of(pom));

        var deployed = new ArrayList<String>();
        try (var changes = changes()) {
            changes.forEach(item -> deployed.add(item.getData().getName()));
        }

        assertEquals(List.of("deployment/P16638/META-INF/MANIFEST.MF"), deployed);
    }

    @Test
    void leavesTheProtectedFilesAndTheOldManifestOut() throws Exception {
        var project = mock(AProject.class);
        when(project.getName()).thenReturn("P16638");
        var projectData = new FileData();
        projectData.setModifiedAt(new Date());
        when(project.getFileData()).thenReturn(projectData);
        when(designRepository.getProjectByPath(any(), any(), any(), any())).thenReturn(project);
        var files = new ArrayList<FileData>();
        for (var name : List.of("rules.xml", "pom.xml", "META-INF/MANIFEST.MF", "rules/Main.xlsx", "rules/pom.xml")) {
            var file = new FileData();
            file.setName("P16638/" + name);
            files.add(file);
        }
        // The listing a repository answers may not be changed.
        when(repository.listFiles("P16638/", "1")).thenReturn(List.copyOf(files));
        when(repository.readHistory(anyString(), any())).thenAnswer(call -> new FileItem(call.<String>getArgument(0),
                new ByteArrayInputStream(new byte[0])));

        var deployed = new ArrayList<String>();
        try (var changes = changes()) {
            changes.forEach(item -> deployed.add(item.getData().getName()));
        }

        assertEquals(List.of("deployment/P16638/META-INF/MANIFEST.MF", "deployment/P16638/rules.xml",
                "deployment/P16638/rules/Main.xlsx", "deployment/P16638/rules/pom.xml"), deployed);
    }

    /**
     * A repository mapping its folders lists the files by their external names, which differ from the internal path
     * of the project: the protected files are still found by their path in the project (EPBDS-17397).
     */
    @Test
    void leavesTheProtectedFilesOutOfAProjectOfARepositoryMappingItsFolders() throws Exception {
        var mapped = mock(Repository.class, withSettings().extraInterfaces(FolderMapper.class));
        var mapper = (FolderMapper) mapped;
        when(designRepository.getRepository("design")).thenReturn(mapped);
        when(mapped.supports()).thenReturn(new FeaturesBuilder(mapped).setFolders(true).setMappedFolders(true).build());
        when(mapper.getRealPath("P16638")).thenReturn("internal/P16638");
        when(mapper.getBusinessName(anyString())).thenAnswer(call -> call.<String>getArgument(0)
                .replace("P16638#1a2b", "P16638"));
        var project = mock(AProject.class);
        when(project.getName()).thenReturn("P16638");
        when(designRepository.getProjectByPath(any(), any(), any(), any())).thenReturn(project);
        var files = new ArrayList<FileData>();
        for (var name : List.of("rules.xml", "pom.xml", "rules/Main.xlsx")) {
            var file = new FileData();
            file.setName("P16638#1a2b/" + name);
            file.addAdditionalData(new FileMappingData(file.getName(), "internal/P16638/" + name));
            files.add(file);
        }
        when(mapped.listFiles("internal/P16638/", "1")).thenReturn(files);
        when(mapped.readHistory(anyString(), any())).thenAnswer(call -> new FileItem(call.<String>getArgument(0),
                new ByteArrayInputStream(new byte[0])));
        var descriptor = ProjectDescriptorImpl.builder()
                .repositoryId("design")
                .projectName("P16638")
                .path("P16638")
                .projectVersion(new CommonVersionImpl("1"))
                .build();

        var deployed = new ArrayList<String>();
        try (var changes = new FileChangesToDeploy(List.of(descriptor), designRepository, "", "deployment/",
                "admin", ProjectFiles.of("pom.xml", "rules.xml"), DeploymentExtras.NONE)) {
            changes.forEach(item -> deployed.add(item.getData().getName()));
        }

        assertEquals(List.of("deployment/P16638/META-INF/MANIFEST.MF", "deployment/P16638/rules.xml",
                "deployment/P16638/rules/Main.xlsx"), deployed);
    }

    @Test
    void aProjectWithoutFilesStopsTheDeployment() throws Exception {
        var project = mock(AProject.class);
        when(project.getName()).thenReturn("P16638");
        when(designRepository.getProjectByPath(any(), any(), any(), any())).thenReturn(project);
        when(repository.listFiles(anyString(), any())).thenReturn(List.of());

        try (var changes = changes()) {
            var iterator = changes.iterator();
            var error = assertThrows(UnreadableProjectException.class, iterator::hasNext);

            assertEquals("P16638", error.getProjectName());
        }
    }

    @Test
    void writesTheLibrariesAndTheDownloadedProjectsAfterTheFilesOfTheProjects(@TempDir Path temp) throws Exception {
        var project = mock(AProject.class);
        when(project.getName()).thenReturn("P16638");
        when(designRepository.getProjectByPath(any(), any(), any(), any())).thenReturn(project);
        when(repository.listFiles("P16638/", "1")).thenReturn(List.of(file("P16638/rules.xml"),
                file("P16638/lib/kept.jar")));
        when(repository.readHistory(anyString(), any())).thenAnswer(
                call -> new FileItem(call.<String>getArgument(0), new ByteArrayInputStream(new byte[0])));
        var kept = Files.writeString(temp.resolve("kept.jar"), "downloaded");
        var added = Files.writeString(temp.resolve("added.jar"), "downloaded");
        var domain = Files.createDirectories(temp.resolve("domain-1.0.0-1/rules"));
        Files.writeString(domain.resolveSibling("rules.xml"), "<project/>");
        Files.writeString(domain.resolve("Main.xlsx"), "");
        var extras = new DeploymentExtras(Map.of("P16638", List.of(kept, added)),
                Map.of("Domain", domain.getParent()));

        var written = new ArrayList<String>();
        try (var changes = changes(extras)) {
            for (var item : changes) {
                written.add(item.getData().getName());
            }
        }

        assertEquals(List.of("deployment/P16638/META-INF/MANIFEST.MF",
                "deployment/P16638/rules.xml",
                "deployment/P16638/lib/kept.jar",
                "deployment/P16638/lib/added.jar",
                "deployment/Domain/rules.xml",
                "deployment/Domain/rules/Main.xlsx"), written);
    }

    @Test
    void repacksAnArchivedProjectWithItsManifestThroughAFileDeletedOnceDeployed() throws Exception {
        var history = new FileData();
        history.setModifiedAt(new Date());
        when(repository.checkHistory("P16638", "1")).thenReturn(history);
        when(repository.readHistory("P16638", "1")).thenAnswer(
                call -> new FileItem("P16638", new ByteArrayInputStream(zip("rules.xml", "<project/>"))));

        var written = new LinkedHashMap<String, String>();
        try (var changes = changes()) {
            when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setFolders(false).build());
            for (var item : changes) {
                written.put(item.getData().getName(), new String(item.getStream().readAllBytes(), UTF_8));
            }
            assertEquals(1, deploymentFilesLeft().size(), "the repacked archive is kept while it is deployed");
        }

        assertEquals(List.of("deployment/P16638/META-INF/MANIFEST.MF", "deployment/P16638/rules.xml"),
                List.copyOf(written.keySet()));
        assertEquals("<project/>", written.get("deployment/P16638/rules.xml"));
        assertEquals(List.of(), deploymentFilesLeft());
    }

    private static byte[] zip(String name, String content) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(content.getBytes(UTF_8));
            zip.closeEntry();
        }
        return out.toByteArray();
    }

    /** The temporary files of the deployments that are still there. */
    private static List<Path> deploymentFilesLeft() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(file -> file.getFileName().toString().startsWith("openl-deployment")).toList();
        }
    }

    private static FileData file(String name) {
        var file = new FileData();
        file.setName(name);
        file.setVersion("1");
        return file;
    }

    @Test
    void aProjectThatCannotBeFoundStopsTheDeployment() throws Exception {
        when(designRepository.getProjectByPath(any(), any(), any(), any())).thenThrow(new IOException("not found"));

        try (var changes = changes()) {
            var iterator = changes.iterator();
            var error = assertThrows(UnreadableProjectException.class, iterator::hasNext);

            assertEquals("The project 'P16638' cannot be read from the design repository.", error.getMessage());
        }
    }

    @Test
    void aProjectMissingAtItsPathStopsTheDeployment() {
        try (var changes = changes()) {
            var iterator = changes.iterator();
            var error = assertThrows(UnreadableProjectException.class, iterator::hasNext);

            assertEquals("P16638", error.getProjectName());
        }
    }
}
