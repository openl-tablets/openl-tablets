/**
 * The end of every table write: an update or a creation (`table-handlers.ts`), a property change or a copy
 * (`table-workflow-handlers.ts`), and an edit of the raw source (`table-action-handlers.ts`).
 *
 * Studio keeps the id of a table while it stays the same table: a move keeps it,
 * and only a rename, or a change of the table's `id` property, gives it a new one,
 * which the write answers. Studio also serves an id from before a rename under the
 * new one, and answers 410 for a deleted table, so the server keeps no ids of its
 * own.
 */

import type { OpenLClient } from '../client.js'
import type { RawTableView } from '../types.js'
import { formatResult, type ToolResponse } from './common.js'


/** The compile message Studio gives a lookup whose inputs are all vertical. */
const NO_HORIZONTAL_INPUT = 'No input parameter found for horizontal condition'

/** What the answer of a write adds to that message: the table type of such a lookup. */
const ONE_INPUT_LOOKUP =
    'A SmartLookup or SimpleLookup takes a horizontal input: a lookup of one input, or of vertical inputs only, is a SmartRules or SimpleRules table.'
/**
 * Read a table back after a write, with the messages of its compilation.
 *
 * Studio compiles the written module when the table is read, while automatic compilation is on; with it off, a read
 * compiles nothing, and the messages are those of the compilation before the write. Best-effort:
 * the edit has already been committed, so a failure here is swallowed (the
 * status simply refreshes on the next table read) and answered as undefined
 * so callers don't claim `recompileTriggered: true` falsely.
 */
async function readTableBack(
    client: OpenLClient,
    projectId: string,
    tableId: string
): Promise<RawTableView | undefined> {
    try {
        // A read of one row compiles the table as a read of all of it does
        return await client.getTable(projectId, tableId, { offset: 0, limit: 1 })
    } catch {
        // Best-effort: the edit already applied; compile status refreshes on next read.
        return undefined
    }
}

/**
 * The end of a write to a table that was there (update, property change and raw edits), whose old values the local
 * history holds: see {@link finishTableWrite}.
 *
 * @param args       the arguments of the edit: the table
 * @param reportedId the id Studio answered for the table, when the edit renamed it
 * @param editVerb   the verb of the write for its notes ("update", "edit")
 */
export async function finishTableEdit(
    client: OpenLClient,
    args: { projectId: string, tableId: string },
    reportedId: string | undefined,
    editVerb: string
): Promise<ToolResponse> {
    return finishTableWrite(client, args, reportedId ?? args.tableId, editVerb,
        'read the old values with openl_list_project_local_changes (historyId, table) and set them back')
}

/**
 * The end of a write that made a new table (creation and copy), which has no old values: see {@link finishTableWrite}.
 *
 * @param table    the new table
 * @param editVerb the verb of the write for its notes ("creation", "copy")
 */
export async function finishTableCreation(
    client: OpenLClient,
    table: { projectId: string, tableId: string },
    editVerb: string
): Promise<ToolResponse> {
    return finishTableWrite(client, table, table.tableId, editVerb, 'delete the table with openl_delete_table')
}

/**
 * Shared tail of the table-writing tools.
 *
 * Reads the table back to trigger the studio recompile (noting a failure with
 * the tool's own verb, e.g. "update"/"edit"), and answers the current `tableId` and its `version`, with the
 * `previousTableId` of a renamed table, `recompileTriggered: false` when the read failed and a `note` when present.
 * A failed edit throws, so the answer carries no success flag or message of its own.
 *
 * A table that does not compile after the edit is answered with `compiles: false`
 * and the `errors` of its compilation, each led by the cell it points to: the edit was applied, but the table needs
 * a fix.
 *
 * @param written   the table as the write named it
 * @param currentId the id the table has after the write
 * @param editVerb  the verb of the write for its notes
 * @param undo      how an agent undoes the write when the table does not compile after it
 */
async function finishTableWrite(
    client: OpenLClient,
    { projectId, tableId: requestedId }: { projectId: string, tableId: string },
    currentId: string,
    editVerb: string,
    undo: string
): Promise<ToolResponse> {
    const notes: string[] = []
    const idChanged = currentId !== requestedId
    if (idChanged) {
        notes.push(
            `The table is now known by the id '${currentId}', no longer '${requestedId}'. Use 'tableId' from this response for subsequent calls.`
        )
    }

    // Reading the table back makes openl_project_status reflect the change while automatic compilation is on
    const table = await readTableBack(client, projectId, currentId)
    const recompileTriggered = table !== undefined
    if (!recompileTriggered) {
        notes.push(
            `The table could not be read back under id '${currentId}', but the ${editVerb} WAS applied. Run openl_project_status to see whether the project compiles.`
        )
    }
    // An error names the cell it points to, the one to fix, when it points to one
    const errors = (table?.messages ?? [])
        .filter((item) => item.severity === 'ERROR')
        .map((item) => {
            const cell = item.location?.cell
            return typeof cell === 'string' ? `${cell}: ${item.summary ?? ''}` : item.summary ?? ''
        })
    if (errors.length > 0) {
        notes.push(`The table does NOT compile after the ${editVerb}, which WAS applied: fix the errors, or ${undo}.`)
    }
    if (errors.some((error) => error.includes(NO_HORIZONTAL_INPUT))) {
        notes.push(ONE_INPUT_LOOKUP)
    }

    return formatResult({
        tableId: currentId,
        ...(table?.version === undefined ? {} : { version: table.version }),
        ...(idChanged ? { previousTableId: requestedId } : {}),
        ...(recompileTriggered ? {} : { recompileTriggered }),
        ...(errors.length > 0 ? { compiles: false, errors } : {}),
        ...(notes.length > 0 ? { note: notes.join(' ') } : {}),
    })
}
