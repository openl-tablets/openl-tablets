/**
 * Project-aware branch lifecycle, merge execution, conflict inspection, and the resolution the user decides.
 * Studio keeps the merge conflict state for the credential of the client, so
 * every step of one merge finds it.
 */
import { ProtocolError, ProtocolErrorCode } from '@modelcontextprotocol/server'
import type { z } from 'zod'
import type { OpenLClient } from '../client.js'
import { compareLink } from '../compare-links.js'
import { isHttpError } from '../http.js'
import * as schemas from '../schemas.js'
import type * as Types from '../types.js'
import type { Truncation } from '../formatters.js'
import { formatListOf } from '../markdown-list.js'
import { gridOf, placeIn, rowsAt, widthOf, type KeyedRows } from '../table-grid.js'
import { downloadLink, inlineText } from '../transfer-links.js'
import { conflictCount, mergedTextOf } from '../text-merge.js'
import { authorOf, headlineOf, isWorkbook, mapLimit } from '../utils.js'
import { registerTool, formatResult, textResult, type ToolResponse } from './common.js'
import { isTransposedRules, rowKeyOf, titleRowsOf } from './file-compare.js'
import { waitForResult, type WaitOptions } from './wait.js'

/** How long a merge may run in the background before the tool stops waiting: a large project takes minutes. */
const MERGE_TIMEOUT_MS = 600_000

/** How the merge tool waits for the merge Studio runs in the background. */
const MERGE_WAIT: WaitOptions = {
    timeoutMs: MERGE_TIMEOUT_MS,
    progressMessage: 'The merge is still running…',
    timeoutMessage: `The merge did not finish within ${MERGE_TIMEOUT_MS} ms. It may still be running in Studio: call ` +
        'openl_get_merge_conflicts or open the project later to see how it ended.',
}

/** The conflicted files of the pending merge, by their paths in the repository: the project folder comes first. */
function conflictedFiles(details: Types.ConflictDetailsResponse): string[] {
    return (details.conflictGroups ?? []).flatMap((group) => group.files ?? [])
}

/**
 * A conflicted file by the path the agent names it: as the conflicts list it, or by its path within the project,
 * which an agent takes from the other file tools and Studio does not find. A path within the project that several
 * projects of the merge hold is refused with the files it names.
 */
function conflictedPath(files: string[], path: string): string {
    if (files.length === 0 || files.includes(path)) {
        return path
    }
    const within = files.filter((file) => file.endsWith(`/${path.replace(/^\/+/, '')}`))
    if (within.length === 1) {
        return within[0]
    }
    if (within.length > 1) {
        throw new ProtocolError(ProtocolErrorCode.InvalidParams,
            `'${path}' names ${within.length} conflicted files of the pending merge: ${within.join(', ')}. Name one as written here.`)
    }
    throw new ProtocolError(ProtocolErrorCode.InvalidParams,
        `'${path}' is no conflicted file of the pending merge; the conflicted files are ${files.join(', ')}.`)
}

/**
 * A read of a conflicted file, and the path it was read by: a path Studio does not find is looked up in the
 * conflicts, which costs a request only when the agent named the file otherwise than they list it.
 */
async function readConflicted<T>(
    client: OpenLClient,
    projectId: string,
    path: string,
    read: (file: string) => Promise<T>
): Promise<[string, T]> {
    try {
        return [path, await read(path)]
    } catch (error) {
        if (!isHttpError(error) || error.response?.status !== 404) {
            throw error
        }
        const file = conflictedPath(conflictedFiles(await client.getMergeConflicts(projectId)), path)
        if (file === path) {
            throw error
        }
        return [file, await read(file)]
    }
}

/** How many merged lines of a conflicted text file are read whole; a longer run is read by its ends. */
const SHOWN_LINES = 8
const END_LINES = 3

interface BranchDeletionSafety {
    baseBranch?: string
    currentBranch?: string
    divergenceStatus: 'not-checked' | 'unmerged' | 'up-to-date'
    mergeCheck?: Types.CheckMergeResult
    projectStatus?: Types.ProjectStatus
    reason?: string
    unsavedChanges: boolean
}

/**
 * The base branch of the repository of a project, or undefined when Studio does not tell it. A failed probe becomes a
 * risk to confirm, not an unguarded delete or a hard failure there is no way past.
 */
async function repositoryBaseBranch(client: OpenLClient, projectId: string): Promise<string | undefined> {
    try {
        return (await client.listProjectBranches(projectId, 'repository')).find((candidate) => candidate.base)?.name
    } catch {
        return undefined
    }
}

/**
 * Checks whether `branchName` is merged into the base branch of the repository. Studio checks a merge of the current
 * branch of the project, so it tells this only when the project is on `branchName` or on the base branch. Fills in the
 * base branch, the merge check and the divergence status, and the reason not to delete the branch when there is one.
 */
async function checkDivergence(
    client: OpenLClient,
    projectId: string,
    branches: Types.ProjectBranchInfo[],
    branchName: string,
    safety: BranchDeletionSafety
): Promise<void> {
    const baseBranch = branches.find((candidate) => candidate.base)?.name
        ?? await repositoryBaseBranch(client, projectId)
    safety.baseBranch = baseBranch
    if (!baseBranch) {
        safety.reason = 'Studio did not identify the repository base branch, so divergence cannot be checked.'
        return
    }
    const current = safety.currentBranch
    if (current !== branchName && current !== baseBranch) {
        safety.reason = current
            ? `Studio can only compare the project's current branch '${current}', not deletion target '${branchName}'. ` +
                `Open '${branchName}' or base branch '${baseBranch}' with openl_open_project and retry to obtain an ` +
                'authoritative divergence check.'
            : `Studio did not report a current branch for deletion target '${branchName}', so divergence cannot be checked.`
        return
    }
    // From the deletion target, the merge sends it into the base branch; from the base branch, it receives the target
    const request: Types.MergeRequest = current === branchName
        ? { mode: 'send', otherBranch: baseBranch }
        : { mode: 'receive', otherBranch: branchName }
    let mergeCheck: Types.CheckMergeResult
    try {
        mergeCheck = await client.checkProjectMerge(projectId, request)
    } catch {
        safety.reason =
            `Studio could not verify whether branch '${branchName}' is merged into base branch '${baseBranch}'.`
        return
    }
    safety.mergeCheck = mergeCheck
    if (mergeCheck.sourceBranch !== branchName || mergeCheck.targetBranch !== baseBranch) {
        safety.reason =
            `Studio checked branch '${mergeCheck.sourceBranch}' into '${mergeCheck.targetBranch}' instead of ` +
            `'${branchName}' into '${baseBranch}', so deletion-target divergence was not verified.`
    } else if (mergeCheck.status === 'up-to-date') {
        safety.divergenceStatus = 'up-to-date'
    } else {
        safety.divergenceStatus = 'unmerged'
        safety.reason = `Branch '${branchName}' has commits that are not merged into base branch '${baseBranch}'.` +
            await unmergedRevisions(client, projectId, branchName, baseBranch)
    }
}

/** How many of the newest revisions of the deletion target a refusal names, and of the base branch it compares them with. */
const UNMERGED_SHOWN = 10
const BASE_REVISIONS_READ = 100

/**
 * The newest revisions of the project on the deletion target that the base branch does not hold, one line each, for
 * the user to decide on: the merge check tells only that there are some. Revisions are taken until the first one the
 * base branch holds, among its newest {@link BASE_REVISIONS_READ}. Empty when the histories cannot be read, or when
 * the commits the base branch misses change other projects only.
 */
async function unmergedRevisions(
    client: OpenLClient,
    projectId: string,
    branchName: string,
    baseBranch: string
): Promise<string> {
    const pages = await Promise.all([
        client.getProjectRevisions(projectId, { branch: branchName, offset: 0, limit: UNMERGED_SHOWN }),
        client.getProjectRevisions(projectId, { branch: baseBranch, offset: 0, limit: BASE_REVISIONS_READ }),
    ]).catch(() => undefined)
    if (!pages) {
        return ''
    }
    const [target, base] = pages
    const merged = new Set(base.content.map((revision) => revision.revisionNo))
    const first = target.content.findIndex((revision) => merged.has(revision.revisionNo))
    const unmerged = first === -1 ? target.content : target.content.slice(0, first)
    if (unmerged.length === 0) {
        return ''
    }
    const lines = unmerged.map((revision) => {
        const author = authorOf(revision)
        const comment = headlineOf(revision)
        const by = author ? ` ${author}` : ''
        const headline = comment ? `: ${comment}` : ''
        return `\n- ${revision.revisionNo} ${revision.createdAt}${by}${headline}`
    })
    // A full page the base branch holds none of may go on past it
    const more = unmerged.length === UNMERGED_SHOWN
        ? '\n- … older ones: openl_repository_project_revisions with this branch lists them'
        : ''
    return ` Its revisions of this project that the base branch does not hold:${lines.join('')}${more}`
}

function mergeRequest(
    args: { mode: Types.MergeMode, otherBranch: string }
): Types.MergeRequest {
    return { mode: args.mode, otherBranch: args.otherBranch }
}

/**
 * A cell as an agent reads it: its value, its formula, its comment and its merging, without its formatting, and
 * without its A1 address, which the cell it is told for gives.
 */
function cellOf(cell: Types.ConflictWorkbookCell | Types.RawTableCell): Record<string, unknown> {
    if (cell.covered) return { covered: true }
    return {
        value: cell.value ?? null,
        ...(cell.formula ? { formula: cell.formula } : {}),
        ...(cell.comment ? { comment: cell.comment } : {}),
        ...(cell.colspan ? { colspan: cell.colspan } : {}),
        ...(cell.rowspan ? { rowspan: cell.rowspan } : {}),
    }
}

/** The cells of a version of a conflicting table as the table tools read them, without their formatting. */
function rawCellsOf(cells: Types.ConflictWorkbookCell[][]): Types.RawTableCell[][] {
    return cells.map((row) => row.map(({ style: _style, runs: _runs, type: _type, ...cell }) => (
        cell as Types.RawTableCell
    )))
}

/** The header a version of a table holds, whose first word is its kind, else the name Studio lists it by. */
function headerTextOf(source: Types.RawTableCell[][], name: string): string {
    const header = source[0]?.[0]?.value
    return typeof header === 'string' && header ? header : name
}

/** The header of a conflicting table and the rows naming its columns, keyed by their positions, without properties. */
function headerOf(source: Types.RawTableCell[][], range: string, name: string): KeyedRows {
    const rows = [0, ...titleRowsOf(source, headerTextOf(source, name))].filter((row) => row < source.length)
    return rowsAt(gridOf(source.slice(0, Math.max(0, ...rows) + 1), 0, range), rows)
}

/**
 * What names a cell of a table, such as `row Dog / Basic`: nothing for a cell of the rows naming the columns, of a rule
 * table written the other way round, whose rules are its columns, nor for a cell past the rows Studio sends.
 */
function keyOf(source: Types.RawTableCell[][], row: number, column: number, name: string): Record<string, string> {
    const header = headerTextOf(source, name)
    const named = row < source.length
        && !isTransposedRules(source, header)
        && !titleRowsOf(source, header).includes(row)
    const key = named ? rowKeyOf(source, row, column, header) : ''
    return key ? { key } : {}
}

/**
 * A cell of a merged table both branches changed differently, with what your, their and, when known, the base version
 * hold and what names its row. A cell past the rows Studio sends of a long table has no name.
 */
function conflictCellOf(
    conflict: Types.ConflictCellView,
    merged: Types.RawTableCell[][],
    name: string,
    base: Types.RawTableCell | undefined
): Record<string, unknown> {
    return {
        row: conflict.row,
        column: conflict.column,
        cell: conflict.cell,
        // The address of the cell in either version, only where the version moved it
        ...(conflict.ourCell === conflict.cell ? {} : { ourCell: conflict.ourCell }),
        ...(conflict.theirCell === conflict.cell ? {} : { theirCell: conflict.theirCell }),
        ...keyOf(merged, conflict.row, conflict.column, name),
        ...(base ? { base: cellOf(base) } : {}),
        ours: cellOf(conflict.ours),
        theirs: cellOf(conflict.theirs),
    }
}

/**
 * The base cell of each conflict of a table merged cell by cell, by the conflict: where all three versions have one
 * size, Studio names the cells both branches changed differently at the same places of each version, in one order,
 * which tells the cell of the base a conflict stands for. Its merged cell holds the base only in the parts of the cell
 * both branches changed, so it tells no base. A conflict past the rows Studio sends has no base cell.
 */
function baseCellsOf(
    table: Types.ConflictTableView
): (conflict: Types.ConflictCellView) => Types.RawTableCell | undefined {
    const { ours, base, theirs } = table
    if (!ours || !base || !theirs) {
        return () => undefined
    }
    const source = rawCellsOf(base.cells)
    const places = new Map((ours.conflictCells ?? []).map((ourCell, at) => [
        `${ourCell} ${theirs.conflictCells?.[at] ?? ''}`,
        base.conflictCells?.[at],
    ]))
    return (conflict) => {
        const address = places.get(`${conflict.ourCell} ${conflict.theirCell}`)
        const place = address === undefined ? undefined : placeIn(address, base.range)
        return place && source[place.row]?.[place.column]
    }
}

/** The versions of a table whose formatting the branch changed, and the other branch has not alike. */
function formattingChangedIn(table: Types.ConflictTableView): Record<string, string[]> {
    const sides = (['ours', 'theirs'] as const).filter((side) => table[side]?.formattingChanged)
    return sides.length > 0 ? { formattingChanged: sides } : {}
}

/** The cells a version changed against the base and the other version has not alike, but those of `conflicts`. */
function changedAlone(version: Types.ConflictTableVersion | undefined, conflicts: string[]): string[] {
    const conflicting = new Set(conflicts)
    return (version?.changedCells ?? []).filter((address) => !conflicting.has(address))
}

/**
 * How many cells of the first 200 rows of a table merged cell by cell, which alone Studio sends, each branch alone
 * changed, at most: the merge takes them from it by itself, and a side taken for the whole table loses those of the
 * other. A branch that inserted or deleted rows or columns counts every cell of the lines it changed, unchanged ones
 * among them.
 */
function changedAloneOf(table: Types.ConflictTableView, merged: Types.ConflictTableMerge): Record<string, number> {
    return {
        ours: changedAlone(table.ours, merged.conflicts.map((conflict) => conflict.ourCell)).length,
        theirs: changedAlone(table.theirs, merged.conflicts.map((conflict) => conflict.theirCell)).length,
    }
}

/** What a list read from `fromConflict` counts: its items, one of them, and the read that goes on with it. */
interface Counted {
    unit: string
    item: string
    read: string
}

const TEXT_CONFLICTS: Counted = { unit: 'conflicts', item: 'conflict', read: 'the file' }
const OVERVIEW_ITEMS: Counted = { unit: 'sheets and tables', item: 'sheet or table', read: 'the overview' }
const CONFLICTING_CELLS: Counted = { unit: 'conflicting cells', item: 'conflicting cell', read: 'this table' }
const LISTED_CELLS: Counted = { unit: 'listed cells', item: 'listed cell', read: 'this table' }

/** Refuses to read on from an item a list does not have. */
function checkFrom(id: string, items: number, fromConflict: number, counted: Counted): void {
    if (fromConflict > 0 && fromConflict >= items) {
        throw new ProtocolError(ProtocolErrorCode.InvalidParams,
            `'${id}' has ${items} ${counted.unit}, numbered from 0: there is no ${counted.item} ${fromConflict}.`)
    }
}

/** A list an answer tells from `fromConflict`, under the fields that hold for every page of it. */
interface PagedList<T> {
    /** What the list belongs to, as a refusal names it. */
    id: string
    all: T[]
    fromConflict: number
    counted: Counted
    fixed: Record<string, unknown>
    /** The field that holds the items of a page, written by `render`. */
    key: string
    render?: (items: T[]) => unknown
}

/**
 * The answer of a list read from `fromConflict`, as a cut: every item from there, or the leading ones of them when the
 * answer is over the size limit, continued at the next one by the same read.
 */
function pageFrom<T>(list: PagedList<T>): Truncation {
    const { id, all, fromConflict, counted, fixed, key, render = (items: T[]): unknown => items } = list
    checkFrom(id, all.length, fromConflict, counted)
    const items = all.slice(fromConflict)
    return {
        items: items.length,
        unit: counted.unit,
        cut: (count) => ({
            ...fixed,
            ...(fromConflict > 0 ? { fromConflict } : {}),
            [key]: render(items.slice(0, count)),
        }),
        next: (count) => `read ${counted.read} on with fromConflict=${String(fromConflict + count)}`,
    }
}

/**
 * A table merged cell by cell under `head`: its header once, and its conflicting cells from `fromConflict`, each with
 * your and their value and the row it is in, and how many cells each branch alone changed.
 */
function cellsTable(
    table: Types.ConflictTableView,
    merged: Types.ConflictTableMerge,
    fromConflict: number,
    head: Record<string, unknown>
): Truncation {
    const source = rawCellsOf(merged.cells)
    const baseOf = baseCellsOf(table)
    return pageFrom({
        id: table.id,
        all: merged.conflicts.map((conflict) => conflictCellOf(conflict, source, table.name, baseOf(conflict))),
        fromConflict,
        counted: CONFLICTING_CELLS,
        fixed: {
            ...head,
            range: merged.range,
            totalRows: merged.rows,
            header: headerOf(source, merged.range, table.name),
            ...formattingChangedIn(table),
            mergedByItself: merged.changedCells?.length ?? 0,
            changedAlone: changedAloneOf(table, merged),
            conflictCells: merged.conflicts.length,
        },
        key: 'conflicts',
    })
}

/** A version of a table taken whole with its cells as the table tools read them, read once for all its cells. */
interface WholeVersion {
    side: 'ours' | 'base' | 'theirs'
    version: Types.ConflictTableVersion
    source: Types.RawTableCell[][]
    conflicts: string[]
}

/** The versions of a table taken whole, in the order their cells are listed. */
function wholeVersionsOf(table: Types.ConflictTableView): WholeVersion[] {
    return (['ours', 'base', 'theirs'] as const).flatMap((side) => {
        const version = table[side]
        return version
            ? [{ side, version, source: rawCellsOf(version.cells), conflicts: version.conflictCells ?? [] }]
            : []
    })
}

/** A cell a version of a table taken whole lists, with what it holds and what names its row. */
function wholeCellOf(
    { side, version, source }: WholeVersion,
    address: string,
    conflict: boolean,
    name: string
): Record<string, unknown> {
    const { row, column } = placeIn(address, version.range) ?? { row: -1, column: -1 }
    const cell = source[row]?.[column]
    return {
        version: side,
        cell: address,
        ...(conflict ? { conflict: true } : {}),
        ...(cell ? { ...keyOf(source, row, column, name), ...cellOf(cell) } : {}),
    }
}

/**
 * The cells the versions of a table taken whole list. First the cells both branches changed differently, marked
 * `conflict`, which all three versions name at the same places: each in your, the base and their version, one after
 * another. Then the other cells your and their version changed against the base, the cells of the rows and the
 * columns they inserted among them.
 */
function wholeCellsOf(versions: WholeVersion[], name: string): Record<string, unknown>[] {
    const places = Math.max(0, ...versions.map(({ conflicts }) => conflicts.length))
    const conflicting = Array.from({ length: places }, (_, at) => versions.flatMap((whole) => (
        whole.conflicts[at] === undefined ? [] : [wholeCellOf(whole, whole.conflicts[at], true, name)]
    ))).flat()
    const changed = versions.flatMap((whole) => changedAlone(whole.version, whole.conflicts)
        .map((address) => wholeCellOf(whole, address, false, name)))
    return [...conflicting, ...changed]
}

/**
 * How many columns of a table Studio compares at most, as `MAX_ROWS` of its `ConflictWorkbookMapper` says: past them,
 * columns inserted or deleted leave the cells of a version unlisted.
 */
const STUDIO_COMPARED_COLUMNS = 200

/**
 * What the cells your or their version of a table taken whole lists leave out of its changes, which the user sees by
 * the compareUrls link: every cell when the base has no such table, or the version changed both its rows and its
 * columns, or the columns of a table wider than Studio compares, which Studio lists no cell of; the rows or the columns
 * the version deleted, which hold no cell; and the rows past those Studio sends, which it compares no cell of.
 */
function notListedOf(version: Types.ConflictTableVersion, base: Types.ConflictTableVersion | undefined): string[] {
    if (base === undefined) {
        return ['every cell: the base has no such table']
    }
    const [columns, baseColumns] = [widthOf(version.range), widthOf(base.range)]
    if (version.rows !== base.rows && columns !== baseColumns) {
        return ['every cell: the version changed both the rows and the columns of the table']
    }
    if (columns !== baseColumns && Math.max(columns, baseColumns) > STUDIO_COMPARED_COLUMNS) {
        return [`every cell: the version changed the columns of a table wider than ${STUDIO_COMPARED_COLUMNS}`]
    }
    return [
        ...(version.rows < base.rows ? ['the rows the version deleted'] : []),
        ...(columns < baseColumns ? ['the columns the version deleted'] : []),
        ...(version.rows > version.cells.length ? [`the cells past row ${version.cells.length} of the table`] : []),
    ]
}

/** A version of a table taken whole as its answer tells it: where it stands and what its cells leave out. */
function wholeVersionOf({ side, version }: WholeVersion, base: Types.ConflictTableVersion | undefined): object {
    const notListed = side === 'base' ? [] : notListedOf(version, base)
    return {
        range: version.range,
        totalRows: version.rows,
        ...(version.formattingChanged ? { formattingChanged: true } : {}),
        ...(notListed.length > 0 ? { notListed } : {}),
    }
}

/**
 * A table a version takes whole under `head`: the header once, every version by its range with what its cells leave
 * out, and the cells the versions list from `fromConflict`.
 */
function wholeTable(table: Types.ConflictTableView, fromConflict: number, head: Record<string, unknown>): Truncation {
    const versions = wholeVersionsOf(table)
    const all = wholeCellsOf(versions, table.name)
    const header = versions.find(({ side }) => side === 'base') ?? versions[0]
    return pageFrom({
        id: table.id,
        all,
        fromConflict,
        counted: LISTED_CELLS,
        fixed: {
            ...head,
            ...(header ? { header: headerOf(header.source, header.version.range, table.name) } : {}),
            ...Object.fromEntries(versions.map((whole) => [whole.side, wholeVersionOf(whole, table.base)])),
            listedCells: all.length,
        },
        key: 'cells',
    })
}

/**
 * The range of a table in every version that holds it, or one range when every version holds it at one place: your,
 * the base and their version, and the merged one of a table merged cell by cell.
 */
function rangesOf(table: Types.ConflictTableView): Record<string, unknown> {
    const versions = ['ours', 'base', 'theirs', ...(table.merged ? ['merged'] as const : [])] as const
    const ranges = Object.fromEntries(versions.flatMap((version) => {
        const range = table[version]?.range
        return range ? [[version, range]] : []
    }))
    const distinct = new Set(Object.values(ranges))
    const everywhere = Object.keys(ranges).length === versions.length && distinct.size === 1
    return everywhere ? { range: [...distinct][0] } : { ranges }
}

/** A conflicting table as the overview of a workbook lists it, without its cells. */
function tableEntryOf(table: Types.ConflictTableView): Record<string, unknown> {
    return {
        id: table.id,
        name: table.name,
        reason: table.reason,
        ...(table.merged ? { byCells: true } : {}),
        ...rangesOf(table),
        // The cells are read with the table, only when the user asks for it: a workbook may hold hundreds
        ...(table.merged ? { conflictCells: table.merged.conflicts.length } : {}),
    }
}

/** What the overview of a workbook lists: a conflicting table of a sheet, or a sheet without one, with no entry. */
interface OverviewItem {
    sheet: Types.ConflictSheetView
    entry?: Record<string, unknown>
}

/** The items of the overview of a workbook in the order of its sheets: each conflicting table, each sheet of none. */
function overviewItemsOf(workbook: Types.ConflictWorkbookView): OverviewItem[] {
    return workbook.sheets.flatMap((sheet): OverviewItem[] => sheet.tables.length === 0
        ? [{ sheet }]
        : sheet.tables.map((table) => ({ sheet, entry: tableEntryOf(table) })))
}

/** The sheets `items` names, in the order of the workbook, each with its conflicting tables among them. */
function sheetsOf(items: OverviewItem[]): Record<string, unknown>[] {
    return [...Map.groupBy(items, (item) => item.sheet)].map(([sheet, own]) => ({
        name: sheet.name,
        status: sheet.status,
        ...(sheet.reason ? { reason: sheet.reason } : {}),
        inVersions: { ours: sheet.ours, base: sheet.base, theirs: sheet.theirs },
        tables: own.flatMap((item) => item.entry ? [item.entry] : []),
    }))
}

/**
 * The sheets of a conflicted workbook and its conflicting tables from `fromConflict`, without the cells of the tables:
 * a table merged cell by cell counts its conflicting cells. The conflicting tables and the sheets of none are numbered
 * from 0 in the order of the sheets; an answer over the size limit is cut by them, and goes on from the next one.
 */
function workbookOverview(file: string, workbook: Types.ConflictWorkbookView, fromConflict: number): Truncation {
    const all = overviewItemsOf(workbook)
    return pageFrom({
        id: file,
        all,
        fromConflict,
        counted: OVERVIEW_ITEMS,
        fixed: { file, palette: workbook.palette, conflictingTables: all.filter((item) => item.entry).length },
        key: 'sheets',
        render: sheetsOf,
    })
}

/**
 * One conflicting table of a conflicted workbook, without the rows of its versions, from `fromConflict`: a table
 * merged cell by cell tells its conflicting cells, a table a version takes whole the cells each version lists. An
 * answer over the size limit is cut by whole cells.
 */
function workbookTable(
    file: string,
    workbook: Types.ConflictWorkbookView,
    id: string,
    fromConflict: number
): Truncation {
    for (const sheet of workbook.sheets) {
        const table = sheet.tables.find((candidate) => candidate.id === id)
        if (table) {
            const byCells = Boolean(table.merged)
            const head = { file, sheet: sheet.name, id: table.id, name: table.name, reason: table.reason, byCells }
            return table.merged
                ? cellsTable(table, table.merged, fromConflict, head)
                : wholeTable(table, fromConflict, head)
        }
    }
    throw new ProtocolError(
        ProtocolErrorCode.InvalidParams,
        `'${id}' is no conflicting table of '${file}'. Call openl_read_merge_conflict without table to list them.`
    )
}

/**
 * The lines of a merged part of a conflicted text file: all of them, or the first and the last lines of a long run,
 * with how many lines between them are left out.
 */
function mergedLinesOf(text: string): Record<string, unknown> {
    const lines = text.split(/(?<=\n)/)
    if (lines.length <= SHOWN_LINES) return { text }
    return {
        head: lines.slice(0, END_LINES).join(''),
        omittedLines: lines.length - 2 * END_LINES,
        tail: lines.slice(-END_LINES).join(''),
    }
}

/**
 * A conflicted text file as an agent reads it: the merged lines around the conflicts, and each conflict numbered.
 * `fromConflict` starts it at a conflict, with the merged lines before it, to read the rest of a file one answer
 * could not hold.
 */
function textOverview(
    file: string,
    blocks: Types.ConflictTextBlock[],
    fromConflict = 0
): { file: string, conflicts: number, blocks: Array<Record<string, unknown>> } {
    let conflict = 0
    const all = blocks.map((block) => block.kind === 'merged'
        ? { kind: 'merged', ...mergedLinesOf(block.text) }
        : { kind: 'conflict', conflict: conflict++, ours: block.ours, base: block.base, theirs: block.theirs })
    checkFrom(file, conflict, fromConflict, TEXT_CONFLICTS)
    const at = all.findIndex((block) => block.conflict === fromConflict)
    return { file, conflicts: conflict, blocks: all.slice(fromConflict > 0 ? Math.max(at - 1, 0) : 0) }
}

/**
 * The cut of a conflicted text over the size limit of an answer: its leading parts, continued at a conflict. A part is a
 * conflict with the merged lines before it, or the merged lines after the last conflict, so that an answer never holds
 * the lines before a conflict without the conflict, which reading on from it would answer again.
 */
function textTruncation(overview: ReturnType<typeof textOverview>): Truncation {
    const { blocks } = overview
    const ends = blocks.flatMap((block, index) =>
        block.kind === 'conflict' || index === blocks.length - 1 ? [index + 1] : [])
    const endOf = (count: number): number => (count > 0 ? ends[count - 1] : 0)
    return {
        items: ends.length,
        unit: 'parts',
        cut: (count) => ({ ...overview, blocks: blocks.slice(0, endOf(count)) }),
        next: (count) => {
            const next = blocks.slice(endOf(count)).find((block) => block.kind === 'conflict')
            return next ? `continue with fromConflict=${String(next.conflict)}` : 'the rest holds no conflict'
        },
    }
}

/** A conflicted text file with each conflict resolved as decided: one decision for every conflict, in their order. */
async function mergedText(
    client: OpenLClient,
    projectId: string,
    file: string,
    decisions: Types.ConflictTextDecision[]
): Promise<string> {
    const { blocks } = await client.getMergeConflictText(projectId, file)
    const conflicts = conflictCount(blocks)
    if (decisions.length !== conflicts) {
        throw new ProtocolError(
            ProtocolErrorCode.InvalidParams,
            `'${file}' has ${conflicts} conflicts, but ${decisions.length} decisions were given. Give one decision per ` +
                'conflict of openl_read_merge_conflict, in their order.'
        )
    }
    return mergedTextOf(blocks, decisions)
}

/** How many conflicted files a resolution merges as decided at once. */
const FILES_MERGED_AT_ONCE = 8

/** How a conflicted file is resolved: taken from a version, or merged into the content of the file as decided. */
async function fileResolution(
    client: OpenLClient,
    projectId: string,
    resolution: z.output<typeof schemas.resolveMergeConflictsSchema>['resolutions'][number]
): Promise<Types.FileConflictResolution> {
    if ('strategy' in resolution) {
        return { file: resolution.path, strategy: resolution.strategy }
    }
    const content = 'decisions' in resolution
        ? await client.mergeConflictWorkbook(projectId, resolution.path, resolution.decisions)
        : await mergedText(client, projectId, resolution.path, resolution.conflicts)
    if ((typeof content === 'string' ? content.length : content.byteLength) === 0) {
        // Studio takes no empty upload as the content of a file
        throw new ProtocolError(
            ProtocolErrorCode.InvalidParams,
            `'${resolution.path}' as decided would be empty, which Studio cannot store as merged content. Keep a line, or ` +
                'take a version with a strategy: one fileAvailability marks false deletes the file.'
        )
    }
    return { file: resolution.path, strategy: 'CUSTOM', content }
}

/**
 * One whole version of a conflicted file: a text inline, verbatim, when it is short, else a download link. A version
 * fileAvailability marks false does not hold the file, such as the base of a file both branches added.
 */
async function conflictVersion(
    client: OpenLClient,
    projectId: string,
    file: string,
    version: 'BASE' | 'OURS' | 'THEIRS'
): Promise<ToolResponse> {
    const side = version.toLowerCase() as 'base' | 'ours' | 'theirs'
    const conflicts = await client.getMergeConflicts(projectId)
    const path = conflictedPath(conflictedFiles(conflicts), file)
    const branch = side === 'base' ? undefined : conflicts[`${side}Revision`]?.branch
    const link = { kind: 'conflictVersion', projectId, path, side, branch } as const
    const available = conflicts.fileAvailability?.[path]
    if (available && !available[side]) {
        throw new ProtocolError(ProtocolErrorCode.InvalidParams,
            `The ${version} version of '${path}' does not hold the file: fileAvailability marks it false.`)
    }
    if (available && !available.text) {
        return formatResult(await downloadLink(client, link))
    }
    const response = await client.readMergeConflictFile(projectId, path, version)
    const text = inlineText(response)
    return text === undefined ? formatResult(await downloadLink(client, link, response.data.length)) : textResult(text)
}

/**
 * What their version did to a conflicted file since the base, as the Compare window compares the two versions from
 * it: added where the base does not hold the file, deleted where their version does not. The window finds by itself
 * whether your version holds it.
 */
function changeSinceBase(availability: Types.ConflictFileAvailability | undefined): 'added' | 'deleted' | undefined {
    if (availability?.base === false) {
        return 'added'
    }
    return availability?.theirs === false ? 'deleted' : undefined
}

/**
 * The links of the Compare window to your version of each conflicted workbook against theirs, by the path the
 * conflicts name the workbook: the user sees the whole comparison there, which no answer could hold. The window
 * compares the revisions of both branches, so it opens under the user's own sign-in, where this client's pending
 * conflicts are unknown. A file of no project, or outside the folder of its project, has no link.
 */
function workbookLinksOf(client: OpenLClient, conflicts: Types.ConflictDetailsResponse): Record<string, string> {
    const { oursRevision: ours, theirsRevision: theirs } = conflicts
    if (!ours?.commit || !theirs?.commit) {
        return {}
    }
    const versions = { branch: ours.branch, base: ours.commit, revision: theirs.commit, yoursEarlier: true }
    return Object.fromEntries((conflicts.conflictGroups ?? []).flatMap(({ projectId, projectPath, files = [] }) => {
        const folder = projectPath ? `${projectPath}/` : ''
        return projectId === undefined ? [] : files
            .filter((file) => isWorkbook(file) && file.startsWith(folder))
            .flatMap((file) => {
                const change = changeSinceBase(conflicts.fileAvailability?.[file])
                const link = compareLink(client, { ...versions, projectId, path: file.slice(folder.length), change })
                return link ? [[file, link]] : []
            })
    }))
}

export function registerProjectMergeHandlers(): void {
    registerTool({
        name: 'list_project_branches',
        title: 'List Project Branches',
        description:
            'List the branches of the repository hosting a project with their base and protected flags, the base branch first, then the protected ones; unlike openl_list_branches, it is project-aware.',
        schema: schemas.listProjectBranchesSchema,
        annotations: {
            readOnlyHint: true,
            idempotentHint: true,
            openWorldHint: true,
        },
        handler: async (args, client): Promise<ToolResponse> => {
            const branches = await client.listProjectBranches(args.projectId, args.scope)
            const fragment = args.name?.toLowerCase()
            const matching = fragment === undefined
                ? branches
                : branches.filter((branch) => branch.name?.toLowerCase().includes(fragment))
            // The base branch and the protected ones lead, as the branches a merge or a deletion is checked against
            const ordered = matching.toSorted((a, b) => branchRank(a) - branchRank(b))
            return textResult(formatListOf(ordered, args.limit, args.offset, {
                noun: 'branches',
                one: 'branch',
                columns: [
                    { header: 'branch', value: (branch) => branch.name },
                    { header: 'flags', value: (branch) => [...(branch.base ? ['base'] : []), ...(branch.protected ? ['protected'] : [])] },
                ],
            }))
        },
    })

    registerTool({
        name: 'check_project_merge',
        title: 'Check Project Merge',
        description:
            "Check a merge without changing Git: 'mergeable' means the source has changes the target lacks; 'up-to-date' means the target holds the source. canMerge tells whether Studio allows the attempt after permission, protection and lock checks, and scope what the merge brings in: every project the source changed, its file count, the files both branches changed, and conflicts: those that may conflict, estimated without merging.",
        schema: schemas.checkProjectMergeSchema,
        annotations: {
            readOnlyHint: true,
            idempotentHint: true,
            openWorldHint: true,
        },
        handler: async (args, client): Promise<ToolResponse> => {
            const result = await client.checkProjectMerge(args.projectId, mergeRequest(args))
            return formatResult(result)
        },
    })

    registerTool({
        name: 'merge_project_branches',
        title: 'Merge Project Branches',
        description:
            "Merge one branch of a project into another, after checking it: an up-to-date target answers without a write, and a blocker fails first. It waits up to 10 minutes. Conflicts answer status 'conflicts' and stay pending for this client: present them to the user, who resolves them in Studio or decides how openl_resolve_merge_conflicts does; cancel them when the user takes over. Never choose OURS or THEIRS yourself. The summary of a success lists every project the source changed with its files, and the target revisions before and after.",
        schema: schemas.mergeProjectBranchesSchema,
        annotations: {
            destructiveHint: true,
            openWorldHint: true,
        },
        handler: async (args, client, extra): Promise<ToolResponse> => {
            const request = mergeRequest(args)
            const check = await client.checkProjectMerge(args.projectId, request)

            if (check.status === 'up-to-date') {
                return formatResult({ status: 'up-to-date', check })
            }
            const forceBypassAllowed = args.force === true && check.blockedBy === 'bypass-required'
            if (args.force === true && !forceBypassAllowed) {
                throw new ProtocolError(
                    ProtocolErrorCode.InvalidParams,
                    "force=true is allowed only when Studio reports blockedBy='bypass-required'. Run openl_check_project_merge again without force."
                )
            }
            if ((check.canMerge === false || check.blockedBy != null) && !forceBypassAllowed) {
                const blocker = check.blockedBy ? ` by '${check.blockedBy}'` : ''
                throw new ProtocolError(
                    ProtocolErrorCode.InvalidRequest,
                    `Merge is blocked${blocker}. Resolve the blocker and run openl_check_project_merge again.`
                )
            }

            await client.mergeProjectBranches(args.projectId, request, args.force === true)
            const result = await waitForResult(
                (request) => client.getMergeResult(args.projectId, request),
                MERGE_WAIT,
                extra
            )
            // The answer of a success holds what it changed; the check before it holds nothing new
            const response = {
                ...result,
                ...(result.status === 'conflicts'
                    ? { nextAction: 'Show the conflicts to the user: openl_get_merge_conflicts lists them; resolve each only as the user decides.' }
                    : {}),
            }
            return formatResult(response)
        },
    })

    registerTool({
        name: 'get_merge_conflicts',
        title: 'Get Merge Conflicts',
        description:
            "Get the pending merge conflicts of this client, after openl_merge_project_branches answered 'conflicts': the conflicted files in groups, fileAvailability (the versions holding each file, and whether it is UTF-8 text), the BASE, OURS and THEIRS revisions, the default commit message, and compareUrls: for each conflicted workbook, a link comparing your version with theirs in OpenL Studio. Present them to the user, a workbook by its link rather than its cells, who decides how each file is resolved: in Studio, or through openl_resolve_merge_conflicts.",
        schema: schemas.projectOnlySchema,
        annotations: {
            readOnlyHint: true,
            idempotentHint: true,
            openWorldHint: true,
        },
        handler: async (args, client): Promise<ToolResponse> => {
            const conflicts = await client.getMergeConflicts(args.projectId)
            const compareUrls = workbookLinksOf(client, conflicts)
            return formatResult(Object.keys(compareUrls).length > 0 ? { ...conflicts, compareUrls } : conflicts)
        },
    })

    registerTool({
        name: 'read_merge_conflict',
        title: 'Read Merge Conflict',
        description:
            "Read a conflicted file of the pending merge as evidence for the user's decision. A workbook all three versions hold: without table, the sheets a branch changed and the conflicting tables, a table with byCells: true counting its conflictCells; with table, only when the user asks for that table, its header once and, for byCells, each conflicting cell by its row and column in the merged table with the row it names, your and their value and the base one where Studio places it, else one list of the cells both changed (conflict), with the base value, then of those each version changed, and notListed per version, what they leave out; fromConflict continues a cut answer. The user sees the whole tables by the compareUrls link. A text file: the merged lines and each conflict, numbered from 0, with your, the base and their lines. side reads one whole version, a short text inline, else by a download link; a workbook both branches added has no base and takes a strategy.",
        schema: schemas.readMergeConflictSchema,
        annotations: {
            readOnlyHint: true,
            idempotentHint: true,
            openWorldHint: true,
        },
        handler: async (args, client): Promise<ToolResponse> => {
            if (args.side) {
                return conflictVersion(client, args.projectId, args.path, args.side)
            }
            if (args.table !== undefined && !isWorkbook(args.path)) {
                throw new ProtocolError(ProtocolErrorCode.InvalidParams,
                    `'${args.path}' is no workbook: it has no tables.`)
            }
            if (isWorkbook(args.path)) {
                const [path, workbook] = await readConflicted(client, args.projectId, args.path,
                    (file) => client.getMergeConflictWorkbook(args.projectId, file))
                const fromConflict = args.fromConflict ?? 0
                const truncation = args.table
                    ? workbookTable(path, workbook, args.table, fromConflict)
                    : workbookOverview(path, workbook, fromConflict)
                return formatResult(truncation.cut(truncation.items), { truncation })
            }
            const [path, { blocks }] = await readConflicted(client, args.projectId, args.path,
                (file) => client.getMergeConflictText(args.projectId, file))
            const overview = textOverview(path, blocks, args.fromConflict)
            return formatResult(overview, { truncation: textTruncation(overview) })
        },
    })

    registerTool({
        name: 'resolve_merge_conflicts',
        title: 'Resolve Merge Conflicts',
        description:
            'Resolve the pending merge conflicts as the user decided and complete the merge, or the save that found them, in one commit: one resolution per conflicted file, by strategy (the whole file from a version), conflicts (a text file) or decisions (a workbook), as openl_read_merge_conflict reads them. Never choose a side, lines or a value the user did not decide. Example: {"projectId":"…","resolutions":[{"path":"rules/Rates.xlsx","decisions":[{"id":"…","side":"theirs"}]}]}. A refused call leaves the conflicts pending.',
        schema: schemas.resolveMergeConflictsSchema,
        annotations: {
            destructiveHint: true,
            idempotentHint: false,
            openWorldHint: true,
        },
        handler: async (args, client): Promise<ToolResponse> => {
            const files = conflictedFiles(await client.getMergeConflicts(args.projectId))
            const decided = args.resolutions.map((resolution) => ({ ...resolution, path: conflictedPath(files, resolution.path) }))
            const named = Map.groupBy(decided, (resolution) => resolution.path)
            // Studio would take one of two decisions about a file, which the user may have meant otherwise
            const repeated = [...named].filter(([, same]) => same.length > 1).map(([path]) => path)
            if (repeated.length > 0) {
                throw new ProtocolError(
                    ProtocolErrorCode.InvalidParams,
                    `A conflicted file takes one resolution; named more than once: ${repeated.join(', ')}.`
                )
            }
            const missing = files.filter((file) => !named.has(file))
            if (missing.length > 0) {
                throw new ProtocolError(
                    ProtocolErrorCode.InvalidParams,
                    `Every conflicted file needs a resolution; missing: ${missing.join(', ')}.`
                )
            }
            // Each file merged as decided is merged on its own into its content, a few at a time: a merge of hundreds of
            // conflicted workbooks would have Studio merge them all at once
            const resolutions = await mapLimit(decided, FILES_MERGED_AT_ONCE,
                (resolution) => fileResolution(client, args.projectId, resolution))
            const response = await client.resolveMergeConflicts(args.projectId, resolutions, args.message)
            return formatResult(response)
        },
    })

    registerTool({
        name: 'cancel_merge_conflicts',
        title: 'Clear Pending Merge Conflicts',
        description:
            'Abort the pending merge: discard its conflicts and stop a merge still running. Files and branches stay as they are; merging again recreates the conflicts.',
        schema: schemas.projectOnlySchema,
        annotations: {
            destructiveHint: true,
            openWorldHint: true,
        },
        handler: async (args, client): Promise<ToolResponse> => {
            await client.cancelMergeConflicts(args.projectId)
            return formatResult({ cancelled: true })
        },
    })

    registerTool({
        name: 'delete_project',
        title: 'Delete Project',
        description:
            'Permanently delete a project, with a deletion commit where the repository makes one. On a repository with branches it deletes the project on its current branch only, answered as deletedOnBranch: other branches keep it.',
        schema: schemas.deleteProjectSchema,
        annotations: {
            destructiveHint: true,
            openWorldHint: true,
        },
        handler: async (args, client): Promise<ToolResponse> => {
            const project = await client.getProject(args.projectId)
            if (args.confirmProjectName !== project.name) {
                throw new ProtocolError(
                    ProtocolErrorCode.InvalidParams,
                    `Deletion confirmation does not match. Expected confirmProjectName='${project.name}'. ` +
                        'No project was deleted.'
                )
            }
            await client.deleteProject(args.projectId, args.comment)
            // Studio deletes the project on the branch it is on, which the agent must not take for every branch
            return formatResult(project.branch ? { deletedOnBranch: project.branch } : { deleted: true })
        },
    })

    registerTool({
        name: 'delete_project_branch',
        title: 'Delete Project Branch',
        description:
            "Delete a branch of the repository hosting a project, once it is merged into the base branch; a refusal names the risk and the argument that accepts it, which needs the user's approval. Studio closes the project first when it is open on the branch.",
        schema: schemas.deleteProjectBranchSchema,
        annotations: {
            destructiveHint: true,
            openWorldHint: true,
        },
        handler: async (args, client): Promise<ToolResponse> => {
            const branches = await client.listProjectBranches(args.projectId)
            const branch = branches.find((candidate) => candidate.name === args.branch)
            if (!branch) {
                throw new ProtocolError(
                    ProtocolErrorCode.InvalidParams,
                    `Branch '${args.branch}' is not available to this project. Call openl_list_project_branches again.`
                )
            }
            if (branch.base) {
                throw new ProtocolError(
                    ProtocolErrorCode.InvalidParams,
                    `Branch '${args.branch}' is the repository base branch and cannot be deleted.`
                )
            }
            if (branch.protected && args.force !== true) {
                throw new ProtocolError(
                    ProtocolErrorCode.InvalidParams,
                    `Branch '${args.branch}' is protected. If an eligible manager explicitly approves the bypass, call again with force=true.`
                )
            }

            const project = await client.getProject(args.projectId)
            const safety: BranchDeletionSafety = {
                currentBranch: project.branch,
                divergenceStatus: 'not-checked',
                projectStatus: project.status,
                unsavedChanges: project.branch === branch.name && project.status === 'EDITING',
            }

            if (safety.unsavedChanges) {
                safety.reason = `Branch '${branch.name}' has unsaved working-copy changes that deletion will discard.`
            } else {
                await checkDivergence(client, args.projectId, branches, args.branch, safety)
            }

            if (safety.reason && args.confirmDataLoss !== true) {
                throw new ProtocolError(
                    ProtocolErrorCode.InvalidRequest,
                    // The revisions a reason lists end it on a line of their own
                    `${safety.reason}${safety.reason.includes('\n') ? '\n' : ' '}No branch was deleted. Review the risk, then either make the branch safe ` +
                        'or call again with confirmDataLoss=true to explicitly accept possible data loss.'
                )
            }

            await client.deleteProjectBranch(args.projectId, args.branch, args.force === true)
            // A risky delete reaches this point only with confirmDataLoss=true, the risk it accepted in reason
            return formatResult({
                deleted: args.branch,
                divergenceStatus: safety.divergenceStatus,
                ...(safety.baseBranch ? { baseBranch: safety.baseBranch } : {}),
                ...(args.force === true ? { forced: true } : {}),
                ...(safety.reason === undefined ? {} : { dataLossConfirmed: true, reason: safety.reason }),
            })
        },
    })
}

/** The order of a branch in a list: the base branch, then the protected ones, then the rest. */
function branchRank(branch: Types.ProjectBranchInfo): number {
    if (branch.base) {
        return 0
    }
    return branch.protected ? 1 : 2
}
