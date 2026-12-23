package org.openl.studio.projects.service;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.stereotype.Service;

import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.ui.WorkbookWrites;
import org.openl.studio.projects.lock.InProjectTurn;
import org.openl.studio.projects.lock.ProjectEditAccess;

/**
 * Takes the turn of a project in the session of the client, to open the project or to write its workbooks.
 *
 * <p>It is a bean of its own, so that every call goes through {@link InProjectTurn}. A call of a method of
 * the same bean goes past the annotation.
 */
@Service
@NullMarked
@RequiredArgsConstructor
public class OpenedProjectService {

    private final ProjectEditAccess projectEditAccess;

    @Lookup
    protected WebStudio getWebStudio() {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    /**
     * Keeps the project for the current request until the request ends.
     *
     * @return the project as it is now: it may have changed, or gone to another branch, while the request waited
     */
    @InProjectTurn
    public RulesProject inTurn(RulesProject project) {
        // Read again already: the annotation has put the project of now in place of the one asked for.
        return project;
    }

    /**
     * Runs an edit of the workbooks of the project after the other writes of the session.
     *
     * <p>A caller who may not edit the project is refused at once, before the turn is taken.
     */
    public <T extends @Nullable Object, E extends Throwable> T edit(RulesProject project,
                                                                    WorkbookWrites.Write<T, E> edit) throws E {
        projectEditAccess.requireMayEdit(project);
        var studio = getWebStudio();
        studio.takeTurn(project);
        return studio.getWorkbookWrites().writing(edit);
    }

    /**
     * Runs a write that follows files stored already, after the other writes of the session. Nobody is refused: the
     * project has changed.
     */
    @InProjectTurn
    public <T extends @Nullable Object, E extends Throwable> T write(RulesProject project,
                                                                     WorkbookWrites.Write<T, E> write) throws E {
        return getWebStudio().getWorkbookWrites().writing(write);
    }
}
