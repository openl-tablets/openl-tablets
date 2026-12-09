package org.openl.studio.projects.service.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.acls.domain.BasePermission;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.AProjectFolder;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.UserWorkspaceProject;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.OpenAPI;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.studio.common.exception.ForbiddenException;

class ProjectDescriptorCleanerTest {

    private static final String PROJECT_NAME = "TestProject";

    private ProjectDescriptorCleaner cleaner;
    private AclProjectsHelper aclProjectsHelper;
    private UserWorkspaceProject project;
    private FileRoot root;
    private AProjectResource descriptorResource;

    @BeforeEach
    void setUp() throws ProjectException {
        aclProjectsHelper = mock(AclProjectsHelper.class);
        when(aclProjectsHelper.hasPermission(any(AProjectArtefact.class), eq(BasePermission.WRITE))).thenReturn(true);
        cleaner = new ProjectDescriptorCleaner(aclProjectsHelper);

        project = mock(UserWorkspaceProject.class);
        when(project.getName()).thenReturn(PROJECT_NAME);
        descriptorResource = mock(AProjectResource.class);
        when(descriptorResource.getInternalPath()).thenReturn(ProjectDescriptor.FILE_NAME);
        when(project.getArtefact(ProjectDescriptor.FILE_NAME)).thenReturn(descriptorResource);
        root = mock(FileRoot.class);
        when(root.readFolder(null)).thenReturn(project);
    }

    @Test
    void deletingModuleFile_removesItsEntryFromDescriptor() throws Exception {
        givenDescriptor(descriptor(module("Main", "rules/Main.xlsx"), module("Other", "rules/Other.xlsx")));

        cleaner.unregisterModules(root, excelFile("rules/Main.xlsx"));

        var updated = writtenDescriptor();
        assertEquals(1, updated.getModules().size());
        assertEquals("Other", updated.getModules().getFirst().getName());
    }

    @Test
    void deletingFolder_removesAllNestedModuleEntries() throws Exception {
        givenDescriptor(descriptor(module("Main", "rules/Main.xlsx"), module("Other", "rules/Other.xlsx")));

        List<AProjectArtefact> children = List.of(excelFile("rules/Main.xlsx"), excelFile("rules/Other.xlsx"));
        AProjectFolder folder = mock(AProjectFolder.class);
        when(folder.isFolder()).thenReturn(true);
        when(folder.getInternalPath()).thenReturn("rules");
        when(folder.getArtefacts()).thenReturn(children);

        cleaner.unregisterModules(root, folder);

        assertEquals(0, writtenDescriptor().getModules().size());
    }

    @Test
    void deletingFolderOfMarkdownModule_removesItsEntry() throws Exception {
        givenDescriptor(descriptor(module("Model", "rules/Model"), module("Main", "rules/Main.xlsx")));

        cleaner.unregisterModules(root, folder("rules/Model"));

        var updated = writtenDescriptor();
        assertEquals(1, updated.getModules().size());
        assertEquals("Main", updated.getModules().getFirst().getName());
    }

    @Test
    void deletingFolder_keepsModulesOfPathPatternsAndOfOtherFolders() throws Exception {
        givenDescriptor(descriptor(module("All", "rules/*.xlsx"), module("Rulesets", "rulesets/Main.xlsx")));

        cleaner.unregisterModules(root, folder("rules"));

        verify(descriptorResource, never()).setContent(any());
    }

    @Test
    void deletingUnmatchedFile_keepsDescriptorUntouched() throws Exception {
        givenDescriptor(descriptor(module("Main", "rules/Main.xlsx")));

        cleaner.unregisterModules(root, excelFile("rules/Unknown.xlsx"));

        verify(descriptorResource, never()).setContent(any());
    }

    @Test
    void missingDescriptor_isIgnored() throws Exception {
        when(project.getArtefact(ProjectDescriptor.FILE_NAME))
                .thenThrow(new ProjectException("Project has no rules.xml"));

        cleaner.unregisterModules(root, excelFile("rules/Main.xlsx"));

        verify(descriptorResource, never()).getContent();
    }

    @Test
    void deletingDescriptorItself_isIgnored() throws Exception {
        cleaner.unregisterModules(root, file(ProjectDescriptor.FILE_NAME));

        verify(descriptorResource, never()).getContent();
    }

    @Test
    void removedModule_clearsOpenApiModuleReferences() throws Exception {
        // A non-default OpenAPI path is required: a default RECONCILIATION block is dropped on serialization.
        ProjectDescriptor descriptor = descriptor(module("Main", "rules/Main.xlsx"), module("Other", "rules/Other.xlsx"));
        descriptor.setOpenapi(new OpenAPI("api/spec.json", OpenAPI.Mode.RECONCILIATION, "Other", "Main"));
        givenDescriptor(descriptor);

        cleaner.unregisterModules(root, excelFile("rules/Main.xlsx"));

        var updated = writtenDescriptor().getOpenapi();
        assertNull(updated.getAlgorithmModuleName());
        assertEquals("Other", updated.getModelModuleName());
    }

    @Test
    void deletingOpenApiFile_clearsOpenApiSection() throws Exception {
        ProjectDescriptor descriptor = descriptor(module("Main", "rules/Main.xlsx"));
        descriptor.setOpenapi(new OpenAPI("api/spec.json", OpenAPI.Mode.RECONCILIATION, null, null));
        givenDescriptor(descriptor);

        AProjectResource openApiFile = file("api/spec.json");
        var fileData = new FileData();
        fileData.setName("design/" + PROJECT_NAME + "/api/spec.json");
        when(openApiFile.getFileData()).thenReturn(fileData);

        cleaner.unregisterModules(root, openApiFile);

        assertNull(writtenDescriptor().getOpenapi());
    }

    @Test
    void deletingOpenApiFile_ofProjectNamedOtherThanItsFolder_clearsOpenApiSection() throws Exception {
        ProjectDescriptor descriptor = descriptor(module("Main", "rules/Main.xlsx"));
        descriptor.setName("Bank Rules");
        descriptor.setOpenapi(new OpenAPI("api/spec.json", OpenAPI.Mode.RECONCILIATION, null, null));
        givenDescriptor(descriptor);

        AProjectResource openApiFile = file("api/spec.json");
        var fileData = new FileData();
        fileData.setName("design/bank-rules/api/spec.json");
        when(openApiFile.getFileData()).thenReturn(fileData);

        cleaner.unregisterModules(root, openApiFile);

        assertNull(writtenDescriptor().getOpenapi());
    }

    @Test
    void deletingFolderOfOpenApiFile_clearsOpenApiSection() throws Exception {
        ProjectDescriptor descriptor = descriptor(module("Main", "rules/Main.xlsx"));
        descriptor.setOpenapi(new OpenAPI("api/spec.json", OpenAPI.Mode.RECONCILIATION, null, null));
        givenDescriptor(descriptor);

        cleaner.unregisterModules(root, folder("api"));

        assertNull(writtenDescriptor().getOpenapi());
    }

    @Test
    void deletingFileNamedLikeTheStartOfOpenApiFile_keepsDescriptorUntouched() throws Exception {
        ProjectDescriptor descriptor = descriptor(module("Main", "rules/Main.xlsx"));
        descriptor.setOpenapi(new OpenAPI("api/spec.json", OpenAPI.Mode.RECONCILIATION, null, null));
        givenDescriptor(descriptor);

        cleaner.unregisterModules(root, file("api/spec"));

        verify(descriptorResource, never()).setContent(any());
    }

    @Test
    void withoutWritePermission_throwsForbiddenAndKeepsDescriptor() throws Exception {
        givenDescriptor(descriptor(module("Main", "rules/Main.xlsx")));
        when(aclProjectsHelper.hasPermission(descriptorResource, BasePermission.WRITE)).thenReturn(false);

        var mainFile = excelFile("rules/Main.xlsx");
        assertThrows(ForbiddenException.class, () -> cleaner.unregisterModules(root, mainFile));

        verify(descriptorResource, never()).setContent(any());
    }

    // --- fixtures ---

    private void givenDescriptor(ProjectDescriptor descriptor) throws ProjectException {
        when(descriptorResource.getContent()).thenReturn(new ByteArrayInputStream(descriptor.toBytes()));
    }

    private ProjectDescriptor writtenDescriptor() throws ProjectException {
        var captor = ArgumentCaptor.forClass(InputStream.class);
        verify(descriptorResource).setContent(captor.capture());
        return ProjectDescriptor.read(captor.getValue());
    }

    private static ProjectDescriptor descriptor(Module... modules) {
        var descriptor = new ProjectDescriptor();
        descriptor.setName(PROJECT_NAME);
        descriptor.setModules(new ArrayList<>(List.of(modules)));
        return descriptor;
    }

    private static Module module(String name, String rulesRootPath) {
        var module = new Module();
        module.setName(name);
        module.setRulesRootPath(rulesRootPath);
        return module;
    }

    private static AProjectFolder folder(String inProjectPath) {
        AProjectFolder folder = mock(AProjectFolder.class);
        when(folder.isFolder()).thenReturn(true);
        when(folder.getInternalPath()).thenReturn(inProjectPath);
        return folder;
    }

    private static AProjectResource excelFile(String inProjectPath) {
        return file(inProjectPath);
    }

    private static AProjectResource file(String inProjectPath) {
        AProjectResource resource = mock(AProjectResource.class);
        when(resource.isFolder()).thenReturn(false);
        when(resource.getName()).thenReturn(inProjectPath.substring(inProjectPath.lastIndexOf('/') + 1));
        when(resource.getInternalPath()).thenReturn(inProjectPath);
        return resource;
    }
}
