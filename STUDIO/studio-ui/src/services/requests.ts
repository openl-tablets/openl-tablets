type Method = 'POST' | 'PUT' | 'PATCH' | 'DELETE'

const send = (method: Method, contentType: string, value: unknown): RequestInit => ({
    method,
    headers: { 'Content-Type': contentType },
    body: JSON.stringify(value),
})

/** The parameters of a request that sends a value to the server as JSON. */
export const jsonRequest = (method: Method, value: unknown): RequestInit => send(method, 'application/json', value)

/**
 * The parameters of a request that changes a part of a resource: the fields the value names are replaced, the
 * ones it sets to `null` are removed and the rest stay as they are (JSON Merge Patch).
 */
export const mergePatch = (value: unknown): RequestInit => send('PATCH', 'application/merge-patch+json', value)
