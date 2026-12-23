package org.openl.studio.projects.lock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import org.openl.rules.lock.LockInfo;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.ui.WorkbookWrites;
import org.openl.rules.workspace.ProjectId;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.projects.service.OpenedProjectService;
import org.openl.studio.projects.validator.ModifyRestrictedException;

/** Which operations of a bean take the turn of their project, and what is held when they do. */
class InProjectTurnTest {

    private static final ProjectId PROJECT_ID = ProjectId.of("4JS0S6HJWH6ZJ");

    private final List<String> events = new ArrayList<>();
    private final RulesProject project = mock(RulesProject.class);
    /** The project as it is read again once the turn has come. */
    private RulesProject current = project;
    private boolean mayWrite = true;

    @BeforeEach
    void freeProject() {
        when(project.getProjectId()).thenReturn(PROJECT_ID);
        when(project.getLockInfo()).thenReturn(LockInfo.NO_LOCK);
    }

    @Test
    void takesTheTurnBeforeTheOperation() {
        inContext(true, operations -> operations.open("Main", project));

        assertEquals(List.of("turn " + PROJECT_ID, "open"), events);
    }

    /** The other order stops the session: the request at work with the project may wait for the same writes. */
    @Test
    void takesTheTurnBeforeTheWritesOfTheSession() {
        inContext(true, operations -> operations.edit(project));
        inContext(false, operations -> operations.edit(project));

        var expected = List.of("turn " + PROJECT_ID, "writes", "edit");
        assertEquals(expected, events.subList(0, 3));
        assertEquals(expected, events.subList(3, 6), "whichever post-processor is registered first");
    }

    /** Another request may have switched the branch while this one waited. */
    @Test
    void worksWithTheProjectAsItIsOnceTheTurnHasCome() {
        current = anotherBranch();

        inContext(true, operations -> {
            operations.open("Main", project);
            assertSame(current, operations.workedWith());
            operations.edit(project);
            assertSame(current, operations.workedWith());
        });
    }

    @Test
    void refusesAnEditOfTheBranchSwitchedToMeanwhile() {
        current = anotherBranch();
        when(current.isReadOnly()).thenReturn(true);

        inContext(true, operations -> assertThrows(ModifyRestrictedException.class, () -> operations.edit(project)));

        assertEquals(List.of("turn " + PROJECT_ID, "writes"), events);
    }

    private static RulesProject anotherBranch() {
        var switched = mock(RulesProject.class);
        when(switched.getProjectId()).thenReturn(PROJECT_ID);
        when(switched.getLockInfo()).thenReturn(LockInfo.NO_LOCK);
        return switched;
    }

    /** An edit that is refused anyway must not stop the tests of another project. */
    @Test
    void takesNoTurnForAnEditOfAProjectTheUserMayNotWrite() {
        mayWrite = false;

        inContext(true, operations -> {
            assertThrows(ForbiddenException.class, () -> operations.edit(project));
            assertThrows(ForbiddenException.class, () -> operations.writeTables(project));
        });

        assertEquals(List.of(), events);
    }

    @Test
    void takesNoTurnForAnEditOfAProjectAnotherUserHolds() {
        var lock = mock(LockInfo.class);
        when(lock.isLocked()).thenReturn(true);
        when(lock.getLockedBy()).thenReturn("another");
        when(project.getLockInfo()).thenReturn(lock);

        inContext(true, operations -> {
            assertThrows(ConflictException.class, () -> operations.edit(project));
            assertThrows(ConflictException.class, () -> operations.writeTables(project));
        });

        assertEquals(List.of(), events);
    }

    @Test
    void takesTheTurnBeforeTheTablesAreWritten() {
        inContext(true, operations -> operations.writeTables(project));

        assertEquals(List.of("turn " + PROJECT_ID, "writes", "write"), events);
    }

    /** The files are in the project already, so nobody is refused. */
    @Test
    void formatsFilesStoredWhateverTheUserMayWrite() {
        mayWrite = false;

        inContext(true, operations -> operations.formatStored(project));

        assertEquals(List.of("turn " + PROJECT_ID, "writes", "write"), events);
    }

    @Test
    void takesNoTurnForAnotherOperation() {
        inContext(true, Operations::list);

        assertEquals(List.of("list"), events);
    }

    @Test
    void refusesAnOperationThatNamesNoProject() {
        inContext(true, operations -> assertThrows(IllegalStateException.class, operations::nameless));

        assertEquals(List.of(), events);
    }

    private void inContext(boolean turnFirst, Consumer<Operations> work) {
        var studio = mock(WebStudio.class);
        when(studio.takeTurn(any())).thenAnswer(call -> {
            events.add("turn " + call.<RulesProject>getArgument(0).getProjectId());
            return current;
        });
        when(studio.getWorkbookWrites()).thenAnswer(call -> {
            events.add("writes");
            return new WorkbookWrites();
        });
        var acl = mock(RepositoryAclService.class);
        when(acl.isGranted(any(), any(List.class))).thenReturn(mayWrite);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(WebStudio.class, () -> studio);
            context.registerBean("designRepositoryAclService", RepositoryAclService.class, () -> acl);
            context.register(ProjectEditAccess.class, ProjectTurnInterceptor.class, ProjectLockInterceptor.class);
            if (turnFirst) {
                context.register(ProjectTurnPostProcessor.class, ProjectLockPostProcessor.class);
            } else {
                context.register(ProjectLockPostProcessor.class, ProjectTurnPostProcessor.class);
            }
            context.register(OpenedProjectService.class);
            context.registerBean(Operations.class);
            context.registerBean("events", List.class, () -> events);
            context.refresh();
            work.accept(context.getBean(Operations.class));
        }
    }

    /** A service with one operation of each kind. */
    @RequiredArgsConstructor
    static class Operations {

        @Qualifier("events")
        private final List<String> events;
        private final OpenedProjectService openedProjectService;
        private RulesProject workedWith;

        @InProjectTurn
        void open(String module, RulesProject project) {
            events.add("open");
            workedWith = project;
        }

        @LockForEditing
        void edit(RulesProject project) {
            events.add("edit");
            workedWith = project;
        }

        void writeTables(RulesProject project) {
            openedProjectService.edit(project, () -> events.add("write"));
        }

        void formatStored(RulesProject project) {
            openedProjectService.write(project, () -> events.add("write"));
        }

        @InProjectTurn
        void nameless() {
            events.add("nameless");
        }

        RulesProject workedWith() {
            return workedWith;
        }

        void list() {
            events.add("list");
        }
    }
}
