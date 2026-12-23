package org.openl.studio.projects.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import lombok.experimental.UtilityClass;

import org.openl.rules.ui.ProjectTurns;
import org.openl.rules.ui.WebStudio;
import org.openl.studio.projects.lock.ProjectEditAccess;

/** The service that opens projects, for the tests that have no Spring context. */
@UtilityClass
public class OpenedProjectServices {

    /** The service at work with the given session, outside any turn, for a user who may edit every project. */
    public static OpenedProjectService of(WebStudio studio) {
        return of(studio, mock(ProjectEditAccess.class));
    }

    /** The service at work with the given session, outside any turn, for a user with the given access. */
    public static OpenedProjectService of(WebStudio studio, ProjectEditAccess access) {
        return new OpenedProjectService(access) {
            @Override
            protected WebStudio getWebStudio() {
                return studio;
            }
        };
    }

    /** Has the mocked session do the work it is given to do in a turn, and keep the project as it was asked for. */
    public static void runInTurn(WebStudio studio) {
        lenient().when(studio.takeTurn(any())).thenAnswer(call -> call.getArgument(0));
        lenient().doAnswer(call -> {
            call.<ProjectTurns.Action<Exception>>getArgument(1).run();
            return null;
        }).when(studio).inTurn(any(), any());
    }
}
