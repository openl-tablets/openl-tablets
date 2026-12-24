/**
 * What changed in one file of a project between two of its versions: two revisions, or a revision and the working
 * copy. A workbook is summed up by the tables that differ, and one table at a time is told cell by cell, as OpenL
 * Studio compares it; any other text is told as a unified diff. Every answer links the Compare window of Studio,
 * where the user sees the whole comparison.
 *
 * A base of another history, as a revision of another branch is, is compared from the revision both histories parted
 * at, as a pull request shows what a branch changed: what the later side changed since then.
 */

import { ProtocolError, ProtocolErrorCode } from '@modelcontextprotocol/server'
import type { OpenLClient } from '../client.js'
import { compareLine, compareLink } from '../compare-links.js'
import { RESPONSE_LIMITS } from '../constants.js'
import { isNotFoundError } from '../http.js'
import { formatList, type ListPage } from '../markdown-list.js'
import { firstCellOf } from '../table-grid.js'
import { unifiedDiff } from '../text-diff.js'
import { textOf } from '../transfer-links.js'
import { DEFAULT_PAGE_SIZE } from '../schemas.js'
import type * as Types from '../types.js'
import { isWorkbook } from '../utils.js'
import type { ToolHandlerExtra } from './common.js'
import {
    changedTablesOf,
    COMPARISON_WAIT,
    listedNameOf,
    rangedNameOf,
    rangeOf,
    withComparison,
    type DifferingTable
} from './comparison.js'
import { waitForResult } from './wait.js'

/** What the comparison of a file is asked for. */
interface FileComparisonRequest {
    projectId: string
    path: string
    /** The earlier revision; omitted for the one the later revision was made on, or the saved revision. */
    base?: string
    /** The later revision; omitted for the working copy. */
    revision?: string
    /** The branch the revisions of a workbook are read on; omitted for the one the project is on. */
    branch?: string
    /** A table of a workbook that differs, by its name as the summary lists it: its changes are told. */
    table?: string
    /** Items of a page; without it 50 tables, and the changes of a table or the lines of a diff fill an answer. */
    limit?: number
    offset: number
}

/** One of the two versions compared: a revision, or the working copy, whether it holds the file, and its size there. */
interface Version {
    revision?: string
    holds: boolean
    /** The size of the file in bytes, when the version holds it and OpenL Studio tells it. */
    size?: number
}

/** The size of a version of a text file up to which its versions are read to be compared line by line. */
const COMPARED_TEXT_BYTES = 10 * 1024 * 1024

/** The revisions of the versions compared, as the history names them; the working copy has none. */
interface ComparedRevisions {
    /** The earlier revision, or nothing for the first revision of a project, which every file was added by. */
    base: string | undefined
    /** The later revision, or nothing for the working copy. */
    revision: string | undefined
    /** The revision both parted at, when the base is not in the history of the later side. */
    common: string | undefined
}

/**
 * The revisions to compare: the ones named, else the revision the later one was made on, or the revision the working
 * copy was saved at. A revision named is read back as the history of the project names it: a short id or a branch
 * would name no version of a file, which then reads as a file the version does not hold. A name the history does not
 * know is refused.
 */
async function versionsOf(client: OpenLClient, request: FileComparisonRequest): Promise<ComparedRevisions> {
    if (request.base === undefined && request.revision === undefined) {
        // The working copy is compared with the revision it was saved at, as the Save dialog compares it
        const { revision } = await client.getProject(request.projectId)
        if (!revision) {
            throw new ProtocolError(ProtocolErrorCode.InvalidParams,
                'The working copy has no saved revision to compare with: name the base.')
        }
        return { base: revision, revision: undefined, common: undefined }
    }
    // Only the revisions are read here: the estimate of the conflicts is left out.
    const changes = await client.getProjectRevisionChanges(request.projectId, request.revision, request.base, false)
    return {
        base: changes.base?.revisionNo,
        revision: changes.revision?.revisionNo,
        common: changes.common?.revisionNo,
    }
}

/**
 * A version of the file: whether it holds the file, and the size of the file there. A revision is a commit, so it is
 * read whichever branch the project is on.
 */
async function versionAt(
    client: OpenLClient,
    request: FileComparisonRequest,
    revision: string | undefined
): Promise<Version> {
    return client.getProjectFileMeta(request.projectId, request.path, { version: revision }).then(
        ({ size }) => ({ revision, holds: true, size }),
        (error: unknown) => (isNotFoundError(error) ? { revision, holds: false } : Promise.reject(error))
    )
}

/** What the later version did to a file one version does not hold, which the Compare window needs to be told. */
function changeOfFile(first: Version, second: Version): 'added' | 'deleted' | undefined {
    if (!first.holds) {
        return 'added'
    }
    return second.holds ? undefined : 'deleted'
}

/** An answer under its head lines, a blank line between them. */
function under(head: string[], body: string): string {
    return [...head, '', body].join('\n')
}

/** A page of a list under its head lines, the list cut to the room the answer has under them. */
function pageUnder<T>(head: string[], page: ListPage<T>): string {
    return under(head, formatList(page, RESPONSE_LIMITS.MAX_CHARACTERS - head.join('\n').length - 2))
}

/** The items of a page from `offset`: `limit` of them, or every item to the end without a limit. */
function pageOf<T>(items: T[], offset: number, limit: number | undefined): Pick<ListPage<T>, 'items' | 'offset' | 'total'> {
    return { items: items.slice(offset, limit === undefined ? undefined : offset + limit), offset, total: items.length }
}

/** A version as the answer names it. */
function labelOf(version: Version): string {
    const name = version.revision === undefined ? 'the working copy' : `revision ${version.revision}`
    return version.holds ? name : `${name} (no file)`
}

/**
 * What changed in a file between two of its versions, as text, under a link to the same comparison in OpenL Studio:
 * the tables of a workbook that differ, a page of them at a time, or the changes of the one table named; the unified
 * diff of any other text, a page of its lines at a time. A version that does not hold the file reads as empty, so the
 * file is added or deleted whole.
 */
export async function compareProjectFile(
    client: OpenLClient,
    request: FileComparisonRequest,
    extra: ToolHandlerExtra | undefined
): Promise<string> {
    if (request.table !== undefined && !isWorkbook(request.path)) {
        throw new ProtocolError(ProtocolErrorCode.InvalidParams, `'${request.path}' is no workbook: it has no tables.`)
    }
    const { base, revision, common } = await versionsOf(client, request)
    // A base of another branch is compared from the revision both parted at, as a pull request shows a branch
    const since = common ?? base
    // Both versions are asked about at once: neither answer waits for the other
    const [first, second] = await Promise.all([
        since === undefined ? { holds: false } : versionAt(client, request, since),
        versionAt(client, request, revision),
    ])
    if (!first.holds && !second.holds) {
        throw new ProtocolError(ProtocolErrorCode.InvalidParams,
            `Neither ${labelOf({ ...first, holds: true })} nor ${labelOf({ ...second, holds: true })} holds '${request.path}'.`)
    }
    const parted = common === undefined ? '' : ` (where it and revision ${base} parted)`
    // The first revision of a project has no revision before it, and every file of it was added
    const earlier = since === undefined ? 'no earlier revision' : labelOf(first)
    const head = [`${request.path}: ${earlier}${parted} → ${labelOf(second)}`]
    // The link is told once, with the first page of the file; the changes of a table follow the summary that told it.
    // The window finds the revision both parted at itself, as it does for the revisions it lists
    if (request.offset === 0 && request.table === undefined) {
        head.push(...compareLine(compareLink(client, { ...request, base, revision, change: changeOfFile(first, second) })))
    }
    return isWorkbook(request.path)
        ? compareWorkbook(client, request, [first, second], head, extra)
        : compareText(client, request, [first, second], head)
}

/** A side of a comparison of a workbook: the version read, or an empty workbook for one without the file. */
function sideOf(request: FileComparisonRequest, version: Version): Types.ComparisonSide {
    if (!version.holds) {
        return { path: request.path, absent: true }
    }
    return version.revision === undefined
        ? { path: request.path }
        : { path: request.path, revision: version.revision, branch: request.branch }
}

/**
 * The tables of a workbook that differ, or the changes of the one table the request names. The comparison Studio
 * made is dropped once read.
 */
async function compareWorkbook(
    client: OpenLClient,
    request: FileComparisonRequest,
    [first, second]: [Version, Version],
    head: string[],
    extra: ToolHandlerExtra | undefined
): Promise<string> {
    const start = (): Promise<string> =>
        client.compareProjectFiles(request.projectId, sideOf(request, first), sideOf(request, second))
    return withComparison(client, start, async (comparison, id) => {
        const tables = changedTablesOf(comparison)
        if (tables.length === 0) {
            // Studio writes a whole workbook anew on every save, so a file changed and changed back is still modified
            return under(head, 'No table differs: the workbook changed outside its tables only, or was saved anew unchanged.')
        }
        return request.table === undefined
            ? workbookSummary(comparison, tables, request, head)
            : changesOfTable(client, id, tableNamed(tables, request.table, request.path), request, head, extra)
    }, extra)
}

/** Which changes of a table are asked for: without a limit they fill an answer. */
interface ChangesPage {
    limit?: number
    offset: number
}

/**
 * The changes of one table two versions of a workbook differ in, cell by cell, under the head lines.
 *
 * @param id the comparison, which Studio still keeps: the table is read from it
 */
export async function changesOfTable(
    client: OpenLClient,
    id: string,
    { sheet, table, twin }: DifferingTable,
    page: ChangesPage,
    head: string[],
    extra: ToolHandlerExtra | undefined
): Promise<string> {
    const view = await waitForResult((read) => client.getComparisonTable(id, table.id ?? '', read), COMPARISON_WAIT, extra)
    return tableChanges(sheet, view, twin, page, head)
}

/** How many tables or sheets are added, removed, changed or moved, as `2 added, 5 changed`, in that order. */
function countsOf(statuses: Array<string | undefined>): string {
    const counts = Map.groupBy(statuses, (status) => status ?? 'changed')
    return ['added', 'removed', 'changed', 'moved'].flatMap((status) => {
        const count = counts.get(status)?.length ?? 0
        return count > 0 ? [`${count} ${status}`] : []
    }).join(', ')
}

/** What became of a table, as the summary of a workbook tells it. */
function changeOf(table: Types.ComparisonNodeView): string {
    const change = table.formattingOnly ? 'formatting only' : table.status ?? 'changed'
    return table.moved && table.status !== 'moved' ? `${change}, moved` : change
}

/** A table after its sheet, with its range, as `Rates / name [B2:C6]`, which tells apart tables of every sheet. */
function sheetedNameOf(changed: DifferingTable): string {
    return `${changed.sheet} / ${rangedNameOf(changed)}`
}

/**
 * The tables a workbook differs in, a page of them, without their cells: the sheet of each, the name it is asked for
 * by and what became of it, and the counts of the tables and the sheets by change. Its size is bound by the page,
 * whatever the workbook holds.
 */
function workbookSummary(
    comparison: Types.ComparisonView,
    tables: DifferingTable[],
    request: FileComparisonRequest,
    head: string[]
): string {
    const sheets = comparison.sheets.filter((sheet) => sheet.status === 'added' || sheet.status === 'removed')
    const counts = [
        `Tables: ${countsOf(tables.map(({ table }) => table.status))}.`,
        ...(sheets.length > 0 ? [`Sheets: ${countsOf(sheets.map((sheet) => sheet.status))}.`] : []),
    ]
    return pageUnder([...head, '', counts.join(' ')], {
        noun: 'tables',
        ...pageOf(tables, request.offset, request.limit ?? DEFAULT_PAGE_SIZE),
        columns: [
            { header: 'sheet', value: ({ sheet }) => sheet },
            { header: 'table', value: listedNameOf },
            { header: 'change', value: ({ table }) => changeOf(table) },
        ],
        // Told once, with the first page
        notes: request.offset === 0 ? ['The changed cells of a table: name it in table as listed, only when the user asks for that table.'] : [],
    })
}

/**
 * The name a table is called by in OpenL: the word before the parameters of its header, else the last word of the
 * header without the type a datatype extends (`Datatype Driver extends Person`) or an alias datatype names
 * (`Datatype Gender <String>`).
 *
 * A header is the text of a cell of a workbook, up to 32,767 characters, so it is read in one pass: a regular
 * expression that backtracks took seconds over such a text, while the server answered no other call.
 */
function shortNameOf(header: string): string {
    const declared = withoutAliasedType(withoutExtendedType(header))
    return wordBeforeParameters(declared) ?? declared.trim().split(/\s+/).at(-1) ?? ''
}

/** A header without the type a datatype extends: what follows the first `extends` between whitespace. */
function withoutExtendedType(header: string): string {
    const extended = header.search(/\sextends\s/)
    return extended < 0 ? header : header.slice(0, extended).trimEnd()
}

/** A header without the type an alias datatype names: a `<…>` at its end, after the last `>` before it. */
function withoutAliasedType(header: string): string {
    const declared = header.trimEnd()
    if (!declared.endsWith('>')) {
        return header
    }
    const open = declared.indexOf('<', declared.lastIndexOf('>', declared.length - 2) + 1)
    return open < 0 ? header : declared.slice(0, open).trimEnd()
}

/**
 * The word before the parameters of a header: the first word followed by an opening parenthesis, after whitespace or
 * in the word itself, `calc` of `Rules Double calc (Integer age)`.
 */
function wordBeforeParameters(header: string): string | undefined {
    const words = header.match(/\S+/g) ?? []
    for (const [index, word] of words.entries()) {
        const open = words[index + 1]?.startsWith('(') ? word.length : word.lastIndexOf('(')
        if (open > 0) {
            return word.slice(0, open)
        }
    }
    return undefined
}

/** A name as two are compared: in small letters, a line break as the space and `\\|` as the `|` a list writes for them. */
function comparableName(name: string): string {
    return name.replaceAll(String.raw`\|`, '|').replaceAll(/\s+/g, ' ').trim().toLowerCase()
}

/**
 * The table that differs a request names, in any case: by its name as the summary lists it, by its name with its
 * range, alone or after its sheet (`Rates / name [B2:C6]`), by its header, or by its name in OpenL. A name several
 * tables have, as the versions of a rule, is refused with the names that tell them apart. A table is never taken by
 * its place in the comparison, which another table holds once the versions change between two calls.
 *
 * @param comparedIn  what holds the tables, a workbook or a module, as a refusal tells it
 * @param notCompared what the comparison leaves out, told when no table has the name
 */
export function tableNamed(tables: DifferingTable[], wanted: string, comparedIn: string, notCompared?: string): DifferingTable {
    const name = comparableName(wanted)
    const named = (changed: DifferingTable): boolean => {
        const header = changed.table.name ?? ''
        return [sheetedNameOf(changed), rangedNameOf(changed), header, shortNameOf(header)]
            .some((candidate) => comparableName(candidate) === name)
    }
    const found = tables.filter(named)
    if (found.length === 1) {
        return found[0]
    }
    if (found.length === 0) {
        throw new ProtocolError(ProtocolErrorCode.InvalidParams,
            [`No table that differs in '${comparedIn}' is named '${wanted}': list them without table.`, notCompared]
                .filter(Boolean).join(' '))
    }
    const names = found.map((changed) => `'${sheetedNameOf(changed)}'`)
    throw new ProtocolError(ProtocolErrorCode.InvalidParams,
        `'${wanted}' names ${found.length} tables that differ in '${comparedIn}': ${names.join(', ')}. Name one as written here.`)
}

/**
 * The properties a table declares under its header, as `state=CA`, which tell the versions of a rule apart; nothing for
 * a table that declares none.
 */
function propertiesOf(source: Types.RawTableCell[][] | undefined): string | undefined {
    const rows = source ?? []
    const pairs = Array.from({ length: propertyRowsOf(rows) }, (_, at) => rows[1 + at] ?? [])
        .filter((row) => textOfCell(row[1]))
        .map((row) => `${textOfCell(row[1])}=${textOfCell(row[2])}`)
    return pairs.length > 0 ? pairs.join(', ') : undefined
}

/** How many rows under the header of a table set its properties: those the merged word properties covers. */
function propertyRowsOf(source: Types.RawTableCell[][]): number {
    if (textOfCell(source[1]?.[0]).toLowerCase() !== 'properties') {
        return 0
    }
    let rows = 1
    while (source[1 + rows]?.[0]?.covered) {
        rows++
    }
    return rows
}

/** The name of a table under which its changes are told: with its properties or its range when another table has the name. */
function nameOf(name: string, twin: boolean, source: Types.RawTableCell[][] | undefined, range: string | undefined): string {
    if (!twin) {
        return name
    }
    const version = propertiesOf(source) ?? range
    return version ? `${name} [${version}]` : name
}

/** The text of a cell: its formula, else its value. */
function textOfCell(cell: Types.RawTableCell | undefined): string {
    const value = cell?.value === undefined || cell.value === null ? '' : String(cell.value)
    // A formula is told with its result, which changes when a cell it reads changes though the formula does not
    const result = value === '' ? '' : ` (${value})`
    const text = cell?.formula ? `${cell.formula}${result}` : value
    // A value that would read as several, or as another one, is quoted: a separator, a line break, a quote, an end space
    return /[|→"\r\n]|^\s|\s$/.test(text) ? JSON.stringify(text) : text
}

/** What a cell holds: a formula, a number, a boolean, a text, a list or nothing. */
function kindOfCell(cell: Types.RawTableCell | undefined): string {
    if (cell?.formula) {
        return 'formula'
    }
    const value = cell?.value
    if (value === undefined || value === null || value === '') {
        return 'empty'
    }
    if (Array.isArray(value)) {
        return 'list'
    }
    return typeof value === 'string' ? 'text' : typeof value
}

/**
 * A value as a change tells it: an empty one named so, and a text that reads as a number or a boolean quoted, which
 * would be written back as one.
 */
function toldValue(cell: Types.RawTableCell | undefined): string {
    const text = textOfCell(cell)
    if (text === '') {
        return '(empty)'
    }
    const readsAsAnotherKind = /^(?:true|false)$/i.test(text) || !Number.isNaN(Number(text))
    return kindOfCell(cell) === 'text' && readsAsAnotherKind ? JSON.stringify(text) : text
}

/**
 * The values of a row or a column in their places, a cell a merge covers named so. The cells the last value itself is
 * merged over to the end of the line, as a header over its table, are left out: they hold nothing more.
 *
 * @param spanOf how many cells of the line a cell takes
 */
function valuesInPlace(cells: Types.RawTableCell[], spanOf: (cell: Types.RawTableCell) => number): string[] {
    const last = cells.findLastIndex((cell) => !cell.covered)
    const endsLine = last >= 0 && last + spanOf(cells[last]) >= cells.length
    return cells.slice(0, endsLine ? last + 1 : undefined)
        .map((cell) => (cell.covered ? '(merged)' : toldValue(cell)))
}

/** The values of a row. */
function rowValues(row: Types.RawTableCell[] | undefined): string {
    return valuesInPlace(row ?? [], (cell) => cell.colspan ?? 1).join(' | ')
}

/** How many characters of the values of a column one change tells at most, unless a value alone is longer. */
const COLUMN_PART = 2_000

/**
 * The values of a column added or removed, top to bottom: one change, or several of the rows each names for a column
 * of many values, so a page is cut between them.
 *
 * @param firstRow the row of the sheet the table starts at
 */
function columnParts(change: string, source: Types.RawTableCell[][], column: number, firstRow: number): string[] {
    const values = valuesInPlace(source.map((row) => row[column] ?? {}), (cell) => cell.rowspan ?? 1)
    const parts: Array<{ from: number, to: number, text: string }> = []
    for (const [at, value] of values.entries()) {
        const last = parts.at(-1)
        if (last && last.text.length + value.length <= COLUMN_PART) {
            last.text += ` | ${value}`
            last.to = at
        } else {
            parts.push({ from: at, to: at, text: value })
        }
    }
    return parts.map(({ from, to, text }) =>
        `${change}${parts.length > 1 ? `, rows ${firstRow + from}–${firstRow + to}` : ''}: ${text}`)
}

/** The first row and column of a range in A1 notation, from 1 and from 0. */
function cornerOf(range: string | undefined): { row: number, column: number } {
    const cell = firstCellOf(range ?? '')
    return cell ? { row: cell.row, column: cell.column - 1 } : { row: 1, column: 0 }
}

/** The letters of a column of a sheet, counted from 0. */
function letterOf(column: number): string {
    let letters = ''
    for (let rest = column + 1; rest > 0; rest = Math.floor((rest - 1) / 26)) {
        letters = String.fromCodePoint(65 + ((rest - 1) % 26)) + letters
    }
    return letters
}

/** The place of every cell of a side by its address. */
function placesOf(source: Types.RawTableCell[][]): Map<string, [number, number]> {
    const places = new Map<string, [number, number]>()
    source.forEach((row, r) => row.forEach((cell, c) => {
        if (cell.cell) {
            places.set(cell.cell, [r, c])
        }
    }))
    return places
}

/** The changes of a table both workbooks hold: the columns and the rows added or removed, then the cells changed. */
function changesOf(view: Types.ComparisonTableView): string[] {
    const table = tableOf(view)
    return [
        ...(view.columns ?? []).flatMap((column) => columnChangeOf(table, column)),
        ...(view.rows ?? []).flatMap((row) => rowChangesOf(table, row)),
    ]
}

/** Both versions of a compared table, with where each starts on its sheet and what the later one changed. */
interface ComparedTable {
    view: Types.ComparisonTableView
    first: Types.RawTableCell[][]
    second: Types.RawTableCell[][]
    firstCorner: { row: number, column: number }
    secondCorner: { row: number, column: number }
    /** The column of the earlier version each column of the later one stands for. */
    firstColumnOf: Map<number, number>
    /** The changed cells by the row of the later version they stand in, each row keeping their order. */
    changedInRow: Map<number, Array<[string, number]>>
}

function tableOf(view: Types.ComparisonTableView): ComparedTable {
    const second = view.second?.source ?? []
    const places = placesOf(second)
    const changedInRow = new Map<number, Array<[string, number]>>()
    for (const address of view.second?.changedCells ?? []) {
        const [r, c] = places.get(address) ?? [-1, -1]
        changedInRow.set(r, [...(changedInRow.get(r) ?? []), [address, c]])
    }
    return {
        view,
        first: view.first?.source ?? [],
        second,
        firstCorner: cornerOf(view.firstRange),
        secondCorner: cornerOf(view.secondRange),
        firstColumnOf: new Map((view.columns ?? []).flatMap((column) => (
            column.second === undefined || column.first === undefined ? [] : [[column.second, column.first] as const]))),
        changedInRow,
    }
}

/** A column added or removed, with its values, a long one in several changes. */
function columnChangeOf(table: ComparedTable, column: Types.ComparisonLine): string[] {
    if (column.status === 'added' && column.second !== undefined) {
        const letter = letterOf(table.secondCorner.column + column.second)
        return columnParts(`column ${letter} added`, table.second, column.second, table.secondCorner.row)
    }
    if (column.status === 'removed' && column.first !== undefined) {
        const letter = letterOf(table.firstCorner.column + column.first)
        return columnParts(`old column ${letter} removed`, table.first, column.first, table.firstCorner.row)
    }
    return []
}

/** A row added or removed, with its values, or the cells of a changed row. */
function rowChangesOf(table: ComparedTable, row: Types.ComparisonLine): string[] {
    const { first, second, firstCorner, secondCorner } = table
    if (row.status === 'added' && row.second !== undefined) {
        return [`row ${secondCorner.row + row.second} added: ${rowValues(second[row.second])}`]
    }
    if (row.status === 'removed' && row.first !== undefined) {
        return [`old row ${firstCorner.row + row.first} removed: ${rowValues(first[row.first])}`]
    }
    if (row.status !== 'changed' || row.first === undefined || row.second === undefined) {
        return []
    }
    const [earlier, later] = [row.first, row.second]
    return (table.changedInRow.get(later) ?? []).flatMap(([address, c]) => {
        const firstColumn = table.firstColumnOf.get(c)
        if (firstColumn === undefined) {
            return []
        }
        const was = `${letterOf(firstCorner.column + firstColumn)}${firstCorner.row + earlier}`
        const places = { address, was, row: rowKeyOf(second, later, c, table.view.name) }
        const change = cellChange(places, first[earlier]?.[firstColumn], second[later]?.[c])
        return change === undefined ? [] : [change]
    })
}

/** Where a changed cell stands in the later version, and where it stood in the earlier one. */
interface CellPlaces {
    address: string
    was: string
    /** What names the cell within its table, such as `row Dog / Basic` or `$High$Factor`; empty for nothing. */
    row: string
}

/** How many conditions left of a changed cell name the row of a rule at most. */
const KEY_VALUES = 3

/** The kinds of tables whose rows are rules, told apart by the conditions that lead them. */
const RULE_KINDS = new Set(['rules', 'dt', 'simplerules', 'smartrules'])

/** The kinds of tables that look a value up by its row and its column. */
const LOOKUP_KINDS = new Set(['lookup', 'simplelookup', 'smartlookup'])

/** The kinds of tables whose rows are a type and a name: a field of a datatype, a constant. */
const NAMED_KINDS = new Set(['datatype', 'constants'])

/**
 * How many rows under the header and the properties name the columns of a table, by its kind: the roles, the
 * expressions, the parameters and the titles of a rule table, the fields and their titles of a data or a test table,
 * the codes and the titles of the columns of a column match or an algorithm.
 * A lookup has one or two, which its own rows tell.
 */
const TITLE_ROWS = new Map([
    ['rules', 4],
    ['dt', 4],
    ['simplerules', 1],
    ['smartrules', 1],
    ['spreadsheet', 1],
    ['calc', 1],
    ['columnmatch', 2],
    ['tbasic', 2],
    ['algorithm', 2],
    ['data', 2],
    ['test', 2],
    ['testmethod', 2],
    ['run', 2],
    ['runmethod', 2],
])

/** The kinds of tables whose rows are records: a field a column, or a field a row when written the other way round. */
const DATA_KINDS = new Set(['data', 'test', 'testmethod', 'run', 'runmethod'])

/** The kind of a table: the first word of its header, in small letters. */
function kindOf(header: string): string {
    return header.split(' ', 1)[0]?.toLowerCase() ?? ''
}

/** The codes that head the columns of a rule table, as OpenL reads them: `C1`, `HC1`, `MC1`, `A1`, `RET1`, `KEY`… */
const RULE_CODE = /^(?:[CA]\d+|[HM]C\d+|C?RET\d*|KEY\d*|RULE)$/

/**
 * Whether a rule table is written the other way round: its codes, expressions, parameters and titles in its first
 * columns, one condition or return a row, and a rule a column.
 *
 * @param header the header of the table, whose first word is the kind of the table
 */
export function isTransposedRules(source: Types.RawTableCell[][], header: string): boolean {
    const top = 1 + propertyRowsOf(source)
    const kind = kindOf(header)
    const coded = [top, top + 1].every((row) => RULE_CODE.test(textOfCell(source[row]?.[0])))
    return (kind === 'rules' || kind === 'dt') && coded
}

/**
 * Whether a data or a test table is written the other way round: a field a row, a record a column. The compiled header
 * tells it: it takes the row of the fields too when the fields are the columns, and ends above them otherwise.
 *
 * @param header       the header of the table, whose first word is the kind of the table
 * @param headerHeight the rows of the header as compiled, 0 for a table that does not compile, which is not told
 */
function isTransposedData(source: Types.RawTableCell[][], header: string, headerHeight: number): boolean {
    return DATA_KINDS.has(kindOf(header)) && headerHeight === 1 + propertyRowsOf(source)
}

/**
 * The rows that name the columns of a table, under its header and its properties: as many lines as its kind has, one of
 * a lookup, each as many rows as its cells merged down span, as the titles of a lookup that its conditions in several
 * rows head. The compiled header, when known, may go on with more, as the titles of a data table under its row of
 * references. A table of other kinds, as a datatype, and a rule or a data table written the other way round have none.
 *
 * @param header       the header of the table, whose first word is the kind of the table
 * @param headerHeight the rows of the header as compiled, 0 when they are not known, as of a version in a conflict or a
 *                     comparison: a data table written the other way round is then not told from another one
 */
export function titleRowsOf(source: Types.RawTableCell[][], header: string, headerHeight = 0): number[] {
    const top = 1 + propertyRowsOf(source)
    const lines = isTransposedData(source, header, headerHeight) ? 0 : titleLinesOf(source, header, top)
    const rows: number[] = []
    let row = top
    for (let line = 0; line < lines && row < source.length; line++) {
        const span = Math.max(1, ...(source[row] ?? []).map((cell) => cell.covered ? 1 : cell.rowspan ?? 1))
        rows.push(...Array.from({ length: span }, (_, at) => row + at))
        row += span
    }
    while (rows.length > 0 && row <= headerHeight) rows.push(row++)
    return rows
}

/**
 * How many lines of titles a table has under its header and its properties. A smart lookup is matched by its titles, so
 * it has them always, with the title of its result above them when it names one. Another lookup of one argument has no
 * second axis, so its first row is a rule already. A datatype names the roles of its columns, `Type | Name | Default…`,
 * only in a row of its own, which a datatype of a type and a name alone leaves out. A rule table written the other way
 * round has none.
 */
function titleLinesOf(source: Types.RawTableCell[][], header: string, top: number): number {
    const kind = kindOf(header)
    if (kind === 'smartlookup') {
        return isResultTitled(source, top) ? 2 : 1
    }
    if (LOOKUP_KINDS.has(kind)) {
        return argumentsOf(header) > 1 ? 1 : 0
    }
    if (kind === 'datatype') {
        const roles = [0, 1].map((column) => shownAt(source, top, column).toLowerCase())
        return roles[0] === 'type' && roles[1] === 'name' ? 1 : 0
    }
    return isTransposedRules(source, header) ? 0 : TITLE_ROWS.get(kind) ?? 0
}

/**
 * Whether the row `top` of a smart lookup holds the title of its result alone, above the titles of its columns, as OpenL
 * reads it: its first cell has a text, the others of its height are empty, and the row under it is not one cell.
 */
function isResultTitled(source: Types.RawTableCell[][], top: number): boolean {
    const [title, ...others] = source[top] ?? []
    const height = title?.rowspan ?? 1
    const below = source[top + height]
    return !isBlank(title)
        && others.every((cell) => cell.covered || (isBlank(cell) && (cell.rowspan ?? 1) === height))
        && below !== undefined && (below[0]?.colspan ?? 1) !== below.length
}

/** Whether a cell shows nothing, as OpenL takes it: it is empty, or its text is of spaces and control characters only. */
function isBlank(cell: Types.RawTableCell | undefined): boolean {
    return /^[\s\p{Z}\p{Cc}]*$/u.test(String(cell?.value ?? ''))
}

/** How many arguments the header of a table declares between its first parentheses. */
function argumentsOf(header: string): number {
    const open = header.indexOf('(')
    const close = open < 0 ? -1 : header.indexOf(')', open)
    const list = close < 0 ? '' : header.slice(open + 1, close)
    return list.split(',').filter((argument) => argument.trim()).length
}

/**
 * What names a cell within its table. A rule is named by its conditions left of the cell, up to three, as
 * `row Dog / Basic`; a value of a lookup by its row and its column, as `row 6-10, column Cat`; a cell of a spreadsheet
 * as OpenL refers to it, `$High$Factor`; a field of a datatype or a constant by its name; a record or a test by its
 * first value. A row of the properties of a table is named by its property. A cell of the header row has none, nor
 * has a cell that names its row or its column itself. The titles of a spreadsheet and of a lookup are found under the
 * properties.
 *
 * @param header the header of the table, whose first word is the kind of the table
 */
export function rowKeyOf(source: Types.RawTableCell[][], row: number, column: number, header: string): string {
    if (row === 0) {
        return ''
    }
    if (shownAt(source, row, 0).toLowerCase() === 'properties') {
        return `row property ${textOfCell(source[row]?.[1])}`
    }
    const kind = kindOf(header)
    // A field of a datatype is its type and its name: the name names it, unless the name changed
    if (NAMED_KINDS.has(kind)) {
        return column === 1 ? '' : named([shownAt(source, row, 1)])
    }
    if (column === 0) {
        return ''
    }
    if (kind === 'spreadsheet') {
        const [titles = 1] = titleRowsOf(source, header)
        return row === titles ? '' : `$${shownAt(source, titles, column)}$${shownAt(source, row, 0)}`
    }
    if (LOOKUP_KINDS.has(kind)) {
        return lookupKeyOf(source, row, column, titleRowsOf(source, header))
    }
    const keys = RULE_KINDS.has(kind) ? Math.min(column, KEY_VALUES) : 1
    return named(Array.from({ length: keys }, (_, at) => shownAt(source, row, at)))
}

/** What names a cell of a lookup: the value of its row and the titles of its column, in the rows `titles`. */
function lookupKeyOf(source: Types.RawTableCell[][], row: number, column: number, titles: number[]): string {
    // A title of a column names that column itself
    if (titles.includes(row)) {
        return ''
    }
    const value = shownAt(source, row, 0)
    // A title merged down over several rows of the titles is told once; equal titles of two cells are told both
    const cells = titles.map((line) => shownCellAt(source, line, column))
    const title = cells.filter((cell, at) => textOfCell(cell) && cell !== cells[at - 1])
        .map((cell) => textOfCell(cell))
        .join(' / ')
    return [value ? `row ${value}` : '', title ? `column ${title}` : ''].filter(Boolean).join(', ')
}

/** The values that name a row, as `row Dog / Basic`, or nothing when none of them holds a value. */
function named(values: string[]): string {
    const filled = values.filter(Boolean)
    return filled.length === 0 ? '' : `row ${filled.join(' / ')}`
}

/** The value a cell shows: its own, or the one of the merged cell that covers it from above. */
function shownAt(source: Types.RawTableCell[][], row: number, column: number): string {
    return textOfCell(shownCellAt(source, row, column))
}

/** The cell whose value a cell shows: itself, or the merged cell that covers it. */
function shownCellAt(source: Types.RawTableCell[][], row: number, column: number): Types.RawTableCell | undefined {
    const cell = source[row]?.[column]
    return cell?.covered ? mergedCellOver(source, row, column) : cell
}

/** The merged cell that covers a cell, above it, left of it or both. */
function mergedCellOver(source: Types.RawTableCell[][], row: number, column: number): Types.RawTableCell | undefined {
    for (let line = row; line >= 0; line--) {
        const head = source[line]?.slice(0, column + 1)
            .findLast((cell, at) => !cell.covered && at + (cell.colspan ?? 1) > column && line + (cell.rowspan ?? 1) > row)
        if (head) {
            return head
        }
    }
    return undefined
}

/** What a cell spans: covered by a merged cell, merged over an area, or a cell of its own. */
function mergeOf(cell: Types.RawTableCell | undefined, address: string): string {
    if (cell?.covered) {
        return 'covered by a merged cell'
    }
    const width = cell?.colspan ?? 1
    const height = cell?.rowspan ?? 1
    if (width === 1 && height === 1) {
        return 'not merged'
    }
    const { row, column } = cornerOf(address)
    return `merged ${address}:${letterOf(column + width - 1)}${row + height - 1}`
}

/**
 * A changed cell, named where it stands now and, when rows or columns moved it, where it stood: its text before and
 * after, else what it spans, else its note, which changed alone. A cell a merged cell covered in one version and left
 * empty in the other is told with the merged cell, not on its own.
 */
function cellChange(places: CellPlaces, before: Types.RawTableCell | undefined, after: Types.RawTableCell | undefined): string | undefined {
    const where = [places.was === places.address ? '' : `was ${places.was}`, places.row]
        .filter(Boolean)
    const name = where.length === 0 ? places.address : `${places.address} (${where.join(', ')})`
    const was = textOfCell(before)
    const now = textOfCell(after)
    const kinds = [kindOfCell(before), kindOfCell(after)]
    // A value turned into another kind, as a text TRUE into a boolean, is told with its kinds, which may read alike
    const kindChanged = kinds[0] !== kinds[1] && !kinds.includes('empty')
    if (kindChanged) {
        return `${name}: ${was} (${kinds[0]}) → ${now} (${kinds[1]})`
    }
    if (was !== now) {
        return `${name}: ${toldValue(before)} → ${toldValue(after)}`
    }
    const merges = [mergeOf(before, places.was), mergeOf(after, places.address)]
    const partOfAMerge = was === '' && merges.includes('covered by a merged cell') && merges.includes('not merged')
    if (merges[0] !== merges[1]) {
        return partOfAMerge ? undefined : `${name}: ${merges[0]} → ${merges[1]}`
    }
    const notes = [before?.comment ?? '', after?.comment ?? '']
    return notes[0] === notes[1] ? undefined : `${name}: note '${notes[0]}' → '${notes[1]}'`
}

/** A table only one workbook holds, row by row. */
function wholeTable(view: Types.ComparisonTableView): string[] {
    const added = view.status === 'added'
    const source = (added ? view.second : view.first)?.source ?? []
    const corner = cornerOf(added ? view.secondRange : view.firstRange)
    return source.map((row, index) => `row ${corner.row + index}: ${rowValues(row)}`)
}

/**
 * The changes of a table that differs, under its sheet and name: where it moved, whether its formatting changed, and a
 * page of its changes, cut to the size of an answer by whole changes.
 */
function tableChanges(
    sheet: string,
    view: Types.ComparisonTableView,
    twin: boolean,
    page: ChangesPage,
    head: string[]
): string {
    const notes: string[] = []
    if (view.moved && view.firstRange && view.secondRange) {
        notes.push(`Moved from ${view.firstRange} to ${view.secondRange}.`)
    }
    if (view.formattingChanged) {
        notes.push('Formatting changed.')
    }
    const name = nameOf(view.name, twin, (view.second ?? view.first)?.source, rangeOf(view))
    // Without a limit the changes fill an answer: every page asks Studio to compare both workbooks again
    return pageUnder([...head, '', `### ${sheet} / ${name}: ${statusOf(view)}`, ...notes], {
        noun: 'changes',
        ...pageOf(changeLinesOf(view), page.offset, page.limit),
        render: (items) => items.map((change) => `- ${change}`).join('\n'),
    })
}

/** What became of a table, with the range of a table only one version holds. */
function statusOf(view: Types.ComparisonTableView): string {
    const range = view.status === 'added' ? view.secondRange : view.firstRange
    const whole = view.status === 'added' || view.status === 'removed'
    return whole && range ? `${view.status} at ${range}` : view.status
}

/** The changes of a table: row by row for a table one workbook holds, else its lines and cells that differ. */
function changeLinesOf(view: Types.ComparisonTableView): string[] {
    return view.status === 'added' || view.status === 'removed' ? wholeTable(view) : changesOf(view)
}

/** A version of a text file, empty for a version without it; undefined for a file that is not text. */
async function textAt(client: OpenLClient, request: FileComparisonRequest, version: Version): Promise<string | undefined> {
    if (!version.holds) {
        return ''
    }
    return textOf(await client.readProjectFile(request.projectId, request.path, { version: version.revision }))
}

/** The unified diff of two versions of a text, a page of its lines at a time, cut to the size of an answer. */
async function compareText(
    client: OpenLClient,
    request: FileComparisonRequest,
    [first, second]: [Version, Version],
    head: string[]
): Promise<string> {
    // Both versions would be held whole at once, for every call comparing such a file
    if (Math.max(first.size ?? 0, second.size ?? 0) > COMPARED_TEXT_BYTES) {
        return under(head, 'A version of the file is over 10 MB, too large to compare here: '
            + 'download both versions by the links of openl_read_project_file and compare them in a shell.')
    }
    const [before, after] = await Promise.all([textAt(client, request, first), textAt(client, request, second)])
    if (before === undefined || after === undefined) {
        return under(head, 'The file is not text, so its versions are not compared line by line.')
    }
    const diff = unifiedDiff(before, after)
    if (diff === undefined) {
        return under(head, 'The file is too long to compare line by line: read both versions with openl_read_project_file.')
    }
    if (diff.length === 0) {
        const same = before === after ? 'Both versions read the same' : 'Only the line ends changed, such as the line break at the end of the file'
        return under(head, `${same}.`)
    }
    // A page that starts inside a hunk repeats the line of the hunk, which tells where its lines stand in the file
    const inside = request.offset > 0 && diff[request.offset]?.startsWith('@@') === false
    const hunk = inside ? diff.slice(0, request.offset).findLast((line) => line.startsWith('@@')) : undefined
    return pageUnder(head, {
        noun: 'lines of the diff',
        one: 'line of the diff',
        // Without a limit the lines fill an answer, cut by size alone
        ...pageOf(diff, request.offset, request.limit),
        render: (lines) => ['```diff', ...(hunk ? [hunk] : []), ...lines, '```'].join('\n'),
    })
}
