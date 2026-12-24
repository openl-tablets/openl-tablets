package org.openl.studio.projects.service.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.acls.model.Permission;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.AProjectFolder;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.file.FileSystemRepository;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.security.acl.repository.RepositoryAclServiceProvider;
import org.openl.studio.projects.model.files.FileNode;
import org.openl.studio.projects.model.files.FsNode;

/**
 * Unit tests for {@link ProjectFileLookupServiceImpl} over a mocked repository: name matching up the
 * ancestor line, nearest-first ordering, content reads, and the text/size/count guards.
 */
class ProjectFileLookupServiceImplTest {

    private Repository repository;
    private ProjectFileLookupServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(Repository.class);
        lenient().when(repository.getId()).thenReturn("design");
        service = new ProjectFileLookupServiceImpl(mock(AclProjectsHelper.class), grantAllAclProvider());
    }

    private static RepositoryAclServiceProvider grantAllAclProvider() {
        var aclService = mock(RepositoryAclService.class);
        lenient().when(aclService.isGranted(anyString(), anyString(), anyBoolean(), any(Permission.class)))
                .thenReturn(true);
        var provider = mock(RepositoryAclServiceProvider.class);
        lenient().when(provider.getDesignRepoAclService()).thenReturn(aclService);
        return provider;
    }

    @Test
    void collectsAncestorsUpToRoot_nearestFirst_excludingDescendantsAndSiblings() throws IOException {
        repositoryHolds(
                fileData("a/b/AGENTS.md"),
                fileData("a/AGENTS.md"),
                fileData("a/b/c/AGENTS.md"),   // descendant of the anchor — off the upward line
                fileData("AGENTS.md"),
                fileData("a/b/notes.md"),       // different name — ignored
                fileData("x/AGENTS.md"));        // sibling branch — off the upward line

        var files = service.lookup(repository, "a/b/AGENTS.md", false);

        // Walk up from a/b: the anchor (d0), its ancestor a/ (d1), the repository root (d2). The
        // descendant a/b/c/ and the sibling x/ are not visited.
        assertEquals(List.of(
                "a/b/AGENTS.md",
                "a/AGENTS.md",
                "AGENTS.md"), paths(files));
    }

    @Test
    void includeContent_readsEachReturnedFile() throws IOException {
        repositoryHolds(fileData("a/AGENTS.md"), fileData("AGENTS.md"));
        when(repository.read("a/AGENTS.md")).thenReturn(fileItem("nearest"));
        when(repository.read("AGENTS.md")).thenReturn(fileItem("root"));

        var files = service.lookup(repository, "a/AGENTS.md", true);

        assertEquals(List.of("a/AGENTS.md", "AGENTS.md"), paths(files));
        assertEquals("nearest", content(files.getFirst()));
        assertEquals("root", content(files.get(1)));
    }

    @Test
    void unreadableFile_isSkipped_othersStillReturned() throws IOException {
        repositoryHolds(fileData("a/AGENTS.md"), fileData("AGENTS.md"));
        when(repository.read("a/AGENTS.md")).thenThrow(new IOException("boom"));
        when(repository.read("AGENTS.md")).thenReturn(fileItem("root"));

        var files = service.lookup(repository, "a/AGENTS.md", true);

        // The nearest file fails to read; the lookup skips it and still returns the readable ancestor.
        assertEquals(List.of("AGENTS.md"), paths(files));
        assertEquals("root", content(files.getFirst()));
    }

    @Test
    void includeContentFalse_doesNotReadFiles() throws IOException {
        repositoryHolds(fileData("a/AGENTS.md"), fileData("AGENTS.md"));

        var files = service.lookup(repository, "a/AGENTS.md", false);

        assertEquals(2, files.size());
        assertNull(content(files.getFirst()));
        verify(repository, never()).read("a/AGENTS.md");
        verify(repository, never()).read("AGENTS.md");
    }

    @Test
    void nonTextAnchor_returnsEmptyWithoutLookingUp() throws IOException {
        var files = service.lookup(repository, "a/rules.xlsx", true);

        assertTrue(files.isEmpty());
        verify(repository, never()).check(anyString());
    }

    @Test
    void missingName_returnsEmpty() throws IOException {
        repositoryHolds(fileData("a/other.md"), fileData("README.md"));

        assertTrue(service.lookup(repository, "a/AGENTS.md", false).isEmpty());
    }

    @Test
    void deletedAndOversizeMatches_areSkipped() throws IOException {
        var deleted = fileData("a/AGENTS.md");
        deleted.setDeleted(true);
        var oversize = fileData("big/AGENTS.md");
        oversize.setSize(ProjectFileLookupServiceImpl.MAX_FILE_SIZE_BYTES + 1);
        repositoryHolds(deleted, oversize, fileData("AGENTS.md"));

        var files = service.lookup(repository, "a/AGENTS.md", false);

        assertEquals(List.of("AGENTS.md"), paths(files));
    }

    @Test
    void includeContent_oversizeContentWithUndefinedSize_isSkipped() throws IOException {
        // The repository reports no size up front, but the content exceeds the cap: the bounded read
        // must reject it instead of surfacing a partial blob.
        repositoryHolds(fileData("AGENTS.md"));
        var oversize = "a".repeat((int) ProjectFileLookupServiceImpl.MAX_FILE_SIZE_BYTES + 1);
        when(repository.read("AGENTS.md")).thenReturn(fileItem(oversize));

        assertTrue(service.lookup(repository, "AGENTS.md", true).isEmpty());
    }

    @Test
    void capsAtMaxFilesCount() throws IOException {
        // A pathological deep anchor with a same-named file at every level above it: the walk up must
        // stop collecting once the cap is reached.
        var dir = new StringBuilder();
        for (var i = 0; i < ProjectFileLookupServiceImpl.MAX_FILES_COUNT + 5; i++) {
            repositoryHolds(fileData(dir + "AGENTS.md"));
            dir.append('d').append(i).append('/');
        }

        var files = service.lookup(repository, dir + "AGENTS.md", false);

        assertEquals(ProjectFileLookupServiceImpl.MAX_FILES_COUNT, files.size());
    }

    // --- helpers ---

    @Test
    void reportsEachModificationTimeInUtc() throws IOException {
        var root = fileData("AGENTS.md");
        root.setModifiedAt(new Date(1_721_000_000_123L));
        repositoryHolds(fileData("a/AGENTS.md"), root);

        var files = service.lookup(repository, "a/AGENTS.md", false);

        assertNull(((FileNode) files.getFirst()).getLastModified());
        assertEquals(ZonedDateTime.parse("2024-07-14T23:33:20.123Z"), ((FileNode) files.get(1)).getLastModified());
    }

    @Test
    void looksUpNoFileInAFolderReachedThroughALink() throws IOException {
        var files = mock(FileSystemRepository.class);
        when(files.getId()).thenReturn("design");
        when(files.isLinked(anyString())).thenAnswer(call -> call.<String>getArgument(0).startsWith("a/linked"));
        for (var name : List.of("a/linked/AGENTS.md", "a/AGENTS.md", "AGENTS.md")) {
            lenient().when(files.check(name)).thenReturn(fileData(name));
        }

        assertEquals(List.of("a/AGENTS.md", "AGENTS.md"), paths(service.lookup(files, "a/linked/AGENTS.md", false)));
    }

    @Test
    void readsOnlyTheFoldersOfAProjectThatLeadToTheAnchor() throws IOException {
        var acl = mock(AclProjectsHelper.class);
        when(acl.hasPermission(any(AProjectArtefact.class), any(Permission.class))).thenReturn(true);
        service = new ProjectFileLookupServiceImpl(acl, grantAllAclProvider());
        var atRoot = file("AGENTS.md");
        var inRules = file("rules/AGENTS.md");
        var inPricing = file("rules/pricing/AGENTS.md");
        var deeper = folder("rules/pricing/archive");
        var pricing = folder("rules/pricing", inPricing, deeper);
        var claims = folder("rules/claims");
        var rules = folder("rules", inRules, pricing, claims);
        var tests = folder("tests");
        var project = mock(AProject.class);
        when(project.getRealPath()).thenReturn("Project");
        when(project.getArtefacts()).thenReturn(List.of(atRoot, rules, tests));

        var found = service.lookup(project, null, "Project/rules/pricing/AGENTS.md", false);

        assertEquals(List.of("Project/rules/pricing/AGENTS.md", "Project/rules/AGENTS.md", "Project/AGENTS.md"),
                paths(found));
        for (var aside : List.of(deeper, claims, tests)) {
            verify(aside, never()).getArtefacts();
        }
    }

    private static AProjectResource file(String path) {
        var file = mock(AProjectResource.class);
        when(file.getName()).thenReturn(path.substring(path.lastIndexOf('/') + 1));
        when(file.getInternalPath()).thenReturn(path);
        when(file.getFileData()).thenReturn(fileData("Project/" + path));
        return file;
    }

    private static AProjectFolder folder(String path, AProjectArtefact... artefacts) {
        var folder = mock(AProjectFolder.class);
        lenient().when(folder.isFolder()).thenReturn(true);
        lenient().when(folder.getInternalPath()).thenReturn(path);
        lenient().when(folder.getArtefacts()).thenReturn(List.of(artefacts));
        return folder;
    }

    private void repositoryHolds(FileData... files) {
        try {
            for (var file : files) {
                lenient().when(repository.check(file.getName())).thenReturn(file);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> paths(List<FsNode> nodes) {
        return nodes.stream().map(FsNode::getPath).toList();
    }

    private static String content(FsNode node) {
        return ((FileNode) node).getContent();
    }

    private static FileData fileData(String name) {
        var data = new FileData();
        data.setName(name);
        return data;
    }

    private static FileItem fileItem(String content) {
        return new FileItem(fileData("ignored"), new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }
}
