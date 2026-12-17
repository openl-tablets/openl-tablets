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

/**
 * The OpenL tables of a sheet that differ between the two versions. The cells outside OpenL tables, such as a note
 * beside them, which Studio compares as tables of their own, are no table.
 */
export function differingTables(sheet: Types.ComparisonNodeView): Types.ComparisonNodeView[] {
    return (sheet.children ?? []).filter((table) => table.status !== 'equal' && !table.other)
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
        const tables = differingTables(sheet).map((table) => ({ sheet: sheet.name, table: table.name, status: table.status }))
        const outsideTablesOnly = sheet.status === 'changed'
            && (sheet.children ?? []).some((table) => table.status !== 'equal')
        if (tables.length > 0 || sheet.status === 'equal' || outsideTablesOnly) {
            return tables
        }
        return [{ sheet: sheet.name, table: '', status: sheet.status }]
    }), extra)
}
