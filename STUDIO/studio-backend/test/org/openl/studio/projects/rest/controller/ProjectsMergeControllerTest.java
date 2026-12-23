package org.openl.studio.projects.rest.controller;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.ServletRequestDataBinder;

import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.MergeOutcome;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.workspace.ProjectIds;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.model.ResultNotReadyView;
import org.openl.studio.compare.model.ComparisonStartedView;
import org.openl.studio.compare.service.ComparisonContent;
import org.openl.studio.compare.service.ComparisonLauncher;
import org.openl.studio.projects.model.merge.ConflictBase;
import org.openl.studio.projects.model.merge.ConflictCellsDecision;
import org.openl.studio.projects.model.merge.ConflictGroup;
import org.openl.studio.projects.model.merge.ConflictTextView;
import org.openl.studio.projects.model.merge.ConflictWorkbookDecision;
import org.openl.studio.projects.model.merge.ConflictWorkbookView;
import org.openl.studio.projects.model.merge.MergeConflictInfo;
import org.openl.studio.projects.model.merge.MergeOpMode;
import org.openl.studio.projects.model.merge.MergeRequest;
import org.openl.studio.projects.model.merge.MergeResult;
import org.openl.studio.projects.model.merge.MergeResultResponse;
import org.openl.studio.projects.model.merge.MergeResultStatus;
import org.openl.studio.projects.model.merge.MergeSummaryView;
import org.openl.studio.projects.model.merge.MergedChanges;
import org.openl.studio.projects.rest.model.ResolveConflictWorkbookRequest;
import org.openl.studio.projects.rest.model.ResolveConflictsRequest;
import org.openl.studio.projects.service.WorkspaceProjectService;
import org.openl.studio.projects.service.merge.MergeChangesService;
import org.openl.studio.projects.service.merge.ProjectsMergeConflictsService;
import org.openl.studio.projects.service.merge.ProjectsMergeConflictsSessionHolder;
import org.openl.studio.projects.service.merge.ProjectsMergeLauncher;
import org.openl.studio.projects.service.merge.ProjectsMergeService;
import org.openl.studio.projects.service.project.compile.ProjectHandle;

/**
 * The endpoints of a merge: a merge is validated while the request answers, runs in the background, and its
 * result is read once it has ended — see EPBDS-16469.
 */
class ProjectsMergeControllerTest {

    private static final MergeRequest REQUEST = new MergeRequest(MergeOpMode.SEND, "master");

    private RulesProject project;
    private WorkspaceProjectService projectService;
    private ProjectsMergeService mergeService;
    private ProjectsMergeConflictsSessionHolder conflictsSessionHolder;
    private ProjectsMergeConflictsService mergeConflictsService;
    private ProjectModel model;
    private ComparisonLauncher comparisonLauncher;
    private MergeChangesService mergeChangesService;
    private ProjectsMergeLauncher mergeLauncher;
    private ProjectsMergeController controller;

    @BeforeEach
    void init() {
        var repository = mock(BranchRepository.class);
        lenient().when(repository.getId()).thenReturn("design");

        project = mock(RulesProject.class);
        lenient().when(project.getName()).thenReturn("RateCalculator");
        lenient().when(project.getBranch()).thenReturn("EPBDS-16411-demo");
        lenient().when(project.getRealPath()).thenReturn("DESIGN/rules/RateCalculator");
        lenient().when(project.getDesignRepository()).thenReturn(repository);

        model = mock(ProjectModel.class);
        var handle = mock(ProjectHandle.class);
        lenient().when(handle.awaitCompiled()).thenReturn(model);

        projectService = mock(WorkspaceProjectService.class);
        var webStudio = mock(WebStudio.class);
        var userWorkspace = mock(UserWorkspace.class);
        lenient().when(projectService.openProject(project)).thenReturn(handle);
        lenient().when(projectService.getWebStudio()).thenReturn(webStudio);
        lenient().when(projectService.getUserWorkspace()).thenReturn(userWorkspace);

        mergeService = mock(ProjectsMergeService.class);
        mergeLauncher = mock(ProjectsMergeLauncher.class);
        conflictsSessionHolder = new ProjectsMergeConflictsSessionHolder();
        mergeConflictsService = mock(ProjectsMergeConflictsService.class);

        comparisonLauncher = mock(ComparisonLauncher.class);
        mergeChangesService = mock(MergeChangesService.class);

        controller = new ProjectsMergeController(mergeService,
                projectService,
                conflictsSessionHolder,
                mergeConflictsService,
                comparisonLauncher,
                mergeLauncher,
                mergeChangesService);
    }

    /**
     * A merge of a large project resolves more files than the 256 elements Spring grows a bound list to.
     */
    @Test
    void bindsTheResolutionsOfMoreThan256Files() {
        var request = new MockHttpServletRequest();
        var files = 300;
        for (var i = 0; i < files; i++) {
            request.addParameter("resolutions[" + i + "].filePath", "rules/File" + i + ".xlsx");
            request.addParameter("resolutions[" + i + "].strategy", "OURS");
        }
        var binder = new ServletRequestDataBinder(null, "request");
        binder.setTargetType(ResolvableType.forClass(ResolveConflictsRequest.class));
        controller.allowLongResolutionLists(binder);

        binder.construct(request);

        var bound = (ResolveConflictsRequest) binder.getTarget();
        assertNotNull(bound);
        assertEquals(files, bound.resolutions().size());
        assertEquals("rules/File299.xlsx", bound.resolutions().getLast().filePath());
    }

    @Test
    void comparesTheTwoVersionsOfAConflictedWorkbook() throws Exception {
        var conflictInfo = givenConflict();
        var theirs = fileItem("theirs");
        var ours = fileItem("ours");
        when(mergeConflictsService.getConflictFileItem(conflictInfo, "rules/Rates.xlsx", ConflictBase.THEIRS))
                .thenReturn(theirs);
        when(mergeConflictsService.getConflictFileItem(conflictInfo, "rules/Rates.xlsx", ConflictBase.OURS))
                .thenReturn(ours);
        when(comparisonLauncher.startContentOf(any())).thenReturn(new ComparisonStartedView("cmp-1"));

        var started = controller.compareConflictedFile(project,
                "rules/Rates.xlsx",
                ConflictBase.THEIRS,
                ConflictBase.OURS);

        assertEquals("cmp-1", started.id());
        // The version being merged in is read first, so the comparison reads as what the merge brings.
        var files = ArgumentCaptor.forClass(List.class);
        verify(comparisonLauncher).startContentOf(files.capture());
        assertEquals(List.of("Rates.xlsx", "Rates.xlsx"),
                ((List<ComparisonContent>) files.getValue()).stream().map(ComparisonContent::name).toList());
    }

    @Test
    void comparesTheVersionsTheRequestNames() throws Exception {
        var conflictInfo = givenConflict();
        var base = fileItem("base");
        var theirs = fileItem("theirs");
        when(mergeConflictsService.getConflictFileItem(conflictInfo, "rules/Rates.xlsx", ConflictBase.BASE))
                .thenReturn(base);
        when(mergeConflictsService.getConflictFileItem(conflictInfo, "rules/Rates.xlsx", ConflictBase.THEIRS))
                .thenReturn(theirs);
        when(comparisonLauncher.startContentOf(any())).thenReturn(new ComparisonStartedView("cmp-2"));

        var started = controller.compareConflictedFile(project,
                "rules/Rates.xlsx",
                ConflictBase.BASE,
                ConflictBase.THEIRS);

        assertEquals("cmp-2", started.id());
        // The base version is read first, so the comparison reads as what their branch changed.
        var files = ArgumentCaptor.forClass(List.class);
        verify(comparisonLauncher).startContentOf(files.capture());
        var contents = (List<ComparisonContent>) files.getValue();
        assertEquals("base", new String(contents.getFirst().content().readAllBytes(), StandardCharsets.UTF_8));
        assertEquals("theirs", new String(contents.getLast().content().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    void mergesAConflictedTextFileLineByLine() throws Exception {
        var conflictInfo = givenConflict();
        var text = new ConflictTextView(List.of());
        when(mergeConflictsService.getConflictText(conflictInfo, "rules/notes.txt")).thenReturn(text);

        assertEquals(text, controller.getConflictText(project, "rules/notes.txt"));
    }

    @Test
    void readsTheConflictsOfAConflictedWorkbook() throws Exception {
        var conflictInfo = givenConflict();
        var workbook = new ConflictWorkbookView(List.of(), false);
        when(mergeConflictsService.getConflictWorkbook(conflictInfo, "rules/Rates.xlsx")).thenReturn(workbook);

        assertEquals(workbook, controller.getConflictWorkbook(project, "rules/Rates.xlsx"));
    }

    @Test
    void answersAConflictedWorkbookMergedAsDecidedAsAFileOfItsName() throws Exception {
        var conflictInfo = givenConflict();
        var merged = new byte[]{1, 2, 3};
        var byCells = new ConflictCellsDecision(ConflictBase.OURS, null);
        when(mergeConflictsService.mergeConflictWorkbook(conflictInfo,
                "rules/Rates.xlsx",
                Map.of("Rules/A1:B3", ConflictBase.THEIRS, "Other", ConflictBase.OURS),
                Map.of("Rules/A9:C12", byCells))).thenReturn(merged);

        var response = controller.mergeConflictWorkbook(project, "rules/Rates.xlsx",
                new ResolveConflictWorkbookRequest(List.of(whole("Rules/A1:B3", ConflictBase.THEIRS), whole("Other", ConflictBase.OURS),
                        new ConflictWorkbookDecision("Rules/A9:C12", null, byCells))));

        assertArrayEquals(merged, response.getBody());
        assertEquals(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
                response.getHeaders().getContentType());
        assertTrue(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION).contains("Rates.xlsx"));
    }

    @Test
    void refusesAConflictDecidedTwice() {
        givenConflict();
        var request = new ResolveConflictWorkbookRequest(List.of(
                whole("Rules/A1:B3", ConflictBase.THEIRS),
                whole("Rules/A1:B3", ConflictBase.OURS)));

        var exception = assertThrows(BadRequestException.class,
                () -> controller.mergeConflictWorkbook(project, "rules/Rates.xlsx", request));

        assertEquals("openl.error.400.project.merge.conflict.workbook.duplicate.message", exception.getErrorCode());
        verifyNoInteractions(mergeConflictsService);
    }

    @Test
    void refusesATableDecidedBothWholeAndCellByCell() {
        givenConflict();
        var request = new ResolveConflictWorkbookRequest(List.of(new ConflictWorkbookDecision("Rules/A1:B3",
                ConflictBase.THEIRS,
                new ConflictCellsDecision(ConflictBase.OURS, null))));

        var exception = assertThrows(BadRequestException.class,
                () -> controller.mergeConflictWorkbook(project, "rules/Rates.xlsx", request));

        assertEquals("openl.error.400.project.merge.conflict.workbook.decision.message", exception.getErrorCode());
        assertArrayEquals(new Object[]{"Rules/A1:B3"}, exception.getArgs());
        verifyNoInteractions(mergeConflictsService);
    }

    @Test
    void refusesAConflictDecidedNeitherWay() {
        givenConflict();
        var request = new ResolveConflictWorkbookRequest(List.of(new ConflictWorkbookDecision("Rules/A1:B3",
                null,
                null)));

        var exception = assertThrows(BadRequestException.class,
                () -> controller.mergeConflictWorkbook(project, "rules/Rates.xlsx", request));

        assertEquals("openl.error.400.project.merge.conflict.workbook.decision.message", exception.getErrorCode());
        verifyNoInteractions(mergeConflictsService);
    }

    @Test
    void refusesATableDecidedTwiceCellByCell() {
        givenConflict();
        var cells = new ConflictCellsDecision(ConflictBase.OURS, null);
        var request = new ResolveConflictWorkbookRequest(List.of(
                new ConflictWorkbookDecision("Rules/A1:B3", null, cells),
                whole("Rules/A1:B3", ConflictBase.THEIRS)));

        var exception = assertThrows(BadRequestException.class,
                () -> controller.mergeConflictWorkbook(project, "rules/Rates.xlsx", request));

        assertEquals("openl.error.400.project.merge.conflict.workbook.duplicate.message", exception.getErrorCode());
        verifyNoInteractions(mergeConflictsService);
    }

    @Test
    void refusesToCompareAFileThatIsNotAWorkbook() {
        // A file of any other format is compared line by line, which the screen does itself.
        assertThrows(BadRequestException.class,
                () -> controller.compareConflictedFile(project, "rules.xml", ConflictBase.THEIRS, ConflictBase.OURS));
    }

    @Test
    void releasesTheVersionItHasReadWhenTheOtherOneCannotBeRead() throws Exception {
        var conflictInfo = givenConflict();
        var theirs = fileItem("theirs");
        when(mergeConflictsService.getConflictFileItem(conflictInfo, "rules/Rates.xlsx", ConflictBase.THEIRS))
                .thenReturn(theirs);
        when(mergeConflictsService.getConflictFileItem(conflictInfo, "rules/Rates.xlsx", ConflictBase.OURS))
                .thenThrow(new IllegalStateException("no such revision"));

        assertThrows(IllegalStateException.class,
                () -> controller.compareConflictedFile(project,
                        "rules/Rates.xlsx",
                        ConflictBase.THEIRS,
                        ConflictBase.OURS));

        // The version that was read stays open otherwise, because nothing takes it over.
        verify(theirs.getStream()).close();
        verify(comparisonLauncher, never()).startContentOf(any());
    }

    /** A conflict of the project this session is holding. */
    private MergeConflictInfo givenConflict() {
        var projectId = ProjectIds.of("design", "RateCalculator");
        when(project.getProjectId()).thenReturn(projectId);
        var conflictInfo = mock(MergeConflictInfo.class);
        conflictsSessionHolder.store(projectId, conflictInfo);
        return conflictInfo;
    }

    /** A version of a conflicted file, whose stream tells whether it was closed. */
    private static FileItem fileItem(String content) {
        return new FileItem(new FileData(),
                spy(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void startsTheMergeTheRequestAsksFor() throws Exception {
        controller.merge(project, REQUEST, true);

        // The launcher refuses unresolved conflicts and validates the merge, unless the same merge runs already.
        verify(mergeLauncher).start(project, "master", MergeOpMode.SEND, true);
    }

    @Test
    void refusesACheckWhileTheProjectHasUnresolvedConflicts() {
        givenConflict();

        assertThrows(ConflictException.class, () -> controller.check(project, REQUEST));
    }

    @Test
    void answersTheResultOfAnEndedMerge() {
        var conflictInfo = mock(MergeConflictInfo.class);
        var groups = List.of(mock(ConflictGroup.class));
        when(mergeConflictsService.getMergeConflicts(conflictInfo)).thenReturn(groups);
        when(mergeLauncher.result(project))
                .thenReturn(Optional.of(MergeResult.builder().conflictInfo(conflictInfo).build()));

        var response = controller.getMergeResult(project);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        var body = (MergeResultResponse) response.getBody();
        assertNotNull(body);
        assertEquals(MergeResultStatus.CONFLICTS, body.status());
        assertEquals(groups, body.conflictGroups());
    }

    @Test
    void answersASuccessfulMergeWithNoConflicts() {
        when(mergeLauncher.result(project)).thenReturn(Optional.of(MergeResult.builder().build()));

        var body = (MergeResultResponse) controller.getMergeResult(project).getBody();

        assertNotNull(body);
        assertEquals(MergeResultStatus.SUCCESS, body.status());
        assertEquals(List.of(), body.conflictGroups());
        assertNull(body.summary());
    }

    @Test
    void answersASuccessfulMergeWithWhatItChanged() {
        var changes = new MergedChanges("feature", "main", new MergeOutcome("b1", "a1", List.of(), List.of()),
                List.of(), List.of());
        when(mergeLauncher.result(project)).thenReturn(Optional.of(MergeResult.builder().changes(changes).build()));
        var summary = new MergeSummaryView("feature", "main", "b1", "a1", List.of(), 0);
        when(mergeChangesService.summaryOf(project, changes)).thenReturn(summary);

        var body = (MergeResultResponse) controller.getMergeResult(project).getBody();

        assertNotNull(body);
        assertEquals(summary, body.summary());
    }

    @Test
    void acceptsTheRequestWhileTheMergeRuns() {
        when(mergeLauncher.result(project)).thenReturn(Optional.empty());

        var response = controller.getMergeResult(project);

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        assertEquals(new ResultNotReadyView(ResultNotReadyView.ResultState.NOT_READY), response.getBody());
    }

    @Test
    void cancelStopsTheRunningMergeAtOnce() {
        when(mergeLauncher.cancel(project)).thenReturn(true);

        var response = controller.cancelMergeConflicts(project);

        // The merge stops before its next step and reports its end on the status topic.
        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
    }

    @Test
    void cancelDropsTheConflictOfAnEndedMerge() {
        givenConflict();

        var response = controller.cancelMergeConflicts(project);

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        assertThrows(NotFoundException.class, () -> controller.getMergeConflictInfo(project, false));
        // The merge has nothing left to report once its conflicts are cancelled.
        verify(mergeLauncher).forget(project.getProjectId());
    }

    /** A client that only looks for a merge to resume meets no error when there is none (EPBDS-17409). */
    @Test
    void answersNoContentWhenAskedForTheConflictsOfNoMergeOptionally() throws Exception {
        when(project.getProjectId()).thenReturn(ProjectIds.of("design", "RateCalculator"));

        var response = controller.getMergeConflictInfo(project, true);

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        assertNull(response.getBody());
        assertThrows(NotFoundException.class, () -> controller.getMergeConflictInfo(project, false));
    }

    /** A merge that ends just after the request was let in keeps its conflicts once it reaches the editor. */
    @Test
    void cancelDropsTheConflictOfAMergeThatEndsMeanwhile() {
        var projectId = ProjectIds.of("design", "RateCalculator");
        when(project.getProjectId()).thenReturn(projectId);
        doAnswer(invocation -> {
            conflictsSessionHolder.store(projectId, mock(MergeConflictInfo.class));
            return null;
        }).when(mergeLauncher).settleFinished(eq(projectId), any());

        var response = controller.cancelMergeConflicts(project);

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        assertThrows(NotFoundException.class, () -> controller.getMergeConflictInfo(project, false));
    }

    @Test
    void cancelFindsNothingToCancel() {
        when(project.getProjectId()).thenReturn(ProjectIds.of("design", "RateCalculator"));

        assertThrows(NotFoundException.class, () -> controller.cancelMergeConflicts(project));
    }

    /** A conflict taken whole from one version. */
    private static ConflictWorkbookDecision whole(String id, ConflictBase side) {
        return new ConflictWorkbookDecision(id, side, null);
    }
}
