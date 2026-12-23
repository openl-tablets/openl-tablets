import { notification } from './popups'
import CONFIG from './config'
import { errorMessage } from '../utils/errorMessage'
import { parseJson } from '../utils/exactJson'
import { CLIENT_ID, CLIENT_ID_HEADER } from './clientId'
import { ResultNotReadyError } from './taskResult'
import { useAppStore } from 'store'

/**
 * The code of a request refused because another project of the same session was opened while this one was compiled. The
 * server refuses only a request that has changed nothing.
 */
const PROJECT_REPLACED = 'openl.error.409.project.replaced.message'

/** The status a result endpoint answers with while the task producing the result goes on. */
const ACCEPTED = 202

const fetchInitialConfig = {
    method: 'GET',
    headers: new Headers(),
}

class EmptyError extends Error {
    constructor() {
        super('')
        this.name = 'EmptyError'
    }
}

class ApiHttpError extends Error {
    status: number
    payload?: unknown

    constructor(status: number, message: string, payload?: unknown) {
        super(message)
        this.name = 'ApiHttpError'
        this.status = status
        this.payload = payload
    }
}

class NotFoundError extends ApiHttpError {
    constructor(message?: string, payload?: unknown) {
        super(404, message || 'Not found', payload)
        this.name = 'NotFoundError'
    }
}

class ForbiddenError extends ApiHttpError {
    constructor(message = 'Forbidden', payload?: unknown) {
        super(403, message, payload)
        this.name = 'ForbiddenError'
    }
}

const appStore = useAppStore.getState()

/**
 * Announced after a request changed something on the server.
 *
 * Screens and services cache what they read — the projects snapshot above all. A change makes those
 * caches stale wherever it was made, so it is announced once here instead of every caller having to
 * remember which other screen it just invalidated.
 */
export const WORKSPACE_CHANGED_EVENT = 'openl:workspace-changed'

/** Whether the response body is JSON, per its Content-Type. */
const isJsonResponse = (response: Response): boolean => {
    const contentType = response.headers.get('Content-Type')
    return Boolean(contentType?.includes('application/json'))
}

export interface ApiCallOptions {
    throwError?: boolean
    suppressErrorPages?: boolean // If true, don't show error pages (404, 403, 500) - useful when 404 is expected
    responseType?: 'auto' | 'blob' | 'response'
    // If true, a successful non-GET does NOT signal a workspace change. Set it on a POST that reads rather
    // than mutates (a merge check, a debugger step) so it does not needlessly drop the projects snapshot.
    skipWorkspaceEvent?: boolean
}

const tryParseJsonBody = async (response: Response): Promise<unknown> => {
    if (!isJsonResponse(response)) {
        return undefined
    }
    try {
        return await response.json()
    } catch {
        return undefined
    }
}

const getErrorMessage = (payload: unknown, fallbackMessage: string): string => {
    if (payload && typeof payload === 'object' && 'message' in payload) {
        const message = (payload as { message?: unknown }).message
        if (typeof message === 'string' && message.trim() !== '') {
            return message
        }
    }
    return fallbackMessage
}

const isApiHttpError = (error: unknown): error is ApiHttpError =>
    error instanceof ApiHttpError

/** The code the server names an error by, or undefined when the body carries none. */
const errorCodeOf = (payload: unknown): unknown =>
    typeof payload === 'object' && payload !== null && 'code' in payload ? payload.code : undefined

/** Whether a request failed with an error the server names by one of the codes, as `openl.error.404.table.message`. */
const hasErrorCode = (error: unknown, ...codes: string[]): boolean => {
    const code = isApiHttpError(error) ? errorCodeOf(error.payload) : undefined
    return typeof code === 'string' && codes.includes(code)
}

/** Reads a successful response as the caller asked for, or as what its body holds. */
const readResponse = async (response: Response, opts: ApiCallOptions) => {
    if (opts.responseType === 'response') {
        return response
    }
    if (opts.responseType === 'blob') {
        return response.blob()
    }
    if (isJsonResponse(response)) {
        return parseJson(await response.text())
    }
    // For 204 No Content or responses without body
    if (response.status === 204) {
        return true
    }
    const text = await response.text()
    return text || true
}

/** A field of a request the server refused, and why. */
export interface FieldError {
    field?: string | undefined
    message: string
}

/** The fields an answer names as refused, each with its message. */
const fieldsOf = (payload: unknown): FieldError[] => {
    const fields = payload && typeof payload === 'object' && 'fields' in payload
        ? payload.fields
        : undefined
    return (Array.isArray(fields) ? fields : [])
        .map(({ field, message }: { field?: unknown, message?: unknown }) => ({
            field: typeof field === 'string' ? field : undefined,
            message: typeof message === 'string' ? message.trim() : '',
        }))
        .filter(({ message }) => message !== '')
}

/** The fields a refused request names in its answer, each with its message; none for any other error. */
const fieldErrorsOf = (error: unknown): FieldError[] => (isApiHttpError(error) ? fieldsOf(error.payload) : [])

/**
 * The error of a failed response whose status has no error page.
 *
 * A rejected form names its invalid fields: their messages make the message of the error, and the fields
 * themselves stay in its payload ({@link fieldErrorsOf}).
 */
const responseError = (status: number, payload: unknown): Error => {
    const fields = fieldsOf(payload)
    const message = fields.length > 0
        ? fields.map(({ message: refused }) => refused).join('\n')
        : getErrorMessage(payload, 'Something went wrong on API server!')
    return new ApiHttpError(status, message, payload)
}

/** Raises the error a failed response stands for, after asking for the error page its status calls for. */
const throwResponseError = async (response: Response, opts: ApiCallOptions): Promise<never> => {
    const { status } = response
    if (status === 401) {
        // A 401 means the session is gone (expired or invalidated): the whole app is unusable, so
        // always redirect to login. suppressErrorPages only governs the expected 403/404/500 content
        // pages a caller handles locally — it must never swallow an authentication failure.
        appStore.setShowLogin(true)
        throw new EmptyError()
    }
    // The body is kept with every error: its code tells what failed — a project, a module, a table not found.
    const payload = await tryParseJsonBody(response)
    if (status === 403) {
        if (!opts.suppressErrorPages) {
            appStore.setShowForbidden(true)
        }
        throw new ForbiddenError(
            getErrorMessage(payload, 'Forbidden! You do not have permission to access this resource.'),
            payload
        )
    } else if (status === 404) {
        if (!opts.suppressErrorPages) {
            appStore.setShowNotFound(true)
        }
        throw new NotFoundError(getErrorMessage(payload, 'Not found'), payload)
    } else if (status === 500) {
        if (!opts.suppressErrorPages) {
            appStore.setShowServerError(true)
        }
        throw new ApiHttpError(
            status,
            getErrorMessage(payload, 'Internal server error! Please try again later.'),
            payload
        )
    }
    throw responseError(status, payload)
}

/**
 * Sends the request, and sends it once more when it was refused for another project of the session. The second one
 * waits for its turn on the server, so the reader never sees the first refusal.
 */
const send = async (url: string, params: RequestInit): Promise<Response> => {
    const response = await fetch(url, params)
    if (response.status !== 409) {
        return response
    }
    const payload = await tryParseJsonBody(response.clone())
    return errorCodeOf(payload) === PROJECT_REPLACED ? fetch(url, params) : response
}

const apiCall = async (
    url: string,
    params?: RequestInit,
    opts: ApiCallOptions = {}
) => {

    const responseParams = {
        ...fetchInitialConfig,
        ...params,
    }
    const mutating = (responseParams.method ?? 'GET').toUpperCase() !== 'GET'
    const changing = mutating && !opts.skipWorkspaceEvent
    if (changing) {
        // The change this request makes pings every session of the user back. Naming the tab that
        // asked for it lets this one recognise its own echo instead of re-reading what it just read.
        // A call that only reads is left unnamed: it must not make this tab the presumed author of
        // whatever else happens next.
        const headers = new Headers(responseParams.headers)
        headers.set(CLIENT_ID_HEADER, CLIENT_ID)
        responseParams.headers = headers
    }

    return send(`${CONFIG.API_ROOT}${url}`, responseParams)
        .then(response => {
            const { status } = response
            if (status >= 200 && status < 300) {
                if (changing) {
                    window.dispatchEvent(new Event(WORKSPACE_CHANGED_EVENT))
                }
                return readResponse(response, opts)
            }
            return throwResponseError(response, opts)
        })
        .catch(error => {
            if (opts.throwError) {
                throw error
            } else if (error instanceof EmptyError) {
                // An expired session is answered by the login prompt; a toast would only cover it with a blank one.
            } else if (error instanceof Error) {
                // What went wrong, without the name of the class that carries it.
                notification.error({ title: error.message })
            }
        })
}

/** Coerce an unknown API response to an array, defaulting to empty when it is not one. */
export const asArray = <T>(value: unknown): T[] => (Array.isArray(value) ? value : [])

/**
 * Options for a request whose failure the caller reports itself: a read, or a write started from a dialog.
 *
 * <p>Without them a 403, 404 or 500 also flips the application store and paints the full-page error screen
 * over whatever the user was doing, so a locally handled failure would be reported twice.
 */
export const LOCAL_LOAD_API_OPTIONS = { throwError: true, suppressErrorPages: true } satisfies ApiCallOptions

/**
 * Reports a request that failed under {@link LOCAL_LOAD_API_OPTIONS}, which leave the reporting to the caller: a read,
 * or a write started from a dialog.
 *
 * <p>An expired session is not reported: the request layer answers it by asking for a new login, and its
 * error carries no message, so a toast would only cover that prompt with a blank one.
 *
 * @param title what could not be read or done, already translated
 * @param popups where the failure is told: the notifications of the screen, or those of the application by default
 */
export const notifyLoadFailure = (
    title: string,
    error: unknown,
    popups: Pick<typeof notification, 'error'> = notification
): void => {
    if (!(error instanceof EmptyError)) {
        popups.error({ title, description: errorMessage(error) })
    }
}

/**
 * Reads what a task produced, from an endpoint that accepts the request while the task goes on.
 *
 * <p>Such an endpoint answers `202 Accepted` with `{ "status": "notReady" }` until the task - a run, a test
 * run, a benchmark, a comparison - has ended. That answer is raised as a {@link ResultNotReadyError}, so a
 * caller waits it out the way it waits for the task itself; the response of a result that is there is
 * handed back to be read as JSON or as a file.
 */
export const readTaskResult = async (
    url: string,
    params: RequestInit | undefined,
    options: ApiCallOptions
): Promise<Response> => {
    const response = await apiCall(url, params, { ...options, responseType: 'response' }) as Response
    if (response.status === ACCEPTED) {
        throw new ResultNotReadyError()
    }
    return response
}

export { ApiHttpError, NotFoundError, EmptyError, ForbiddenError, isApiHttpError, hasErrorCode, fieldErrorsOf }
export default apiCall
