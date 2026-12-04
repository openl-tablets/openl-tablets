package org.openl.rules.webstudio.web.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;

import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.security.acl.repository.SecureRepository;
import org.openl.security.acl.repository.SimpleRepositoryAclService;

/**
 * Verifies that {@link ProjectDescriptorArtefactResolver#getLogicalName} never returns {@code null}.
 *
 * <p>The {@code name} declared in {@code rules.xml} is optional. When it is absent the resolver must
 * fall back to the physical project folder name instead of returning the descriptor's {@code null} name.
 *
 * <p>In a repository whose files carry the id of their content, the {@code rules.xml} of a revision is read by its
 * path and kept by that id.
 *
 * @author Yury Molchan
 */
class ProjectDescriptorArtefactResolverTest {

    private static AProject mockProject(String rulesXml, String realPath) throws Exception {
        AProject project = mock(AProject.class);
        var fileData = mock(FileData.class);
        when(project.getFileData()).thenReturn(fileData);
        when(project.getName()).thenReturn("physical-folder");
        when(project.getRealPath()).thenReturn(realPath);
        when(project.hasArtefact(ProjectDescriptor.FILE_NAME)).thenReturn(true);
        AProjectResource resource = mock(AProjectResource.class);
        when(project.getArtefact(ProjectDescriptor.FILE_NAME)).thenReturn(resource);
        when(resource.getContent()).thenReturn(new ByteArrayInputStream(rulesXml.getBytes(StandardCharsets.UTF_8)));
        return project;
    }

    @Test
    void usesDeclaredNameWhenPresent() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        AProject project = mockProject("<project><name>Logical Name</name></project>", "DESIGN/physical-folder");
        assertEquals("Logical Name", resolver.getLogicalName(project));
    }

    @Test
    void fallsBackToFolderNameWhenNameIsAbsent() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        AProject project = mockProject("<project/>", "DESIGN/some/path/physical-folder");
        assertEquals("physical-folder", resolver.getLogicalName(project));
    }

    @Test
    void readsThePomOfTheProjectWhenItHasOne() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        AProject project = mockProject("<project/>", "DESIGN/rules");
        AProjectResource pom = mock(AProjectResource.class);
        when(pom.getContent()).thenReturn(new ByteArrayInputStream("<project/>".getBytes(StandardCharsets.UTF_8)));
        when(project.hasArtefact("pom.xml")).thenReturn(true);
        when(project.getArtefact("pom.xml")).thenReturn(pom);

        assertEquals("<project/>", resolver.getPom(project).text());
        assertNull(resolver.getPom(mockProject("<project/>", "DESIGN/other")));
    }

    /**
     * A project of a branch of a Git repository at a revision.
     */
    private static AProject committedProject(Repository repository, String version) throws Exception {
        AProject project = mock(AProject.class);
        var fileData = new FileData();
        fileData.setVersion(version);
        when(project.getFileData()).thenReturn(fileData);
        when(project.getRepository()).thenReturn(repository);
        when(project.getFolderPath()).thenReturn("rules/Claims");
        when(project.getRealPath()).thenReturn("rules/Claims");
        when(project.getName()).thenReturn("Claims");
        var path = "rules/Claims/" + ProjectDescriptor.FILE_NAME;
        when(repository.readHistory(path, version)).thenAnswer(invocation -> new FileItem(path,
                new ByteArrayInputStream("""
                        <project>
                            <name>Claims</name>
                            <dependencies><dependency><name>Base</name></dependency></dependencies>
                        </project>
                        """.getBytes(StandardCharsets.UTF_8))));
        return project;
    }

    private static Repository gitLikeRepository() {
        var repository = mock(Repository.class);
        when(repository.getId()).thenReturn("design");
        var features = new FeaturesBuilder(repository)
                .setFolders(true)
                .setVersions(true)
                .build();
        when(repository.supports()).thenReturn(features);
        return repository;
    }

    @Test
    void readsTheDescriptorOfARevisionByItsPathAndKeepsItByItsFolder() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        var repository = gitLikeRepository();
        var inMain = committedProject(repository, "main-head");
        inMain.getFileData().setUniqueId("tree-1");
        var inFeature = committedProject(repository, "feature-head");
        inFeature.getFileData().setUniqueId("tree-1");

        assertEquals("Base", resolver.getDependencies(inMain).getFirst().getName());
        assertEquals("Base", resolver.getDependencies(inFeature).getFirst().getName());
        assertEquals("Claims", resolver.getLogicalName(inFeature));
        assertEquals("Claims", resolver.getLogicalName(inMain));

        // Both branches hold the same project folder: its rules.xml is read once, and no file of the project is listed
        verify(repository, times(1)).readHistory(anyString(), anyString());
        verify(inMain, never()).hasArtefact(any());
        verify(inFeature, never()).hasArtefact(any());
    }

    @Test
    void aRevisionWithoutDescriptorHasNoDependencies() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        var repository = gitLikeRepository();
        AProject project = mock(AProject.class);
        var fileData = new FileData();
        fileData.setVersion("head");
        when(project.getFileData()).thenReturn(fileData);
        when(project.getRepository()).thenReturn(repository);
        when(project.getFolderPath()).thenReturn("rules/Plain");
        when(project.getRealPath()).thenReturn("rules/Plain");

        assertTrue(resolver.getDependencies(project).isEmpty());
        assertEquals("Plain", resolver.getLogicalName(project));
        verify(project, never()).hasArtefact(any());
    }

    @Test
    void aModifiedCopyIsReadFreshEveryTime() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        var repository = gitLikeRepository();
        var project = committedProject(repository, "head");
        when(project.isModified()).thenReturn(true);
        when(project.hasArtefact(ProjectDescriptor.FILE_NAME)).thenReturn(true);
        AProjectResource resource = mock(AProjectResource.class);
        when(project.getArtefact(ProjectDescriptor.FILE_NAME)).thenReturn(resource);
        when(resource.getContent()).thenAnswer(invocation -> new ByteArrayInputStream(
                "<project><name>Edited</name></project>".getBytes(StandardCharsets.UTF_8)));

        assertEquals("Edited", resolver.getLogicalName(project));
        assertEquals("Edited", resolver.getLogicalName(project));
        verify(resource, times(2)).getContent();
        verify(repository, never()).readHistory(anyString(), anyString());
    }

    @Test
    void aRevisionOfAnotherRepositoryIsKeptByTheProjectAndItsVersion() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        var repository = mock(Repository.class);
        when(repository.getId()).thenReturn("database");
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).build());
        var project = mockProject("<project><name>Stored</name></project>", "rules/Stored");
        when(project.getFileData().getVersion()).thenReturn("7");
        when(project.getRepository()).thenReturn(repository);

        assertEquals("Stored", resolver.getLogicalName(project));
        assertEquals("Stored", resolver.getLogicalName(project));
        verify(project, times(1)).getArtefact(ProjectDescriptor.FILE_NAME);
        verify(repository, never()).readHistory(anyString(), anyString());
    }

    /**
     * A tag may move to another commit: a revision is known by the id of the folder of the project, so the same
     * version name standing for another folder reads its rules.xml again.
     */
    @Test
    void aVersionStandingForAnotherFolderIsReadAgain() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        var repository = gitLikeRepository();
        var before = committedProject(repository, "Rules_7");
        before.getFileData().setUniqueId("tree-1");
        resolver.getLogicalName(before);
        resolver.getLogicalName(before);

        var after = committedProject(repository, "Rules_7");
        after.getFileData().setUniqueId("tree-2");
        resolver.getLogicalName(after);

        verify(repository, times(2)).readHistory(anyString(), anyString());
    }

    /**
     * A rules.xml the user may not read counts as none, as a listing of the files of the project leaves it out.
     */
    @Test
    void aDescriptorTheUserMayNotReadCountsAsNone() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        var repository = gitLikeRepository();
        var project = committedProject(repository, "head");
        when(repository.readHistory(anyString(), anyString()))
                .thenThrow(new AccessDeniedException("rules/Claims/rules.xml"));

        assertTrue(resolver.getDependencies(project).isEmpty());
        assertEquals("Claims", resolver.getLogicalName(project));
    }

    /**
     * The descriptors are shared by every user: one another user has read is not given to a user who may not read
     * the rules.xml.
     */
    @Test
    void aDescriptorAnotherUserReadIsNotGivenToOneWhoMayNotReadIt() throws Exception {
        var resolver = new ProjectDescriptorArtefactResolver(new ConcurrentMapCacheManager());
        var repository = gitLikeRepository();
        var project = committedProject(repository, "head");
        var reader = mock(SimpleRepositoryAclService.class);
        when(reader.isGranted(any(), any(), anyList())).thenReturn(true);
        when(project.getRepository()).thenReturn(new SecureRepository(repository, reader));
        assertEquals("Base", resolver.getDependencies(project).getFirst().getName());

        when(project.getRepository()).thenReturn(new SecureRepository(repository,
                mock(SimpleRepositoryAclService.class)));
        assertTrue(resolver.getDependencies(project).isEmpty());
        verify(reader, times(1)).isGranted(any(), any(), anyList());
    }
}
