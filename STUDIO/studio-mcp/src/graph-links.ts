/**
 * Links to the dependency graphs of OpenL Studio. The user opens a link under their own sign-in and sees the graph of
 * their own copy of the project. A link carries no credential.
 */

import { type OpenLClient, projectPath } from './client.js'
import { buildUrl } from './http.js'

/** The address of the module graph of a project, at a module when one is named. */
export function moduleGraphLink(
    client: OpenLClient,
    { projectId, level, module }: { projectId: string, level?: 'modules' | 'projects', module?: string }
): string {
    return buildUrl({
        baseURL: client.publicUrl,
        url: `${projectPath(projectId)}/graph`,
        params: { level, module },
    })
}
