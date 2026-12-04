package org.openl.rules.workspace.dtr;

import java.util.Objects;

import org.jspecify.annotations.NonNull;

/**
 * A project the repository default branch does not hold, and where it comes from, as the repository history tells it.
 *
 * @param defaultBranch the default branch, spelled as the repository spells the ref
 * @param removed       whether the default branch had the project where a branch that holds it parted from it, and
 *                      has lost it since: the project was deleted there, or its folder was moved or renamed.
 *                      Otherwise the project is new in its branch: every branch that holds it parted without it
 */
public record OutsideDefaultBranch(@NonNull String defaultBranch, boolean removed) {
    public OutsideDefaultBranch {
        Objects.requireNonNull(defaultBranch);
    }
}
