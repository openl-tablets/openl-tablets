import apiCall, { LOCAL_LOAD_API_OPTIONS, readTaskResult } from './apiCall'
import { decodeText } from '../utils/decodeText'
import { expandCells } from './rawTables'
import type {
    Comparison,
    ComparisonSide,
    ComparisonSideData,
    ComparisonTable,
    ComparisonTableData,
    ConflictComparisonTable,
    ConflictComparisonTableData,
} from 'types/compare'
import type { RawTableCell, RawTableCellData, RawTableCellStyle } from 'types/tables'
import type { ConflictDetails, ConflictGroup } from '../containers/MergeModal/types'
import { jsonRequest } from './requests'

// No request here changes the workspace, not even one that starts or releases a comparison, so none announces a change
const API_OPTIONS = { throwError: true, suppressErrorPages: true, skipWorkspaceEvent: true }

/** The topic a comparison reports its progress on. */
export const comparisonStatusTopic = (comparisonId: string): string =>
    `/user/topic/compare/${encodeURIComponent(comparisonId)}/status`

/**
 * Starts comparing two Excel files.
 *
 * Comparison parses both files, so it runs on the server and reports its progress on its own topic.
 * The result is read once it has completed.
 *
 * @returns the identifier the comparison is read and watched by
 */
export const startFileComparison = async (first: File, second: File): Promise<string> => {
    const body = new FormData()
    body.append('file1', first, first.name)
    body.append('file2', second, second.name)
    const response = await apiCall('/compare/files', { method: 'POST', body }, API_OPTIONS) as { id: string }
    return response.id
}

/**
 * Starts comparing two versions of a module from its local history.
 *
 * @param projectId  the project the module belongs to
 * @param moduleName the module, or nothing for the first module of the project
 * @param first      the version shown on the first side
 * @param second     the version shown on the second side
 * @returns the identifier the comparison is read and watched by
 */
export const startLocalHistoryComparison = async (
    projectId: string,
    moduleName: string | undefined,
    first: string,
    second: string
): Promise<string> => {
    const query = moduleName ? `?module=${encodeURIComponent(moduleName)}` : ''
    const response = await apiCall(`/projects/${projectId}/local-history/compare${query}`, jsonRequest('POST', { first, second }), API_OPTIONS) as { id: string }
    return response.id
}

/** One side of a comparison of a project: which file, and where it is read from. */
export interface ProjectFileSide {
    /** Path of the file inside the project. */
    path: string
    /** Branch the revision belongs to; left out for the working copy. */
    branch?: string | undefined
    /** Revision to read the file from; left out for the working copy. */
    revision?: string | undefined
    /** Whether the side does not hold the file: it is compared as an empty workbook. */
    absent?: boolean | undefined
}

/**
 * Starts comparing two Excel files of a project, each taken from the working copy or from a revision.
 *
 * With a base, each file is compared with the version both were made from, as the two versions of a conflict are:
 * the result is read as a table of a conflict, the first file as your version and the second as their version.
 *
 * @returns the identifier the comparison is read and watched by
 */
export const startProjectComparison = async (
    projectId: string,
    first: ProjectFileSide,
    second: ProjectFileSide,
    base?: ProjectFileSide
): Promise<string> => {
    const response = await apiCall(`/projects/${projectId}/compare`, jsonRequest('POST', base ? { first, second, base } : { first, second }), API_OPTIONS) as { id: string }
    return response.id
}

/**
 * A version of a conflicted file: the base both branches started from, the version the workspace holds, or the
 * version being merged in.
 */
export type ConflictSide = 'base' | 'ours' | 'theirs'

/**
 * Starts comparing the base version of a conflicted workbook with your version and with their version at once.
 *
 * @returns the identifier the comparison is read and watched by
 */
export const startConflictVersionsComparison = async (projectId: string, path: string): Promise<string> => {
    const response = await apiCall(
        `/projects/${projectId}/merge/conflicts/compare-versions?file=${encodeURIComponent(path)}`,
        { method: 'POST' },
        API_OPTIONS
    ) as { id: string }
    return response.id
}

/**
 * Starts comparing two versions of a conflicted Excel file.
 *
 * @param first  the version the comparison starts from
 * @param second the version it is compared with
 * @returns the identifier the comparison is read and watched by
 */
export const startConflictComparison = async (
    projectId: string,
    path: string,
    first: ConflictSide,
    second: ConflictSide
): Promise<string> => {
    const response = await apiCall(
        `/projects/${projectId}/merge/conflicts/compare?file=${encodeURIComponent(path)}`
            + `&first=${first}&second=${second}`,
        { method: 'POST' },
        API_OPTIONS
    ) as { id: string }
    return response.id
}

/** What the merge did to a conflicted file: changed on both sides, or gone from one of them. */
export type ConflictFileStatus = 'modified' | 'deleted'

/**
 * The conflict groups a merge of the project left unresolved, or none. A failed read finds none.
 *
 * The conflicts are asked for optionally: with no merge in progress the server answers with no content, not with an
 * error the browser would log.
 */
export const readExistingConflicts = async (projectId: string): Promise<ConflictGroup[]> => {
    try {
        const conflictDetails: ConflictDetails | true = await apiCall(
            `/projects/${encodeURIComponent(projectId)}/merge/conflicts?optional=true`,
            { method: 'GET' },
            LOCAL_LOAD_API_OPTIONS
        )
        return conflictDetails === true ? [] : conflictDetails.conflictGroups ?? []
    } catch {
        return []
    }
}

/** Which versions of a conflicted file hold it. */
export type ConflictFileVersions = Record<ConflictSide, boolean>

/**
 * Which versions of a conflicted file hold it, as the merge reports it.
 *
 * A version the merge does not report on is taken to hold the file.
 */
export const getConflictFileVersions = async (
    projectId: string,
    path: string
): Promise<ConflictFileVersions> => {
    const conflicts = await apiCall(
        `/projects/${projectId}/merge/conflicts`,
        undefined,
        API_OPTIONS
    ) as { fileAvailability?: Record<string, { base?: boolean; ours?: boolean; theirs?: boolean }> }
    const availability = conflicts.fileAvailability?.[path]
    return {
        base: availability?.base !== false,
        ours: availability?.ours !== false,
        theirs: availability?.theirs !== false,
    }
}

/** Which versions of a conflicted file hold it, as the merge reports it, and whether it is text to merge by lines. */
export interface ConflictFileAvailability {
    ours: boolean
    theirs: boolean
    base: boolean
    /** Whether every version that holds the file holds it as UTF-8 text, which is merged line by line. */
    text: boolean
}

/** Lines of a conflicted text file the merge took by itself, with their line breaks. */
export interface MergedTextBlock {
    kind: 'merged'
    /** The lines the merge took. */
    text: string
    /** The lines of each version, given when a branch changed them; lines no branch changed are the text alone. */
    ours?: string
    base?: string
    theirs?: string
}

/** Lines the branches changed differently: each version with its line breaks; one holding no line is empty. */
export interface ConflictedTextBlock {
    kind: 'conflict'
    ours: string
    base: string
    theirs: string
}

/** A part of a conflicted text file: lines the merge took by itself, or a conflict. */
export type ConflictTextBlock = MergedTextBlock | ConflictedTextBlock

/** A conflicted text file merged line by line: its parts in their order. */
export interface ConflictText {
    blocks: ConflictTextBlock[]
}

/** A conflicted text file merged line by line, for the conflicts of its lines to be resolved in place. */
export const getConflictText = async (projectId: string, path: string): Promise<ConflictText> =>
    await apiCall(
        `/projects/${projectId}/merge/conflicts/text?file=${encodeURIComponent(path)}`,
        undefined,
        API_OPTIONS
    ) as ConflictText

/** How the merge takes a sheet of a conflicted workbook by itself. */
type ConflictSheetStatus = 'ours' | 'theirs' | 'merged' | 'conflict'

/** Why a sheet of a conflicted workbook is resolved only as a whole. */
type ConflictSheetReason =
    | 'removedAndChanged'
    | 'addedInBoth'
    | 'visibility'
    | 'pictures'
    | 'settings'
    | 'touchingTables'
    | 'movedContent'

/** Why both branches changed a table of a workbook in ways the merge cannot combine. */
type ConflictTableReason =
    | 'cells'
    | 'rows'
    | 'rowsAndColumns'
    | 'moved'
    | 'removedAndChanged'
    | 'mergedCells'
    | 'addedInBoth'

/** A table as one version of a conflicted workbook has it. */
export interface ConflictTableVersion {
    /** The place of the table on its sheet, in A1 notation. */
    range: string
    /** The cells of the table, row by row, each carrying its own style; the first rows only of a long table. */
    cells: RawTableCell[][]
    /** How many rows the table has. */
    rows: number
    /**
     * The cells whose value, formula, comment or merging the branch changed against the base version, and the other
     * branch has not alike.
     */
    changedCells: string[]
    /** Whether the branch changed the formatting of cells of the table, and the other branch has not alike. */
    formattingChanged: boolean
    /**
     * The cells whose value, formula, comment or merging both branches changed differently, as this version has
     * them.
     */
    conflictCells: string[]
}

/** A version of a table as the server sends it: each style once, the cells naming theirs by index. */
interface ConflictTableVersionData extends Omit<ConflictTableVersion, 'cells'> {
    cells: RawTableCellData[][]
    styles: RawTableCellStyle[]
}

/** A cell of a merged table both branches changed differently, as the server sends it. */
interface ConflictCellData extends Omit<ConflictCell, 'ours' | 'theirs'> {
    ours: RawTableCellData
    theirs: RawTableCellData
}

/** A table merged cell by cell as the server sends it: each style once, the cells naming theirs by index. */
interface ConflictTableMergeData extends Omit<ConflictTableMerge, 'cells' | 'conflicts'> {
    cells: RawTableCellData[][]
    styles: RawTableCellStyle[]
    conflicts: ConflictCellData[]
}

/** A conflicting table as the server sends it. */
interface ConflictTableData extends Omit<ConflictTable, 'ours' | 'base' | 'theirs' | 'merged'> {
    ours?: ConflictTableVersionData
    base?: ConflictTableVersionData
    theirs?: ConflictTableVersionData
    merged?: ConflictTableMergeData
}

/** A conflicted workbook as the server sends it. */
interface ConflictWorkbookData extends Omit<ConflictWorkbook, 'sheets'> {
    sheets: (Omit<ConflictSheet, 'tables'> & { tables: ConflictTableData[] })[]
}

/** A cell of a merged table both branches changed differently, with what it is once a version is decided for it. */
export interface ConflictCell {
    /** The row of the cell in the merged table, from 0. */
    row: number
    /** The column of the cell in the merged table, from 0. */
    column: number
    /** The cell on its sheet, in A1 notation. */
    cell: string
    /** The cell in your version, which differs from the merged one when a branch inserted rows or columns before it. */
    ourCell: string
    /** The cell in their version, which differs from the merged one when a branch inserted rows or columns before it. */
    theirCell: string
    /** The cell with your value and comment, in the formatting of the merged cell. */
    ours: RawTableCell
    /** The cell with their value and comment, in the formatting of the merged cell. */
    theirs: RawTableCell
}

/**
 * A conflicting table merged cell by cell: the cells only one branch changed, or both changed alike, merged, and the
 * cells both branches changed differently left to decide. A conflicting cell holds the base version until then.
 */
export interface ConflictTableMerge {
    /** The place of the merged table on its sheet, in A1 notation. */
    range: string
    /** The cells of the merged table, row by row; the first rows only of a long table. */
    cells: RawTableCell[][]
    /** How many rows the merged table has. */
    rows: number
    /** The cells of the rows shown one branch alone changed, which the merge takes from it by itself. */
    changedCells: string[]
    /** The cells both branches changed differently, row by row. */
    conflicts: ConflictCell[]
}

/**
 * A table both branches changed in ways the merge cannot combine: it is taken whole from one version, or, when it comes
 * merged, cell by cell.
 */
export interface ConflictTable {
    /** Identifies the conflict in a resolution. */
    id: string
    /** The text of the first cell of the table, its header, or its place when the cell is empty. */
    name: string
    reason: ConflictTableReason
    /** The table in each version; absent from a version that has none. */
    ours?: ConflictTableVersion
    base?: ConflictTableVersion
    theirs?: ConflictTableVersion
    /** The table merged cell by cell; absent for a table resolved only as a whole. */
    merged?: ConflictTableMerge
}

/** A sheet of a conflicted workbook either branch changed. Its name identifies it in a resolution. */
export interface ConflictSheet {
    name: string
    status: ConflictSheetStatus
    /** Why the sheet is resolved only as a whole; absent when its tables are resolved one by one. */
    reason?: ConflictSheetReason
    /** Whether each version has the sheet. */
    ours: boolean
    base: boolean
    theirs: boolean
    /** The conflicting tables of the sheet, from top to bottom. */
    tables: ConflictTable[]
}

/** A conflicted workbook as the merge reads it: the sheets either branch changed, and the conflicts left. */
export interface ConflictWorkbook {
    sheets: ConflictSheet[]
    /** Whether both branches changed the palette of an .xls workbook differently, a conflict of its own. */
    palette: boolean
}

/** Identifies the palette of an .xls workbook among the conflicts of a workbook. */
export const PALETTE_CONFLICT = '/palette'

/** A version of a table as a screen reads it: every cell carrying its own style. */
const expandVersion = ({ cells, styles, ...rest }: ConflictTableVersionData): ConflictTableVersion =>
    ({ ...rest, cells: expandCells(cells, styles) })

/** A table merged cell by cell as a screen reads it: every cell carrying its own style, its conflicts too. */
const expandMerge = ({ cells, styles, conflicts, ...rest }: ConflictTableMergeData): ConflictTableMerge => {
    // Both versions of a conflicting cell name the styles of the merged table, so they expand as a row of two cells.
    const versions = expandCells(conflicts.map(({ ours, theirs }) => [ours, theirs]), styles)
    return {
        ...rest,
        cells: expandCells(cells, styles),
        conflicts: conflicts.map((conflict, index) => {
            const [ours = {}, theirs = {}] = versions[index] ?? []
            return { ...conflict, ours, theirs }
        }),
    }
}

/** A conflicted workbook as the merge reads it, for its conflicts to be resolved table by table. */
export const getConflictWorkbook = async (projectId: string, path: string): Promise<ConflictWorkbook> => {
    const workbook = await apiCall(
        `/projects/${projectId}/merge/conflicts/workbook?file=${encodeURIComponent(path)}`,
        undefined,
        API_OPTIONS
    ) as ConflictWorkbookData
    return {
        ...workbook,
        sheets: workbook.sheets.map(sheet => ({
            ...sheet,
            tables: sheet.tables.map(({ ours, base, theirs, merged, ...table }) => ({
                ...table,
                ...(ours && { ours: expandVersion(ours) }),
                ...(base && { base: expandVersion(base) }),
                ...(theirs && { theirs: expandVersion(theirs) }),
                ...(merged && { merged: expandMerge(merged) }),
            })),
        })),
    }
}

/** The version a conflicting cell of a table merged cell by cell takes its value from. */
export type ConflictCellSide = 'ours' | 'theirs'

/**
 * How a table is merged cell by cell: the version every conflicting cell takes, and the decisions for single cells — a
 * version, a typed value, or both. Rows and columns count from 0 in the merged table.
 */
export interface ConflictCellsDecision {
    side?: ConflictCellSide
    cells?: Array<{ row: number; column: number; side?: ConflictCellSide; value?: string }>
}

/**
 * Merges a conflicted workbook, each conflict taken whole from the version decided for it, or a table cell by cell as
 * decided, and answers with the merged workbook. Nothing is saved.
 *
 * @param decisions the version each conflict is taken from whole, by the identifier of the conflict
 * @param byCells   how each table merged cell by cell is merged, by the identifier of its conflict
 */
export const mergeConflictWorkbook = async (
    projectId: string,
    path: string,
    decisions: Record<string, ConflictSide>,
    byCells: Record<string, ConflictCellsDecision>
): Promise<Blob> =>
    await apiCall(
        `/projects/${projectId}/merge/conflicts/workbook?file=${encodeURIComponent(path)}`,
        jsonRequest('POST', {
            decisions: [
                ...Object.entries(decisions).map(([id, side]) => ({ id, side })),
                ...Object.entries(byCells).map(([id, cells]) => ({ id, cells })),
            ],
        }),
        // The merge changes nothing in the workspace, so it tells no other screen to read it again.
        { ...API_OPTIONS, responseType: 'blob' }
    ) as Blob

/**
 * One version of a conflicted file, as text: what a file that is not a workbook is compared as. A file not written in
 * UTF-8 reads as Windows-1252, every byte a character of its own.
 */
export const getConflictFileText = async (
    projectId: string,
    path: string,
    side: ConflictSide
): Promise<string> => {
    const file = await apiCall(
        `/projects/${projectId}/merge/conflicts/files`
            + `?file=${encodeURIComponent(path)}&side=${side}`,
        undefined,
        { ...API_OPTIONS, responseType: 'blob' }
    ) as Blob
    return decodeText(await file.arrayBuffer())
}

/** Reads a part of a comparison, once the comparison has ended. */
const readComparison = async (url: string): Promise<unknown> =>
    (await readTaskResult(url, undefined, API_OPTIONS)).json()

/** What the two compared files hold, grouped by sheet. */
export const getComparison = async (comparisonId: string): Promise<Comparison> =>
    await readComparison(`/compare/${encodeURIComponent(comparisonId)}`) as Comparison

/** A side of a compared table as a screen reads it: every cell carrying its own style, the rest kept as it is. */
const expandSide = <S extends ComparisonSideData>({ source, styles, ...rest }: S):
    Omit<S, 'source' | 'styles'> & Pick<ComparisonSide, 'source'> => ({ ...rest, source: expandCells(source, styles) })

/** One table of a comparison of a conflicted file with its base, as the base and the two versions hold it. */
export const getConflictComparisonTable = async (comparisonId: string, tableId: string): Promise<ConflictComparisonTable> => {
    const { base, yours, theirs, ...table } = await readComparison(
        `/compare/${encodeURIComponent(comparisonId)}/conflict-tables/${encodeURIComponent(tableId)}`
    ) as ConflictComparisonTableData
    return {
        ...table,
        ...(base && { base: expandSide(base) }),
        ...(yours && { yours: expandSide(yours) }),
        ...(theirs && { theirs: expandSide(theirs) }),
    }
}

/** One table of the comparison, as it stands in each of the two files. */
export const getComparisonTable = async (comparisonId: string, tableId: string): Promise<ComparisonTable> => {
    const { first, second, ...table } = await readComparison(
        `/compare/${encodeURIComponent(comparisonId)}/tables/${encodeURIComponent(tableId)}`
    ) as ComparisonTableData
    return { ...table, ...(first && { first: expandSide(first) }), ...(second && { second: expandSide(second) }) }
}

/** Releases the comparison and the files it reads. */
export const dropComparison = async (comparisonId: string): Promise<void> => {
    await apiCall(`/compare/${encodeURIComponent(comparisonId)}`, { method: 'DELETE' }, API_OPTIONS)
}
