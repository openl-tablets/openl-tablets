/**
 * The tables two versions of a workbook differ in, as OpenL Studio compares them in the background: two versions of
 * a module of its local history, or a file of the working copy and the same file of a revision.
 *
 * Studio holds a few comparisons per client and releases the one started first beyond them, so a caller compares one
 * pair at a time and drops it once read.
 */

import type { OpenLClient } from '../client.js'
import type * as Types from '../types.js'
import type { ToolHandlerExtra } from './common.js'
import { waitForResult, type WaitOptions } from './wait.js'

/** How a comparison is waited for while Studio compares the two versions. */
export const COMPARISON_WAIT: WaitOptions = {
    timeoutMs: 60_000,
    progressMessage: 'Comparing the two versions',
    timeoutMessage: 'The comparison of the two versions did not end in time.',
}

/**
 * A table one version holds otherwise than the other: added, removed, moved or changed since the first. A table only
 * pushed by the rows inserted above it holds the same and is not named.
 */
export interface ChangedTable {
    sheet?: string
    table?: string
    status?: string
}

/**
 * What `read` makes of the comparison `start` asks Studio for, once Studio has compared the two versions. The
 * comparison is dropped once read, also when the wait or the read fails.
 */
export async function withComparison<T>(
    client: OpenLClient,
    start: () => Promise<string>,
    read: (comparison: Types.ComparisonView, id: string) => T | Promise<T>,
    extra: ToolHandlerExtra | undefined
): Promise<T> {
    const id = await start()
    try {
        return await read(await waitForResult((request) => client.getComparison(id, request), COMPARISON_WAIT, extra), id)
    } finally {
        await client.deleteComparison(id).catch(() => undefined)
    }
}

/** A table that differs, with the sheet it is on and whether another table of the sheet has its name. */
export interface DifferingTable {
    sheet: string
    table: Types.ComparisonNodeView
    twin: boolean
}

/** The tables two workbooks differ in, by sheet, the tables only pushed by rows inserted above them left out. */
export function changedTablesOf(comparison: Types.ComparisonView): DifferingTable[] {
    return comparison.sheets.flatMap(differingTablesOf)
}

/**
 * The OpenL tables of a sheet that differ between the two versions. The cells outside OpenL tables, such as a note
 * beside them, which Studio compares as tables of their own, are no table.
 */
function differingTablesOf(sheet: Types.ComparisonNodeView): DifferingTable[] {
    const tables = sheet.children ?? []
    const named = Map.groupBy(tables, (table) => table.name ?? '')
    return tables.filter((table) => table.status !== 'equal' && !table.other)
        .map((table) => ({ sheet: sheet.name ?? '', table, twin: (named.get(table.name ?? '')?.length ?? 0) > 1 }))
}

/** Where a table stands: in the later version, else in the earlier one, which alone holds a table removed. */
export function rangeOf(table: Pick<Types.ComparisonNodeView, 'firstRange' | 'secondRange'>): string | undefined {
    return table.secondRange ?? table.firstRange
}

/** A table with the range it stands at, as `name [B2:C6]`, which tells apart tables of one name. */
export function rangedNameOf({ table }: DifferingTable): string {
    const range = rangeOf(table)
    return range ? `${table.name ?? ''} [${range}]` : table.name ?? ''
}

/**
 * A table as a list of the tables that differ names it: with its range when another table of the sheet has its name, as
 * the versions of a rule have.
 */
export function listedNameOf(changed: DifferingTable): string {
    return changed.twin ? rangedNameOf(changed) : changed.table.name ?? ''
}

/**
 * The tables a comparison names, or undefined when it fails: a comparison only adds to an answer. A cancelled call
 * still ends at once.
 */
export async function changedTablesIfCompared(
    client: OpenLClient,
    start: () => Promise<string>,
    extra: ToolHandlerExtra | undefined
): Promise<ChangedTable[] | undefined> {
    try {
        return await changedTables(client, start, extra)
    } catch (error) {
        if (extra?.signal.aborted) {
            throw error
        }
        return undefined
    }
}

/**
 * The tables the second version holds otherwise than the first, of the comparison `start` asks Studio for; a sheet
 * Studio compares as a whole, without its tables, is named alone. A sheet changed only outside its OpenL tables is
 * not named. The comparison is dropped once read.
 */
export async function changedTables(
    client: OpenLClient,
    start: () => Promise<string>,
    extra: ToolHandlerExtra | undefined
): Promise<ChangedTable[]> {
    return withComparison(client, start, (comparison) => comparison.sheets.flatMap((sheet) => {
        const tables = differingTablesOf(sheet)
            .map((changed) => ({ sheet: sheet.name, table: listedNameOf(changed), status: changed.table.status }))
        const outsideTablesOnly = sheet.status === 'changed'
            && (sheet.children ?? []).some((table) => table.status !== 'equal')
        if (tables.length > 0 || sheet.status === 'equal' || outsideTablesOnly) {
            return tables
        }
        return [{ sheet: sheet.name, table: '', status: sheet.status }]
    }), extra)
}
