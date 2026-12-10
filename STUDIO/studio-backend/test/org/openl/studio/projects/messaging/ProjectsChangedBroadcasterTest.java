package org.openl.studio.projects.messaging;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProjectsChangedBroadcasterTest {

    @Mock
    private ProjectSocketNotificationService notificationService;

    @Mock
    private NotificationDebouncer debouncer;

    @Mock
    private ChangeOriginResolver changeOrigin;

    @InjectMocks
    private ProjectsChangedBroadcaster broadcaster;

    @Test
    @SuppressWarnings("unchecked")
    void sends_one_ping_per_burst_naming_the_clients_that_were_writing() {
        doAnswer(invocation -> {
            invocation.getArgument(2, Consumer.class).accept(invocation.getArgument(1, ChangeNotes.class));
            return null;
        }).when(debouncer).debounce(any(), any(ChangeNotes.class), any());
        when(changeOrigin.recentWritersByUser()).thenReturn(Map.of("jane", Set.of("tab-1")));

        broadcaster.broadcastChanged();

        // One shared key: bursts from every source (commits, locks) collapse into one ping, and it
        // tells each user about clients of their own.
        verify(debouncer).debounce(eq("/topic/projects/changed"), any(ChangeNotes.class), any());
        verify(notificationService).notifyProjectsChanged(Map.of("jane", Set.of("tab-1")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_ping_standing_for_several_changes_names_only_the_clients_behind_every_one_of_them() {
        // The first change opens the window, which absorbs the second one
        var deliveries = new ArrayList<Consumer<ChangeNotes>>();
        doAnswer(invocation -> deliveries.add(invocation.getArgument(2, Consumer.class)))
                .when(debouncer).debounce(any(), any(ChangeNotes.class), any());
        when(changeOrigin.recentWritersByUser())
                .thenReturn(Map.of("jane", Set.of("tab-1"), "john", Set.of("tab-2")))
                .thenReturn(Map.of("jane", Set.of("tab-3")));

        broadcaster.broadcastChanged();
        broadcaster.broadcastChanged();
        deliveries.getFirst().accept(ChangeNotes.of(List.of(), List.of()));

        // john made nothing of the second change: his tab must re-read it instead of skipping it as its own echo
        verify(notificationService).notifyProjectsChanged(Map.of("jane", Set.of("tab-1", "tab-3")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_ping_whose_changes_the_one_before_took_names_no_client() {
        when(changeOrigin.recentWritersByUser()).thenReturn(Map.of("jane", Set.of("tab-1")));
        var deliveries = new ArrayList<Consumer<ChangeNotes>>();
        doAnswer(invocation -> deliveries.add(invocation.getArgument(2, Consumer.class)))
                .when(debouncer).debounce(any(), any(ChangeNotes.class), any());

        broadcaster.broadcastChanged();
        broadcaster.broadcastChanged();
        deliveries.forEach(delivery -> delivery.accept(ChangeNotes.of(List.of(), List.of())));

        verify(notificationService).notifyProjectsChanged(Map.of("jane", Set.of("tab-1")));
        verify(notificationService).notifyProjectsChanged(Map.of());
    }
}
