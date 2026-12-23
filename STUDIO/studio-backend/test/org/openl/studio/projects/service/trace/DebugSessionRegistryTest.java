package org.openl.studio.projects.service.trace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.openl.rules.ui.KeptLibraries;
import org.openl.rules.ui.WorkspaceResetEvent;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.ProjectIds;
import org.openl.studio.projects.model.trace.FrameKind;

class DebugSessionRegistryTest {

    private static ProjectId projectId(String name) {
        return ProjectIds.of("repo", name);
    }

    private static DebugSession session(ProjectId projectId) {
        return new DebugSession(projectId, "table", new TraceDebugger(DebugListener.NOOP), null, null, Map.of(),
                "session-1", mock(KeptLibraries.class));
    }

    private static DebugSessionRegistry registry() {
        return new DebugSessionRegistry(new DebugSessionReaper());
    }

    @Test
    void startReplacesCurrentSession() {
        var registry = registry();
        var first = session(projectId("A"));
        registry.start(first);
        assertSame(first, registry.find(projectId("A")));

        var second = session(projectId("A"));
        registry.start(second);
        assertSame(second, registry.find(projectId("A")));
    }

    @Test
    void findMatchesOnlyTheOwningProject() {
        var registry = registry();
        registry.start(session(projectId("A")));
        assertNotNull(registry.find(projectId("A")));
        assertNull(registry.find(projectId("B")));
    }

    @Test
    void clearDropsTheSession() {
        var registry = registry();
        registry.start(session(projectId("A")));
        registry.clear();
        assertNull(registry.find(projectId("A")));
    }

    @Test
    void clearOfAProjectDropsOnlyItsSession() {
        var registry = registry();
        var session = session(projectId("A"));
        registry.start(session);

        assertFalse(registry.clear(projectId("B")));
        assertSame(session, registry.find(projectId("A")));

        assertTrue(registry.clear(projectId("A")));
        assertNull(registry.find(projectId("A")));

        assertTrue(registry.clear(projectId("A")));
    }

    @Test
    void clearOfASessionLeavesTheOneStartedMeanwhile() {
        var registry = registry();
        var reaped = session(projectId("A"));
        registry.start(reaped);
        var started = session(projectId("B"));
        registry.start(started);

        // A window that finds its reaped session gone must not end the session another window started.
        registry.clear(reaped);
        assertSame(started, registry.find(projectId("B")));

        registry.clear(started);
        assertNull(registry.find(projectId("B")));
    }

    @Test
    void breakpointsPersistAndApplyToTheRunningSession() {
        var registry = registry();
        var session = session(projectId("A"));
        registry.start(session);

        registry.setBreakpoints(projectId("A"), Set.of("uri/1", "uri/2"));
        assertEquals(Set.of("uri/1", "uri/2"), registry.breakpoints(projectId("A")));
        assertEquals(Set.of("uri/1", "uri/2"), session.getDebugger().getBreakpoints());
    }

    @Test
    void watchesPersistAndApplyToTheRunningSession() {
        var registry = registry();
        var session = session(projectId("A"));
        registry.start(session);

        registry.setWatches(projectId("A"), Set.of("$A", "$B"));
        assertEquals(Set.of("$A", "$B"), registry.watches(projectId("A")));
        assertEquals(Set.of("$A", "$B"), session.getDebugger().getWatches(),
                "a watch added mid-debug applies to the running session");
    }

    @Test
    void breakpointsAndWatchesOfAProjectStayOutOfTheTraceOfAnother() {
        var registry = registry();
        registry.setBreakpoints(projectId("A"), Set.of("Premium"));
        registry.setWatches(projectId("A"), Set.of("$Rate"));
        var session = session(projectId("B"));
        registry.start(session);

        // The window of project B sees none of project A's, and clearing its own leaves project A's.
        assertEquals(Set.of(), registry.breakpoints(projectId("B")));
        registry.setBreakpoints(projectId("B"), Set.of());
        registry.setWatches(projectId("B"), Set.of());
        assertEquals(Set.of("Premium"), registry.breakpoints(projectId("A")));
        assertEquals(Set.of("$Rate"), registry.watches(projectId("A")));

        // Those set in the window of project A do not reach the running session of project B.
        registry.setBreakpoints(projectId("A"), Set.of("Discount"));
        registry.setWatches(projectId("A"), Set.of("$Total"));
        assertEquals(Set.of(), session.getDebugger().getBreakpoints());
        assertEquals(Set.of(), session.getDebugger().getWatches());
    }

    @Test
    void workspaceResetClearsTheSession() {
        var registry = registry();
        registry.start(session(projectId("A")));
        registry.onWorkspaceReset(new WorkspaceResetEvent(this, null));
        assertNull(registry.find(projectId("A")));
    }

    @Test
    void remembersLaunchInputAcrossAClearSoARestartCanReuseIt() {
        var registry = registry();
        assertNull(registry.lastInputJson(projectId("A"), "T"));

        registry.rememberInputJson(projectId("A"), "T", "{\"policy\":1}");
        registry.clear();

        // A restart (profiling toggle, replay) cancels then re-launches; the input must survive the cancel.
        assertEquals("{\"policy\":1}", registry.lastInputJson(projectId("A"), "T"));
    }

    @Test
    void givesTheLaunchInputOnlyToTheTableItWasLaunchedOn() {
        var registry = registry();
        registry.rememberInputJson(projectId("A"), "T", "{\"policy\":1}");

        // The input of one table means nothing to another one, nor to a table of another project.
        assertNull(registry.lastInputJson(projectId("A"), "U"));
        assertNull(registry.lastInputJson(projectId("B"), "T"));
    }

    @Test
    void keepsTheLaunchInputOfEachTableWhileOthersAreLaunched() {
        var registry = registry();
        registry.rememberInputJson(projectId("A"), "T", "{\"policy\":1}");
        registry.rememberInputJson(projectId("B"), "U", "{\"policy\":2}");

        // A restart in the window of project A, after a launch in the window of project B, keeps its own input.
        assertEquals("{\"policy\":1}", registry.lastInputJson(projectId("A"), "T"));
        assertEquals("{\"policy\":2}", registry.lastInputJson(projectId("B"), "U"));

        registry.rememberInputJson(projectId("A"), "T", null);
        assertNull(registry.lastInputJson(projectId("A"), "T"), "a launch without input replaces the input");
    }

    @Test
    void forgetsTheLaunchInputOfTheTableLaunchedLongestAgo() {
        var registry = registry();
        registry.rememberInputJson(projectId("A"), "T0", "{}");
        registry.rememberInputJson(projectId("A"), "T1", "{}");
        for (int i = 2; i <= 16; i++) {
            registry.rememberInputJson(projectId("A"), "T" + i, "{}");
        }
        // T1 is restarted, so T0 is the one launched longest ago and gives way to the 17th table.
        assertEquals("{}", registry.lastInputJson(projectId("A"), "T1"));
        registry.rememberInputJson(projectId("A"), "T17", "{}");

        assertNull(registry.lastInputJson(projectId("A"), "T0"));
        assertEquals("{}", registry.lastInputJson(projectId("A"), "T1"));
        assertEquals("{}", registry.lastInputJson(projectId("A"), "T17"));
    }

    private static CallNode tree() {
        return new CallNode("u", "T", 0, FrameKind.SPREADSHEET, 1, List.of(), null, null);
    }

    @Test
    void keptTreeOutlivesTheSessionAndAnswersOnlyItsOwnRun() {
        var registry = registry();
        var tree = tree();
        registry.start(session(projectId("A")));
        registry.keepTree(new TraceTreeSnapshot("run-1", projectId("A"), tree));

        // A click on a row cancels the session and starts another; the tree of the run stays.
        registry.clear();
        registry.start(session(projectId("A")));

        assertSame(tree, registry.tree(projectId("A"), "run-1"));
        assertNull(registry.tree(projectId("A"), "run-0"), "a branch of an earlier run is not found");
        assertNull(registry.tree(projectId("B"), "run-1"), "nor a branch of another project");
    }

    @Test
    void keepsATreeForEveryRunSoEveryWindowBrowsesItsOwn() {
        var registry = registry();
        var first = new TraceTreeSnapshot("run-1", projectId("A"), tree());
        registry.keepTree(first);
        registry.keepTree(new TraceTreeSnapshot("run-2", projectId("A"), tree()));

        assertNotNull(registry.tree(projectId("A"), "run-1"), "a run in another window keeps the first tree");
        assertNotNull(registry.tree(projectId("A"), "run-2"));

        registry.releaseTree("run-1");
        assertNull(registry.tree(projectId("A"), "run-1"));
        assertNull(first.tree(projectId("A")), "the released tree is freed, not only forgotten");
        assertNotNull(registry.tree(projectId("A"), "run-2"), "releasing one run leaves the others");
    }

    @Test
    void releaseOfEveryTreeAndWorkspaceResetDropTheKeptTrees() {
        var registry = registry();
        registry.keepTree(new TraceTreeSnapshot("run-1", projectId("A"), tree()));
        registry.keepTree(new TraceTreeSnapshot("run-2", projectId("A"), tree()));
        registry.releaseTrees();
        assertNull(registry.tree(projectId("A"), "run-1"));
        assertNull(registry.tree(projectId("A"), "run-2"));

        registry.keepTree(new TraceTreeSnapshot("run-3", projectId("A"), tree()));
        registry.onWorkspaceReset(new WorkspaceResetEvent(this, null));
        assertNull(registry.tree(projectId("A"), "run-3"));
    }

    @Test
    void aTraceRequestOfTheClientKeepsItsTreesFromIdling() {
        var registry = registry();
        var kept = spy(new TraceTreeSnapshot("run-1", projectId("A"), tree()));
        registry.keepTree(kept);
        clearInvocations(kept);

        // A click on a row restarts the session and reads its stack: no branch is read, yet the window is in use.
        registry.start(session(projectId("A")));
        registry.find(projectId("A"));

        verify(kept, times(2)).touch();
    }
}
