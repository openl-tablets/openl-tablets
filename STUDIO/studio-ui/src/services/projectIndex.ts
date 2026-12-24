import { getProjects } from './repositories'
import { queryClient, READ_TRUST_MS } from './queryClient'
import { ProjectStatus } from '../constants/project'
import type { Project, ProjectIndexHealth } from '../types/projects'
import type { RepositoryInfo } from '../types/repositories'
import type { ProjectStatusUpdate } from './projectStatus'

/**
 * Every project the user may see, read in one request.
 *
 * The projects screen and the grouped tree both work from this one snapshot: filtering, sorting and
 * paging happen in the browser, so a facet click or a page step costs nothing and the server is asked
 * once instead of on every interaction. The facet counts are not asked for at all — they are counted
 * from the snapshot, which is the expensive part of the list response.
 */
interface ProjectIndex {
    projects: Project[]
    /** The compile state of the projects the workspace has a live one for. */
    statuses: ProjectStatusUpdate[]
    /** Cross-branch index health keyed by readable design-repository id. */
    projectIndexHealth: Record<string, ProjectIndexHealth>
}

/** A snapshot, with the number of the last change to the workspace it shows. */
interface KeptIndex extends ProjectIndex {
    shows: number
}

const PROJECT_INDEX_KEY = ['projectIndex']

/** How many changes to the workspace were told of: a snapshot that shows fewer is out of date. */
let changes = 0

/**
 * Reads the workspace, and reads it once more when a change landed while the read was on the wire — so the answer
 * every caller shares shows that change, without a request per change piling up behind a slow read.
 *
 * A follow-up that fails does not take a good snapshot down with it: the callers get what the first read brought, and
 * it shows no change since, so the next read tries again.
 *
 * It reads once more only once. A change that lands during the follow-up too is not waited out, or a busy workspace
 * would keep the callers waiting for as long as changes land: they get what the follow-up brought, which shows no
 * change since either.
 */
const readIndex = async (again = true): Promise<KeptIndex> => {
    const shows = changes
    const page = await getProjects(
        // Deleted projects come along so the status facet can show them without another read. The
        // compile states come along too: the server reads them from its compilation registry without
        // compiling anything, and only a project that is open has one.
        { unpaged: true, sort: 'name', includes: ['deleted', 'status'] },
        { throwError: true, suppressErrorPages: true }
    )
    const index = {
        projects: page.content.map(project => withRepository(project, page.repositories)),
        // Each project carries its own status, which names no project: the project's id keys it
        statuses: page.content.flatMap(project => (project.compileStatus
            ? [{ ...project.compileStatus, projectId: project.id }]
            : [])),
        projectIndexHealth: page.projectIndexHealth ?? {},
        shows,
    }
    return shows === changes || !again ? index : readIndex(false).catch(() => index)
}

/**
 * The project with the repository it is stored in, which the page tells once for all of its projects. A local project
 * is stored in none, even when it names the id of a repository.
 */
const withRepository = (project: Project, repositories: Record<string, RepositoryInfo> | undefined): Project => {
    const repositoryInfo = project.status === ProjectStatus.Local ? undefined : repositories?.[project.repository]
    return repositoryInfo ? { ...project, repositoryInfo } : project
}

/**
 * Reads the projects, once. Every caller after the first shares the same answer, so opening the tree
 * after the list, or coming back to the list, costs nothing. A snapshot older than its trust window, or one a change
 * overtook, is read again instead of served; a read already on the wire is never dropped for age, since waiting for it
 * beats racing it with a second one.
 *
 * The read never blocks a screen: callers render what they have and fill in when it arrives. A failed read is not
 * remembered as the answer: the next caller asks again.
 */
export const getProjectIndex = (): Promise<ProjectIndex> =>
    queryClient.query({
        queryKey: PROJECT_INDEX_KEY,
        queryFn: () => readIndex(),
        staleTime: () => (isProjectIndexStale() ? 0 : READ_TRUST_MS),
    })

/** Drops the snapshot, so the next read sees the workspace as it is now. */
export const invalidateProjectIndex = (): void => {
    changes++
}

/**
 * What makes a project visibly different on the screens — enough to tell a background refresh that
 * changed something from one that merely echoed the user's own action.
 */
export const projectSignature = (project: Project | null): string =>
    project === null
        ? ''
        : JSON.stringify([
            project.id,
            project.revision,
            project.status,
            project.branch,
            project.modifiedAt,
        ])

/**
 * The snapshot as it stands, when one was read and is still trusted; nothing while it is being read. A screen the
 * reader comes back to starts from it, so it paints what it showed rather than a skeleton.
 */
export const peekProjectIndex = (): ProjectIndex | undefined =>
    isProjectIndexStale() ? undefined : queryClient.getQueryData<KeptIndex>(PROJECT_INDEX_KEY)

/**
 * True when there is no snapshot, or the one there is has outlived its trust window or a change. A screen the user
 * comes back to checks this and re-reads quietly instead of trusting what a sleeping tab kept.
 */
export const isProjectIndexStale = (): boolean => {
    const state = queryClient.getQueryState<KeptIndex>(PROJECT_INDEX_KEY)
    return state?.data?.shows !== changes || Date.now() - state.dataUpdatedAt > READ_TRUST_MS
}
