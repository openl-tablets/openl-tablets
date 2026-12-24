import { CLIENT_INFO_META_KEY, McpServer, type StandardSchemaWithJSON, type ToolAnnotations } from '@modelcontextprotocol/server'
import { SERVER_INFO, mcpToolName } from './constants.js'
import { registerAllTools, getAllTools, executeTool } from './handlers/index.js'
import type { OpenLClient } from './client.js'
import { SKILLS, SKILLS_OVERVIEW } from './skills.js'
import { traceToolCall } from './tool-telemetry.js'
import type { McpClientInfo } from './types.js'

/**
 * The name and the version of the client a request of the stateless protocol (2026-07-28) carries in its `_meta`
 * envelope, or nothing for a request of a session, which named its client when it opened.
 */
export function clientInfoOf(envelope: object | undefined): McpClientInfo | undefined {
    const info = (envelope as Record<string, unknown> | undefined)?.[CLIENT_INFO_META_KEY]
    if (typeof info !== 'object' || info === null || typeof (info as { name?: unknown }).name !== 'string') {
        return undefined
    }
    const { name, version } = info as { name: string, version?: unknown }
    return { name, version: typeof version === 'string' ? version : undefined }
}

/**
 * The schema a tool is registered with: it publishes the JSON Schema of the tool as it is, and passes the arguments
 * on as they came, since `executeTool` validates them with the hints and the hooks of each tool.
 */
function publishedSchema(inputSchema: Record<string, unknown>): StandardSchemaWithJSON {
    return {
        '~standard': {
            version: 1,
            vendor: 'studio-mcp',
            validate: (value) => ({ value }),
            jsonSchema: { input: () => inputSchema, output: () => inputSchema },
        },
    }
}

/**
 * The instructions a client gives its agent when it connects: how to work with OpenL Studio through the tools, in the
 * order a task takes, and the skills, which they name for the clients that do not list them through the skills
 * extension. Every client loads them once, where a tool of the same text would cost a call and its answer on every
 * later turn.
 */
const INSTRUCTIONS = `This server connects you to OpenL Studio, the IDE of the OpenL Tablets business rules engine. Rules \
live in Excel tables (decision tables, spreadsheets, datatypes, tests) inside versioned projects.

## How to work

1. Find the project with \`openl_list_projects\` (\`name\`). A tool opens a closed project itself; \
\`openl_open_project\` opens one on another branch or at a revision.
2. Before you change a project, read its guidance with \`openl_get_project_agent_context\`. Look up OpenL syntax, \
table types and functions with \`openl_list_guides\` and \`openl_get_guides\`, never from memory.
3. Find tables with \`openl_list_tables\` by \`name\`, \`kind\` or \`module\`; its \`text\` finds every table a \
value, key or message is used in, which a file search never does. Read a row of a large table with \
\`openl_get_table\` \`find\`, not page by page. \`openl_get_table_dependencies\` with \`direction: dependents\` \
finds what uses a table. Read and change \`i18n/message*.properties\` by key with \
\`openl_project_localization_messages\` and \`openl_project_localization_edit\`, not by their files.
4. Edit with \`openl_edit_table\`, several cells in one call with \`actions\`, passing the \`version\` the last read \
or edit answered. Then check \`compiles\` and \`errors\` in its answer, \`openl_project_status\`, and the tests \
with \`openl_run_project_tests\`. A compile error in one table makes the tables that use it fail too: fix the first \
error of the table you changed. Change properties with \`openl_set_table_properties\`, not as cells.
5. Before you save a change, create the project's own \`AGENTS.md\` when it has none, whatever the change. Update an \
existing one only when the change adds, removes or renames a rule, step, term or convention, never for a changed \
value, as the skill \`skill/project-guidance\` tells: the next task starts from it. \`openl_project_status\` with \
\`changes: true\` names the tables changed in the working copy since the last save, and \
\`openl_repository_project_revision_changes\` with a \`path\` and no \`revision\` what it changed in that file. To put \
back one value, read it with \`openl_list_project_local_changes\` (\`historyId\`, \`table\`) and set it with \
\`openl_edit_table\`; \`openl_restore_project_local_change\` undoes every later edit of the module: tell the user \
which first. Edits, and files written, copied, moved, deleted or uploaded, stay in the working copy \
until \`openl_save_project\` commits them, or are committed at once in a closed project: say so when \
you leave them unsaved. \
\`openl_deploy_project\` deploys. A project of the \`local\` repository, or edited in place, has no save: its edits \
are in its files already.

${SKILLS_OVERVIEW}`

/** The values MCP takes for an annotation a tool leaves out, which a tool publishes only to say otherwise. */
const ANNOTATION_DEFAULTS: Readonly<Record<string, boolean>> = {
    readOnlyHint: false,
    destructiveHint: true,
    idempotentHint: false,
    openWorldHint: true,
}

/** The annotations of a tool without those of the default value, which every agent would load for nothing. */
function withoutDefaults(annotations: ToolAnnotations | undefined): ToolAnnotations | undefined {
    return annotations && Object.fromEntries(Object.entries(annotations).filter(([key, value]) => ANNOTATION_DEFAULTS[key] !== value))
}

// The tools are the same for every server, so they are registered, and their wire names and configurations built,
// once, when the module loads.
registerAllTools()
const TOOLS = getAllTools().map(({ name, title, description, inputSchema, annotations }) => ({
    name,
    wireName: mcpToolName(name),
    config: { title, description, inputSchema: publishedSchema(inputSchema), annotations: withoutDefaults(annotations) },
}))


/**
 * Build an MCP server for one OpenL client. The caller attaches a transport.
 *
 * It serves every tool under its wire name, with the `openl_` namespace prefix, the registry holding bare names, and
 * the OpenL skills of `skills.ts`. A client picks the tools its agent uses. A tool's own failure (backend 4xx/5xx,
 * argument validation) reaches the calling agent as an `isError` result carrying the detailed, sanitized message
 * `executeTool` wraps it in, so the model can self-correct.
 */
export function createConfiguredServer(client: OpenLClient): McpServer {
    const server = new McpServer(
        {
            name: SERVER_INFO.NAME,
            version: SERVER_INFO.VERSION,
            description: SERVER_INFO.DESCRIPTION,
        },
        // The tools and the skills never change while the server runs
        {
            instructions: INSTRUCTIONS,
            capabilities: {
                tools: { listChanged: false },
                resources: { listChanged: false },
            },
        }
    )
    for (const { name, wireName, config } of TOOLS) {
        // Adapt the SDK context into the small stable shape the tool handlers need (AbortSignal, progress token,
        // notification sender).
        server.registerTool(
            wireName,
            config,
            (args, ctx) => {
                // A client of the stateless protocol names itself in each request; a session got the name when it opened
                client.callsFor(clientInfoOf(ctx.mcpReq.envelope))
                return traceToolCall(wireName, () => executeTool(name, args, client, {
                    signal: ctx.mcpReq.signal,
                    _meta: ctx.mcpReq._meta,
                    sendNotification: (notification) => ctx.mcpReq.notify(notification),
                }))
            }
        )
    }
    SKILLS.attach(server)

    return server
}
