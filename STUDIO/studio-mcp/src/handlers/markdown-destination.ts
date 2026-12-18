/**
 * Where an agent may write a new table: an Excel module, and a module of Markdown files only while the experimental
 * Markdown tables of OpenL Studio are on, `supportedFeatures.markdownTables` of `GET /settings`.
 *
 * Markdown modules are an internal format of OpenL Tablets, kept for its own tests and evaluations: agents create
 * Excel tables. The REST API of Studio takes either destination; the edit tools change the tables a project already
 * keeps in Markdown files either way.
 *
 * @author Yury Molchan
 */

import { ProtocolError, ProtocolErrorCode } from '@modelcontextprotocol/server'
import type { OpenLClient } from '../client.js'

/** What the engine reads as a workbook, as `org.openl.util.FileTypeHelper` tells it. */
const WORKBOOK = /\.(xlsx|xls|xlsm)$/i

/**
 * Refuse a new table of a module of Markdown files while the experimental Markdown tables are off.
 *
 * The destination is the new module at `modulePath` when it is given, else the module named `module`. A module the
 * project does not declare, or declares with no path, is left for Studio to answer. Studio is asked for its settings
 * only when the destination is a module of Markdown files.
 */
export async function checkNewTableDestination(
    client: OpenLClient,
    projectId: string,
    module: string,
    modulePath?: string
): Promise<void> {
    const path = modulePath ?? (await client.listProjectModules(projectId)).find((declared) => declared.name === module)?.path
    if (!path || WORKBOOK.test(path) || (await client.getSettings()).supportedFeatures?.markdownTables) {
        return
    }
    throw new ProtocolError(
        ProtocolErrorCode.InvalidParams,
        `Module '${module}' is a folder of Markdown files, an internal format of OpenL Tablets: agents create tables ` +
            'in Excel modules only, unless the administrator turns on the experimental "Create tables in Markdown ' +
            'files" setting of OpenL Studio. Use an Excel module, or a new .xlsx one with modulePath. Nothing was written.'
    )
}
