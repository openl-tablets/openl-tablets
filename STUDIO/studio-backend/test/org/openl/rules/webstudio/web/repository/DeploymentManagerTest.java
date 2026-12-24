package org.openl.rules.webstudio.web.repository;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.common.CommonUser;
import org.openl.rules.common.impl.CommonVersionImpl;
import org.openl.rules.common.impl.ProjectDescriptorImpl;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.workspace.dtr.DesignTimeRepository;

/**
 * A deployment repository that keeps each project as an archive gets the libraries inside the archive of the
 * project, and every downloaded project as an archive of its own.
 */
class DeploymentManagerTest {

    @TempDir
    private Path temp;

    @Test
    void savesTheLibrariesInTheArchiveOfTheProjectAndTheDownloadedProjectsBesideIt() throws Exception {
        var saved = new LinkedHashMap<String, Map<String, String>>();
        var manager = manager(saved);
        var library = Files.writeString(temp.resolve("lib-1.0.0.jar"), "library");
        var domain = Files.createDirectories(temp.resolve("domain-1.0.0-1"));
        Files.writeString(domain.resolve("rules.xml"), "<project><name>Domain</name></project>");
        var user = mock(CommonUser.class);
        when(user.getUserName()).thenReturn("admin");
        var request = DeploymentRequest.builder()
                .productionRepositoryId("prod")
                .name("Rules")
                .projectDescriptors(List.of(ProjectDescriptorImpl.builder()
                        .repositoryId("design")
                        .projectName("Rules")
                        .path("Rules")
                        .projectVersion(new CommonVersionImpl("1"))
                        .build()))
                .currentUser(user)
                .extras(new DeploymentExtras(Map.of("Rules", List.of(library)), Map.of("Domain", domain)))
                .build();

        manager.deploy(request);

        assertEquals(List.of("deploy/Rules/Rules", "deploy/Rules/Domain"), new ArrayList<>(saved.keySet()));
        assertEquals(List.of(), deploymentFilesLeft(), "the archives are saved through files deleted afterwards");
        var rules = saved.get("deploy/Rules/Rules");
        assertEquals("<project><name>Rules</name></project>", rules.get("rules.xml"));
        assertEquals("library", rules.get("lib/lib-1.0.0.jar"));
        assertEquals(Map.of("rules.xml", "<project><name>Domain</name></project>"), saved.get("deploy/Rules/Domain"));
    }

    @Test
    void namesTheDeploymentOfADownloadedProjectAfterItsApiVersionAndKeepsWhatItDeploysAgain() throws Exception {
        var saved = new LinkedHashMap<String, Map<String, String>>();
        var deleted = new ArrayList<String>();
        var manager = manager(saved, deleted, List.of("deploy/Domain_Vv2/Domain", "deploy/Domain_Vv2/Gone"));
        var domain = Files.createDirectories(temp.resolve("domain-1.0.0-1"));
        Files.writeString(domain.resolve("rules.xml"), "<project><name>Domain</name></project>");
        Files.writeString(domain.resolve("rules-deploy.xml"), "<rules-deploy><version>v2</version></rules-deploy>");
        var user = mock(CommonUser.class);
        when(user.getUserName()).thenReturn("admin");
        var request = DeploymentRequest.builder()
                .productionRepositoryId("prod")
                .name("Domain")
                .projectDescriptors(List.of())
                .currentUser(user)
                .extras(new DeploymentExtras(Map.of(), Map.of("Domain", domain)))
                .downloadedFolder(domain)
                .build();

        assertEquals("Domain_Vv2", manager.deploy(request));

        assertEquals(List.of("deploy/Domain_Vv2/Domain"), new ArrayList<>(saved.keySet()));
        assertEquals(List.of("deploy/Domain_Vv2/Gone"), deleted, "the downloaded project is saved over, not deleted");
    }

    @Test
    void namesTheDeploymentAfterTheApiVersionOfTheProject() throws Exception {
        var saved = new LinkedHashMap<String, Map<String, String>>();
        var manager = manager(saved, "<rules-deploy><version>v3</version></rules-deploy>");

        assertEquals("Rules_Vv3", manager.deploy(rulesDeployment()));

        assertEquals(List.of("deploy/Rules_Vv3/Rules"), new ArrayList<>(saved.keySet()));
    }

    @Test
    void deploysAProjectWhoseRulesDeployCannotBeReadWithoutAnApiVersion() throws Exception {
        var saved = new LinkedHashMap<String, Map<String, String>>();
        var manager = manager(saved, "<rules-deploy><version>");

        assertEquals("Rules", manager.deploy(rulesDeployment()));

        assertEquals(List.of("deploy/Rules/Rules"), new ArrayList<>(saved.keySet()));
    }

    @Test
    void refusesAProjectItCannotReadFromTheDesignRepositoryAsTheUnreadableProject() throws Exception {
        var manager = manager(new LinkedHashMap<>());
        var design = mock(Repository.class);
        when(design.supports()).thenReturn(new FeaturesBuilder(design).setFolders(true).build());
        var designRepository = mock(DesignTimeRepository.class);
        when(designRepository.getRulesLocation()).thenReturn("rules/");
        when(designRepository.getRepository("design")).thenReturn(design);
        // A project saved without its rules.xml is not found as a project the user may read.
        when(designRepository.getProjectByPath("design", null, "Rules", "1"))
                .thenThrow(new AccessDeniedException("Access denied"));
        manager.setDesignRepository(designRepository);

        var failure = assertThrows(DeploymentException.class, () -> manager.deploy(rulesDeployment()));

        var unreadable = ExceptionUtils.throwableOfType(failure, UnreadableProjectException.class);
        assertNotNull(unreadable, "refused as the deployment to a repository of folders refuses it");
        assertEquals("Rules", unreadable.getProjectName());
    }

    @Test
    void refusesAProjectNotFoundAtItsPathAsTheUnreadableProject() throws Exception {
        var manager = manager(new LinkedHashMap<>());
        var design = mock(Repository.class);
        when(design.supports()).thenReturn(new FeaturesBuilder(design).setFolders(true).build());
        var designRepository = mock(DesignTimeRepository.class);
        when(designRepository.getRulesLocation()).thenReturn("rules/");
        when(designRepository.getRepository("design")).thenReturn(design);
        manager.setDesignRepository(designRepository);

        var failure = assertThrows(DeploymentException.class, () -> manager.deploy(rulesDeployment()));

        var unreadable = ExceptionUtils.throwableOfType(failure, UnreadableProjectException.class);
        assertNotNull(unreadable, "refused, not failed with a NullPointerException");
        assertEquals("Rules", unreadable.getProjectName());
    }

    @Test
    void refusesAProjectWhoseArchiveOfTheVersionIsNotFoundAsTheUnreadableProject() throws Exception {
        var manager = manager(new LinkedHashMap<>());
        var design = mock(Repository.class);
        when(design.supports()).thenReturn(new FeaturesBuilder(design).setFolders(false).build());
        var designRepository = mock(DesignTimeRepository.class);
        when(designRepository.getRulesLocation()).thenReturn("rules/");
        when(designRepository.getRepository("design")).thenReturn(design);
        manager.setDesignRepository(designRepository);

        var failure = assertThrows(DeploymentException.class, () -> manager.deploy(rulesDeployment()));

        var unreadable = ExceptionUtils.throwableOfType(failure, UnreadableProjectException.class);
        assertNotNull(unreadable, "refused, not failed with a NullPointerException");
        assertEquals("Rules", unreadable.getProjectName());
    }

    /** The deployment of the project {@code Rules} of the design repository. */
    private static DeploymentRequest rulesDeployment() {
        var user = mock(CommonUser.class);
        when(user.getUserName()).thenReturn("admin");
        return DeploymentRequest.builder()
                .productionRepositoryId("prod")
                .name("Rules")
                .projectDescriptors(List.of(ProjectDescriptorImpl.builder()
                        .repositoryId("design")
                        .projectName("Rules")
                        .path("Rules")
                        .projectVersion(new CommonVersionImpl("1"))
                        .build()))
                .currentUser(user)
                .extras(new DeploymentExtras(Map.of(), Map.of()))
                .build();
    }

    /** A manager deploying the project {@code Rules}, whose {@code rules-deploy.xml} has the given text. */
    private static DeploymentManager manager(Map<String, Map<String, String>> saved, String rulesDeploy)
            throws Exception {
        var resource = mock(AProjectResource.class);
        when(resource.getContent()).thenAnswer(call -> new ByteArrayInputStream(rulesDeploy.getBytes(UTF_8)));
        var project = mock(AProject.class);
        when(project.getArtefact(RulesDeploy.FILE_NAME)).thenReturn(resource);
        return manager(saved, new ArrayList<>(), List.of(), project);
    }

    private static DeploymentManager manager(Map<String, Map<String, String>> saved) throws IOException {
        return manager(saved, new ArrayList<>(), List.of());
    }

    /** A manager deploying to {@code prod}, an archive repository whose saved archives go to {@code saved}. */
    private static DeploymentManager manager(Map<String, Map<String, String>> saved,
                                             List<String> deleted,
                                             List<String> existing) throws IOException {
        return manager(saved, deleted, existing, null);
    }

    /**
     * A manager deploying to {@code prod}, an archive repository whose saved archives go to {@code saved}, which finds
     * the project {@code Rules} at its path in the design repository when it is given.
     */
    private static DeploymentManager manager(Map<String, Map<String, String>> saved,
                                             List<String> deleted,
                                             List<String> existing,
                                             @Nullable AProject rules) throws IOException {
        var design = mock(Repository.class);
        when(design.supports()).thenReturn(new FeaturesBuilder(design).setFolders(false).build());
        var history = new FileData();
        history.setModifiedAt(new Date(0));
        when(design.checkHistory("rules/Rules", "1")).thenReturn(history);
        when(design.readHistory("rules/Rules", "1")).thenAnswer(call -> new FileItem("rules/Rules",
                new ByteArrayInputStream(zip(Map.of("rules.xml", "<project><name>Rules</name></project>")))));
        var designRepository = mock(DesignTimeRepository.class);
        when(designRepository.getRulesLocation()).thenReturn("rules/");
        when(designRepository.getRepository("design")).thenReturn(design);
        when(designRepository.getProjectByPath("design", null, "Rules", "1")).thenReturn(rules);

        var deployRepository = mock(Repository.class);
        when(deployRepository.supports()).thenReturn(new FeaturesBuilder(deployRepository).setFolders(false).build());
        when(deployRepository.list(any())).thenReturn(existing.stream().map(name -> {
            var file = new FileData();
            file.setName(name);
            return file;
        }).toList());
        when(deployRepository.delete(any(FileData.class))).thenAnswer(call -> {
            deleted.add(call.<FileData>getArgument(0).getName());
            return true;
        });
        when(deployRepository.save(any(FileData.class), any(InputStream.class))).thenAnswer(call -> {
            var data = call.<FileData>getArgument(0);
            var archive = call.<InputStream>getArgument(1).readAllBytes();
            assertEquals(archive.length, data.getSize(), "the size of the archive saved");
            saved.put(data.getName(), unzip(new ByteArrayInputStream(archive)));
            return data;
        });
        var proxy = mock(RepositoryFactoryProxy.class);
        when(proxy.getRepositoryInstance("prod")).thenReturn(deployRepository);
        when(proxy.getBasePath("prod")).thenReturn("deploy/");

        var manager = new DeploymentManager();
        manager.addRepository("prod");
        manager.setDesignRepository(designRepository);
        manager.setRepositoryFactoryProxy(proxy);
        return manager;
    }

    /** The temporary files of the deployments that are still there. */
    private static List<Path> deploymentFilesLeft() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(file -> file.getFileName().toString().startsWith("openl-deployment")).toList();
        }
    }

    private static byte[] zip(Map<String, String> entries) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            for (var entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes());
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static Map<String, String> unzip(InputStream archive) throws IOException {
        var entries = new LinkedHashMap<String, String>();
        try (var zip = new ZipInputStream(archive)) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (!entry.isDirectory() && !entry.getName().startsWith("META-INF/")) {
                    entries.put(entry.getName(), new String(zip.readAllBytes()));
                }
            }
        }
        return entries;
    }
}
