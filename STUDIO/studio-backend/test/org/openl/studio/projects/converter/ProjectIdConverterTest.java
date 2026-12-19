package org.openl.studio.projects.converter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.security.acls.domain.BasePermission;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.impl.local.MetainfoRegistry;
import org.openl.rules.project.impl.local.ProjectMetainfo;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.ProjectIds;
import org.openl.rules.workspace.StaleIds;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.lw.LocalWorkspace;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.studio.common.CurrentRequest;
import org.openl.studio.common.exception.GoneException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.dependencies.service.MavenCoordinates;
import org.openl.studio.dependencies.service.MavenProjectViewer;

class ProjectIdConverterTest {

    private static final String REPOSITORY_ID = "design";
    private static final String BUSINESS_NAME = "Bank";
    private static final ProjectId ID = ProjectIds.of(REPOSITORY_ID, "rules/Bank");
    private static final String ID_TEXT = ID.value();
    private static final MavenCoordinates MAVEN_COORDINATES = new MavenCoordinates("org.example", "rating", "1.0");
    private static final String MAVEN_ID = MAVEN_COORDINATES.projectId();

    private final RepositoryAclService aclService = mock(RepositoryAclService.class);
    private final MavenProjectViewer mavenProjectViewer = mock(MavenProjectViewer.class);
    private final UserWorkspace workspace = mock(UserWorkspace.class);
    private final DesignTimeRepository designTimeRepository = mock(DesignTimeRepository.class);
    private final MetainfoRegistry metainfoRegistry = mock(MetainfoRegistry.class);
    private final WebStudio webStudio = mock(WebStudio.class);
    private final ProjectIdConverter converter = new ProjectIdConverter(aclService, mavenProjectViewer) {
        @Override
        public UserWorkspace getUserWorkspace() {
            return workspace;
        }

        @Override
        public WebStudio getWebStudio() {
            return webStudio;
        }
    };

    @AfterEach
    void tearDown() {
        CurrentRequest.reset();
    }

    @BeforeEach
    void setUp() {
        var localWorkspace = mock(LocalWorkspace.class);
        when(workspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        when(workspace.getLocalWorkspace()).thenReturn(localWorkspace);
        when(localWorkspace.getMetainfoRegistry()).thenReturn(metainfoRegistry);
        when(workspace.getProjectById(any(), anyBoolean())).thenReturn(Optional.empty());
    }

    @Test
    void aListedProjectIsReusedWhileTheRepositoryStillHoldsIt() {
        var project = closedProject();
        listed(project);
        when(designTimeRepository.getProjectById(ID)).thenReturn(Optional.of(mock(AProject.class)));
        readable(project);

        assertSame(project, converter.convert(ID.value()));
        verify(workspace, never()).getProjectById(ID, true);
    }

    @Test
    void aProjectTheRepositoryNoLongerHoldsIsListedAgain() {
        var stale = closedProject();
        var current = closedProject();
        listed(stale);
        when(workspace.getProjectById(ID, true)).thenReturn(Optional.of(current));
        readable(current);

        assertSame(current, converter.convert(ID.value()));
    }

    @Test
    void aProjectOpenedSinceTheListingIsListedAgain() {
        var stale = closedProject();
        var current = closedProject();
        listed(stale);
        when(designTimeRepository.getProjectById(ID)).thenReturn(Optional.of(mock(AProject.class)));
        when(metainfoRegistry.get(BUSINESS_NAME)).thenReturn(
                new ProjectMetainfo(REPOSITORY_ID, "rules/Bank", null, null, null, null, null, null, Map.of()));
        when(workspace.getProjectById(ID, true)).thenReturn(Optional.of(current));
        readable(current);

        assertSame(current, converter.convert(ID.value()));
    }

    @Test
    void aLocalProjectIsReusedAsListed() {
        var project = mock(RulesProject.class);
        when(project.isLocalOnly()).thenReturn(true);
        listed(project);
        readable(project);

        assertSame(project, converter.resolve(ID));
        verify(designTimeRepository, never()).getProjectById(any());
    }

    @Test
    void anIdNoProjectHasAnswersNotFound() {
        var ex = assertThrows(NotFoundException.class, () -> converter.convert(ID_TEXT));

        assertEquals("openl.error.404.project.identifier.message", ex.getErrorCode());
        verify(workspace).getProjectById(ID, true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ZGVzaWduOkJhbms=", "ZGVzaWduOlByb2plY3Q6OTg1OTU5", "Bank", "Bank Rating", ""})
    void anOldIdOrANameNamesNoProjectAndListsNothingAgain(String text) {
        var ex = assertThrows(NotFoundException.class, () -> converter.convert(text));

        assertEquals("openl.error.404.project.identifier.message", ex.getErrorCode());
        verify(workspace, never()).getProjectById(any(), anyBoolean());
    }

    @Test
    void aProjectTheUserMayNotReadIsRefused() {
        var project = closedProject();
        listed(project);
        when(designTimeRepository.getProjectById(ID)).thenReturn(Optional.of(mock(AProject.class)));

        assertThrows(SecurityException.class, () -> converter.convert(ID_TEXT));
    }

    @Test
    void findAnswersNothingForAnUnknownId() {
        assertNull(converter.find(ID));
    }

    @Test
    void anIdOfAMovedProjectServesTheProjectUnderItsCurrentId() {
        var current = ProjectIds.of(REPOSITORY_ID, "rules/archive/Bank");
        var project = closedProject();
        when(designTimeRepository.getProjectIdChange(ID)).thenReturn(Optional.of(new StaleIds.Moved<>(current)));
        when(workspace.getProjectById(current, false)).thenReturn(Optional.of(project));
        readable(project);
        var response = CurrentRequest.bind("/rest/projects/" + ID.value() + "/tables", null);

        assertSame(project, converter.convert(ID.value()));
        assertEquals("/rest/projects/" + current.value() + "/tables",
                response.getHeader(HttpHeaders.CONTENT_LOCATION));
        // The project listed under its current id is served without listing every project again.
        verify(workspace, never()).getProjectById(ID, true);
    }

    @Test
    void anIdOfAMovedProjectTheUserMayNotSeeAnswersNotFound() {
        var current = ProjectIds.of(REPOSITORY_ID, "rules/archive/Bank");
        when(designTimeRepository.getProjectIdChange(ID)).thenReturn(Optional.of(new StaleIds.Moved<>(current)));
        var response = CurrentRequest.bind("/rest/projects/" + ID.value(), null);

        var ex = assertThrows(NotFoundException.class, () -> converter.convert(ID_TEXT));

        assertEquals("openl.error.404.project.identifier.message", ex.getErrorCode());
        assertNull(response.getHeader(HttpHeaders.CONTENT_LOCATION));
    }

    @Test
    void anIdOfADeletedProjectAnswersGone() {
        when(designTimeRepository.getProjectIdChange(ID)).thenReturn(Optional.of(new StaleIds.Deleted<>()));

        var ex = assertThrows(GoneException.class, () -> converter.convert(ID_TEXT));

        assertEquals("openl.error.410.project.deleted.message", ex.getErrorCode());
    }

    @Test
    void aListedIdIsServedWhateverTheLedgerKnows() {
        var project = closedProject();
        listed(project);
        when(designTimeRepository.getProjectById(ID)).thenReturn(Optional.of(mock(AProject.class)));
        readable(project);

        assertSame(project, converter.convert(ID.value()));
        verify(designTimeRepository, never()).getProjectIdChange(any());
    }

    @Test
    void anIdTheLedgerKnowsAsDeletedIsServedWhenTheRefreshedWorkspaceListsIt() {
        var project = closedProject();
        when(designTimeRepository.getProjectIdChange(ID)).thenReturn(Optional.of(new StaleIds.Deleted<>()));
        when(workspace.getProjectById(ID, true)).thenReturn(Optional.of(project));
        readable(project);

        assertSame(project, converter.convert(ID.value()));
    }

    @Test
    void anIdOfMavenCoordinatesServesTheDownloadedProject() {
        var downloaded = mock(RulesProject.class);
        when(mavenProjectViewer.dependsOn(MAVEN_COORDINATES)).thenReturn(true);
        when(webStudio.downloadedProject(MAVEN_ID)).thenReturn(downloaded);
        readable(downloaded);

        assertSame(downloaded, converter.convert(MAVEN_ID));
        verify(workspace, never()).getProjectById(any(), anyBoolean());
    }

    @Test
    void aMavenProjectThatCannotBeDownloadedIsReportedAsTheSessionReportsIt() {
        when(mavenProjectViewer.dependsOn(MAVEN_COORDINATES)).thenReturn(true);
        when(webStudio.downloadedProject(MAVEN_ID))
                .thenThrow(new NotFoundException("dependency.maven.not-downloaded.message", "x", "y"));

        var ex = assertThrows(NotFoundException.class, () -> converter.convert(MAVEN_ID));

        assertEquals("openl.error.404.dependency.maven.not-downloaded.message", ex.getErrorCode());
    }

    @Test
    void mavenCoordinatesOutsideTheWorkspaceDependencyClosureNameNoProject() {
        var ex = assertThrows(NotFoundException.class, () -> converter.convert(MAVEN_ID));

        assertEquals("openl.error.404.project.identifier.message", ex.getErrorCode());
        verify(webStudio, never()).downloadedProject(any());
    }

    @Test
    void anIncompleteMavenIdNamesNoProject() {
        assertNull(converter.find(ProjectId.of("maven:org.example:rating")));
        verify(webStudio, never()).downloadedProject(any());
    }

    private void listed(RulesProject project) {
        when(workspace.getProjectById(ID, false)).thenReturn(Optional.of(project));
    }

    private void readable(RulesProject project) {
        when(aclService.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
    }

    private static RulesProject closedProject() {
        var project = mock(RulesProject.class);
        var repository = mock(Repository.class);
        when(repository.getId()).thenReturn(REPOSITORY_ID);
        when(project.getDesignRepository()).thenReturn(repository);
        when(project.getBusinessName()).thenReturn(BUSINESS_NAME);
        return project;
    }
}
