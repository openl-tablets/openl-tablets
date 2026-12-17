import { isWorkbookPath } from 'utils/workbooks'
import {
    dropComparison,
    getConflictFileText,
    getConflictFileVersions,
    startConflictComparison,
    startConflictVersionsComparison,
    startLocalHistoryComparison,
    startProjectComparison,
} from 'services/compare'
import { fileExistsAt, getFileText } from 'services/files'
import type { ConflictFileStatus, ConflictFileVersions, ConflictSide, ProjectFileSide } from 'services/compare'
import { THEIRS_FIRST_PANES, VERSION_PANES, type ConflictPane } from './ComparisonPanes'

/**
 * What the comparison of a conflicted file shows: the three versions side by side, what your branch changed since the
 * base, what their branch changed, or your version against theirs.
 */
export type ConflictView = 'all' | 'yours' | 'theirs' | 'versions'

/** How a view of a conflicted file is offered, and how it compares its versions. */
interface ConflictViewDefinition {
    label: string
    /** The versions it compares, the one it starts from first; the three of them in the view of all versions. */
    compared: [ConflictSide, ConflictSide] | [ConflictSide, ConflictSide, ConflictSide]
    /** Whether the version it compares second is shown on the left. */
    secondOnLeft: boolean
}

/**
 * How each view of a conflicted file compares its versions, in the order offered. The versions stand as merge tools
 * lay them out, your version on the left, theirs on the right and the base between them: what your branch changed
 * shows your version left of the base, though the comparison starts from the base.
 */
export const CONFLICT_VIEWS: Record<ConflictView, ConflictViewDefinition> = {
    all: { label: 'view_all_versions', compared: ['base', 'ours', 'theirs'], secondOnLeft: false },
    yours: { label: 'view_your_changes', compared: ['base', 'ours'], secondOnLeft: true },
    theirs: { label: 'view_their_changes', compared: ['base', 'theirs'], secondOnLeft: false },
    versions: { label: 'view_versions', compared: ['ours', 'theirs'], secondOnLeft: false },
}

/** The views of a conflicted file, in the order offered. */
export const VIEWS = Object.keys(CONFLICT_VIEWS) as ConflictView[]

/** How each version of a conflicted file is named. */
const VERSION_TITLES: Record<ConflictSide, string> = {
    base: 'base_version',
    ours: 'your_version',
    theirs: 'their_version',
}

/** The keys of the names of the two versions a comparison shows, the first and the second. */
interface TitleKeys {
    first: string
    second: string
}

/** A file at the revision the working copy was taken from against the working copy, as the Save dialog names it. */
const SAVE_TITLES: TitleKeys = { first: 'saved_revision', second: 'your_changes' }

/** A file at a revision against the same file at a later one, such as before and after a merge. */
const REVISION_TITLES: TitleKeys = { first: 'earlier_revision', second: 'later_revision' }

/** A file of the common revision against the same file of a later revision of another history. */
const COMMON_REVISION_TITLES: TitleKeys = { first: 'common_revision', second: 'later_revision' }

/** A file of the common revision against the same file of the working copy. */
const COMMON_WORKSPACE_TITLES: TitleKeys = { first: 'common_revision', second: 'user_workspace' }

/** A file of the revision picked against the same file of the working copy. */
const WORKSPACE_TITLES: TitleKeys = { first: 'selected_revision', second: 'user_workspace' }

/** What is known of a conflicted file whose versions cannot be read: the merge compared their two versions. */
const UNKNOWN_VERSIONS: ConflictFileVersions = { base: false, ours: true, theirs: true }

/**
 * The views of a conflicted file whose versions all hold it. The three versions side by side are offered for a
 * workbook only: a text is read line by line, two versions at a time.
 */
export const viewsOf = (versions: ConflictFileVersions, workbook: boolean): ConflictView[] =>
    VIEWS.filter(view => (view !== 'all' || workbook) && CONFLICT_VIEWS[view].compared.every(side => versions[side]))

/**
 * The view a conflicted file opens on: the three versions side by side, as the merge sees them, when they are
 * offered; else what their branch changed, which the merge brings in.
 */
export const firstViewOf = (views: ConflictView[]): ConflictView | null => {
    if (views.includes('all')) {
        return 'all'
    }
    return views.includes('theirs') ? 'theirs' : views[0] ?? null
}

/**
 * What became of a conflicted file: a file both branches still hold was modified on both sides, one that a branch no
 * longer holds was deleted there.
 */
export const conflictFileStatusOf = (versions: ConflictFileVersions): ConflictFileStatus =>
    versions.ours && versions.theirs ? 'modified' : 'deleted'

/** Lets a comparison go, with the workbooks it holds parsed. */
export const releaseComparison = (comparisonId: string) => {
    dropComparison(comparisonId).catch(() => {
        // The comparison is released with the session in any case.
    })
}

/** Two versions named by the screen that opened the window, and how their comparison is started. */
interface VersionsRequest {
    start: () => Promise<string>
    /** What the two versions are called, or nothing for a first and a second version. */
    titles?: TitleKeys | undefined
    /** The names the screen that opened the window gave the two versions, shown as they are. */
    names?: { first: string; second: string } | undefined
    /**
     * Your version and theirs, in the order they stand, when both are compared with the version they were made from,
     * as the two versions of a conflict are: the version a merge goes into first, with what each changed and where
     * both changed the same cells.
     */
    panes?: ConflictPane[] | undefined
}

/** A file that is not a workbook at two versions: it reads line by line. */
interface TextVersionsRequest {
    path: string
    read: () => Promise<[string, string]>
    /** What the two versions are called, or nothing for a first and a second version. */
    titles?: TitleKeys | undefined
}

/** The three versions of a conflicted file of a merge: the base and the two versions made from it. */
export interface ThreeVersions {
    path: string
    /** Which versions hold the file: a view whose versions do not all hold it is not offered. */
    held: () => Promise<ConflictFileVersions>
    /** Starts comparing two versions of a workbook, the one it starts from first. */
    compare: (first: ConflictSide, second: ConflictSide) => Promise<string>
    /** Starts comparing the base of a workbook with both versions at once. */
    compareAll: () => Promise<string>
    /** Reads a version of a file that is not a workbook. */
    text: (side: ConflictSide) => Promise<string>
}

/**
 * The three versions of a conflicted file of a merge, as the merge holds them. Which versions hold the file is what the
 * merge reports; without it, the two versions the merge compared are taken to hold it.
 */
const conflictOf = (projectId: string, path: string): ThreeVersions => ({
    path,
    held: () => getConflictFileVersions(projectId, path).catch(() => UNKNOWN_VERSIONS),
    compare: (first, second) => startConflictComparison(projectId, path, first, second),
    compareAll: () => startConflictVersionsComparison(projectId, path),
    text: side => getConflictFileText(projectId, path, side),
})

/** The versions the window was opened for: of a workbook, of a file that reads line by line, or three of a file. */
type NamedVersions = Pick<ComparisonRequest, 'versions' | 'textVersions' | 'threeVersions'>

/**
 * The keys of the names of the two versions a comparison shows. The versions of a conflicted file and the versions the
 * screen that opened the window named are named as what they are; only two files picked from the computer are a
 * first and a second file, with no names.
 *
 * @param shownView the view of a conflicted file shown, or null for any other comparison
 * @param named the versions the window was opened for, or null when it was opened for none
 */
export const titleKeysOf = (
    shownView: ConflictViewDefinition | null,
    named: VersionsRequest | TextVersionsRequest | null
): TitleKeys | undefined => {
    if (shownView) {
        return { first: VERSION_TITLES[shownView.compared[0]], second: VERSION_TITLES[shownView.compared[1]] }
    }
    return named?.titles
}

/**
 * What the two versions of a file of a project are called: the earlier and the later revision, or a revision against
 * the working copy, as the revision picked against it or as the revision saved before the changes a save commits.
 */
const fileTitlesOf = (params: URLSearchParams, after: string | undefined): TitleKeys => {
    if (params.get('common')) {
        return after ? COMMON_REVISION_TITLES : COMMON_WORKSPACE_TITLES
    }
    if (after) {
        return REVISION_TITLES
    }
    return params.get('base') ? WORKSPACE_TITLES : SAVE_TITLES
}

/**
 * Two versions of a module, as Local Changes names them, or null when none are named. They are headed with the names
 * Local Changes gives them, or as a first and a second version when it gives none.
 */
const moduleVersionsOf = (params: URLSearchParams): VersionsRequest | null => {
    const projectId = params.get('projectId')
    const first = params.get('first')
    const second = params.get('second')
    if (!projectId || !first || !second) {
        return null
    }
    const moduleName = params.get('module') ?? undefined
    const firstName = params.get('firstName')
    const secondName = params.get('secondName')
    const names = firstName && secondName ? { first: firstName, second: secondName } : undefined
    return { start: () => startLocalHistoryComparison(projectId, moduleName, first, second), names }
}

/**
 * A file of a project at a revision against the same file later, or null when none is named: at
 * another revision of the branch, as the summary of a merge names it before and after the merge, or
 * in the working copy, as the Save dialog names the changes it commits. A workbook is compared element
 * by element, any other file reads line by line. A revision is a commit of the repository, so it is
 * read whichever branch the project is on. The two versions are named as what they are: the saved revision
 * and your changes, or the earlier revision and the later one.
 *
 * A file the later revision added (`change=added`) is absent before it, and one it deleted (`change=deleted`) is
 * absent after it. The side that does not hold the file is read as an empty file, so the other side shows whole: all
 * added or all removed. A file added by the first revision of a project has no earlier revision at all.
 *
 * An address naming the revision both histories parted at (`common`) compares the file from that revision, as a pull
 * request shows what a branch changed: the earlier revision is of another history.
 */
const fileRevisionsOf = (params: URLSearchParams, conflicting: boolean): NamedVersions | null => {
    const projectId = params.get('projectId')
    const file = params.get('file')
    const change = params.get('change')
    const absentBefore = change === 'added'
    // A file of two revisions compared is named by the revisions themselves. A revision of another history is compared
    // from the revision both histories parted at, as a pull request shows what a branch changed.
    const common = params.get('common') ?? undefined
    const before = common ?? params.get('before') ?? params.get('base') ?? undefined
    if (!projectId || !file || (!before && !absentBefore)) {
        return null
    }
    // A file named without a later revision is compared with the working copy.
    const after = params.get('after') ?? params.get('revision') ?? undefined
    const branch = params.get('branch') ?? undefined
    const absentAfter = change === 'deleted'
    const titles = fileTitlesOf(params, after)
    const earlier = params.get('base')
    if (common && earlier && conflicting && isWorkbookPath(file)) {
        // Both sides changed the same parts of the workbook: each is compared with the revision they parted at.
        const yoursEarlier = params.get('yours') === 'earlier'
        const start = () => startFromCommon({ projectId, path: file, branch, common, earlier, after, change, yoursEarlier })
        const panes = yoursEarlier ? VERSION_PANES : THEIRS_FIRST_PANES
        return { versions: { start, panes }, textVersions: null, threeVersions: null }
    }
    if (!isWorkbookPath(file)) {
        const read = () => Promise.all([
            absentBefore ? '' : getFileText(projectId, file, before),
            absentAfter ? '' : getFileText(projectId, file, after),
        ])
        return { versions: null, textVersions: { path: file, read, titles }, threeVersions: null }
    }
    const start = () => startProjectComparison(projectId,
        absentBefore ? { path: file, absent: true } : { path: file, branch, revision: before },
        absentAfter ? { path: file, absent: true } : sideAfter(file, branch, after))
    return { versions: { start, titles }, textVersions: null, threeVersions: null }
}

/** A workbook both sides of a comparison changed, as a pull request of the later side names them. */
interface ChangedByBoth {
    projectId: string
    path: string
    branch: string | undefined
    /** The revision both sides were made from. */
    common: string
    /** The earlier revision, of the other history: the side a merge of the later one goes into. */
    earlier: string
    /** The later revision, or nothing for the working copy. */
    after: string | undefined
    /** What the later side did to the workbook since the common revision. */
    change: string | null
    /** Whether the earlier side is your version; otherwise the later side is. */
    yoursEarlier: boolean
}

/**
 * Starts comparing your version of a workbook and their version with the revision both were made from. A version that
 * does not hold the workbook is compared as an empty one: the later side tells what it did to it, and the earlier
 * revision is asked whether it holds it.
 */
const startFromCommon = async ({ projectId, path, branch, common, earlier, after, change, yoursEarlier }: ChangedByBoth) => {
    const absent: ProjectFileSide = { path, absent: true }
    const earlierHeld = await fileExistsAt(projectId, path, earlier)
    const earlierSide: ProjectFileSide = earlierHeld ? { path, branch, revision: earlier } : absent
    const laterSide = change === 'deleted' ? absent : sideAfter(path, branch, after)
    return startProjectComparison(projectId,
        yoursEarlier ? earlierSide : laterSide,
        yoursEarlier ? laterSide : earlierSide,
        change === 'added' ? absent : { path, branch, revision: common })
}

/** The later side of a file: at a revision of the branch, or in the working copy when none is named. */
const sideAfter = (path: string, branch: string | undefined, after: string | undefined): ProjectFileSide =>
    after ? { path, branch, revision: after } : { path }

/**
 * A file of three versions that is not a workbook, read as the view of it compares it: the version it starts from
 * first.
 *
 * @param versionOf reads a version of the file
 */
export const conflictTextOf = (
    conflict: string,
    view: ConflictViewDefinition,
    versionOf: (side: ConflictSide) => Promise<string>
): TextVersionsRequest => {
    const [first, second] = view.compared
    return { path: conflict, read: () => Promise.all([versionOf(first), versionOf(second)]) }
}

/** What the window was opened to compare, read from the address it was opened with. */
interface ComparisonRequest {
    /** Two versions, when the window was opened for them. */
    versions: VersionsRequest | null
    /** A file that is not a workbook at two revisions, when the window was opened for one. */
    textVersions: TextVersionsRequest | null
    /** The three versions of a conflicted file, when the window was opened for one. */
    threeVersions: ThreeVersions | null
    /** The project whose revision is picked to compare its working copy with, or null when there is nothing to pick. */
    pickedProject: string | null
}

/**
 * What the address says the window is for.
 *
 * A window is opened for two versions, for a project whose files are picked, or for a
 * conflicted file of a project. Reading them apart in one place keeps the screen itself to what it
 * draws.
 *
 * @param conflicting whether the file of two revisions the address names may conflict in a merge of both
 */
export const requestOf = (params: URLSearchParams, conflicting = false): ComparisonRequest => {
    const named = fileRevisionsOf(params, conflicting)
        ?? { versions: moduleVersionsOf(params), textVersions: null, threeVersions: null }
    const projectId = named.versions || named.textVersions || named.threeVersions ? null : params.get('projectId')
    // A conflicted file of a project is named on its own; a project named without one is a project to
    // pick two files of.
    const conflict = projectId ? params.get('conflict') : null
    return {
        ...named,
        threeVersions: named.threeVersions ?? (projectId && conflict ? conflictOf(projectId, conflict) : null),
        pickedProject: conflict ? null : projectId,
    }
}

/** The comparison the window was opened for, or null when it opens on something to pick. */
export const startOf = (
    versions: VersionsRequest | null,
    three: ThreeVersions | null,
    conflictView: ConflictView | null
): (() => Promise<string>) | null => {
    if (versions) {
        return versions.start
    }
    // A workbook of three versions is compared once it is known which versions hold it, as the view picked compares it.
    if (three && isWorkbookPath(three.path) && conflictView === 'all') {
        return three.compareAll
    }
    if (three && isWorkbookPath(three.path) && conflictView) {
        const [first, second] = CONFLICT_VIEWS[conflictView].compared
        return () => three.compare(first, second)
    }
    return null
}
