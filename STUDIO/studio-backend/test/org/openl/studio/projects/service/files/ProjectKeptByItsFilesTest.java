package org.openl.studio.projects.service.files;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.acls.domain.BasePermission;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.repository.IgnoredPaths;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.projects.service.tables.TableFormatting;
import org.openl.studio.projects.service.tables.UploadFormatting;
import org.openl.studio.projects.validator.ProjectStateValidator;

/**
 * A folder whose files no longer make it a project is gone from the design repository, so only a user who may delete
 * the project deletes the files that make it one (EPBDS-15618).
 *
 * <p>A closed project and a project edited in place are written to the design repository at once, so the deletion
 * itself is refused. An opened project keeps the deletion in its working copy until it is saved, and the save is
 * refused instead.
 */
class ProjectKeptByItsFilesTest {

    private static final String REFUSED = "openl.error.409.file.delete.deletes.project.message";

    private final Repository repository = mock(Repository.class);
    private final RulesProject project = mock(RulesProject.class);
    private final AclProjectsHelper acl = mock(AclProjectsHelper.class);
    private ProjectFileRoot root;

    /** A closed project of a repository without folders, which keeps each project as an archive. */
    private ProjectFilesServiceImpl archive(String... files) {
        return service(Project.CLOSED, false, false, files);
    }

    /**
     * The service over a project the user may change every file of and may not delete. A repository with folders
     * finds the project by its Excel files too, so its {@code rules.xml} may be deleted as any other file.
     */
    private ProjectFilesServiceImpl service(Project state, boolean folders, boolean mayDelete, String... files) {
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setFolders(folders).build());
        when(project.getRepository()).thenReturn(repository);
        when(project.getDesignRepository()).thenReturn(repository);
        when(project.getFolderPath()).thenReturn("Project1");
        var projectData = new FileData();
        projectData.setName("Project1");
        when(project.getFileData()).thenReturn(projectData);
        when(project.isOpened()).thenReturn(state != Project.CLOSED);
        when(project.isInPlace()).thenReturn(state == Project.IN_PLACE);
        when(project.getArtefacts()).thenReturn(Arrays.stream(files).map(this::resource).toList());

        when(acl.hasPermission(any(AProject.class), any())).thenReturn(true);
        when(acl.hasPermission(project, BasePermission.DELETE)).thenReturn(mayDelete);
        when(acl.hasPermission(any(AProjectArtefact.class), any())).thenReturn(true);
        root = new ProjectFileRoot(project, acl, mock(ProjectStateValidator.class),
                mock(ProjectFileLookupService.class), () -> new UserInfo("user1"), mock(DesignTimeRepository.class));
        return new ProjectFilesServiceImpl(acl, mock(FileNodeMapper.class), mock(FileSearchSupport.class),
                new FileArchiveSupport(acl), mock(ProjectDescriptorCleaner.class),
                new BeanValidationProvider(List.of()), new UploadFormatting(mock(TableFormatting.class)),
                IgnoredPaths.of(null), ProjectFiles.of(null, null), true);
    }

    private AProjectArtefact resource(String path) {
        var data = new FileData();
        data.setName("Project1/" + path);
        return new AProjectResource(project, repository, data);
    }

    private void assertRefused(ProjectFilesServiceImpl service, String path) throws Exception {
        var error = assertThrows(ConflictException.class, () -> service.deleteResource(root, path, null));

        assertEquals(REFUSED, error.getErrorCode());
        verify(repository, never()).delete(any(FileData.class));
    }

    @Test
    void theFolderHoldingEveryFileOfAClosedProjectIsKept() throws Exception {
        assertRefused(archive("rules/Main.xlsx", "rules/Model/Driver.md"), "rules");
    }

    @Test
    void theLastFileOfAProjectEditedInPlaceIsKept() throws Exception {
        assertRefused(service(Project.IN_PLACE, false, false, "rules.xml"), "rules.xml");
    }

    @Test
    void aFileOfAnArchiveBesideWhichOthersStayIsDeleted() {
        var service = archive("rules.xml", "README.md");

        assertDoesNotThrow(() -> service.deleteResource(root, "rules.xml", null));
    }

    @Test
    void theDescriptorIsKeptWhenNoWorkbookRightInTheFolderMakesItAProject() throws Exception {
        var service = service(Project.CLOSED, true, false, "rules.xml", "rules/Main.xlsx", "README.md");

        assertRefused(service, "rules.xml");
    }

    @Test
    void theLastWorkbookRightInTheFolderIsKeptWithoutTheDescriptor() throws Exception {
        var service = service(Project.CLOSED, true, false, "Main.xlsx", "README.md");

        assertRefused(service, "Main.xlsx");
    }

    @Test
    void theDescriptorIsDeletedBesideAWorkbookRightInTheFolder() {
        var service = service(Project.CLOSED, true, false, "rules.xml", "Main.xlsx");

        assertDoesNotThrow(() -> service.deleteResource(root, "rules.xml", null));
    }

    @Test
    void theLastFileOfAnOpenedProjectIsDeletedFromItsWorkingCopy() {
        var service = service(Project.OPENED, false, false, "rules.xml");

        assertDoesNotThrow(() -> service.deleteResource(root, "rules.xml", null));
    }

    @Test
    void theLastFileOfAProjectTheUserMayDeleteIsDeleted() {
        var service = service(Project.CLOSED, false, true, "rules.xml");

        assertDoesNotThrow(() -> service.deleteResource(root, "rules.xml", null));
    }

    @Test
    void theLastFileOfAClosedProjectIsKeptAndTheNextRequestIsLetThrough() throws Exception {
        var service = archive("rules.xml");
        assertRefused(service, "rules.xml");

        // Another request runs on another thread: it would wait for good if the refused one kept the lock.
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> assertRefused(service, "rules.xml"));
    }

    @Test
    void aDeletionLetsTheNextOneOfAnotherRequestThrough() {
        var service = archive("rules.xml", "README.md", "Main.xlsx");
        assertDoesNotThrow(() -> service.deleteResource(root, "README.md", null));

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> service.deleteResource(root, "Main.xlsx", null));
    }

    private enum Project {
        CLOSED, OPENED, IN_PLACE
    }
}
