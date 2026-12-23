import apiCall, {
    ApiHttpError,
    EmptyError,
    fieldErrorsOf,
    ForbiddenError,
    hasErrorCode,
    NotFoundError,
    isApiHttpError,
    notifyLoadFailure,
    readTaskResult,
    WORKSPACE_CHANGED_EVENT,
} from 'services/apiCall'
import { isStillRunning, ResultNotReadyError } from 'services/taskResult'
import { CLIENT_ID } from 'services/clientId'
import { ExactNumber } from 'utils/exactJson'
import { notification } from 'antd'
import * as storeModule from 'store'

vi.mock('store', () => {
    const appStoreState = {
        setShowLogin: vi.fn(),
        setShowForbidden: vi.fn(),
        setShowNotFound: vi.fn(),
        setShowServerError: vi.fn(),
    }
    return {
        __appStoreState: appStoreState,
        useAppStore: {
            getState: () => appStoreState,
        },
    }
})

vi.mock('services/config', () => ({
    __esModule: true,
    default: { CONTEXT: '/ctx', API_ROOT: '/ctx/rest' },
}))

vi.mock('antd', () => ({
    notification: {
        error: vi.fn(),
        warning: vi.fn(),
        success: vi.fn(),
    },
}))

describe('apiCall', () => {
    const fetchMock = vi.fn()
    const { __appStoreState } = storeModule as unknown as { __appStoreState: Record<string, ReturnType<typeof vi.fn>> }

    beforeEach(() => {
        vi.clearAllMocks()
        ;(global as any).fetch = fetchMock
    })

    const mockResponse = ({
        status,
        contentType = status === 204 ? '' : 'application/json',
        jsonData,
        textData = '',
        blobData = new Blob(['blob']),
    }: {
        status: number
        contentType?: string
        jsonData?: unknown
        textData?: string
        blobData?: Blob
    }) =>
        ({
            status,
            headers: {
                get: (name: string) => (name === 'Content-Type' ? contentType : null),
            },
            json: vi.fn().mockImplementation(async () => {
                if (jsonData instanceof Error) {
                    throw jsonData
                }
                return jsonData
            }),
            text: vi.fn().mockResolvedValue(
                jsonData === undefined || jsonData instanceof Error ? textData : JSON.stringify(jsonData)
            ),
            blob: vi.fn().mockResolvedValue(blobData),
            clone() {
                return this
            },
        }) as unknown as Response

    describe('refused for another project of the session', () => {
        const refused = () => mockResponse({
            status: 409,
            jsonData: { code: 'openl.error.409.project.replaced.message', message: 'Repeat the request.' },
        })

        it('repeats the request once and answers with the second response', async () => {
            fetchMock.mockResolvedValueOnce(refused())
            fetchMock.mockResolvedValueOnce(mockResponse({ status: 200, jsonData: { ok: 1 } }))

            await expect(apiCall('/tables', { method: 'POST', body: '{}' }, { throwError: true }))
                .resolves.toEqual({ ok: 1 })

            expect(fetchMock).toHaveBeenCalledTimes(2)
            expect(fetchMock.mock.calls[1]).toEqual(fetchMock.mock.calls[0])
        })

        it('reports the second refusal', async () => {
            fetchMock.mockResolvedValueOnce(refused())
            fetchMock.mockResolvedValueOnce(refused())

            await expect(apiCall('/tables', undefined, { throwError: true })).rejects.toMatchObject({
                status: 409,
                message: 'Repeat the request.',
            })

            expect(fetchMock).toHaveBeenCalledTimes(2)
        })

        it('does not repeat a request refused for another reason', async () => {
            const locked = { code: 'other', message: 'Locked' }
            fetchMock.mockResolvedValueOnce(mockResponse({ status: 409, jsonData: locked }))

            await expect(apiCall('/tables', undefined, { throwError: true }))
                .rejects.toMatchObject({ message: 'Locked' })

            expect(fetchMock).toHaveBeenCalledTimes(1)
        })
    })

    it('addresses the request to the deployment context plus the API prefix', async () => {
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 200, jsonData: {} }))

        await apiCall('/projects')

        expect(fetchMock).toHaveBeenCalledWith('/ctx/rest/projects', expect.anything())
    })

    it('throws ApiHttpError with status and payload for 500 JSON errors', async () => {
        fetchMock.mockResolvedValueOnce(
            mockResponse({
                status: 500,
                jsonData: { message: 'Backend failed', code: 'E500' },
            })
        )

        await expect(apiCall('/test', undefined, { throwError: true })).rejects.toMatchObject({
            name: 'ApiHttpError',
            status: 500,
            message: 'Backend failed',
            payload: { message: 'Backend failed', code: 'E500' },
        })

        expect(__appStoreState['setShowServerError']).toHaveBeenCalledTimes(1)
    })

    it('throws ApiHttpError with fallback message for non-JSON non-404 errors', async () => {
        fetchMock.mockResolvedValueOnce(
            mockResponse({
                status: 502,
                contentType: 'text/plain',
                textData: 'Bad gateway',
            })
        )

        const error = await apiCall('/test', undefined, { throwError: true }).catch((e) => e)

        expect(error).toBeInstanceOf(ApiHttpError)
        expect(error.status).toBe(502)
        expect(error.message).toBe('Something went wrong on API server!')
        expect(error.payload).toBeUndefined()
    })

    it('keeps NotFoundError behavior for 404 responses', async () => {
        fetchMock.mockResolvedValueOnce(
            mockResponse({
                status: 404,
                jsonData: { message: 'No trace yet' },
            })
        )

        await expect(apiCall('/missing', undefined, { throwError: true })).rejects.toBeInstanceOf(NotFoundError)
        expect(__appStoreState['setShowNotFound']).toHaveBeenCalledTimes(1)
    })

    it.each([
        [404, NotFoundError, 'openl.error.404.project.module.identifier.message'],
        [403, ForbiddenError, 'openl.error.403.default.message'],
    ])('keeps the body of a %i, whose code tells what was refused', async (status, kind, code) => {
        const body = { code, message: 'Refused' }
        fetchMock.mockResolvedValueOnce(mockResponse({ status, jsonData: body }))

        const error = await apiCall('/refused', undefined, { throwError: true, suppressErrorPages: true })
            .catch((refused: unknown) => refused) as ApiHttpError

        expect(error).toBeInstanceOf(kind)
        expect(error.message).toBe('Refused')
        expect(error.payload).toEqual(body)
        expect(hasErrorCode(error, code)).toBe(true)
        expect(hasErrorCode(error, 'openl.error.404.project.identifier.message')).toBe(false)
    })

    it('throws forbidden without showing the global page when error pages are suppressed', async () => {
        fetchMock.mockResolvedValueOnce(
            mockResponse({
                status: 403,
                jsonData: { message: 'No access to this project' },
            })
        )

        await expect(apiCall('/restricted', undefined, {
            throwError: true,
            suppressErrorPages: true,
        })).rejects.toMatchObject({
            name: 'ForbiddenError',
            status: 403,
            message: 'No access to this project',
        })

        expect(__appStoreState['setShowForbidden']).not.toHaveBeenCalled()
    })

    it('recognizes ApiHttpError via type guard', () => {
        const httpError = new ApiHttpError(409, 'Conflict', { id: 1 })
        expect(isApiHttpError(httpError)).toBe(true)
        expect(isApiHttpError(new Error('plain error'))).toBe(false)
        expect(isApiHttpError({ status: 409, message: 'fake' })).toBe(false)
    })

    it('reads a number a double does not hold with every digit', async () => {
        const textData = '{"value":2.000000000000000005,"count":2}'
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 200, textData }))

        await expect(apiCall('/trace/value', undefined, { throwError: true }))
            .resolves.toStrictEqual({ value: new ExactNumber('2.000000000000000005'), count: 2 })
    })

    it('returns the raw response when responseType is response', async () => {
        const response = mockResponse({ status: 200, jsonData: { ok: true } })
        fetchMock.mockResolvedValueOnce(response)

        await expect(apiCall('/raw', undefined, {
            throwError: true,
            responseType: 'response',
        })).resolves.toBe(response)
    })

    describe('readTaskResult', () => {
        const OPTIONS = { throwError: true, suppressErrorPages: true }

        it('hands back the response of a result that is there', async () => {
            const response = mockResponse({ status: 200, jsonData: { tableName: 'Premium' } })
            fetchMock.mockResolvedValueOnce(response)

            await expect(readTaskResult('/run/result', undefined, OPTIONS)).resolves.toBe(response)
        })

        it('raises the accepted answer of a task still going on as "not ready"', async () => {
            // Accepted, not refused: the browser logs no error while the screen waits for the task to end.
            fetchMock.mockResolvedValueOnce(mockResponse({ status: 202, jsonData: { status: 'notReady' } }))

            const read = readTaskResult('/run/result', undefined, OPTIONS)

            await expect(read).rejects.toBeInstanceOf(ResultNotReadyError)
            await expect(read).rejects.toSatisfy(isStillRunning)
        })

        it('lets any other failure through as it is', async () => {
            fetchMock.mockResolvedValueOnce(mockResponse({ status: 404, jsonData: { message: 'no run' } }))

            const read = readTaskResult('/run/result', undefined, OPTIONS)

            await expect(read).rejects.toBeInstanceOf(NotFoundError)
            await expect(read).rejects.toSatisfy(failure => !isStillRunning(failure))
        })
    })

    it('returns a blob when responseType is blob', async () => {
        const blob = new Blob(['binary'])
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 200, blobData: blob }))

        await expect(apiCall('/download', undefined, {
            throwError: true,
            responseType: 'blob',
        })).resolves.toBe(blob)
    })

    it('returns true for 204 responses and empty text bodies by default', async () => {
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 204, contentType: 'text/plain' }))
        await expect(apiCall('/empty', undefined, { throwError: true })).resolves.toBe(true)

        fetchMock.mockResolvedValueOnce(mockResponse({
            status: 200,
            contentType: 'text/plain',
            textData: '',
        }))
        await expect(apiCall('/blank.txt', undefined, { throwError: true })).resolves.toBe(true)
    })

    it('opens the login page on 401 without rethrowing by default', async () => {
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 401 }))

        await expect(apiCall('/secure')).resolves.toBeUndefined()
        expect(__appStoreState['setShowLogin']).toHaveBeenCalledTimes(1)
        expect(notification.error).not.toHaveBeenCalled()
    })

    it('still redirects to login on 401 even when error pages are suppressed', async () => {
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 401 }))

        // suppressErrorPages governs the expected 403/404/500 content pages a caller handles locally; an
        // expired session must always send the user to login, so the flag does not apply to 401.
        await expect(apiCall('/secure', undefined, {
            throwError: true,
            suppressErrorPages: true,
        })).rejects.toBeInstanceOf(EmptyError)
        expect(__appStoreState['setShowLogin']).toHaveBeenCalledTimes(1)
    })

    it('throws joined field validation messages for structured API errors', async () => {
        fetchMock.mockResolvedValueOnce(
            mockResponse({
                status: 400,
                jsonData: {
                    fields: [
                        { message: 'Name is required' },
                        { message: 'Path is invalid' },
                    ],
                },
            })
        )

        await expect(apiCall('/invalid', undefined, { throwError: true })).rejects.toThrow(
            'Name is required\nPath is invalid'
        )
    })

    it('keeps the status and the refused fields of a structured API error', async () => {
        fetchMock.mockResolvedValueOnce(
            mockResponse({
                status: 400,
                jsonData: {
                    message: 'Bad Request',
                    fields: [
                        { field: 'deploymentName', message: ' Name cannot contain forbidden characters ' },
                        { message: 'The request is incomplete' },
                        { field: 'comment', message: '' },
                    ],
                },
            })
        )

        const error = await apiCall('/deployments', undefined, { throwError: true }).catch((e: unknown) => e)

        expect(isApiHttpError(error)).toBe(true)
        expect((error as ApiHttpError).status).toBe(400)
        expect(fieldErrorsOf(error)).toEqual([
            { field: 'deploymentName', message: 'Name cannot contain forbidden characters' },
            { field: undefined, message: 'The request is incomplete' },
        ])
    })

    it('names no refused fields for an error that carries none', () => {
        expect(fieldErrorsOf(new Error('offline'))).toEqual([])
        expect(fieldErrorsOf(new ApiHttpError(409, 'Conflict', { message: 'Conflict' }))).toEqual([])
    })

    it('shows a notification for unexpected errors when throwError is false', async () => {
        fetchMock.mockResolvedValueOnce(
            mockResponse({
                status: 400,
                jsonData: { message: 'Bad request' },
            })
        )

        await apiCall('/bad')
        expect(notification.error).toHaveBeenCalledWith({ title: 'Bad request' })
    })

    it('shows what a refused form says, without the name of the error class', async () => {
        fetchMock.mockResolvedValueOnce(
            mockResponse({
                status: 400,
                jsonData: { fields: [{ field: 'name', message: 'Name is required' }] },
            })
        )

        await apiCall('/invalid')
        expect(notification.error).toHaveBeenCalledWith({ title: 'Name is required' })
    })

    describe('notifyLoadFailure', () => {
        it('reports a failed read under the title it was given', () => {
            notifyLoadFailure('Failed to load the project', new Error('offline'))

            expect(notification.error).toHaveBeenCalledWith({
                title: 'Failed to load the project',
                description: 'offline',
            })
        })

        // An expired session already draws the login prompt; a blank-bodied toast over it says nothing.
        it('stays quiet when the session has expired', () => {
            notifyLoadFailure('Failed to load the project', new EmptyError())

            expect(notification.error).not.toHaveBeenCalled()
        })

        it('tells the failure where the screen asks, and the expired session nowhere', () => {
            const popups = { error: vi.fn() }

            notifyLoadFailure('Failed to save', new Error('locked'), popups)
            notifyLoadFailure('Failed to save', new EmptyError(), popups)

            expect(popups.error.mock.calls).toEqual([[{ title: 'Failed to save', description: 'locked' }]])
            expect(notification.error).not.toHaveBeenCalled()
        })
    })

    it('announces a change of the server state, so what other screens cached is read again', async () => {
        const changed = vi.fn()
        window.addEventListener(WORKSPACE_CHANGED_EVENT, changed)

        fetchMock.mockResolvedValueOnce(mockResponse({ status: 204 }))
        await apiCall('/projects/p1', { method: 'DELETE' }, { throwError: true })
        expect(changed).toHaveBeenCalledTimes(1)

        // A read changes nothing, and a rejected write changed nothing either.
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 200, jsonData: { content: [] } }))
        await apiCall('/projects', undefined, { throwError: true })
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 409, jsonData: { message: 'nope' } }))
        await apiCall('/projects/p1', { method: 'DELETE' }).catch(() => {})

        expect(changed).toHaveBeenCalledTimes(1)
        window.removeEventListener(WORKSPACE_CHANGED_EVENT, changed)
    })

    it('names this tab on a change it makes, so it can recognise the ping that echoes it', async () => {
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 204 }))
        await apiCall('/projects/p1', { method: 'PATCH', headers: { 'Content-Type': 'application/json' } },
            { throwError: true })

        const headers = new Headers(fetchMock.mock.calls[0]![1].headers)
        expect(headers.get('X-OpenL-Client-Id')).toBe(CLIENT_ID)
        // The caller's own headers survive.
        expect(headers.get('Content-Type')).toBe('application/json')

        // A read changes nothing, so no ping can echo it.
        fetchMock.mockResolvedValueOnce(mockResponse({ status: 200, jsonData: {} }))
        await apiCall('/projects', undefined, { throwError: true })
        expect(new Headers(fetchMock.mock.calls[1]![1].headers).get('X-OpenL-Client-Id')).toBeNull()
    })

    it('falls back to the default forbidden message when the body is not JSON', async () => {
        fetchMock.mockResolvedValueOnce(
            mockResponse({
                status: 403,
                contentType: 'text/plain',
                textData: 'plain forbidden',
            })
        )

        await expect(apiCall('/restricted', undefined, { throwError: true })).rejects.toMatchObject({
            name: 'ForbiddenError',
            message: 'Forbidden! You do not have permission to access this resource.',
        })
    })
})
