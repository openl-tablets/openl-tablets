const isRecord = (value: unknown): value is Record<string, unknown> =>
    typeof value === 'object' && value !== null && !Array.isArray(value)

/**
 * Names of the codes of every field of the runtime context of a project.
 *
 * The schema of the context carries them under `x-labels` of each field that takes codes: a built-in field, one
 * the project declares in its folder `business-properties`, and a built-in field the project gave a list of its
 * own. The form keeps no names of its own, so it shows what the project is configured with.
 */
export const runtimeContextLabelsOf = (schema: unknown): Record<string, Record<string, string>> => {
    const properties = isRecord(schema) && isRecord(schema['properties']) ? schema['properties'] : {}
    const declared = Object.entries(properties).flatMap(([field, described]) => {
        const labels = isRecord(described) ? described['x-labels'] : undefined
        return isRecord(labels) ? [[field, labels as Record<string, string>] as const] : []
    })
    return Object.fromEntries(declared)
}
