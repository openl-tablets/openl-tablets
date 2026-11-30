/**
 * Links to the Compare window of OpenL Studio. The user opens a link under their own sign-in and sees the comparison
 * there, so the differences of large files never enter the conversation. A link names what to compare, as the window
 * starts the comparison itself, and carries no credential.
 */

import type { OpenLClient } from './client.js'
import { buildUrl } from './http.js'

/** Two versions of a project, or of one of its files, as the Compare window takes them. */
export interface ComparedVersions {
    projectId: string
    /** The earlier revision; without it, only a file of `path` the later revision added is shown. */
    base?: string
    /** The later revision; omitted for the working copy. */
    revision?: string
    /** The branch the revisions are read on; omitted for the one of the project. */
    branch?: string
    /** A file of the project to compare at once; omitted to list the files that differ. */
    path?: string
    /** Whether the earlier revision is the user's own version, as the version a merge goes into. */
    yoursEarlier?: boolean
    /** What the later version did to the file of `path` when one version does not hold it. */
    change?: 'added' | 'deleted'
}

/**
 * The address of the Compare window showing two versions: the files that differ, or the one file `path` names. A file
 * of a revision without an earlier one is named by that revision alone. Nothing is answered without an earlier
 * revision or such a file, as the window has no list to show then.
 */
export function compareLink(client: OpenLClient, versions: ComparedVersions): string | undefined {
    const { projectId, base, revision, branch, path, yoursEarlier, change } = versions
    if (!base && !(path && revision)) {
        return undefined
    }
    return buildUrl({
        baseURL: client.publicUrl,
        url: 'compare',
        params: {
            projectId,
            branch: branch || undefined,
            base,
            // The window reads a file without an earlier revision by its later one alone
            [base ? 'revision' : 'after']: revision,
            file: path,
            // The window reads a side without the file as an empty one only when it is told which side that is
            change: path ? change : undefined,
            yours: yoursEarlier ? 'earlier' : undefined,
        },
    })
}

/** The line of an answer that hands the user a link to the Compare window. */
export function compareLine(link: string | undefined): string[] {
    return link ? [`Compare in OpenL Studio: ${link}`] : []
}
