/**
 * The raw table-source edit tool (POST /projects/{id}/tables/{tableId}/actions).
 *
 * One tool makes every in-place edit Studio takes at that endpoint — append, insert or delete rows or columns, update
 * a row, a column, a cell or a range, merge and unmerge cells — on the table's RAW source, whatever its type. It ends
 * as the full update tool does, with the id of the table after the edit and a read that recompiles it (see
 * `table-edit.ts`).
 */

import { ProtocolError, ProtocolErrorCode } from '@modelcontextprotocol/server'

import type { OpenLClient } from '../client.js'
import { isHttpError } from '../http.js'
import * as schemas from '../schemas.js'
import { gridOf, widthOf } from '../table-grid.js'
import type * as Types from '../types.js'
import { registerTool, type ToolResponse, TABLE_ID_ALIAS } from './common.js'
import { finishTableEdit } from './table-edit.js'

type EditArgs = schemas.TableEdit

/** A value of a cell of an edit. */
type CellValue = NonNullable<EditArgs['cells']>[number][number]

/**
 * Whether a value written at a row and a column of the table leaves a cell a merged cell covers as it is: a null, or
 * the value of the merged cell, which openl_get_table answers there when it leaves out the first row of the merge.
 */
type Covered = (row: number, column: number, value: CellValue) => boolean

/** The action Studio takes for an edit, the cells a merged cell covers told apart from empty ones. */
type Edit = (args: EditArgs, covered: Covered) => Types.RawTableSourceAction

// The schema has checked that every argument an action needs is there
/* eslint-disable @typescript-eslint/no-non-null-assertion */

/**
 * Lines of values as Studio takes them: a cell of each value, and a covered cell, which Studio refuses a value for,
 * where the value leaves the cell of `line` and `index` covered as it is.
 */
function cellsOf(lines: EditArgs['cells'], covered: Covered = () => false): Types.RawCellInput[][] {
    return lines!.map((line, i) => line.map((value, j) => (covered(i, j, value) ? { covered: true } : { value })))
}

/** Rows or columns added: Studio takes them as one block, however many there are. */
function addLines(operation: 'append' | 'insert', type: 'rows' | 'columns'): Edit {
    return ({ cells, position }) => ({
        operation,
        target: { type, cells: cellsOf(cells), ...(position === undefined ? {} : { position }) },
    })
}

function deleteLines(type: 'rows' | 'columns'): Edit {
    return ({ position, count }) => ({ operation: 'delete', target: { type, position, count: count ?? 1 } })
}

function updateLine(type: 'row' | 'column'): Edit {
    return ({ position, cells }, covered) => ({
        operation: 'update',
        target: { type, position, cells: cellsOf(cells, (_, index, value) => (type === 'row' ? covered(position!, index, value) : covered(index, position!, value)))[0] },
    })
}

const EDITS: Record<schemas.EditAction, Edit> = {
    append_rows: addLines('append', 'rows'),
    append_columns: addLines('append', 'columns'),
    insert_rows: addLines('insert', 'rows'),
    insert_columns: addLines('insert', 'columns'),
    delete_rows: deleteLines('rows'),
    delete_columns: deleteLines('columns'),
    update_row: updateLine('row'),
    update_column: updateLine('column'),
    // An Excel formula goes alone; otherwise the value is always sent, as null clears the cell
    update_cell: ({ row, column, value, formula }) => ({
        operation: 'update',
        target: { type: 'cell', row, column, ...(formula === undefined ? { value: value! } : { formula }) },
    }),
    update_range: ({ row, column, cells }, covered) => ({
        operation: 'update',
        target: { type: 'range', row, column, cells: cellsOf(cells, (line, index, value) => covered(row! + line, column! + index, value)) },
    }),
    merge: ({ row, column, rowspan, colspan }) => ({ operation: 'merge', target: { type: 'cells', row, column, rowspan, colspan } }),
    unmerge: ({ row, column }) => ({ operation: 'unmerge', target: { type: 'cells', row, column } }),
}

/* eslint-enable @typescript-eslint/no-non-null-assertion */

/** The edits that overwrite cells a merged cell may cover. */
const OVERWRITES: ReadonlySet<schemas.EditAction> = new Set(['update_row', 'update_column', 'update_range'])

/** The edits that move cells or change which cells are merged. */
const RESHAPES: ReadonlySet<schemas.EditAction> = new Set([
    'insert_rows',
    'insert_columns',
    'delete_rows',
    'delete_columns',
    'merge',
    'unmerge',
])

/** A value an edit writes at a row and a column of the table; undefined for a formula, whose value is not known. */
type Written = [row: number, column: number, value: CellValue | undefined]

/* eslint-disable @typescript-eslint/no-non-null-assertion -- the schema has checked the arguments of each action */
/** The values an edit writes at positions of the table as it is; none for an edit that inserts, deletes or merges. */
function writtenBy({ action, row, column, position, value, cells }: EditArgs): Written[] {
    switch (action) {
        case 'update_cell':
            return [[row!, column!, value]]
        case 'update_row':
            return cells![0].map((item, at) => [position!, at, item])
        case 'update_column':
            return cells![0].map((item, at) => [at, position!, item])
        case 'update_range':
            return cells!.flatMap((line, i) => line.map((item, j): Written => [row! + i, column! + j, item]))
        default:
            return []
    }
}
/* eslint-enable @typescript-eslint/no-non-null-assertion */

/**
 * The cells the merged cells of the table cover, for a null and for the value of the merged cell to keep them covered.
 * Answers them for one edit after another: a merged cell holds the value an edit before, or the edit itself, writes.
 * Only the rows from the first to the last one the edits overwrite are read.
 */
async function coveredCells(
    client: OpenLClient,
    args: { projectId: string, tableId: string },
    edits: EditArgs[]
): Promise<(edit: EditArgs) => Covered> {
    const rows = edits.filter(({ action }) => OVERWRITES.has(action)).flatMap(writtenBy).map(([row]) => row)
    if (rows.length === 0) {
        return () => () => false
    }
    const offset = rows.reduce((first, row) => Math.min(first, row), rows[0])
    const limit = rows.reduce((last, row) => Math.max(last, row), offset) - offset + 1
    const { source, pos } = await client.getTable(args.projectId, args.tableId, { offset, limit })
    const grid = gridOf(source, offset, pos)
    /** The first cell of the merged cell covering a cell, and what the first cell of each merged cell holds. */
    const firstOf = new Map<string, string>()
    const held = new Map<string, CellValue | undefined>()
    for (const [row, column, rowspan, colspan] of grid.merges ?? []) {
        const first = `${row},${column}`
        // A merged cell from above the rows read has its value in the first of them
        const top = Math.max(row, offset)
        held.set(first, grid.rows[top - offset]?.[column] ?? null)
        for (let at = top; at < Math.min(row + rowspan, offset + limit); at++) {
            for (let across = column; across < column + colspan; across++) firstOf.set(`${at},${across}`, first)
        }
        firstOf.delete(first)
    }
    return (edit) => {
        for (const [row, column, value] of writtenBy(edit)) {
            if (held.has(`${row},${column}`)) held.set(`${row},${column}`, value)
        }
        return (row, column, value) => {
            const first = firstOf.get(`${row},${column}`)
            return first !== undefined && (value === null || textOfValue(value) === textOfValue(held.get(first)))
        }
    }
}

/** The text a value shows, by which Studio takes a number and its text as one; undefined for a value not known. */
function textOfValue(value: CellValue | undefined): string | undefined {
    return value === undefined ? undefined : String(value ?? '')
}

/** The most cells a refused edit names the values of. */
const NAMED_CELLS = 20

/** The edits whose cells a refusal names: the others insert, delete or move cells, or overwrite a whole column. */
const NAMED_EDITS: ReadonlySet<schemas.EditAction> = new Set(['update_cell', 'update_row', 'update_range'])

/** The cells an edit writes at positions of the table as it is, the cells of the rows it overwrites whole. */
/* eslint-disable @typescript-eslint/no-non-null-assertion -- the schema has checked the arguments of each action */
function cellsOfEdit(edit: EditArgs, width: number): Array<[number, number]> {
    switch (edit.action) {
        case 'update_cell':
            return [[edit.row!, edit.column!]]
        case 'update_row':
            return Array.from({ length: width }, (_, column) => [edit.position!, column])
        case 'update_range':
            return edit.cells!.flatMap((line, row) => line.map((_, column): [number, number] => [edit.row! + row, edit.column! + column]))
        default:
            return []
    }
}
/* eslint-enable @typescript-eslint/no-non-null-assertion */

/**
 * The refusal of an edit of a table changed since it was read, with the version the table has now and what the cells
 * the edit names hold now, until an edit moves cells: the agent repeats the edit, or not, without reading it again.
 * When those cells are not all the edit changes, the agent reads the table again: a row it deletes may have moved.
 */
async function changedSince(
    client: OpenLClient,
    args: { projectId: string, tableId: string },
    edits: EditArgs[],
    reshaped: number
): Promise<ProtocolError> {
    const refusal = 'The table changed since it was read, on disk or through another client, and nothing was written.'
    const table = await client.getTable(args.projectId, args.tableId).catch(() => undefined)
    if (!table) {
        return new ProtocolError(ProtocolErrorCode.InvalidRequest, `${refusal} Read the table again and repeat the edit.`)
    }
    const { rows } = gridOf(table.source, 0, table.pos)
    const cells = edits.slice(0, reshaped).flatMap((edit) => cellsOfEdit(edit, widthOf(table.pos)))
    const now = cells.slice(0, NAMED_CELLS)
        .map(([row, column]) => `[${row}, ${column}] ${JSON.stringify(rows[row]?.[column] ?? null)}`).join(', ')
    const more = cells.length > NAMED_CELLS ? ` and ${cells.length - NAMED_CELLS} more` : ''
    const named = now ? `, and the cells the edit names hold ${now}${more}` : ''
    const whole = reshaped === edits.length && cells.length <= NAMED_CELLS && edits.every(({ action }) => NAMED_EDITS.has(action))
    let next = 'repeat the edit with that version if it still applies.'
    if (!whole) {
        const partly = now ? 'they are not all the edit changes, and ' : ''
        next = `${partly}rows or columns may have moved: read the table again before repeating the edit.`
    }
    return new ProtocolError(ProtocolErrorCode.InvalidRequest, `${refusal} Its version now is '${table.version}'${named}: ${next}`)
}

export function registerTableActionHandlers(): void {
    registerTool({
        name: 'edit_table',
        title: 'Edit Table (raw)',
        description:
            "Edit a table of any type in place; openl_update_table replaces a whole table, openl_set_table_properties changes the properties it names. Give one 'action' with its arguments, or several in 'actions', made in order as one write, each on the table the previous one left; when one is refused nothing is written.\n- update_cell: row, column, and 'value' or 'formula'.\n- update_range: row, column, 'cells'. update_row / update_column: position, one line of 'cells'.\n- insert_rows / insert_columns: position, 'cells'; append_rows / append_columns: 'cells'.\n- delete_rows / delete_columns: position, count.\n- merge: row, column, rowspan, colspan; unmerge: row, column.\nPositions are those of openl_get_table: row 0 is the header, column 0 the labels. Example: {\"tableId\":\"AgeFactor\",\"version\":\"…\",\"actions\":[{\"action\":\"update_cell\",\"row\":3,\"column\":2,\"value\":1.5},{\"action\":\"delete_rows\",\"position\":5}]}.",
        schema: schemas.editTableSchema,
        // The names agents give the action and its column, in the tool and in each of its 'actions'
        aliases: { ...TABLE_ID_ALIAS, op: 'action', type: 'action', col: 'column' },
        aliasedLists: ['actions'],
        argumentHints: {
            find: 'An edit names its cells by position: read the rows holding a value with openl_get_table find, then edit them.',
        },
        annotations: { destructiveHint: true, openWorldHint: true },
        compiled: true,
        handler: async (args, client): Promise<ToolResponse> => {
            // The schema has checked that an edit without 'actions' names its action
            const edits = args.actions ?? [args as EditArgs]
            // The merged cells of the table as it was read hold until an edit moves or merges cells
            const found = edits.findIndex(({ action }) => RESHAPES.has(action))
            const reshaped = found < 0 ? edits.length : found
            const coveredFor = await coveredCells(client, args, edits.slice(0, reshaped))
            const actions = edits.map((edit, index) => EDITS[edit.action](edit, index < reshaped ? coveredFor(edit) : () => false))
            const reportedId = await (actions.length === 1
                ? client.editTableSource(args.projectId, args.tableId, actions[0], args.version)
                : client.editTableSourceBatch(args.projectId, args.tableId, actions, args.version))
                .catch(async (error: unknown) => {
                    throw isHttpError(error) && error.response?.status === 412 ? await changedSince(client, args, edits, reshaped) : error
                })
            return finishTableEdit(client, args, reportedId, 'edit')
        },
    })
}
