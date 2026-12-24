/**
 * Local-change tool handlers — list the local edit history of a module, read what
 * changed since one of its versions, and restore the module to a version.
 */

import type { OpenLClient } from '../client.js'
import * as schemas from '../schemas.js'
import type * as Types from '../types.js'
import { fitLines, formatListOf, markdownTable } from '../markdown-list.js'
import { formatCount } from '../text.js'
import { registerTool, formatResult, textResult, type ToolHandlerExtra, type ToolResponse } from './common.js'
import { mapLimit } from '../utils.js'
import { changedTables, changedTablesIfCompared, changedTablesOf, withComparison } from './comparison.js'
import { changesOfTable, tableNamed } from './file-compare.js'

/** How many module histories the list of every module reads at once. */
const HISTORY_READS = 8

export function registerLocalChangeHandlers(): void {
    registerTool({
        name: 'list_project_local_changes',
        title: 'List Local Change History',
        description:
            "List the local edit history of a module, or of every module: each version by historyId, the time it was kept, the current one marked. With a historyId, the tables changed since that version; with table too, that table's changes as 'B7: old → current', which reads an old value without a restore. openl_project_status tells the unsaved changes.",
        schema: schemas.listProjectLocalChangesSchema,
        annotations: {
            readOnlyHint: true,
            openWorldHint: true,
            idempotentHint: true,
        },
        handler: async (args, client, extra): Promise<ToolResponse> => {
            const { projectId, module, historyId } = args
            if (module !== undefined && historyId !== undefined) {
                return textResult(await changesSince(client, { ...args, module, historyId }, extra))
            }
            const modules = module === undefined
                ? (await client.listProjectModules(projectId)).flatMap(({ name }) => (name === undefined ? [] : [name]))
                : [module]
            // A few modules at a time: a project of hundreds of modules would send Studio a request for each at once
            const versions = (await mapLimit(modules, HISTORY_READS, async (name) =>
                (await client.getProjectLocalChanges(projectId, name)).map((change) => ({ module: name, ...change }))))
                .flat()

            // Each entry is named by the historyId openl_restore_project_local_change takes
            return textResult(formatListOf(versions, args.limit ?? schemas.DEFAULT_PAGE_SIZE, args.offset, {
                noun: 'versions',
                columns: [
                    ...(module === undefined ? [{ header: 'module', value: (change: typeof versions[number]) => change.module }] : []),
                    { header: 'historyId', value: (change) => change.id },
                    { header: 'kept at', value: (change) => change.modifiedOn },
                    { header: 'current', value: (change) => change.current },
                ],
            }))
        },
    })

    registerTool({
        name: 'restore_project_local_change',
        title: 'Restore Previous Local Version',
        description:
            "Restore a module to a version of its local history, to undo every edit made after it: tell the user first which tables that is, as openl_list_project_local_changes lists them with the historyId. The answer names them in 'undone', and in 'undo' the historyId that restores the module back. Never restore to read or bring back one value: read it with openl_list_project_local_changes (historyId, table) and set it with openl_edit_table.",
        schema: schemas.restoreProjectLocalChangeSchema,
        annotations: {
            destructiveHint: true,
            openWorldHint: true,
        },
        handler: async (args, client, extra): Promise<ToolResponse> => {
            const { projectId, module: moduleName, historyId } = args
            const history = await client.getProjectLocalChanges(projectId, moduleName)
            const before = new Set(history.map(({ id }) => id))
            // What the restore undoes, told with it: a restore takes back every edit of the module after the version
            const current = history.find((change) => change.current)?.id
            const undone = current === undefined || current === historyId ? [] : await changedTablesIfCompared(client,
                () => client.compareLocalVersions(projectId, moduleName, historyId, current), extra) ?? []
            // A call cancelled while the comparison was cleared up has not restored yet: it must not
            extra?.signal.throwIfAborted()
            await client.restoreProjectLocalChange(projectId, moduleName, historyId)
            // Studio keeps the module as it was in the history, which it lists newest first: the version the restore added.
            // The restore is done once Studio answers it, so a failed read of the history leaves only the undo unknown
            const after = await client.getProjectLocalChanges(projectId, moduleName).catch(() => undefined)
            if (!after) {
                return formatResult({
                    restored: historyId,
                    note: 'The history could not be read after the restore: openl_list_project_local_changes lists the version that undoes it.',
                })
            }
            const undo = after.find(({ id, current }) => !current && !before.has(id))?.id

            return formatResult({ restored: historyId, undo, ...(undone.length > 0 ? { undone } : {}) })
        },
    })
}

/**
 * What the last version of the history misses: it takes a workbook when a table is written in Studio, not when Excel or
 * a file tool writes the file.
 */
const NOT_COMPARED = 'An edit made in Excel, or a workbook uploaded or written as a file, after the last table edit in Studio is not compared: openl_get_table reads the table as it is.'

/** How an agent brings back what a version holds of a table, by what became of the table since. */
function bringBackHint(status: Types.ComparisonNodeView['status']): string {
    switch (status) {
        case 'added':
            return 'The version holds no table of this header: a table listed as removed may be its earlier form.'
        case 'removed':
            return 'No table has this header now: unless one listed as added took its place, openl_create_project_table creates it again. (merged) is a cell a merge covers.'
        default:
            return 'The version holds what stands before an arrow: openl_edit_table brings it back.'
    }
}

/** What a version of the history of a module is asked for. */
interface VersionRequest {
    projectId: string
    module: string
    historyId: string
    /** A table changed since the version, by its name as the tables are listed: its changes are told. */
    table?: string
    /** Changes of the table on a page; without it they fill an answer. */
    limit?: number
    offset: number
}

/**
 * What changed in a module since a version of its history: the tables a restore to it would change, those it holds
 * otherwise than now, or the changes of the one table named, cell by cell.
 */
async function changesSince(
    client: OpenLClient,
    { projectId, module, historyId, table, limit, offset }: VersionRequest,
    extra: ToolHandlerExtra | undefined
): Promise<string> {
    const current = (await client.getProjectLocalChanges(projectId, module)).find((change) => change.current)?.id
    if (current === undefined) {
        return `The history of ${module} marks no current version, so a restore to ${historyId} cannot be compared with ` +
            'it: no preview can tell what the restore changes.'
    }
    if (current === historyId) {
        return `${historyId} is the last version of the history of ${module}: nothing later to compare. ${NOT_COMPARED}`
    }
    const start = (): Promise<string> => client.compareLocalVersions(projectId, module, historyId, current)
    if (table !== undefined) {
        return withComparison(client, start, (comparison, id) => {
            const changed = tableNamed(changedTablesOf(comparison), table, module, NOT_COMPARED)
            // The notes are told once, with the first page
            const head = [
                `${module}: version ${historyId} → the last version of the history`,
                ...(offset === 0 ? [NOT_COMPARED, bringBackHint(changed.table.status)] : []),
            ]
            return changesOfTable(client, id, changed, { limit, offset }, head, extra)
        }, extra)
    }
    const changed = await changedTables(client, start, extra)
    if (changed.length === 0) {
        return `A restore of ${module} to ${historyId} changes no table: the last version of the history holds the same. ${NOT_COMPARED}`
    }
    // The status reads from the version restored to the current one: what the restore undoes
    const [header, separator, ...rows] = markdownTable(changed, [
        { header: 'sheet', value: (row) => row.sheet },
        { header: 'table', value: (row) => row.table },
        { header: 'since the version', value: (row) => row.status },
    ]).split('\n')
    // A rework of a large module changes hundreds of tables: the rows are cut to the size of an answer
    return fitLines({
        head: [
            `A restore of ${module} to ${historyId} changes ${formatCount(changed.length, 'table')}; ` +
                "'added' is a table the restore removes, 'removed' one it brings back.",
            '',
            header,
            separator,
        ],
        lines: rows,
        tail: ['', `The changed cells of a table, with their old values: name it in table as listed. ${NOT_COMPARED}`],
        more: (left) => `\n… ${formatCount(left, 'more table')}.`,
    })
}
