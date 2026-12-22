package org.openl.rules.repository.api;

import java.util.Set;

import org.jspecify.annotations.NonNull;

/**
 * The changes of a branch that the main branch does not have. The deletion of the branch loses them.
 *
 * @param tip   the last commit of the compared branch
 * @param files the paths of the changed files from the root of the repository, with the ignored files
 */
public record UnmergedChanges(@NonNull String tip, @NonNull Set<@NonNull String> files) {

    public UnmergedChanges {
        files = Set.copyOf(files);
    }
}
