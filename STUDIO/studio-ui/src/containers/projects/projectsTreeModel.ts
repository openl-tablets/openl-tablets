import { plainText, storedSetting } from '../../utils/localStore'
import { type ReactNode } from 'react'
import { errorMessage } from '../../utils/errorMessage'
import { projectSignature } from '../../services/projectIndex'
import type { Project } from '../../types/projects'
import { readProject, readProjectFiles } from '../../services/keptReads'
import { mavenArtifactOf } from '../../services/projectId'
import { LOCAL_LOAD_API_OPTIONS } from '../../services/apiCall'
import { ProjectStatus } from '../../constants/project'
import { buildFileChangeMap } from './fileChanges'
import { type FileNode } from './fileNodes'
import { structureOf, type ProjectStructure } from './projectStructure'
import { type GroupNode } from './projectGrouping'
import { selectProjects, type ListingQuery } from './projectListing'
import type { ProjectFileChangeType } from '../../services/projectStatus'

const SELECTED_STORAGE_KEY = 'openl.projects.tree.selected'

/**
 * The key of a file or folder row: what it is, the project it belongs to, and the path inside it. The id of a project
 * of the workspace holds no colon; the id of a downloaded one holds its coordinates,
 * `maven:groupId:artifactId:version`.
 */
export const fileKey = (projectId: string, path: string, isFile: boolean): string =>
    `${isFile ? 'file' : 'folder'}:${projectId}:${path}`

/** The project and path a file or folder row stands for, or null when the key is not one of theirs. */
export const fileKeyParts = (key: string): { projectId: string, path: string } | null => {
    const kind = ['file:', 'folder:'].find(prefix => key.startsWith(prefix))
    if (kind === undefined) {
        return null
    }
    const rest = key.slice(kind.length)
    const parts = rest.split(':')
    // The id of a downloaded project spans four parts
    const idParts = mavenArtifactOf(rest) === undefined ? 1 : 4
    if (parts.length <= idParts) {
        return null
    }
    return { projectId: parts.slice(0, idParts).join(':'), path: parts.slice(idParts).join(':') }
}

/** The files of one project, as the tree reads them when its row is opened. */
export interface ProjectContents {
    /**
     * The project as it was when its files were read — its state, branch, revision and last change: another one makes
     * them stale.
     */
    signature: string
    /** The paths of the files of the project. */
    paths: string[]
    /**
     * The same files without the hidden ones, such as `rules.xml`, which the tree shows only while **Show All
     * Files** is on; absent when the project has no hidden file.
     */
    withoutHidden?: ProjectContents
    /** The files changed and not saved yet, by path: read for a project being edited only. */
    changes?: ReadonlyMap<string, ProjectFileChangeType>
    /** The size of a file in bytes, by its path. */
    sizes: Record<string, number>
    /** The folders that play a part in the project, as its `rules.xml` declares them. */
    structure: ProjectStructure
    error?: string
}

// No node picked is the default, kept as no key at all.
export const selectedNode = storedSetting(SELECTED_STORAGE_KEY, '', plainText)

/** The rows of the files of a project, kept with what they were built from: another of any makes them stale. */
export interface FileRows {
    found: string[] | undefined
    folders: string[]
    changes: ReadonlyMap<string, ProjectFileChangeType> | undefined
    look: object
    rows: TreeNodeData[]
}

/**
 * Reads the files of a project, the folders its `rules.xml` gives a part to and, for a project being edited, its
 * changes.
 *
 * <p>The changes the screen already knows — those of the project it shows — are taken as they are rather than read
 * again. A `rules.xml` that cannot be read leaves the folders of the engine's defaults.
 *
 * <p>The reads are the ones the page of the project makes, so the two share a request made at the same moment, and a
 * row opened for the first time takes what the page has just read. With {@code fresh} the server is asked anyway: the
 * files are read again after a change.
 */
export const readContents = async (
    project: Project,
    knownChanges: ReadonlyMap<string, ProjectFileChangeType> | undefined,
    fresh: boolean
): Promise<ProjectContents> => {
    // Only a project being edited has changes to mark; they come with its status.
    const readsChanges = project.status === ProjectStatus.Editing && !knownChanges
    const [files, detail] = await Promise.all([
        readProjectFiles(project.id, { fresh }).then(
            read => read.filter(node => node.type === 'file'),
            (e: unknown) => errorMessage(e)
        ),
        readProject(
            project.id,
            readsChanges ? ['status', 'descriptor'] : ['descriptor'],
            LOCAL_LOAD_API_OPTIONS,
            { fresh }
        ).catch(() => undefined),
    ])
    const structure = structureOf(detail?.descriptor)
    if (typeof files === 'string') {
        return { signature: projectSignature(project), paths: [], sizes: {}, structure, error: files }
    }
    const changes = readsChanges
        ? detail && buildFileChangeMap(detail.compileStatus?.pendingChanges?.files ?? [], detail.path, detail.name)
        : knownChanges
    const read: ProjectContents = {
        signature: projectSignature(project),
        structure,
        ...(changes ? { changes } : {}),
        paths: files.map(file => file.path),
        sizes: Object.fromEntries(files.flatMap(file => (file.size === undefined ? [] : [[file.path, file.size]]))),
    }
    const shown = files.filter(file => !file.hidden)
    return shown.length === files.length
        ? read
        : { ...read, withoutHidden: { ...read, paths: shown.map(file => file.path) } }
}

/**
 * The files of the projects as the tree shows them: the hidden ones only while **Show All Files** is on.
 *
 * <p>A project keeps the same files from one call to the next, so the rows built on them are kept too.
 */
export const shownContents = (
    contents: Record<string, ProjectContents>,
    showHidden: boolean
): Record<string, ProjectContents> => (showHidden
    ? contents
    : Object.fromEntries(Object.entries(contents).map(([projectId, read]) => [projectId, read.withoutHidden ?? read])))

/** The states of a project kept in the workspace, whose files can change while the state stays the same. */
export const WORKSPACE_STATUSES: ReadonlySet<ProjectStatus> = new Set([
    ProjectStatus.Local,
    ProjectStatus.Opened,
    ProjectStatus.Editing,
])

/** One empty list for a project without empty folders, so the memos built on it hold. */
export const NO_FOLDERS: string[] = []

/**
 * How a file or a folder is marked: a file added, modified or deleted and not saved yet, a folder deleted with all its
 * files, or a folder holding such a file.
 */
export type FileMark = 'added' | 'modified' | 'deleted' | 'folder'

/**
 * The files and empty folders whose path holds the searched text, by the project they belong to. Only the projects
 * whose files have been read are searched; none is without a text.
 */
export const findFiles = (
    contents: Record<string, ProjectContents>,
    search: string,
    foldersOf: (projectId: string) => string[]
): Map<string, string[]> => {
    const needle = search.trim().toLowerCase()
    const found = new Map<string, string[]>()
    if (!needle) {
        return found
    }
    for (const [projectId, read] of Object.entries(contents)) {
        const paths = [...read.paths, ...foldersOf(projectId)].filter(path => path.toLowerCase().includes(needle))
        if (paths.length > 0) {
            found.set(projectId, paths)
        }
    }
    return found
}

/** Whether two lists of paths hold the same paths in the same order; no list is the same as no list only. */
export const samePaths = (left: string[] | undefined, right: string[] | undefined): boolean =>
    left === right || (right !== undefined && left?.length === right.length
        && left.every((path, index) => path === right[index]))

/** The ids of the projects among the nodes, at any depth. */
export const projectIdsOf = (nodes: GroupNode[]): string[] =>
    nodes.flatMap(node => (node.project ? [node.project.id] : projectIdsOf(node.children)))

/** The open rows with the keys added; the same list when they are all open already, so nothing is drawn again. */
export const openAlso = (open: string[], keys: string[]): string[] => {
    const added = keys.filter(key => !open.includes(key))
    return added.length === 0 ? open : [...open, ...new Set(added)]
}

/** Whether the tree lists a file or folder: it lists every one, or only those a search found and the folders holding them. */
export const listsPath = (found: string[] | undefined, path: string): boolean =>
    found === undefined || found.some(candidate => candidate === path || candidate.startsWith(`${path}/`))

/** The folders above a path, outermost first: `a/b/c.txt` lies in `a` and `a/b`. */
export const foldersAbove = (path: string): string[] => {
    const segments = path.split('/')
    return segments.slice(0, -1).map((_, index) => segments.slice(0, index + 1).join('/'))
}

/** The rows a search opens to show the files it found: the projects holding them and the folders on the way. */
export const foundKeys = (nodes: GroupNode[], found: Map<string, string[]>): string[] => nodes.flatMap(node => {
    if (!node.project) {
        return foundKeys(node.children, found)
    }
    const projectId = node.project.id
    const paths = found.get(projectId)
    return paths
        ? [node.key, ...paths.flatMap(foldersAbove).map(folder => fileKey(projectId, folder, false))]
        : []
})

/** What tells the changed files and folders of a project apart. */
export interface ProjectMarks {
    /** The files changed and not saved yet, by path; none for a project that is not being edited. */
    changes: ReadonlyMap<string, ProjectFileChangeType> | undefined
    /** The folders holding a file that is there, or added in the browser; any other was deleted with its files. */
    live: Set<string>
    /** The folders whose files are all added and not saved yet: new folders. */
    added: Set<string>
    /** The folders holding a changed file, at any depth. */
    changed: Set<string>
}

/**
 * The marks of the files and folders of a project, from the paths of its files, the empty folders added in the
 * browser and the changes not saved yet. An empty folder added in the browser is not saved until a file lands in it,
 * so it is no added folder yet.
 */
export const marksOf = (
    paths: string[],
    emptyFolders: string[],
    changes: ReadonlyMap<string, ProjectFileChangeType> | undefined
): ProjectMarks => {
    const live = new Set([...paths, ...emptyFolders.map(folder => `${folder}/`)].flatMap(foldersAbove))
    // A folder that holds, or held, a file older than the changes was there before them: a file renamed in it is
    // deleted there and added again.
    const older = new Set([...paths, ...changes?.keys() ?? []]
        .filter(path => changes?.get(path) !== 'added')
        .flatMap(foldersAbove))
    const added = new Set(changes ? paths.flatMap(foldersAbove).filter(folder => !older.has(folder)) : [])
    const changed = new Set([...changes?.keys() ?? []].flatMap(foldersAbove))
    return { changes, live, added, changed }
}

/**
 * What tells a changed file or a folder holding one: a dot on its icon, the colour of the change on its name and a hint
 * of what changed.
 */
export const changeOf = (file: FileNode, marks: ProjectMarks): FileMark | null => {
    if (!file.isFile) {
        if (!marks.live.has(file.path)) {
            return 'deleted'
        }
        if (marks.added.has(file.path)) {
            return 'added'
        }
        return marks.changed.has(file.path) ? 'folder' : null
    }
    return marks.changes?.get(file.path) ?? null
}

/**
 * The projects the tree shows: those the filters select, as the list shows them, and the project the screen is
 * showing whatever the filters say — it is where the reader is. The order of the projects is kept.
 */
export const treeProjects = (projects: Project[], filters: ListingQuery, currentProjectId: string | undefined): Project[] => {
    const selected = new Set(selectProjects(projects, filters))
    return projects.filter(project => selected.has(project) || project.id === currentProjectId)
}

export interface TreeNodeData {
    key: string
    title: ReactNode
    icon: ReactNode
    isLeaf?: boolean
    selectable?: boolean
    children?: TreeNodeData[]
}
