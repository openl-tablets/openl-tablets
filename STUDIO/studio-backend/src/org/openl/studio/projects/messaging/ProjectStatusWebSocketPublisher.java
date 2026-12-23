package org.openl.studio.projects.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import org.openl.rules.ui.ProjectStatusChangedEvent;
import org.openl.studio.projects.service.project.status.ProjectStatusMapper;

/**
 * Listens for {@link ProjectStatusChangedEvent}s published by
 * {@code org.openl.rules.ui.ProjectModel} and pushes the full
 * {@link org.openl.studio.projects.model.project.status.ProjectStatusViewModel} to the
 * {@code /topic/projects/{projectId}[/branches/{branch}]/status} WebSocket destination
 * of the originating user.
 *
 * @author Vladyslav Pikus
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ProjectStatusWebSocketPublisher {

    private final ProjectStatusMapper projectStatusMapper;
    private final ProjectSocketNotificationService notificationService;

    @EventListener
    public void onProjectStatusChanged(ProjectStatusChangedEvent event) {
        if (event.getUserName() == null) {
            // No destination user — nothing to publish.
            return;
        }
        try {
            var project = event.getProject();
            // While a compilation holds the model, only its progress can be read; the rest follows the
            // event raised once it lets go.
            var status = event.isProgressOnly()
                    ? projectStatusMapper.mapProgress(project, event.getProjectModel())
                    : projectStatusMapper.map(project, event.getProjectModel());
            if (!event.getProjectModel().isOpen(project)) {
                // Another project was opened meanwhile: the status may tell of that one.
                return;
            }
            var projectId = project.getProjectId();
            notificationService.notifyProjectStatus(event.getUserName(), projectId, project.getBranch(), status);
            // The same status also rides the user's workspace-wide stream, so the projects list holds
            // one subscription for all its rows.
            notificationService.notifyWorkspaceProjectStatus(event.getUserName(), status);
        } catch (RuntimeException e) {
            log.warn("Failed to publish project status update", e);
        }
    }
}
