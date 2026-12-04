package org.openl.rules.repository.git;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The versions of the commits of one repository: the name of the tag of a commit, or its id when it has no tag.
 *
 * <p>A listing and a history ask for the version of every commit they show. Reading the tags for each of them would
 * read and peel all the tags again, and with a tag prefix every save adds a tag. So the names are read from the tags
 * once and kept, and a lookup no longer depends on the number of tags.
 *
 * <p>The names are kept until the tags change: whoever changes them, as a save that adds a tag or a fetch that brings
 * tags from the remote repository, forgets the names read. A lookup after that reads the tags again.
 *
 * <p>A commit with several tags is named by the first of them in the order of the tag list.
 */
final class TagNames {

    private final AtomicReference<Snapshot> current = new AtomicReference<>(new Snapshot());

    /**
     * The version of the commit: the name of its tag, or its id when it has none.
     */
    String of(Git git, ObjectId commit) throws GitAPIException, IOException {
        var name = current.get().names(git).get(commit);
        return name == null ? commit.getName() : name;
    }

    /**
     * Forgets the names read, as the tags have changed. A lookup under way may still answer by them.
     */
    void forget() {
        current.set(new Snapshot());
    }

    /**
     * The commit the reference names: a tag, annotated or not, is peeled to its commit.
     */
    static ObjectId commitOf(RefDatabase refs, Ref ref) throws IOException {
        var peeled = refs.peel(ref).getPeeledObjectId();
        return peeled == null ? ref.getObjectId() : peeled;
    }

    /**
     * The names of the tags as they were when first asked for. They are read once, and looked up without a lock.
     */
    private static final class Snapshot {

        private final AtomicReference<@Nullable Map<ObjectId, String>> names = new AtomicReference<>();

        Map<ObjectId, String> names(Git git) throws GitAPIException, IOException {
            var known = names.get();
            if (known == null) {
                synchronized (this) {
                    known = names.get();
                    if (known == null) {
                        known = read(git);
                        names.set(known);
                    }
                }
            }
            return known;
        }

        private static Map<ObjectId, String> read(Git git) throws GitAPIException, IOException {
            var refs = git.getRepository().getRefDatabase();
            var read = new HashMap<ObjectId, String>();
            for (var tag : git.tagList().call()) {
                read.putIfAbsent(commitOf(refs, tag).copy(), Repository.shortenRefName(tag.getName()));
            }
            return Map.copyOf(read);
        }
    }
}
