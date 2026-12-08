import type React from 'react'
import { useEventProject, type EventProjectDetail } from 'hooks'
import type { Project } from 'types/projects'

/** What a launcher is given: what the page sent, the project it is about and what closes the launcher. */
export interface LaunchProps<D> {
    detail: D
    project: Project
    onClose: () => void
}

/**
 * Makes the host of a launcher: it stands in the layout, and shows the launcher when a page asks for it.
 *
 * <p>The page sends the id of the project, which is read here. A launcher asked for another project or another table
 * starts anew, with nothing of the one before it.
 *
 * @param Launch the launcher shown
 * @param eventName the event a page asks for the launcher with
 * @param failureKey the translation key of what is said when the project cannot be read
 */
export const launchHost = <D extends EventProjectDetail & { tableId?: string }>(
    Launch: React.FC<LaunchProps<D>>,
    eventName: string,
    failureKey: string
): React.FC => {
    const LaunchHost: React.FC = () => {
        const { detail, project, close } = useEventProject<D>(eventName, failureKey)
        return detail && project
            ? <Launch key={`${project.id} ${detail.tableId ?? 'all'}`} detail={detail} onClose={close} project={project} />
            : null
    }
    return LaunchHost
}
