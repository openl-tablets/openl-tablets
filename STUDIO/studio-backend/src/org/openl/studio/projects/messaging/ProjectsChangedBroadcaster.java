package org.openl.studio.projects.messaging;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import lombok.Synchronized;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The one debounced sender of the {@code /user/topic/projects/changed} ping every user receives.
 *
 * Every source of an everyone-visible change — a design repository commit, a project lock appearing
 * or releasing — reports here, and a burst from any mix of them collapses into one ping. The ping
 * goes to each connected user separately, naming the clients of that user that were writing just
 * before — the session that committed then recognises its own echo, while a name never travels to
 * anyone who could not have set it.
 *
 * <p>A ping standing for several changes names a client of a user only when every change named one
 * of that user's clients: a client that read its own name on it would skip the changes it did not
 * make.
 */
@Component
@RequiredArgsConstructor
public class ProjectsChangedBroadcaster {

    private static final String DEBOUNCE_KEY = "/topic/projects/changed";

    private final ProjectSocketNotificationService notificationService;
    private final NotificationDebouncer debouncer;
    private final ChangeOriginResolver changeOrigin;

    private final Object lock = new Object();
    /** The clients to name, by user, on the ping being gathered, or {@code null} when none is. */
    private @Nullable Map<String, Set<String>> gathered;

    public void broadcastChanged() {
        // Read when the change is reported, not when the window drains: by then the clients that
        // were writing may have fallen out of the recent window.
        gather(changeOrigin.recentWritersByUser());
        debouncer.debounce(DEBOUNCE_KEY, ChangeNotes.of(List.of(), List.of()),
                notes -> notificationService.notifyProjectsChanged(take()));
    }

    /** Adds the writers of one change to the ping being gathered. */
    @Synchronized("lock")
    private void gather(Map<String, Set<String>> writers) {
        if (gathered == null) {
            gathered = new HashMap<>();
            writers.forEach((user, clients) -> gathered.put(user, new HashSet<>(clients)));
        } else {
            gathered.keySet().retainAll(writers.keySet());
            gathered.forEach((user, clients) -> clients.addAll(writers.get(user)));
        }
    }

    /**
     * The writers of the ping delivered now, which a change reported later does not join. A ping whose changes
     * were taken by the one before it names no client.
     */
    @Synchronized("lock")
    private Map<String, Set<String>> take() {
        var taken = gathered;
        gathered = null;
        return taken == null ? Map.of() : taken;
    }
}
