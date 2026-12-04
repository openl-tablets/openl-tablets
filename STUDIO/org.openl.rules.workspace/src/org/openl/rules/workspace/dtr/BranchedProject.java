package org.openl.rules.workspace.dtr;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.api.BranchStatus;

/**
 * One logical design project and the branch entries that contain it.
 *
 * <p>Each entry keeps the project path and repository view verified in that branch. The home branch is the repository
 * base branch when it contains the project. Otherwise a protected branch wins over an unprotected one, the newest
 * branch tip wins among equally protected ones, and the branch name settles every remaining tie.
 *
 * <p>Filtering recomputes the home branch. This lets secured repositories expose only readable entries without
 * leaking a raw branch repository or retaining an inaccessible home branch.
 */
@NullMarked
public record BranchedProject(String name,
                              String homeBranch,
                              String baseBranch,
                              Map<String, BranchEntry> entries) {

    public BranchedProject {
        Objects.requireNonNull(name);
        Objects.requireNonNull(homeBranch);
        Objects.requireNonNull(baseBranch);
        entries = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(entries)));
        if (!entries.containsKey(homeBranch)) {
            throw new IllegalArgumentException("The home branch must contain the project.");
        }
    }

    /**
     * Builds a logical project and chooses its deterministic home branch.
     *
     * @param baseBranch the repository base branch, spelled as the repository spells the ref
     */
    public static BranchedProject create(String name, String baseBranch, Map<String, BranchEntry> entries) {
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("A logical project must have at least one branch entry.");
        }
        return new BranchedProject(name, chooseHomeBranch(baseBranch, entries), baseBranch, entries);
    }

    public BranchEntry homeEntry() {
        return Objects.requireNonNull(entries.get(homeBranch));
    }

    public Optional<BranchEntry> entry(String branch) {
        return Optional.ofNullable(entries.get(branch));
    }

    /**
     * Whether the repository base branch holds the project.
     *
     * <p>The base branch is the ref as the repository spells it, so a branch whose name differs only in casing is
     * another branch.
     */
    public boolean inBaseBranch() {
        return entries.containsKey(baseBranch);
    }

    /**
     * Where the project comes from, when the repository base branch does not hold it.
     *
     * <p>It was removed from the base branch when the base branch had it where a branch that holds it parted from
     * it. It is new in its branch when every branch that holds it parted without it.
     *
     * @return {@code null} when the base branch holds the project, or when a branch whose fork is not known could
     * still tell that the base branch had it
     */
    public @Nullable OutsideDefaultBranch outsideDefaultBranch() {
        if (inBaseBranch()) {
            return null;
        }
        if (entries.values().stream().anyMatch(entry -> Boolean.TRUE.equals(entry.heldAtFork()))) {
            return new OutsideDefaultBranch(baseBranch, true);
        }
        return entries.values().stream().allMatch(entry -> entry.heldAtFork() != null)
                ? new OutsideDefaultBranch(baseBranch, false)
                : null;
    }

    /**
     * Whether the given branch is the only one holding the project, so removing that branch removes the project.
     *
     * <p>Branch names are compared exactly: Git tells apart two branches that differ only in case, and so
     * must counting them. Matching the configured base branch loosely, as the home branch does, would merge
     * two real branches into one here.
     */
    public boolean heldOnlyBy(String branch) {
        return entries.containsKey(branch) && entries.size() == 1;
    }

    /**
     * Keeps matching branch entries and recomputes the home branch.
     *
     * <p>A project every entry of which matches is returned as it is: the same entries over the same base
     * branch choose the same home, and a listing keeps whole projects far more often than parts of them.
     */
    public Optional<BranchedProject> filter(Predicate<BranchEntry> predicate) {
        var filtered = new LinkedHashMap<String, BranchEntry>();
        entries.forEach((branch, entry) -> {
            if (predicate.test(entry)) {
                filtered.put(branch, entry);
            }
        });
        if (filtered.size() == entries.size()) {
            return Optional.of(this);
        }
        return filtered.isEmpty() ? Optional.empty() : Optional.of(create(name, baseBranch, filtered));
    }

    /**
     * Replaces each project view while preserving membership and branch status.
     */
    public BranchedProject mapProjects(UnaryOperator<AProject> mapper) {
        var mapped = new LinkedHashMap<String, BranchEntry>();
        entries.forEach((branch, entry) -> mapped.put(branch,
                new BranchEntry(mapper.apply(entry.project()), entry.status(), entry.heldAtFork())));
        return new BranchedProject(name, homeBranch, baseBranch, mapped);
    }

    private static String chooseHomeBranch(String baseBranch, Map<String, BranchEntry> entries) {
        return Branches.home(entries.keySet(), baseBranch, branch -> entries.get(branch).status());
    }

    /**
     * One project view and the status of the branch whose tree contains it.
     *
     * @param heldAtFork whether the base branch held the project, which it does not hold now, where this branch
     *                   parted from it; {@code null} when it is not known
     */
    public record BranchEntry(AProject project, BranchStatus status, @Nullable Boolean heldAtFork) {
        public BranchEntry {
            Objects.requireNonNull(project);
            Objects.requireNonNull(status);
        }
    }
}
