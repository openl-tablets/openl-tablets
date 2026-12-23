package org.openl.rules.webstudio.web.repository.cache;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.project.abstraction.AProject;

/**
 * A state of a design project in a branch. The version cache holds every revision of the project up to this state.
 *
 * @param name      the name the cache keeps the revisions under
 * @param revision  the head of the branch, or the version of a project in a repository without branches
 * @param changedAt when the version was made, in milliseconds, or {@code null} for the head of a branch. Another
 *                  database under the same id numbers its versions alike, but dates them otherwise
 */
@NullMarked
record IndexedState(String name, @Nullable String revision, @Nullable Long changedAt) {

    /** The state of a project in a repository without branches. */
    static IndexedState of(AProject project) {
        var data = project.getFileData();
        var date = data.getModifiedAt();
        return new IndexedState(project.getBusinessName(), data.getVersion(), date == null ? null : date.getTime());
    }
}
