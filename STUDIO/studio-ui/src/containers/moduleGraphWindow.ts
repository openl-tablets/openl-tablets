import CONFIG from '../services/config'
import { RESIZABLE_WINDOW_FEATURES } from '../services/windowFeatures'

/**
 * Opens the dependency graph of a project in a window of its own, which the next graph takes too.
 *
 * @param projectId  the project
 * @param moduleName the module the graph opens at, or nothing for the graph of the projects alone
 */
export const openModuleGraphWindow = (projectId: string, moduleName?: string): void => {
    const query = new URLSearchParams(moduleName === undefined ? { level: 'projects' } : { module: moduleName })
    window.open(`${CONFIG.CONTEXT}/projects/${encodeURIComponent(projectId)}/graph?${query}`, 'graph_win', RESIZABLE_WINDOW_FEATURES)?.focus()
}
