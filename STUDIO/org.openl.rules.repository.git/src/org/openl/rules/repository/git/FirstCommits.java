package org.openl.rules.repository.git;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.channels.ClosedByInterruptException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import lombok.Synchronized;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.revwalk.RevCommit;
import org.jspecify.annotations.Nullable;

/**
 * The latest commits that change the paths read from one commit, found together in one walk over the history.
 *
 * <p>A project listing reads the revision of every project it lists. Each project alone would walk the history back to
 * its last change, and a project left unchanged for a long time walks almost the whole history. One walk for all of
 * them reads each commit once.
 *
 * <p>Paths join until the revision of any of them is first asked for. A path read later joins another walk. The walk
 * goes only as deep as the revisions asked for need: it stops once the asked path is found, and goes on from there when
 * a path not found yet is asked for. A listing that shows a few of its paths reads the history no deeper than the
 * oldest of them.
 *
 * <p>When the walk fails, each path not found yet walks the history alone, as it did before it joined: a failure is
 * told only for the path it belongs to, and is not repeated for every path of the walk.
 */
@Slf4j
final class FirstCommits {

    /**
     * A commit as the revision of a file tells it. It keeps no other commit, as the parents of a commit would keep the
     * history they lead to.
     */
    record Revision(ObjectId id, PersonIdent committer, String message) {

        static Revision of(RevCommit commit) {
            return new Revision(commit.copy(), commit.getCommitterIdent(), commit.getFullMessage());
        }
    }

    private final GitRepository repository;
    private final ObjectId start;
    /** The joined paths; once the walk starts, the ones whose latest change is not found yet. */
    private final Set<String> paths = new HashSet<>();
    private boolean closed;

    /** The commits the walk goes on from; empty once the history ends. */
    private Set<ObjectId> frontier;
    private final Map<String, Revision> revisions = new HashMap<>();
    private boolean failed;

    /**
     * @param start the commit the walk starts from
     * @param path  the first path of the walk
     */
    FirstCommits(GitRepository repository, ObjectId start, String path) {
        this.repository = repository;
        this.start = start.copy();
        frontier = Set.of(this.start);
        paths.add(path);
    }

    /**
     * Adds the path to the walk.
     *
     * @return {@code false} when the path is read from another commit, or the walk has started already
     */
    synchronized boolean join(ObjectId from, String path) {
        if (closed || !start.equals(from)) {
            return false;
        }
        paths.add(path);
        return true;
    }

    /**
     * The latest commit, from the start back, that changes the joined path, or {@code null} when none does.
     *
     * <p>The walk goes on until the path is found. A question asked meanwhile waits for it.
     */
    @Nullable Revision of(Git git, String path) throws IOException {
        if (walkTo(git, path)) {
            return revisionOf(path);
        }
        var commit = repository.findFirstCommit(git, start, path);
        return commit == null ? null : Revision.of(commit);
    }

    /**
     * Goes on with the walk until the latest change of the path is found or the history ends.
     *
     * @return {@code false} when the walk has failed before it found the path
     * @throws IOException when the thread is interrupted; the walk goes on from where it was at the next question
     */
    @Synchronized
    private boolean walkTo(Git git, String path) throws IOException {
        close();
        var waiting = paths;
        if (!failed && waiting.contains(path)) {
            try {
                // A walk that ends abruptly, even by an error, leaves the walk where it was before
                var walked = new HashSet<>(frontier);
                var found = repository.findFirstCommits(git, walked, waiting, path);
                frontier = walked;
                found.forEach((changed, commit) -> {
                    revisions.put(changed, Revision.of(commit));
                    waiting.remove(changed);
                });
                if (frontier.isEmpty()) {
                    // No commit changes the rest
                    waiting.clear();
                }
            } catch (InterruptedIOException | ClosedByInterruptException e) {
                // The walk is asked to stop, and nothing is wrong with it: the next question goes on as it was
                throw e;
            } catch (IOException | RuntimeException e) {
                failed = true;
                log.warn("Cannot go on with the walk for the revisions of {} paths, each is found alone: {}",
                        waiting.size(),
                        e.getMessage(),
                        e);
            }
        }
        return !failed || !waiting.contains(path);
    }

    @Synchronized
    private @Nullable Revision revisionOf(String path) {
        return revisions.get(path);
    }

    /**
     * Closes the walk to new paths: the joined paths are walked for from now on.
     */
    private synchronized void close() {
        closed = true;
    }
}
