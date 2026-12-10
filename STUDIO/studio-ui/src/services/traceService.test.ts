import traceService from 'services/traceService'
import apiCall, { ApiHttpError } from 'services/apiCall'
import type { MockedFunction } from 'vitest'

vi.mock('services/apiCall', async () => {
    const actual = await vi.importActual<typeof import('services/apiCall')>('services/apiCall')
    return {
        __esModule: true,
        ...actual,
        default: vi.fn(),
    }
})

vi.mock('services/config', () => ({
    __esModule: true,
    default: { CONTEXT: '/ctx', API_ROOT: '/ctx/rest' },
}))

describe('traceService retry behavior', () => {
    const mockApiCall = apiCall as MockedFunction<typeof apiCall>

    beforeEach(() => {
        vi.clearAllMocks()
        vi.useFakeTimers()
    })

    afterEach(() => {
        vi.useRealTimers()
    })

    it('retries transient ApiHttpError (503) and succeeds', async () => {
        mockApiCall
            .mockRejectedValueOnce(new ApiHttpError(503, 'Service unavailable'))
            .mockResolvedValueOnce({ status: 'suspended', frames: [] } as any)

        const promise = traceService.getStack('project-1')
        await vi.advanceTimersByTimeAsync(600)
        const result = await promise

        expect(result).toEqual({ status: 'suspended', frames: [] })
        expect(mockApiCall).toHaveBeenCalledTimes(2)
    })

    it('gives up on a network failure after three attempts, waiting longer before each', async () => {
        const offline = new TypeError('Failed to fetch')
        mockApiCall.mockRejectedValue(offline)

        const promise = traceService.getBreakpoints('project-1')
        const failed = expect(promise).rejects.toBe(offline)
        await vi.advanceTimersByTimeAsync(499)
        expect(mockApiCall).toHaveBeenCalledTimes(1)
        await vi.advanceTimersByTimeAsync(1)
        expect(mockApiCall).toHaveBeenCalledTimes(2)
        await vi.advanceTimersByTimeAsync(999)
        expect(mockApiCall).toHaveBeenCalledTimes(2)
        await vi.advanceTimersByTimeAsync(1)

        await failed
        expect(mockApiCall).toHaveBeenCalledTimes(3)
    })

    it('does not retry non-transient ApiHttpError (400)', async () => {
        mockApiCall.mockRejectedValueOnce(new ApiHttpError(400, 'Bad request'))

        const promise = traceService.getVariables('project-1', 0)
        await expect(promise).rejects.toMatchObject({ status: 400 })
        expect(mockApiCall).toHaveBeenCalledTimes(1)
    })
})

describe('traceService endpoints', () => {
    const mockApiCall = apiCall as MockedFunction<typeof apiCall>

    beforeEach(() => vi.clearAllMocks())

    it('reads the trace exported as text, and an answer of anything else as no text', async () => {
        mockApiCall.mockResolvedValueOnce('TRACE:\n  Rates = 1').mockResolvedValueOnce(true)

        await expect(traceService.exportTrace('p 1', true)).resolves.toBe('TRACE:\n  Rates = 1')
        await expect(traceService.exportTrace('p 1', false, false)).resolves.toBe('')

        expect(mockApiCall.mock.calls.map(([url]) => url)).toEqual([
            '/projects/p%201/trace/export?release=true&smartNumbers=true',
            '/projects/p%201/trace/export?release=false&smartNumbers=false',
        ])
    })

    it('issues a step command with the step type', async () => {
        mockApiCall.mockResolvedValue({ status: 'suspended', frames: [] } as any)
        await traceService.step('p', 'into')
        expect(mockApiCall).toHaveBeenLastCalledWith(
            '/projects/p/trace/step?type=into',
            { method: 'POST' },
            expect.anything()
        )
    })

    it('sends breakpoints as a JSON body', async () => {
        mockApiCall.mockResolvedValue(undefined as any)
        await traceService.setBreakpoints('p', ['u1', 'u2'])
        expect(mockApiCall).toHaveBeenLastCalledWith(
            '/projects/p/trace/breakpoints',
            expect.objectContaining({ method: 'PUT', body: JSON.stringify({ uris: ['u1', 'u2'] }) }),
            expect.anything()
        )
    })

    it('starts a session with stopAtEntry', async () => {
        mockApiCall.mockResolvedValue({ status: 'suspended', frames: [] } as any)
        await traceService.startTrace('p', { tableId: 't1', stopAtEntry: true })
        const lastCall = mockApiCall.mock.lastCall
        expect(lastCall).toBeDefined()
        const [url, init] = lastCall!
        expect(url).toContain('/projects/p/trace?')
        expect(url).toContain('tableId=t1')
        expect(url).toContain('stopAtEntry=true')
        expect((init as RequestInit).method).toBe('POST')
    })

    it('releases the session and the tree of the window on close with keepalive deletes', () => {
        mockApiCall.mockResolvedValue(undefined as any)
        traceService.releaseOnClose('p', 'run-1')
        // The trees of other windows stay: only this window's run is released.
        expect(mockApiCall).toHaveBeenCalledWith(
            '/projects/p/trace',
            { method: 'DELETE', keepalive: true },
            expect.anything()
        )
        expect(mockApiCall).toHaveBeenLastCalledWith(
            '/projects/p/trace/tree?run=run-1',
            { method: 'DELETE', keepalive: true },
            expect.anything()
        )
    })

    it('releases only the session on close of a window that ran no business-view trace', () => {
        mockApiCall.mockResolvedValue(undefined as any)
        traceService.releaseOnClose('p', null)
        expect(mockApiCall).toHaveBeenCalledTimes(1)
    })

    it('loads the calls below a step of the kept tree by its run, node, step and the calls already loaded', async () => {
        mockApiCall.mockResolvedValue({ nodes: [] } as any)
        await traceService.getTreeNode('p', 'run-1', 'u/A?x=1', 2, 'R0C0', 100)
        expect(mockApiCall).toHaveBeenLastCalledWith(
            '/projects/p/trace/tree/node?run=run-1&uri=u%2FA%3Fx%3D1&instance=2&step=R0C0&offset=100',
            undefined,
            expect.anything()
        )
    })

    it('cancels a session keeping the trees, and releases the tree of one run', async () => {
        mockApiCall.mockResolvedValue(undefined as any)
        await traceService.cancelTrace('p')
        expect(mockApiCall).toHaveBeenLastCalledWith('/projects/p/trace', { method: 'DELETE' }, expect.anything())
        await traceService.releaseTree('p', 'run-1')
        expect(mockApiCall).toHaveBeenLastCalledWith('/projects/p/trace/tree?run=run-1', { method: 'DELETE' },
            expect.anything())
    })

    it('swallows a failed release — the window is already closing', async () => {
        mockApiCall.mockRejectedValue(new ApiHttpError(404, 'no session'))
        traceService.releaseOnClose('p', null)
        // Let the rejected promise settle; an unhandled rejection would fail the test run.
        await new Promise(resolve => setTimeout(resolve, 0))
        expect(mockApiCall).toHaveBeenCalledTimes(1)
    })
})
