import { queryOptions, type QueryKey } from '@tanstack/react-query'
import { LOCAL_LOAD_API_OPTIONS, WORKSPACE_CHANGED_EVENT, type ApiCallOptions } from './apiCall'
import { getFileContent } from './files'
import { getMavenProjects, type MavenProjectSummary } from './mavenDependencies'
import {
    getModuleTables,
    getRawTable,
    getTableDetails,
    getTableTests,
    listModules,
    TABLE_PAGE_ROWS,
    type ModuleInfo,
    type TableDetails,
    type TableTest,
} from './modules'
import { getProjectMigration, type ProjectMigration } from './migration'
import { invalidateProjectIndex } from './projectIndex'
import { queryClient, READ_TRUST_MS } from './queryClient'
import { isCompiled, type ProjectStatusDetailedMessage } from './projectStatus'
import {
    getDesignRepositories,
    getProject,
    getProjectFiles,
    getTagTypes,
    type ProjectInclude,
    type TagType,
} from './repositories'
import type { FsNode } from '../types/files'
import type { Project } from '../types/projects'
import type { ModuleTable, RawTableView } from '../types/tables'
import type { Repository } from '../types/repositories'

/**
 * The reads kept for the next screen.
 *
 * Moving between the page of a project and its editor mounts the screens anew, and each asked the server again for
 * what the other had just read: the project, the repositories, the tag types, the files of the project. A read kept
 * in the {@link queryClient} answers them instead, and the screen opens on it at once rather than on a skeleton.
 *
 * Only the first read of a screen takes a kept one: whatever the screen reads again — after an action, a switch of
 * the branch or a ping — it asks the server for, with {@code fresh}. A kept read is trusted for {@link READ_TRUST_MS},
 * and any change to the workspace drops every one of them: one made in this tab, and one the server tells of, which
 * the layout of the application listens to.
 */

/** A read of a project, with the parts it holds. */
interface KeptProject {
    project: Project
    includes: readonly ProjectInclude[]
    /** Which read of a project it was: a later read has a greater number. */
    read: number
}

/** How many reads of a project were made: a later read has a greater number. */
let projectReads = 0

/** How many changes to the workspace were told of: a read that a change overtook on its way is out of date. */
let changes = 0

const trusted = (takenAt: number): boolean => Date.now() - takenAt <= READ_TRUST_MS

/** Reads, and reads once more when a change to the workspace overtook the read on its way. */
const readThroughChanges = async <T>(read: () => Promise<T>): Promise<T> => {
    const before = changes
    const value = await read()
    return before === changes ? value : readThroughChanges(read)
}

/**
 * A read kept for the next screen.
 *
 * Callers asking for the same thing share one request, also while it is on its way: a change to the workspace that
 * overtakes it makes it read once more, so every caller gets the workspace as it is after the change. A read that
 * fails is not kept, so the next caller asks again.
 */
const keptQuery = <T>(queryKey: QueryKey, read: () => Promise<T>) =>
    queryOptions({ queryKey, queryFn: () => readThroughChanges(read) })

/**
 * Answers from the read kept for the query, or reads and keeps it. With {@code fresh} the server is asked anyway,
 * unless a read is on its way already, and its answer is kept in turn.
 */
const keptRead = <T>(query: ReturnType<typeof keptQuery<T>>, fresh = false): Promise<T> =>
    queryClient.query({ ...query, staleTime: fresh ? 0 : READ_TRUST_MS })

/** What the read kept under the key answered, with when it was read, when it did and is still trusted. */
const keptState = <T>(queryKey: QueryKey): { value: T, takenAt: number } | undefined => {
    const state = queryClient.getQueryState<T>(queryKey)
    return state?.data !== undefined && !state.isInvalidated && trusted(state.dataUpdatedAt)
        ? { value: state.data, takenAt: state.dataUpdatedAt }
        : undefined
}

/** What the read kept under the key answered, when it did and is still trusted. */
const keptValue = <T>(queryKey: QueryKey): T | undefined => keptState<T>(queryKey)?.value

const projectKey = (projectId: string) => ['project', projectId]

/**
 * Whether a kept read of a project answers a read asking for these parts. It must hold all of them, and its
 * compilation must have ended: a status read while a compilation ran is out of date as soon as it ends.
 */
const answers = (read: KeptProject, includes: readonly ProjectInclude[]): boolean =>
    includes.every(include => read.includes.includes(include))
    && (read.project.compileStatus === undefined || isCompiled(read.project.compileStatus.compileState))

/**
 * Reads a project for a screen of it, or answers from the read the previous screen of the same project made. A read
 * that holds more than asked for answers too: the page reads the project with its descriptor, which also answers the
 * editor's read of its status.
 */
export const readProject = async (
    projectId: string,
    includes: readonly ProjectInclude[],
    apiOptions: ApiCallOptions,
    { fresh = false }: { fresh?: boolean } = {}
): Promise<Project> => {
    const known = keptProjectRead(projectId, includes)
    if (!fresh && known !== undefined) {
        return known.project
    }
    const read = ++projectReads
    const before = changes
    const takenAt = Date.now()
    const project = await getProject(projectId, { includes }, apiOptions)
    // A read made before a change to the workspace, or before a later read of the project, answers its caller but is
    // not kept: it would bring back what the change or the later read replaced.
    const latest = queryClient.getQueryData<KeptProject>(projectKey(projectId))
    if (before === changes && (latest === undefined || read > latest.read)) {
        const kept: KeptProject = { project, includes, read }
        queryClient.setQueryData(projectKey(projectId), kept, { updatedAt: takenAt })
    }
    return project
}

/**
 * The project as the previous screen of it read it, with when it was read, when that read answers one asking for these
 * parts; nothing otherwise. A screen starts from it, so it opens on the project rather than on a skeleton.
 */
export const keptProjectRead = (
    projectId: string,
    includes: readonly ProjectInclude[]
): { project: Project, takenAt: number } | undefined => {
    const known = keptState<KeptProject>(projectKey(projectId))
    return known !== undefined && answers(known.value, includes)
        ? { project: known.value.project, takenAt: known.takenAt }
        : undefined
}

/** The project as the previous screen of it read it, when that read answers one asking for these parts. */
export const keptProject = (projectId: string, includes: readonly ProjectInclude[]): Project | undefined =>
    keptProjectRead(projectId, includes)?.project

/** The design repositories as they were last read, when that read is still trusted. */
export const keptDesignRepositories = (): Repository[] | undefined => keptValue(['repositories'])

/** The design repositories the user may see. */
export const readDesignRepositories = ({ fresh = false } = {}): Promise<Repository[]> =>
    keptRead(keptQuery(['repositories'], () => getDesignRepositories(LOCAL_LOAD_API_OPTIONS)), fresh)

/** The configured tag types. */
export const tagTypesQuery = keptQuery<TagType[]>(['tagTypes'], () => getTagTypes())

/** The configured tag types, read for a screen that does not show them through {@link tagTypesQuery}. */
export const readTagTypes = ({ fresh = false } = {}): Promise<TagType[]> => keptRead(tagTypesQuery, fresh)

/** The projects of the Maven repository the workspace depends on. */
export const readMavenProjects = ({ fresh = false } = {}): Promise<MavenProjectSummary[]> =>
    keptRead(keptQuery(['maven'], getMavenProjects), fresh)

/** Every file and folder of a project. */
export const readProjectFiles = (projectId: string, { fresh = false } = {}): Promise<FsNode[]> =>
    keptRead(keptQuery(['files', projectId], () => getProjectFiles(projectId)), fresh)

/** The text of a file of a project. */
export const readFileText = (projectId: string, path: string, { fresh = false } = {}): Promise<string> =>
    keptRead(keptQuery(['file', projectId, path], () => getFileContent(projectId, path)), fresh)

/** The modules of a project, on the branch it stands on. */
export const readModules = (projectId: string, branch: string | null, { fresh = false } = {}): Promise<ModuleInfo[]> =>
    keptRead(keptQuery(['modules', projectId, branch], () => listModules(projectId)), fresh)

/** The tables of a module, of a branch, with or without the utility tables. */
const moduleTablesQuery = (projectId: string, branch: string | null, moduleName: string, includeOther: boolean) =>
    keptQuery(
        ['tables', projectId, branch, moduleName, includeOther],
        () => getModuleTables(projectId, moduleName, { includeOther })
    )

/**
 * Reads the tables of a module, and keeps them for the next time the editor opens it. The editor asks the server every
 * time it reads them, since they follow the compilation of the module; it opens on the kept ones.
 */
export const readModuleTables = (
    projectId: string,
    branch: string | null,
    moduleName: string,
    includeOther: boolean
): Promise<ModuleTable[]> => keptRead(moduleTablesQuery(projectId, branch, moduleName, includeOther), true)

/** The tables of a module as the editor last read them, when that read is still trusted. */
export const keptModuleTables = (
    projectId: string,
    branch: string | null,
    moduleName: string,
    includeOther: boolean
): ModuleTable[] | undefined => keptValue(moduleTablesQuery(projectId, branch, moduleName, includeOther).queryKey)

/** The first window of a table as the editor draws it: its rows, what they hold, and what it offers to run. */
const tableWindowQuery = (projectId: string, tableId: string, moduleName: string) =>
    keptQuery(['table', projectId, tableId, moduleName], () => getRawTable(projectId, tableId, {
        module: moduleName,
        maxRows: TABLE_PAGE_ROWS,
        metaInfo: true,
        runState: true,
    }))

/** The first window of a table, read for a screen of it. */
export const readTableWindow = (
    projectId: string,
    tableId: string,
    moduleName: string,
    { fresh = false } = {}
): Promise<RawTableView> => keptRead(tableWindowQuery(projectId, tableId, moduleName), fresh)

/** The first window of a table as the editor last read it, when that read is still trusted. */
export const keptTableWindow = (projectId: string, tableId: string, moduleName: string): RawTableView | undefined =>
    keptValue(tableWindowQuery(projectId, tableId, moduleName).queryKey)

/**
 * Gives the first window of a table kept for the next screen the messages read of the table since: a screen that reads
 * them again once a compilation ends keeps them for the next time the table is opened. A table not kept already is not
 * kept for it, and the window keeps when it was read.
 */
export const keepTableMessages = (
    projectId: string,
    tableId: string,
    moduleName: string,
    messages: ProjectStatusDetailedMessage[]
): void => {
    const { queryKey } = tableWindowQuery(projectId, tableId, moduleName)
    const known = queryClient.getQueryState(queryKey)
    if (known?.data?.id === tableId) {
        queryClient.setQueryData(queryKey, { ...known.data, messages }, { updatedAt: known.dataUpdatedAt })
    }
}

/** The details of a table: its kind, its properties and where they come from. */
const tableDetailsQuery = (projectId: string, tableId: string, moduleName: string) =>
    keptQuery(['details', projectId, tableId, moduleName], () => getTableDetails(projectId, tableId, moduleName))

/** The details of a table, read for a screen of it. */
export const readTableDetails = (
    projectId: string,
    tableId: string,
    moduleName: string,
    { fresh = false } = {}
): Promise<TableDetails> => keptRead(tableDetailsQuery(projectId, tableId, moduleName), fresh)

/** The details of a table as the editor last read them, when that read is still trusted. */
export const keptTableDetails = (projectId: string, tableId: string, moduleName: string): TableDetails | undefined =>
    keptValue(tableDetailsQuery(projectId, tableId, moduleName).queryKey)

/**
 * The tests that cover a table, as known before the project compiled through, or after: a test may be written in
 * another module, so they are known once the project compiled.
 */
const tableTestsQuery = (projectId: string, tableId: string, moduleName: string, compiled: boolean) =>
    keptQuery(['tests', projectId, tableId, moduleName, compiled], () => getTableTests(projectId, tableId, moduleName))

/** The tests that cover a table, read for a screen of it. */
export const readTableTests = (
    projectId: string,
    tableId: string,
    moduleName: string,
    compiled: boolean,
    { fresh = false } = {}
): Promise<TableTest[]> => keptRead(tableTestsQuery(projectId, tableId, moduleName, compiled), fresh)

/** The tests that cover a table as the editor last read them, when that read is still trusted. */
export const keptTableTests = (
    projectId: string,
    tableId: string,
    moduleName: string,
    compiled: boolean
): TableTest[] | undefined => keptValue(tableTestsQuery(projectId, tableId, moduleName, compiled).queryKey)

/** What a migration would do for a project. */
export const readProjectMigration = (projectId: string, { fresh = false } = {}): Promise<ProjectMigration> =>
    keptRead(keptQuery(['migration', projectId], () => getProjectMigration(projectId)), fresh)

/**
 * Drops the list of the projects and every kept read, so the next screen reads what it shows as it is now: a change
 * was made in this tab, or the server told of one made elsewhere, in another session or by another user, whichever
 * screen is open.
 */
export const forgetWorkspaceReads = (): void => {
    invalidateProjectIndex()
    changes++
    // What no screen shows is forgotten, so the next screen does not show it before it is read again. What a screen
    // shows stays until the screen reads it again, and a read on its way reads once more.
    queryClient.removeQueries({ predicate: query => query.getObserversCount() === 0, fetchStatus: 'idle' })
    void queryClient.invalidateQueries({ refetchType: 'none' })
}

// Whatever the user changed in this tab, the reads kept before no longer describe the workspace.
window.addEventListener(WORKSPACE_CHANGED_EVENT, forgetWorkspaceReads)
