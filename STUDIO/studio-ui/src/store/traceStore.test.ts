import { notification } from 'antd'
import { ApiHttpError, EmptyError } from 'services/apiCall'
import traceService from 'services/traceService'
import { buildSimpleOrder, treeFromNodes, useTraceStore } from 'store/traceStore'
import type { SimpleInspectTarget } from 'store/traceStore'
import type { MockedFunction } from 'vitest'

vi.mock('services/traceService', () => ({
    __esModule: true,
    default: {
        getVariables: vi.fn(),
        getStack: vi.fn(),
        getRawTable: vi.fn(),
        cancelTrace: vi.fn(),
        startTrace: vi.fn(),
        setBreakpoints: vi.fn(),
        getBreakpoints: vi.fn(),
        getTreeChildren: vi.fn(),
        getTreeNode: vi.fn(),
        releaseTree: vi.fn(),
        step: vi.fn(),
        resume: vi.fn(),
        pause: vi.fn(),
        setWatches: vi.fn(),
        getWatch: vi.fn(),
        getParameterValue: vi.fn(),
    },
}))

vi.mock('antd', () => ({
    __esModule: true,
    notification: { error: vi.fn() },
}))

function deferred<T>() {
    let resolve!: (value: T) => void
    const promise = new Promise<T>(r => {
        resolve = r
    })
    return { promise, resolve }
}

const getVariables = traceService.getVariables as MockedFunction<typeof traceService.getVariables>
const getStack = traceService.getStack as MockedFunction<typeof traceService.getStack>
const getRawTable = traceService.getRawTable as MockedFunction<typeof traceService.getRawTable>

describe('traceStore race hardening', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        useTraceStore.getState().reset()
        useTraceStore.setState({ projectId: 'p1', tableId: 't1' })
    })

    it('ignores a late variables response after the user selects another frame', async () => {
        const vars0 = { parameters: [], steps: [], errors: [] } as any
        const vars1 = { parameters: [], steps: [], errors: [] } as any
        const slowFrame0 = deferred<any>()
        getVariables.mockImplementation((_projectId: string, index: number) =>
            index === 0 ? slowFrame0.promise : Promise.resolve(vars1)
        )

        useTraceStore.setState({ status: 'suspended', stackVersion: 1 })
        const store = useTraceStore.getState()

        const pending = store.selectFrame(0) // parks on the slow response
        await store.selectFrame(1) // resolves with frame 1's variables
        slowFrame0.resolve(vars0) // frame 0's response arrives late
        await pending

        expect(useTraceStore.getState().selectedFrameIndex).toBe(1)
        expect(useTraceStore.getState().variables).toBe(vars1)
        expect(useTraceStore.getState().variablesLoading).toBe(false)
    })

    it('clears the variables spinner when the session terminates mid-fetch', async () => {
        const slowFrame = deferred<any>()
        getVariables.mockReturnValue(slowFrame.promise)
        getStack.mockResolvedValue({ status: 'completed', frames: [] } as any)

        useTraceStore.setState({ status: 'suspended', stackVersion: 1, selectedFrameIndex: 0 })
        const pending = useTraceStore.getState().selectFrame(0) // parks with variablesLoading=true

        // The worker finishes (or errors/terminates) while the variables fetch is still in flight.
        useTraceStore.getState().onSocketStatus('completed')
        slowFrame.resolve({ parameters: [], steps: [], errors: [] } as any)
        await pending

        const state = useTraceStore.getState()
        expect(state.variablesLoading).toBe(false) // no spinner stuck on a finished session
        expect(state.variables).toBeNull() // the stale frame's variables are dropped
    })

    it('drops a step that answers after the trace started again', async () => {
        const answer = deferred<any>()
        vi.mocked(traceService.step).mockReturnValue(answer.promise)
        useTraceStore.setState({ status: 'suspended', frames: [] })

        const stepping = useTraceStore.getState().stepOver()
        // A rerun begins: its own spinner shows until its entry stack arrives.
        useTraceStore.setState({ runId: useTraceStore.getState().runId + 1, loading: true, status: 'pending' })
        answer.resolve({ status: 'suspended', frames: [{ index: 0, uri: 'old' }] })
        await stepping

        expect(useTraceStore.getState()).toMatchObject({ status: 'pending', frames: [], loading: true })
    })

    it('lets a step be expanded again when its page is dropped for a stack applied meanwhile', async () => {
        const page = deferred<any>()
        const getTreeChildren = traceService.getTreeChildren as MockedFunction<typeof traceService.getTreeChildren>
        getTreeChildren.mockReturnValueOnce(page.promise).mockResolvedValueOnce({ children: [{ uri: 'c' }] } as any)
        useTraceStore.setState({ status: 'completed', stackVersion: 1 })

        const pending = useTraceStore.getState().fetchTreeChildren('u', 0, 's')
        // The completed tree is applied again while the page is on its way.
        useTraceStore.setState({ stackVersion: 2 })
        page.resolve({ children: [{ uri: 'stale' }] })
        await pending
        await useTraceStore.getState().fetchTreeChildren('u', 0, 's')

        const key = Object.keys(useTraceStore.getState().treeChildren)[0]!
        expect(useTraceStore.getState().treeLoading[key]).toBe(false)
        expect(useTraceStore.getState().treeChildren[key]).toEqual([{ uri: 'c' }])
        expect(getTreeChildren).toHaveBeenCalledTimes(2)
    })

    it('loads the executed tree and hot-spots profile when a profiling run completes', async () => {
        const profile = { hotspots: [], distinctTables: 2, nodeCount: 100, totalMillis: 8 } as any
        getStack.mockResolvedValue({ status: 'completed', frames: [], tree: null, profile } as any)

        useTraceStore.setState({ profiling: true })
        useTraceStore.getState().onSocketStatus('completed')
        // The socket only carries the status, so a profiling completion fetches the settled stack.
        expect(getStack).toHaveBeenCalledWith('p1')

        await new Promise(resolve => setTimeout(resolve, 0))
        expect(useTraceStore.getState().profile).toEqual(profile)
    })

    it('fetches the settled stack when a non-profiling run completes, keeping the final state browsable', async () => {
        getStack.mockResolvedValue({
            status: 'completed',
            frames: [{ index: 0, completed: true } as any]
        } as any)

        useTraceStore.setState({ profiling: false })
        useTraceStore.getState().onSocketStatus('completed')
        // Without the fetch the window would go empty after a Resume to the end: the socket clears the
        // frames and only the settled stack brings back the root call with its steps and result.
        expect(getStack).toHaveBeenCalledWith('p1')

        await new Promise(resolve => setTimeout(resolve, 0))
        expect(useTraceStore.getState().frames).toHaveLength(1)
    })

    it('does not fetch the stack of a terminated profiling session (it is gone, e.g. toggling profiling)', () => {
        useTraceStore.setState({ profiling: true })
        useTraceStore.getState().onSocketStatus('terminated')
        expect(getStack).not.toHaveBeenCalled()
    })

    it('drops variables fetched against a superseded suspension', async () => {
        const vars0 = { parameters: [], steps: [], errors: [] } as any
        const slowFrame0 = deferred<any>()
        getVariables.mockReturnValue(slowFrame0.promise)

        useTraceStore.setState({ status: 'suspended', stackVersion: 1 })
        const pending = useTraceStore.getState().selectFrame(0)

        // A new suspension advances the stack while the fetch is in flight.
        useTraceStore.setState({ stackVersion: 2 })
        slowFrame0.resolve(vars0)
        await pending

        expect(useTraceStore.getState().variables).toBeNull()
    })

    it('skips the duplicate stack refresh while a synchronous step is in flight', () => {
        getStack.mockResolvedValue({ status: 'suspended', frames: [] } as any)
        const store = useTraceStore.getState()

        useTraceStore.setState({ loading: true })
        store.onSocketStatus('suspended')
        expect(getStack).not.toHaveBeenCalled()

        useTraceStore.setState({ loading: false })
        store.onSocketStatus('suspended')
        expect(getStack).toHaveBeenCalledTimes(1)
    })

    it('drops a socket event of a session it does not watch — a stale session reaped in the background', () => {
        getStack.mockResolvedValue({ status: 'suspended', frames: [] } as any)
        useTraceStore.setState({ status: 'suspended', sessionId: 'live-session' })

        // An old session of the same user and table is terminated minutes later; its event shares the topic.
        useTraceStore.getState().onSocketStatus('terminated', undefined, 'stale-session')

        expect(useTraceStore.getState().status).toBe('suspended') // the watched session is untouched
    })

    it('applies a socket event carrying the id of the watched session', () => {
        useTraceStore.setState({ status: 'suspended', sessionId: 'live-session' })

        useTraceStore.getState().onSocketStatus('terminated', undefined, 'live-session')

        expect(useTraceStore.getState().status).toBe('terminated')
    })

    it('remembers the session id reported by the stack, so events can be attributed', async () => {
        getStack.mockResolvedValue({ status: 'suspended', frames: [], sessionId: 's-42' } as any)

        await useTraceStore.getState().start()

        expect(useTraceStore.getState().sessionId).toBe('s-42')
    })

    it('drops the on-mount start stack when a fresh run supersedes it while in flight', async () => {
        // TraceView calls start() on mount; if the user clicks Run before it resolves, the fresh run bumps
        // runId. The now-stale entry stack must not be applied over the fresh session's frames and id.
        const slowAttach = deferred<any>()
        getStack.mockReturnValue(slowAttach.promise)

        const pending = useTraceStore.getState().start() // parks on the slow attach
        // A Run supersedes it: runId bumps and the fresh full-tree session is applied.
        useTraceStore.setState({ runId: useTraceStore.getState().runId + 1, status: 'suspended', sessionId: 'fresh' })
        slowAttach.resolve({ status: 'completed', frames: [], sessionId: 'stale-entry' })
        await pending

        const state = useTraceStore.getState()
        expect(state.sessionId).toBe('fresh') // the stale entry stack was not applied
        expect(state.status).toBe('suspended')
    })

    it('keeps a fresh run going when the on-mount start it superseded fails', async () => {
        const slowStart = deferred<any>()
        getStack.mockRejectedValue(new Error('No session'))
        vi.mocked(traceService.startTrace).mockReturnValue(slowStart.promise.then(() => {
            throw new Error('Session replaced')
        }))

        const pending = useTraceStore.getState().start() // parks on the slow start of a session
        // A Run supersedes it while it is in flight, and is still running.
        useTraceStore.setState({ runId: useTraceStore.getState().runId + 1, status: 'running', loading: true })
        slowStart.resolve(undefined)
        await pending

        const state = useTraceStore.getState()
        expect(state.status).toBe('running')
        expect(state.error).toBeNull()
        expect(state.loading).toBe(true)
    })

    it('surfaces an immediate error summary from the socket message', () => {
        getStack.mockResolvedValue({ status: 'error', frames: [] } as any)

        useTraceStore.getState().onSocketStatus('error', 'Something failed')

        const state = useTraceStore.getState()
        expect(state.status).toBe('error')
        expect(state.debugError).toEqual({ summary: 'Something failed' })
        expect(state.frames).toEqual([])
    })

    it('loads the cleaned, located error from the stack after a failure', async () => {
        const debugError = { summary: 'Division by zero', table: 'CalcRate', type: 'ArithmeticException' }
        getStack.mockResolvedValue({ status: 'error', frames: [], error: debugError } as any)

        await useTraceStore.getState().fetchTerminalError()

        expect(useTraceStore.getState().debugError).toEqual(debugError)
    })

    it('caches a raw table for the session and serves repeats without refetching', async () => {
        const raw = { id: 'tbl', name: 'BaseRate', source: [] } as any
        getRawTable.mockResolvedValue(raw)

        const first = await useTraceStore.getState().loadRawTable('tbl')
        const second = await useTraceStore.getState().loadRawTable('tbl')

        expect(first).toBe(raw)
        expect(second).toBe(raw)
        expect(getRawTable).toHaveBeenCalledTimes(1) // the second call is served from the cache
        expect(useTraceStore.getState().rawTableCache['tbl']).toBe(raw)
    })

    it('clears the raw table cache on reset', async () => {
        getRawTable.mockResolvedValue({ id: 'tbl', name: 'BaseRate', source: [] })
        await useTraceStore.getState().loadRawTable('tbl')

        useTraceStore.getState().reset()

        expect(useTraceStore.getState().rawTableCache).toEqual({})
    })

    it('reads the tables again for a rerun, which may run rules edited since', async () => {
        const startTrace = traceService.startTrace as MockedFunction<typeof traceService.startTrace>
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue({ status: 'suspended', frames: [] } as any)
        getRawTable.mockResolvedValueOnce({ id: 'tbl', name: 'Old', source: [] })
            .mockResolvedValueOnce({ id: 'tbl', name: 'Edited', source: [] })
        await useTraceStore.getState().loadRawTable('tbl')

        await useTraceStore.getState().rerun()

        expect((await useTraceStore.getState().loadRawTable('tbl'))?.name).toBe('Edited')
    })

    it('reruns from the top: terminates, starts fresh, and re-applies the breakpoints', async () => {
        const cancelTrace = traceService.cancelTrace as MockedFunction<typeof traceService.cancelTrace>
        const startTrace = traceService.startTrace as MockedFunction<typeof traceService.startTrace>
        const setBreakpoints = traceService.setBreakpoints as MockedFunction<typeof traceService.setBreakpoints>
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session')) // start() then launches a fresh trace
        startTrace.mockResolvedValue({ status: 'suspended', frames: [] } as any)
        setBreakpoints.mockResolvedValue(undefined)
        useTraceStore.setState({ breakpoints: ['uA#R1C1'] })

        await useTraceStore.getState().rerun()

        expect(cancelTrace).toHaveBeenCalledWith('p1') // the old session is terminated first
        expect(startTrace).toHaveBeenCalled() // then a fresh one is started from the top
        expect(setBreakpoints).toHaveBeenCalledWith('p1', ['uA#R1C1']) // the user's breakpoints are re-applied
    })

    it('begins a new run id on every start, so views drop per-run UI state', async () => {
        const startTrace = traceService.startTrace as MockedFunction<typeof traceService.startTrace>
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue({ status: 'suspended', frames: [] } as any)
        expect(useTraceStore.getState().runId).toBe(0)

        await useTraceStore.getState().start()
        expect(useTraceStore.getState().runId).toBe(1)

        await useTraceStore.getState().start()
        expect(useTraceStore.getState().runId).toBe(2)
    })
})

const step = traceService.step as MockedFunction<typeof traceService.step>
const resume = traceService.resume as MockedFunction<typeof traceService.resume>
const pause = traceService.pause as MockedFunction<typeof traceService.pause>
const startTrace = traceService.startTrace as MockedFunction<typeof traceService.startTrace>
const cancelTrace = traceService.cancelTrace as MockedFunction<typeof traceService.cancelTrace>
const setBreakpoints = traceService.setBreakpoints as MockedFunction<typeof traceService.setBreakpoints>
const getBreakpoints = traceService.getBreakpoints as MockedFunction<typeof traceService.getBreakpoints>
const setWatches = traceService.setWatches as MockedFunction<typeof traceService.setWatches>
const getWatch = traceService.getWatch as MockedFunction<typeof traceService.getWatch>
const getParameterValue = traceService.getParameterValue as MockedFunction<typeof traceService.getParameterValue>

const suspended = (frames: any[] = []) => ({ status: 'suspended', frames, tree: null, profile: null }) as any

describe('traceStore actions', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        useTraceStore.getState().reset()
        useTraceStore.setState({ projectId: 'p1', tableId: 't1' })
    })

    it('attaches to a session the launcher already created', async () => {
        getStack.mockResolvedValue(suspended([{ index: 0 } as any]))
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })

        await useTraceStore.getState().start()

        expect(getStack).toHaveBeenCalledWith('p1')
        expect(startTrace).not.toHaveBeenCalled() // an existing session is reused, not restarted
        expect(useTraceStore.getState().status).toBe('suspended')
    })

    it('starts a fresh session when none is attached yet', async () => {
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended())

        await useTraceStore.getState().start()

        expect(startTrace).toHaveBeenCalled()
        expect(useTraceStore.getState().status).toBe('suspended')
    })

    it('reports an error status when the trace cannot be started', async () => {
        getStack.mockRejectedValue(new Error('gone'))
        startTrace.mockRejectedValue(new Error('boom'))

        await useTraceStore.getState().start()

        const state = useTraceStore.getState()
        expect(state.status).toBe('error')
        expect(state.error).toBe('boom')
        expect(state.loading).toBe(false)
    })

    it('loads the root frame variables when inspecting a completed run, so the final result stays readable', async () => {
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })
        useTraceStore.setState({ status: 'completed' })

        await useTraceStore.getState().selectFrame(0)

        expect(getVariables).toHaveBeenCalledWith('p1', 0)
        expect(useTraceStore.getState().variables).not.toBeNull()
    })

    it('auto-selects the root frame — not the deepest published — once a run completes', async () => {
        // Resuming a deep breakpoint to completion leaves the multi-frame stack published; the run's result is
        // the root call, so index 0 must be selected rather than the deepest frame at the top of the stack.
        getStack.mockResolvedValue({
            status: 'completed',
            frames: [{ index: 0 } as any, { index: 1 } as any],
            tree: null,
            profile: null
        } as any)
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })

        await useTraceStore.getState().start()

        expect(useTraceStore.getState().selectedFrameIndex).toBe(0)
    })

    it('does not fetch variables while the worker is still running', async () => {
        useTraceStore.setState({ status: 'running' })

        await useTraceStore.getState().selectFrame(0)

        expect(getVariables).not.toHaveBeenCalled()
        expect(useTraceStore.getState().variables).toBeNull()
    })

    it('does not fetch variables for a focused step in the business view — step-inputs is enough', async () => {
        // A focused step shows only its own inputs, result and cell (from the step-inputs endpoint); the
        // heavy frame-variables payload is never rendered there, so selectFrame must not fetch it.
        useTraceStore.setState({
            status: 'suspended',
            advanced: false,
            simpleFocus: { ref: 'S9', label: '$Value$Limit', ownerUri: 'uOwner', ownerInstance: 0 },
        })

        await useTraceStore.getState().selectFrame(0)

        expect(getVariables).not.toHaveBeenCalled()
        expect(useTraceStore.getState().variables).toBeNull()
        expect(useTraceStore.getState().selectedFrameIndex).toBe(0)
    })

    it('still fetches variables for a table node in the business view (no step focus)', async () => {
        // Clicking a table (frame) node, not a step, keeps the frame view: its parameters and result come
        // from the variables payload as usual, so the skip must not swallow it.
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })
        useTraceStore.setState({ status: 'suspended', advanced: false, simpleFocus: null })

        await useTraceStore.getState().selectFrame(0)

        expect(getVariables).toHaveBeenCalledWith('p1', 0)
    })

    it('applies the returned stack on a successful step', async () => {
        step.mockResolvedValue(suspended([{ index: 0 } as any]))
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })
        useTraceStore.setState({ status: 'suspended' })

        await useTraceStore.getState().stepInto()

        expect(step).toHaveBeenCalledWith('p1', 'into')
        expect(useTraceStore.getState().loading).toBe(false)
    })

    it('surfaces a step failure without leaving the spinner up', async () => {
        step.mockRejectedValue(new Error('step blew up'))

        await useTraceStore.getState().stepOver()

        const state = useTraceStore.getState()
        expect(step).toHaveBeenCalledWith('p1', 'over')
        expect(state.error).toBe('step blew up')
        expect(state.loading).toBe(false)
    })

    it('rolls the status back to suspended when resume fails', async () => {
        resume.mockRejectedValue(new Error('cannot resume'))
        useTraceStore.setState({ status: 'suspended' })

        await useTraceStore.getState().resume()

        const state = useTraceStore.getState()
        expect(state.status).toBe('suspended')
        expect(state.error).toBe('cannot resume')
    })

    it('records an error when pause fails but keeps running', async () => {
        pause.mockRejectedValue(new Error('cannot pause'))
        useTraceStore.setState({ status: 'running' })

        await useTraceStore.getState().pause()

        expect(pause).toHaveBeenCalledWith('p1')
        expect(useTraceStore.getState().error).toBe('cannot pause')
    })

    it('restarts the session when profiling is toggled', async () => {
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended())

        await useTraceStore.getState().setProfiling(true)

        expect(useTraceStore.getState().profiling).toBe(true)
        expect(cancelTrace).toHaveBeenCalledWith('p1') // toggling profiling terminates and restarts
        expect(startTrace).toHaveBeenCalled()
    })

    it('ignores a profiling toggle that does not change the value', async () => {
        useTraceStore.setState({ profiling: false })

        await useTraceStore.getState().setProfiling(false)

        expect(cancelTrace).not.toHaveBeenCalled()
    })

    it('loads breakpoints and derives a label from the last path segment', async () => {
        getBreakpoints.mockResolvedValue(['file/Rules.xlsx/CalcRate'])

        await useTraceStore.getState().loadBreakpoints()

        const state = useTraceStore.getState()
        expect(state.breakpoints).toEqual(['file/Rules.xlsx/CalcRate'])
        expect(state.breakpointLabels['file/Rules.xlsx/CalcRate']).toBe('CalcRate')
    })

    it('adds a breakpoint and pushes the new set to the backend', async () => {
        setBreakpoints.mockResolvedValue(undefined)

        await useTraceStore.getState().toggleBreakpoint('uA', 'A')

        expect(useTraceStore.getState().breakpoints).toEqual(['uA'])
        expect(setBreakpoints).toHaveBeenCalledWith('p1', ['uA'])
    })

    it('rolls the breakpoint set back when the backend rejects the change', async () => {
        setBreakpoints.mockRejectedValue(new Error('nope'))
        useTraceStore.setState({ breakpoints: ['uA'], breakpointLabels: { uA: 'A' } })

        await useTraceStore.getState().toggleBreakpoint('uB', 'B')

        expect(useTraceStore.getState().breakpoints).toEqual(['uA']) // reverted to the pre-toggle set
    })

    it('puts a breakpoint the backend refused to remove back in its place', async () => {
        setBreakpoints.mockRejectedValue(new Error('nope'))
        useTraceStore.setState({ breakpoints: ['uA', 'uB', 'uC'], breakpointLabels: { uA: 'A', uB: 'B', uC: 'C' } })

        await useTraceStore.getState().toggleBreakpoint('uB')

        expect(useTraceStore.getState().breakpoints).toEqual(['uA', 'uB', 'uC'])
        expect(useTraceStore.getState().breakpointLabels).toEqual({ uA: 'A', uB: 'B', uC: 'C' })
    })

    it('sends with a write none of the toggles made after it, so a refused later toggle never reaches the backend', async () => {
        let answer!: () => void
        setBreakpoints
            .mockReturnValueOnce(new Promise<void>(resolve => {
                answer = resolve
            }))
            .mockResolvedValueOnce(undefined)
            .mockRejectedValueOnce(new Error('nope'))
        useTraceStore.setState({ breakpoints: [], breakpointLabels: {} })

        const first = useTraceStore.getState().toggleBreakpoint('uA', 'A')
        await Promise.resolve()
        const second = useTraceStore.getState().toggleBreakpoint('uB', 'B')
        const third = useTraceStore.getState().toggleBreakpoint('uC', 'C')
        answer()
        await first
        await second
        await third

        // The write of B leaves out C, which is still on its way; refusing C then leaves the backend as the reader sees it.
        expect(setBreakpoints.mock.calls).toEqual([
            ['p1', ['uA']],
            ['p1', ['uA', 'uB']],
            ['p1', ['uA', 'uB', 'uC']],
        ])
        expect(useTraceStore.getState().breakpoints).toEqual(['uA', 'uB'])
    })

    it('shows no breakpoint the backend never took when its add and the removal after it are both refused', async () => {
        let refuse!: (error: Error) => void
        setBreakpoints
            .mockReturnValueOnce(new Promise((_resolve, reject) => {
                refuse = reject
            }))
            .mockRejectedValueOnce(new Error('nope'))
        useTraceStore.setState({ breakpoints: [], breakpointLabels: {} })

        const add = useTraceStore.getState().toggleBreakpoint('uA', 'A')
        await Promise.resolve()
        const remove = useTraceStore.getState().toggleBreakpoint('uA')
        refuse(new Error('nope'))
        await add
        await remove

        expect(useTraceStore.getState().breakpoints).toEqual([])
        expect(useTraceStore.getState().breakpointLabels).toEqual({})
    })

    it('shows a breakpoint again when its removal is refused after a refused add that came later', async () => {
        let refuse!: (error: Error) => void
        setBreakpoints
            .mockReturnValueOnce(new Promise((_resolve, reject) => {
                refuse = reject
            }))
            .mockRejectedValueOnce(new Error('nope'))
        useTraceStore.setState({ breakpoints: ['uA'], breakpointLabels: { uA: 'A' } })

        const remove = useTraceStore.getState().toggleBreakpoint('uA')
        await Promise.resolve()
        const add = useTraceStore.getState().toggleBreakpoint('uA', 'A')
        refuse(new Error('nope'))
        await remove
        await add

        expect(useTraceStore.getState().breakpoints).toEqual(['uA'])
        expect(useTraceStore.getState().breakpointLabels).toEqual({ uA: 'A' })
    })

    it('never sends a breakpoint whose add was refused along with a later write', async () => {
        let refuse!: (error: Error) => void
        setBreakpoints
            .mockReturnValueOnce(new Promise((_resolve, reject) => {
                refuse = reject
            }))
            .mockResolvedValueOnce(undefined)
            .mockRejectedValueOnce(new Error('nope'))
        useTraceStore.setState({ breakpoints: [], breakpointLabels: {} })

        const addA = useTraceStore.getState().toggleBreakpoint('uA', 'A')
        await Promise.resolve()
        const addB = useTraceStore.getState().toggleBreakpoint('uB', 'B')
        const removeA = useTraceStore.getState().toggleBreakpoint('uA')
        refuse(new Error('nope'))
        await addA
        await addB
        await removeA

        expect(setBreakpoints.mock.calls).toEqual([
            ['p1', ['uA']],
            ['p1', ['uB']],
            ['p1', ['uB']],
        ])
        expect(useTraceStore.getState().breakpoints).toEqual(['uB'])
        expect(useTraceStore.getState().breakpointLabels).toEqual({ uB: 'B' })
    })

    it('leaves out of a write a breakpoint removed after it while the removal is on its way', async () => {
        let answer!: () => void
        setBreakpoints
            .mockReturnValueOnce(new Promise<void>(resolve => {
                answer = resolve
            }))
            .mockResolvedValue(undefined)
        useTraceStore.setState({ breakpoints: ['uA'], breakpointLabels: { uA: 'A' } })

        const first = useTraceStore.getState().toggleBreakpoint('uB', 'B')
        await Promise.resolve()
        const second = useTraceStore.getState().toggleBreakpoint('uC', 'C')
        const third = useTraceStore.getState().toggleBreakpoint('uA')
        answer()
        await first
        await second
        await third

        expect(setBreakpoints.mock.calls).toEqual([
            ['p1', ['uA', 'uB']],
            ['p1', ['uA', 'uB', 'uC']],
            ['p1', ['uB', 'uC']],
        ])
        expect(useTraceStore.getState().breakpoints).toEqual(['uB', 'uC'])
    })

    it('sends quick toggles one after another and undoes only the one the backend rejects', async () => {
        let refuse!: (error: Error) => void
        setBreakpoints
            .mockReturnValueOnce(new Promise((_resolve, reject) => {
                refuse = reject
            }))
            .mockResolvedValue(undefined)
        useTraceStore.setState({ breakpoints: ['uA'], breakpointLabels: { uA: 'A' } })

        const first = useTraceStore.getState().toggleBreakpoint('uB', 'B')
        const second = useTraceStore.getState().toggleBreakpoint('uC', 'C')
        await Promise.resolve()

        // The second write waits for the first, so the backend cannot take them in the other order.
        expect(setBreakpoints).toHaveBeenCalledTimes(1)
        refuse(new Error('nope'))
        await first
        await second

        expect(useTraceStore.getState().breakpoints).toEqual(['uA', 'uC'])
        expect(useTraceStore.getState().breakpointLabels).toEqual({ uA: 'A', uC: 'C' })
        expect(setBreakpoints).toHaveBeenLastCalledWith('p1', ['uA', 'uC'])
    })

    it('resumes once when run to here is clicked again before the first click took effect', async () => {
        let answer!: () => void
        setBreakpoints.mockReturnValue(new Promise<void>(resolve => {
            answer = resolve
        }))
        resume.mockResolvedValue(undefined)
        useTraceStore.setState({ status: 'suspended' })

        const first = useTraceStore.getState().runTo('uA', 'A')
        const second = useTraceStore.getState().runTo('uA', 'A')
        answer()
        await first
        await second

        // A second resume would carry the session on past the row it was asked to stop at.
        expect(resume).toHaveBeenCalledTimes(1)
        expect(useTraceStore.getState().transientBreakpoint).toBe('uA')
    })

    it('runs to a breakpoint only once the backend has it, when it was set behind another write', async () => {
        let answer!: () => void
        setBreakpoints
            .mockReturnValueOnce(new Promise<void>(resolve => {
                answer = resolve
            }))
            .mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)
        useTraceStore.setState({ status: 'suspended', breakpoints: [], breakpointLabels: {} })

        const earlier = useTraceStore.getState().toggleBreakpoint('uB', 'B')
        await Promise.resolve()
        const pinned = useTraceStore.getState().toggleBreakpoint('uA', 'A')
        const running = useTraceStore.getState().runTo('uA', 'A')
        await Promise.resolve()
        await Promise.resolve()

        // The breakpoint is shown already, but its write waits behind the earlier one: the session must not move yet.
        expect(resume).not.toHaveBeenCalled()
        answer()
        await earlier
        await pinned
        await running

        expect(setBreakpoints).toHaveBeenLastCalledWith('p1', ['uB', 'uA'])
        expect(resume).toHaveBeenCalledTimes(1)
        expect(resume.mock.invocationCallOrder[0]).toBeGreaterThan(setBreakpoints.mock.invocationCallOrder[1] ?? Infinity)
    })

    it('does not run to a breakpoint the backend refused', async () => {
        setBreakpoints.mockRejectedValue(new Error('nope'))
        useTraceStore.setState({ status: 'suspended', breakpoints: [], breakpointLabels: {} })

        await useTraceStore.getState().runTo('uA', 'A')

        expect(resume).not.toHaveBeenCalled()
        expect(useTraceStore.getState().breakpoints).toEqual([])
    })

    it('replays once when a node is clicked again before the first replay ended', async () => {
        let cancelled!: () => void
        cancelTrace.mockReturnValue(new Promise<void>(resolve => {
            cancelled = resolve
        }))

        const first = useTraceStore.getState().replayNode('uA', 'A')
        const second = useTraceStore.getState().replayNode('uA', 'A')
        cancelled()
        await first
        await second

        // A second replay would end the session the first one starts.
        expect(cancelTrace).toHaveBeenCalledTimes(1)
    })

    it('does not run to here while a replay is ending the session', async () => {
        let cancelled!: () => void
        cancelTrace.mockReturnValue(new Promise<void>(resolve => {
            cancelled = resolve
        }))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)
        useTraceStore.setState({ status: 'suspended', breakpoints: [], breakpointLabels: {} })

        const replay = useTraceStore.getState().replayNode('uB', 'B')
        await useTraceStore.getState().runTo('uA', 'A')

        // The run to here would resume the session the replay starts, before the replay could run to its own node.
        expect(setBreakpoints).not.toHaveBeenCalled()
        expect(resume).not.toHaveBeenCalled()
        cancelled()
        await replay
    })

    it('does not replay while run to here is still on its way', async () => {
        let answer!: () => void
        setBreakpoints.mockReturnValue(new Promise<void>(resolve => {
            answer = resolve
        }))
        resume.mockResolvedValue(undefined)
        useTraceStore.setState({ status: 'suspended' })

        const running = useTraceStore.getState().runTo('uA', 'A')
        await useTraceStore.getState().replayNode('uB', 'B')
        answer()
        await running

        // The replay would end the session that the run to here then resumes.
        expect(cancelTrace).not.toHaveBeenCalled()
        expect(resume).toHaveBeenCalledTimes(1)
    })

    it('does not replay while a start is still loading', async () => {
        let attached!: (stack: any) => void
        getStack.mockReturnValue(new Promise(resolve => {
            attached = resolve
        }))
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })

        const starting = useTraceStore.getState().start()
        await useTraceStore.getState().replayNode('uB', 'B')
        attached(suspended())
        await starting

        // The replay would end the session being started.
        expect(cancelTrace).not.toHaveBeenCalled()
        expect(getStack).toHaveBeenCalledTimes(1)
    })

    it('registers watch cells and fetches their series', async () => {
        setWatches.mockResolvedValue(undefined)
        getWatch.mockResolvedValue({ series: [] } as any)

        await useTraceStore.getState().setWatchCells(['A1'])

        expect(useTraceStore.getState().watches).toEqual(['A1'])
        expect(setWatches).toHaveBeenCalledWith('p1', ['A1'])
        expect(getWatch).toHaveBeenCalledWith('p1')
    })

    it('tells the user and keeps the watches as they were when the backend refuses the change', async () => {
        setWatches.mockRejectedValue(new Error('Watch refused'))
        const series = [{ name: 'A1', points: [] }] as any
        useTraceStore.setState({ watches: ['A1'], watch: { series } as any })

        await useTraceStore.getState().setWatchCells(['A1', 'B2'])

        expect(notification.error).toHaveBeenCalledWith({ title: 'Watch refused' })
        expect(useTraceStore.getState().watches).toEqual(['A1'])
        expect(useTraceStore.getState().watch?.series).toBe(series)
        expect(getWatch).not.toHaveBeenCalled()
    })

    it('clears variables without fetching when selecting a frame on a non-suspended session', async () => {
        useTraceStore.setState({ status: 'running', variables: { parameters: [], steps: [], errors: [] } })

        await useTraceStore.getState().selectFrame(0)

        expect(getVariables).not.toHaveBeenCalled()
        expect(useTraceStore.getState().variables).toBeNull()
    })

    it('marks the session running on a socket running event', () => {
        useTraceStore.setState({ status: 'suspended', loading: false })

        useTraceStore.getState().onSocketStatus('running')

        expect(useTraceStore.getState().status).toBe('running')
    })

    it('ignores a socket running event while a synchronous step owns the transition', () => {
        useTraceStore.setState({ status: 'suspended', loading: true })

        useTraceStore.getState().onSocketStatus('running')

        expect(useTraceStore.getState().status).toBe('suspended') // the in-flight step keeps ownership
    })

    it('patches a lazily-loaded parameter value into the selected frame variables', async () => {
        getParameterValue.mockResolvedValue({ parameterId: 7, value: 42 } as any)
        useTraceStore.setState({
            variables: {
                parameters: [{ parameterId: 7, value: null } as any],
                context: null,
                result: null,
                steps: [],
                errors: [],
            },
        })

        const result = await useTraceStore.getState().fetchLazyParameter(7)

        expect(result.value).toBe(42)
        expect(useTraceStore.getState().variables?.parameters[0]?.value).toBe(42)
    })

    it('keeps the variables of the frame selected while a lazy value was loading', async () => {
        const slowValue = deferred<any>()
        getParameterValue.mockReturnValue(slowValue.promise)
        const frameVariables = (value: unknown) => ({
            parameters: [{ parameterId: 7, value } as any],
            context: null,
            result: null,
            steps: [],
            errors: [],
        })
        useTraceStore.setState({ variables: frameVariables('first frame') })

        const loading = useTraceStore.getState().fetchLazyParameter(7)
        // The user steps on: the next frame's variables arrive before the large value does.
        const next = { ...frameVariables(null), parameters: [{ parameterId: 8, value: 'next frame' } as any] }
        useTraceStore.setState({ variables: next })
        slowValue.resolve({ parameterId: 7, value: 42 })
        await loading

        expect(useTraceStore.getState().variables?.parameters).toEqual(next.parameters)
    })

    it('stores the launch route parameters', () => {
        useTraceStore.getState().setRouteParams({ projectId: 'pX', tableId: 'tX', fromModule: 'm', testRanges: '1', inputJson: '{}' })

        const state = useTraceStore.getState()
        expect(state.projectId).toBe('pX')
        expect(state.fromModule).toBe('m')
        expect(state.inputJson).toBe('{}')
    })

    it('drives step out through the backend', async () => {
        step.mockResolvedValue(suspended())
        useTraceStore.setState({ status: 'suspended' })

        await useTraceStore.getState().stepOut()

        expect(step).toHaveBeenCalledWith('p1', 'out')
    })

    it('notifies and drops variables when the variables fetch fails on a live suspension', async () => {
        getVariables.mockRejectedValue(new Error('vars boom'))
        useTraceStore.setState({ status: 'suspended', stackVersion: 1 })

        await useTraceStore.getState().selectFrame(0)

        const state = useTraceStore.getState()
        expect(state.variables).toBeNull()
        expect(state.variablesLoading).toBe(false)
    })

    it('keeps the last stack when a background refresh fails', async () => {
        getStack.mockRejectedValue(new Error('refresh boom'))

        await useTraceStore.getState().refreshStack()

        expect(useTraceStore.getState().error).toBe('refresh boom')
    })

    it('reports a terminate failure through a notification', async () => {
        cancelTrace.mockRejectedValue(new Error('cannot terminate'))

        await useTraceStore.getState().terminate()

        // The status is left untouched when the cancel call fails.
        expect(cancelTrace).toHaveBeenCalledWith('p1')
    })

    it('leaves an expired session to the sign-in prompt instead of a toast', async () => {
        cancelTrace.mockRejectedValue(new EmptyError())
        setWatches.mockRejectedValue(new EmptyError())
        setBreakpoints.mockRejectedValue(new EmptyError())

        await useTraceStore.getState().terminate()
        await useTraceStore.getState().setWatchCells(['A1'])
        await useTraceStore.getState().toggleBreakpoint('uA', 'A')

        expect(cancelTrace).toHaveBeenCalled()
        expect(setWatches).toHaveBeenCalled()
        expect(setBreakpoints).toHaveBeenCalled()
        expect(notification.error).not.toHaveBeenCalled()
    })

    it('names no failure in the panel for an expired session, which the sign-in prompt answers', async () => {
        const expired = new EmptyError()
        step.mockRejectedValue(expired)
        resume.mockRejectedValue(expired)
        pause.mockRejectedValue(expired)
        getStack.mockRejectedValue(expired)
        startTrace.mockRejectedValue(expired)
        cancelTrace.mockResolvedValue(undefined)
        useTraceStore.setState({ status: 'suspended', variablesLoading: true })

        await useTraceStore.getState().stepOver()
        await useTraceStore.getState().pause()
        await useTraceStore.getState().refreshStack()
        await useTraceStore.getState().resume()
        // The panel keeps what it showed: no failure is named, and the session is not marked failed.
        expect(useTraceStore.getState()).toMatchObject({ error: null, status: 'suspended', variablesLoading: false })

        await useTraceStore.getState().start()
        expect(useTraceStore.getState()).toMatchObject({ error: null, status: 'pending', loading: false })
        await useTraceStore.getState().collectWatch()
        await useTraceStore.getState().simpleRun()
        expect(useTraceStore.getState().error).toBeNull()
        expect(useTraceStore.getState().status).not.toBe('error')
    })

    it('surfaces a collect-watch failure and clears the spinner', async () => {
        cancelTrace.mockResolvedValue(undefined)
        startTrace.mockRejectedValue(new Error('collect boom'))

        await useTraceStore.getState().collectWatch()

        const state = useTraceStore.getState()
        expect(state.error).toBe('collect boom')
        expect(state.loading).toBe(false)
    })
})

const getTreeChildren = traceService.getTreeChildren as MockedFunction<typeof traceService.getTreeChildren>
const getTreeNode = traceService.getTreeNode as MockedFunction<typeof traceService.getTreeNode>
const releaseTree = traceService.releaseTree as MockedFunction<typeof traceService.releaseTree>

// A minimal executed tree: root uR calls uA twice from step S1 (lazily loaded), and uA has a plain step SA.
const callNode = (uri: string, instance: number, steps: any[] = [], extra: object = {}): any =>
    ({ uri, name: uri, instance, kind: 'spreadsheet', durationMillis: 0, selfMillis: 0, steps, ...extra })

const sampleRoot = () => callNode('uR', 0, [{ ref: 'S1', status: 'executed', childrenTotal: 2 }])

const sampleTreeNodes = () => [
    callNode('uR', 0, [{ ref: 'S1', status: 'executed' }]),
    callNode('uA', 0, [{ ref: 'SA', status: 'executed' }], { parent: 0, parentStep: 'S1' }),
    callNode('uA', 1, [{ ref: 'SA', status: 'executed' }], { parent: 0, parentStep: 'S1' }),
]

const sampleChildrenPage = () => ({
    children: [
        callNode('uA', 0, [{ ref: 'SA', status: 'executed' }]),
        callNode('uA', 1, [{ ref: 'SA', status: 'executed' }]),
    ],
    total: 2,
})

describe('traceStore simple mode', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        useTraceStore.getState().reset()
        useTraceStore.setState({ projectId: 'p1', tableId: 't1' })
    })

    it('numbers calls and steps in execution order, closing each range over its whole subtree', () => {
        const root = sampleRoot()
        const children = {
            [JSON.stringify(['uR', 0, 'S1'])]: sampleChildrenPage().children,
        }

        const order = buildSimpleOrder(root, children)

        // Execution order: uR@0 (0), S1 (1), uA@0 (2), its SA (3), uA@1 (4), its SA (5).
        expect(order['uR@0']).toEqual({ pre: 0, end: 5 }) // the root's range spans the whole run
        expect(order['uR#S1@0']).toEqual({ pre: 1, end: 5 }) // the step's range spans both calls it made
        expect(order['uA@0']).toEqual({ pre: 2, end: 3 })
        expect(order['uA@1']).toEqual({ pre: 4, end: 5 })
    })

    it('rebuilds the tree from the list, each call under the step of its parent that made it', () => {
        const nodes = [
            callNode('uR', 0, [{ ref: 'S1', status: 'executed' }, { ref: 'S2', status: 'executed' }]),
            callNode('uA', 0, [{ ref: 'SA', status: 'executed' }], { parent: 0, parentStep: 'S1' }),
            callNode('uB', 0, [], { parent: 1, parentStep: 'SA' }),
            callNode('uA', 1, [], { parent: 0, parentStep: 'S2' }),
        ]

        const root = treeFromNodes(nodes)

        expect(root?.uri).toBe('uR')
        expect(root?.steps[0]?.children?.map(child => child.uri)).toEqual(['uA'])
        expect(root?.steps[0]?.children?.[0]?.steps[0]?.children?.map(child => child.uri)).toEqual(['uB'])
        expect(root?.steps[1]?.children?.map(child => `${child.uri}@${child.instance}`)).toEqual(['uA@1'])
        expect(nodes[0].steps[0].children).toBeUndefined() // the list the server sent is left as it was
    })

    it('rebuilds a tree thousands of calls deep', () => {
        const nodes = [callNode('uR', 0, [{ ref: 'S1', status: 'executed' }])]
        for (let i = 1; i <= 5000; i++) {
            nodes.push(callNode('uR', i, [{ ref: 'S1', status: 'executed' }], { parent: i - 1, parentStep: 'S1' }))
        }

        let node = treeFromNodes(nodes)?.steps[0]?.children?.[0]
        let depth = 0
        while (node) {
            depth += 1
            node = node.steps[0]?.children?.[0]
        }

        expect(depth).toBe(5000)
    })

    it('rebuilds nothing from an empty list', () => {
        expect(treeFromNodes([])).toBeNull()
    })

    it('skips step references when numbering — they are not executions of their own', () => {
        const root = callNode('uR', 0, [{
            ref: 'S1',
            status: 'executed',
            children: [callNode('x', 0, [], { kind: 'stepRef', refStep: 'S0' }), callNode('uA', 0)],
        }])

        const order = buildSimpleOrder(root, {})

        expect(order['uA@0']).toEqual({ pre: 2, end: 2 }) // the ref did not consume a position
        expect(order['x@0']).toBeUndefined()
    })

    it('runs the whole trace profiled and gets the upper levels of the tree in one request', async () => {
        cancelTrace.mockResolvedValue(undefined)
        // The tree arrives in the start response as one list of calls, named by the run that recorded it.
        startTrace.mockResolvedValue({
            status: 'completed',
            frames: [],
            treeNodes: sampleTreeNodes(),
            profile: { nodeCount: 3 },
            sessionId: 'run-1'
        } as any)
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })

        await useTraceStore.getState().simpleRun()

        const state = useTraceStore.getState()
        expect(startTrace).toHaveBeenCalledWith('p1', expect.objectContaining(
            { stopAtEntry: false, profiling: true, detailedTitles: true, fullTree: true, breakOnErrors: false }))
        // No per-step paging: the one request carries the upper levels whole.
        expect(getTreeChildren).not.toHaveBeenCalled()
        expect(state.simpleTree?.uri).toBe('uR')
        expect(state.simpleRunId).toBe('run-1') // the deep branches load from the tree kept under it
        expect(state.simpleReady).toBe(true)
        expect(state.simpleLoading).toBe(false)
        // The order is numbered when a row is first clicked, not as the tree arrives.
        expect(state.simpleOrder).toBeNull()
    })

    it('gives each node back the dispatch it names by position', () => {
        const dispatch = { candidates: [{ label: 'state: CA', chosen: true }] }
        const root = treeFromNodes([
            callNode('uR', 0, [{ ref: 'S1', status: 'executed' }]),
            callNode('uA', 0, [], { parent: 0, parentStep: 'S1', dispatchIndex: 0 }),
            callNode('uA', 1, [], { parent: 0, parentStep: 'S1', dispatchIndex: 0 }),
        ], [dispatch])

        const calls = root?.steps[0]?.children ?? []
        expect(calls.map(call => call.dispatch)).toEqual([dispatch, dispatch])
        expect(calls[0]?.dispatch).toBe(calls[1]?.dispatch) // one object for every call chosen alike
    })

    /** A ready business view of the sample tree whose step S1 left its calls to load on expand. */
    const primeBranchToLoad = (extra: object = {}) => useTraceStore.setState({
        status: 'completed',
        simpleReady: true,
        simpleTree: sampleRoot(),
        simpleRunId: 'run-1',
        simpleOrder: buildSimpleOrder(sampleRoot(), {}),
        ...extra,
    } as any)

    const S1 = JSON.stringify(['uR', 0, 'S1'])

    it('loads a deep branch from the kept tree on expand, without running the calculation again', async () => {
        primeBranchToLoad()
        getTreeNode.mockResolvedValue({ nodes: sampleChildrenPage().children })

        await useTraceStore.getState().loadSimpleBranch('uR', 0, 'S1')

        const state = useTraceStore.getState()
        expect(getTreeNode).toHaveBeenCalledWith('p1', 'run-1', 'uR', 0, 'S1', 0)
        expect(startTrace).not.toHaveBeenCalled()
        expect(cancelTrace).not.toHaveBeenCalled()
        expect(state.simpleChildren[S1]?.map(call => `${call.uri}@${call.instance}`)).toEqual(['uA@0', 'uA@1'])
        expect(state.simpleOrder).toBeNull() // numbered again on the next click, not on every load
        expect(state.simpleBranchState[S1]).toBeUndefined()
    })

    it('loads the next calls of a step from the number already loaded', async () => {
        primeBranchToLoad({ simpleChildren: { [S1]: [sampleChildrenPage().children[0]] } })
        getTreeNode.mockResolvedValue({ nodes: [sampleChildrenPage().children[1]] })

        await useTraceStore.getState().loadSimpleBranch('uR', 0, 'S1')

        expect(getTreeNode).toHaveBeenCalledWith('p1', 'run-1', 'uR', 0, 'S1', 1)
        expect(useTraceStore.getState().simpleChildren[S1]?.map(call => call.instance)).toEqual([0, 1])
    })

    it('drops a branch that arrives after a new Run replaced the tree', async () => {
        primeBranchToLoad()
        const late = deferred<any>()
        getTreeNode.mockReturnValue(late.promise)

        const loading = useTraceStore.getState().loadSimpleBranch('uR', 0, 'S1')
        useTraceStore.setState({ simpleRunId: 'run-2', simpleChildren: {}, simpleBranchState: {} })
        late.resolve({ nodes: sampleChildrenPage().children })
        await loading

        // The calls of the new run carry the same (uri, instance) keys; the old branch must not land under them.
        expect(useTraceStore.getState().simpleChildren[S1]).toBeUndefined()
    })

    it('reports a branch that could not be loaded and lets the step load it again', async () => {
        primeBranchToLoad()
        getTreeNode.mockRejectedValueOnce(new Error('Network down'))

        await useTraceStore.getState().loadSimpleBranch('uR', 0, 'S1')

        expect(notification.error).toHaveBeenCalledWith({ title: 'Network down' })
        expect(useTraceStore.getState().simpleBranchState[S1]).toBeUndefined()
        getTreeNode.mockResolvedValue({ nodes: sampleChildrenPage().children })
        await useTraceStore.getState().loadSimpleBranch('uR', 0, 'S1')
        expect(useTraceStore.getState().simpleChildren[S1]).toHaveLength(2)
    })

    it('stops loading once the server reports the tree released', async () => {
        primeBranchToLoad()
        getTreeNode.mockRejectedValue(new ApiHttpError(404, 'The executed tree of this trace run was released.'))

        await useTraceStore.getState().loadSimpleBranch('uR', 0, 'S1')
        await useTraceStore.getState().loadSimpleBranch('uA', 0, 'SA')

        expect(useTraceStore.getState().simpleTreeReleased).toBe(true)
        expect(getTreeNode).toHaveBeenCalledTimes(1) // nothing more is asked of a released tree
        expect(notification.error).toHaveBeenCalledWith(
            { title: 'The executed tree of this trace run was released.' })
    })

    it('stops loading a step the kept tree has no more calls of', async () => {
        primeBranchToLoad()
        getTreeNode.mockResolvedValue({ nodes: [] })

        await useTraceStore.getState().loadSimpleBranch('uR', 0, 'S1')
        await useTraceStore.getState().loadSimpleBranch('uR', 0, 'S1')

        expect(useTraceStore.getState().simpleBranchState[S1]).toBe('ended')
        expect(getTreeNode).toHaveBeenCalledTimes(1)
    })

    it('releases the tree of the previous run of the window when it runs again', async () => {
        primeBranchToLoad()
        cancelTrace.mockResolvedValue(undefined)
        releaseTree.mockResolvedValue(undefined)
        startTrace.mockResolvedValue({
            status: 'completed',
            frames: [],
            treeNodes: sampleTreeNodes(),
            sessionId: 'run-2'
        } as any)
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })

        await useTraceStore.getState().simpleRun()

        expect(releaseTree).toHaveBeenCalledWith('p1', 'run-1')
        expect(useTraceStore.getState().simpleRunId).toBe('run-2')
    })

    it('restarts for a call loaded inside the last inspected step — the loaded branch renumbers the order', async () => {
        // S1 (positions 1..1 before its calls load) was inspected; loading its calls makes it span 1..5.
        primeBranchToLoad({ status: 'suspended', simpleLastInspected: 'uR#S1@0' })
        getTreeNode.mockResolvedValue({ nodes: sampleChildrenPage().children })
        await useTraceStore.getState().loadSimpleBranch('uR', 0, 'S1')
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([{ index: 0, uri: 'uR', instance: 0, completed: false } as any]))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)

        await useTraceStore.getState().simpleInspect(
            { key: 'uA@1', frameUri: 'uA', frameInstance: 1, stepType: 'out', label: 'uA' })

        // uA@1 (position 4) ran inside S1, so only a fresh run reaches it; the click keeps the kept tree.
        expect(cancelTrace).toHaveBeenCalledWith('p1')
    })

    it('shows the executed tree when a rule error ends the run, so a failed trace is still browsable', async () => {
        cancelTrace.mockResolvedValue(undefined)
        // Running through the error (breakOnErrors:false) terminates the run yet still returns the executed
        // tree — with the failed branch — so the business view opens the failed run instead of showing nothing.
        startTrace.mockResolvedValue({
            status: 'error',
            error: { summary: 'rule boom' },
            frames: [],
            treeNodes: sampleTreeNodes(),
            profile: { nodeCount: 3 }
        } as any)
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })

        await useTraceStore.getState().simpleRun()

        const state = useTraceStore.getState()
        expect(startTrace).toHaveBeenCalledWith('p1', expect.objectContaining({ breakOnErrors: false }))
        expect(state.status).toBe('error')
        expect(state.debugError?.summary).toBe('rule boom')
        // The tree is still there and browsable — that is the whole point of running through the error.
        expect(state.simpleTree?.uri).toBe('uR')
        expect(state.simpleReady).toBe(true)
        expect(state.simpleLoading).toBe(false)
    })

    it('clears breakpoints left over from the advanced mode before the simple run', async () => {
        cancelTrace.mockResolvedValue(undefined)
        setBreakpoints.mockResolvedValue(undefined)
        startTrace.mockResolvedValue({ status: 'completed', frames: [] } as any)
        useTraceStore.setState({ breakpoints: ['uA'], breakpointLabels: { uA: 'A' } })

        await useTraceStore.getState().simpleRun()

        expect(setBreakpoints).toHaveBeenCalledWith('p1', [])
        expect(useTraceStore.getState().breakpoints).toEqual([])
    })

    it('clears server-side breakpoints even when client state has none, so a stale one cannot park the run', async () => {
        // A launch-based business run never loads breakpoints into client state, so the clear must not be
        // gated on it — a breakpoint a previous advanced session persisted server-side would otherwise
        // suspend the run mid-way with no controls to resume. Client breakpoints are already empty here.
        cancelTrace.mockResolvedValue(undefined)
        setBreakpoints.mockResolvedValue(undefined)
        startTrace.mockResolvedValue({ status: 'completed', frames: [], tree: null } as any)

        await useTraceStore.getState().simpleRun()

        expect(setBreakpoints).toHaveBeenCalledWith('p1', [])
    })

    it('surfaces a failed simple run and drops the loading state', async () => {
        cancelTrace.mockResolvedValue(undefined)
        startTrace.mockRejectedValue(new Error('run boom'))

        await useTraceStore.getState().simpleRun()

        const state = useTraceStore.getState()
        expect(state.status).toBe('error')
        expect(state.error).toBe('run boom')
        expect(state.simpleLoading).toBe(false)
        expect(state.simpleReady).toBe(false)
    })

    /** A store primed as if a simple run has finished and its tree is downloaded. */
    /**
     * A ready business view of the sample tree. Given `inspectedUpTo`, a previous inspection ran the trace up to that
     * position of the execution order, so a click on a later row resumes.
     */
    const primeSimpleReady = (extra: object = {}, inspectedUpTo?: number) => {
        const order = buildSimpleOrder(sampleRoot(), {
            [JSON.stringify(['uR', 0, 'S1'])]: sampleChildrenPage().children,
        })
        useTraceStore.setState({
            status: 'completed',
            simpleReady: true,
            simpleTree: sampleRoot(),
            simpleOrder: inspectedUpTo === undefined
                ? order
                : { ...order, 'inspected@0': { pre: inspectedUpTo, end: inspectedUpTo } },
            ...(inspectedUpTo === undefined ? {} : { simpleLastInspected: 'inspected@0' }),
            ...extra,
        } as any)
    }

    /** The second call of table uA, and a step of it. */
    const CALL_A1: SimpleInspectTarget = { key: 'uA@1', frameUri: 'uA', frameInstance: 1, stepType: 'out', label: 'uA' }
    const STEP_A1: SimpleInspectTarget = {
        key: 'uA#SA@1',
        frameUri: 'uA',
        frameInstance: 1,
        stepType: 'over',
        label: '$SA',
        focus: { ref: 'SA', label: '$SA', ownerUri: 'uA', ownerInstance: 1 },
    }

    /** Click a row after the run paused past uA@0, so the click resumes the run to the row. */
    const clickAfterA0 = async (target: SimpleInspectTarget) => {
        primeSimpleReady({ status: 'suspended', simpleLastInspected: 'uA@0' })
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)
        useTraceStore.setState({ frames: [{ index: 0, uri: 'uA', instance: 0, completed: true } as any] })
        await useTraceStore.getState().simpleInspect(target)
    }

    /** The resumed run overflowed sooner this time: it parked in uA@0, with uA@1 never entered. */
    const overflowBeforeA1 = () => {
        getStack.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false } as any,
            { index: 1, uri: 'uA', instance: 0, completed: true, error: true } as any
        ]))
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [{ severity: 'ERROR', summary: 'StackOverflowError' }] })
    }

    it('inspects a call by restarting and running THROUGH it with an inclusive breakpoint', async () => {
        primeSimpleReady()
        cancelTrace.mockResolvedValue(undefined)
        // The restart attaches to nothing (terminated), so a fresh session starts suspended at the root.
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false } as any
        ]))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)

        await useTraceStore.getState().simpleInspect(
            { key: 'uA@1', frameUri: 'uA', frameInstance: 1, stepType: 'out', label: 'uA' })

        const state = useTraceStore.getState()
        expect(cancelTrace).toHaveBeenCalled() // completed run cannot be resumed — restart
        // The one-shot breakpoint is inclusive: the engine suspends right AFTER the call executed,
        // its inputs and result on the stack — one stop, no follow-up step commands.
        expect(setBreakpoints).toHaveBeenCalledWith('p1', ['after:uA@1'])
        expect(resume).toHaveBeenCalled()
        expect(state.simpleSelectedKey).toBe('uA@1')
        expect(state.simpleFocus).toBeNull() // a call keeps the plain frame view
    })

    it('keeps the clicked table selected when running to it hits an error deeper down', async () => {
        primeSimpleReady({ status: 'error' })
        // A previous inspect left the throwing child on screen; clicking the root must not keep flashing it.
        useTraceStore.setState({
            frames: [
                { index: 0, uri: 'uR', instance: 0 } as any,
                { index: 1, uri: 'uBoom', instance: 0, tableId: 'boom-table' } as any,
            ],
            selectedFrameIndex: 1,
        })
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        // The quiet restart lands suspended at the root entry, so stepping it out runs the whole table.
        startTrace.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false } as any
        ]))
        // A rule error parks the run three frames deep, inside a table the root called.
        step.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false } as any,
            { index: 1, uri: 'uChild', instance: 0, completed: false } as any,
            { index: 2, uri: 'uBoom', instance: 0, completed: false, error: { summary: 'boom' } } as any
        ]))
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })

        const inspect = useTraceStore.getState().simpleInspect(
            { key: 'uR@0', frameUri: 'uR', frameInstance: 0, stepType: 'out', label: 'uR' })
        // As soon as the click is accepted, the previous (throwing) frame is cleared so its table cannot
        // linger on screen while the re-run parks deeper and then remaps to the clicked ancestor.
        expect(useTraceStore.getState().selectedFrameIndex).toBeNull()
        expect(useTraceStore.getState().variablesLoading).toBe(true)

        await inspect

        const state = useTraceStore.getState()
        expect(step).toHaveBeenCalledWith('p1', 'out')
        // The run parked on the throwing frame (index 2), but the clicked root (index 0, still on the stack
        // as an ancestor) stays selected — the business view shows the clicked table, not the error frame.
        expect(state.selectedFrameIndex).toBe(0)
        expect(state.simpleUnreached).toBe(false)
        expect(getVariables).toHaveBeenCalledWith('p1', 0)
    })

    it('marks a clicked call the run did not reach, keeping the frame it stopped in to explain why', async () => {
        await clickAfterA0(CALL_A1)
        overflowBeforeA1()

        await useTraceStore.getState().refreshStack()

        const state = useTraceStore.getState()
        expect(state.simpleUnreached).toBe(true)
        expect(state.selectedFrameIndex).toBe(1) // the frame the run stopped in, whose errors say why
        expect(state.simpleLastInspected).toBeNull() // nothing is paused at the row: the next click restarts
        expect(getVariables).toHaveBeenCalledWith('p1', 1)
    })

    it('loads the stop frame for a clicked step whose table the run did not reach', async () => {
        await clickAfterA0(STEP_A1)
        overflowBeforeA1()

        await useTraceStore.getState().refreshStack()

        // A reached step needs no frame variables; an unreached one has only the stop frame's errors to show.
        expect(useTraceStore.getState().simpleUnreached).toBe(true)
        expect(getVariables).toHaveBeenCalledWith('p1', 1)
    })

    it('does nothing when the clicked row is already the one on screen', async () => {
        // A settled inspect has both the highlight and a selected frame; without a frame the same row
        // is allowed to retry (a failed inspect left the loading window empty).
        primeSimpleReady({
            status: 'suspended',
            simpleSelectedKey: 'uA@1',
            simpleLastInspected: 'uA@0',
            selectedFrameIndex: 0
        })

        await useTraceStore.getState().simpleInspect(
            { key: 'uA@1', frameUri: 'uA', frameInstance: 1, stepType: 'out', label: 'uA' })

        // Re-clicking the selected row must not re-run: its inputs and result are already shown.
        expect(cancelTrace).not.toHaveBeenCalled()
        expect(resume).not.toHaveBeenCalled()
        expect(step).not.toHaveBeenCalled()
    })

    it('executes the very next step in place — its line is already current, so no breakpoint can reach it', async () => {
        primeSimpleReady({ status: 'suspended' }, 0)
        step.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false, location: { kind: 'cell', ref: 'S1' } } as any
        ]))
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })
        useTraceStore.setState({ frames: [
            { index: 0, uri: 'uR', instance: 0, completed: false, location: { kind: 'cell', ref: 'S1' } } as any
        ]})

        await useTraceStore.getState().simpleInspect({
            key: 'uR#S1@0',
            frameUri: 'uR',
            frameInstance: 0,
            stepType: 'over',
            label: '$Value$S1',
            focus: { ref: 'S1', label: '$Value$S1', ownerUri: 'uR', ownerInstance: 0 },
        })

        expect(step).toHaveBeenCalledWith('p1', 'over') // executed in place
        expect(resume).not.toHaveBeenCalled()
        expect(cancelTrace).not.toHaveBeenCalled()
    })

    it('remembers the clicked step so Details presents the step, not the paused frame', async () => {
        primeSimpleReady({ status: 'suspended' }, 0)
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)
        useTraceStore.setState({ frames: [{ index: 0, uri: 'uR', instance: 0, completed: true } as any] })

        await useTraceStore.getState().simpleInspect({
            key: 'uR#S1@0',
            frameUri: 'uR',
            frameInstance: 0,
            stepType: 'over',
            label: '$Value$S1',
            focus: { ref: 'S1', label: '$Value$S1', ownerUri: 'uR', ownerInstance: 0 },
        })

        expect(useTraceStore.getState().simpleFocus).toEqual(
            { ref: 'S1', label: '$Value$S1', ownerUri: 'uR', ownerInstance: 0 })
    })

    it('resumes instead of restarting when the clicked call starts after the last inspected subtree', async () => {
        primeSimpleReady({ status: 'suspended', simpleLastInspected: 'uA@0' }) // paused after uA@0 (0..3)
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)
        useTraceStore.setState({ frames: [{ index: 0, uri: 'uA', instance: 0, completed: true } as any] })

        await useTraceStore.getState().simpleInspect(
            { key: 'uA@1', frameUri: 'uA', frameInstance: 1, stepType: 'out', label: 'uA' }) // uA@1 is at pre 4

        expect(cancelTrace).not.toHaveBeenCalled() // still ahead of us — resume reaches it
        expect(resume).toHaveBeenCalled()
    })

    it('restarts for a sub-call of the last inspected call — it already executed during the step out', async () => {
        // uR@0 was inspected: its whole subtree (0..5) has executed by now.
        primeSimpleReady({ status: 'suspended', simpleLastInspected: 'uR@0' })
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false } as any
        ]))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)

        await useTraceStore.getState().simpleInspect(
            { key: 'uA@0', frameUri: 'uA', frameInstance: 0, stepType: 'out', label: 'uA' })

        expect(cancelTrace).toHaveBeenCalled() // pre 2 lies inside 0..5 — only a fresh run reaches it again
    })

    it('steps the root immediately after the restart — it is already the paused frame', async () => {
        primeSimpleReady()
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false } as any
        ]))
        step.mockResolvedValue({ status: 'suspended', frames: [
            { index: 0, uri: 'uR', instance: 0, completed: true } as any
        ]} as any)
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })

        await useTraceStore.getState().simpleInspect(
            { key: 'uR@0', frameUri: 'uR', frameInstance: 0, stepType: 'out', label: 'uR' })

        expect(step).toHaveBeenCalledWith('p1', 'out') // executed in place, no breakpoint needed
        expect(resume).not.toHaveBeenCalled()
    })

    it('drops the resume anchor when the run finishes without reaching the target', () => {
        getStack.mockResolvedValue({ status: 'completed', frames: [] } as any)
        useTraceStore.setState({ simpleLastInspected: 'uR@0' })

        // A conditionally-skipped target never fires its breakpoint; the run just finishes.
        useTraceStore.getState().onSocketStatus('completed')

        expect(useTraceStore.getState().simpleLastInspected).toBeNull() // the next click restarts
    })

    it('marks a clicked step whose run finished before it as not reached, keeping it selected', async () => {
        await clickAfterA0(STEP_A1)
        getStack.mockResolvedValue({ status: 'completed', frames: [] } as any)

        // A click runs to its row and parks there; a run that finishes instead never reached the row.
        useTraceStore.getState().onSocketStatus('completed')

        const state = useTraceStore.getState()
        expect(state.simpleUnreached).toBe(true)
        expect(state.simpleSelectedKey).toBe('uA#SA@1') // the clicked row stays selected
        expect(state.simpleLastInspected).toBeNull() // nothing is paused, so the next click restarts
    })

    it('leaves a reached row as it is when the session ends later', async () => {
        await clickAfterA0(CALL_A1)
        getStack.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false } as any,
            { index: 1, uri: 'uA', instance: 1, completed: true } as any
        ]))
        getVariables.mockResolvedValue({ parameters: [], steps: [], errors: [] })
        await useTraceStore.getState().refreshStack() // the run parked at the row

        // Ten idle minutes later the session is reaped, or a project edit ends it.
        getStack.mockResolvedValue({ status: 'completed', frames: [] } as any)
        useTraceStore.getState().onSocketStatus('completed')
        await useTraceStore.getState().refreshStack()

        expect(useTraceStore.getState().simpleUnreached).toBe(false)
    })

    it('does not take a terminated session for a run that ended before the row', async () => {
        await clickAfterA0(CALL_A1)

        useTraceStore.getState().onSocketStatus('terminated')

        expect(useTraceStore.getState().simpleUnreached).toBe(false)
        expect(useTraceStore.getState().simpleSelectedKey).toBeNull()
    })

    it('tries a row the run did not reach again on a re-click', async () => {
        primeSimpleReady({
            status: 'completed',
            simpleSelectedKey: 'uA@1',
            selectedFrameIndex: 0,
            simpleInspectFrame: { uri: 'uA', instance: 1 },
            simpleUnreached: true
        })
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([{ index: 0, uri: 'uR', instance: 0, completed: false } as any]))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)

        await useTraceStore.getState().simpleInspect(CALL_A1)

        expect(startTrace).toHaveBeenCalled() // the next run may get there
        expect(resume).toHaveBeenCalled()
    })

    it('drops the focus and selection of a run that ends with no click under way', () => {
        getStack.mockResolvedValue({ status: 'completed', frames: [] } as any)
        useTraceStore.setState({ status: 'suspended', sessionId: 'live', simpleSelectedKey: 'uR@0' })

        useTraceStore.getState().onSocketStatus('completed', undefined, 'live')

        expect(useTraceStore.getState().simpleUnreached).toBe(false)
        expect(useTraceStore.getState().simpleSelectedKey).toBeNull()
    })

    it('takes the trace mode from the launch route params, not a view toggle', () => {
        // The mode is chosen at launch (the Advanced tracer checkbox on the JSF page) and carried in the URL;
        // the view applies it and no longer toggles it.
        useTraceStore.setState({ advanced: false })
        useTraceStore.getState().setRouteParams({ projectId: 'p1', tableId: 't1', advanced: true })
        expect(useTraceStore.getState().advanced).toBe(true)

        useTraceStore.getState().setRouteParams({ projectId: 'p1', tableId: 't1', advanced: false })
        expect(useTraceStore.getState().advanced).toBe(false)
    })

    it('keeps the snapshot tree untouched while an inspection re-runs the trace', async () => {
        primeSimpleReady()
        const snapshot = useTraceStore.getState().simpleTree
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false } as any
        ]))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)

        await useTraceStore.getState().simpleInspect(
            { key: 'uA@1', frameUri: 'uA', frameInstance: 1, stepType: 'out', label: 'uA' })

        expect(useTraceStore.getState().simpleTree).toBe(snapshot) // the original tree never changes
        expect(useTraceStore.getState().simpleReady).toBe(true)
    })

    it('does not apply the fresh root stack on inspect restart — and clears the previous selection', async () => {
        // A prior inspection left a deep table (uA) on screen. Clicking another node forces a fresh run:
        // the root stack must not be painted (that would flash the root), and the previous selection must
        // be cleared too (holding uA would flash the wrong table, e.g. a throwing child before the target).
        // The resume here is mocked, so no settle happens — Details stays in the loading window.
        const previous = [
            { index: 0, uri: 'uR', instance: 0, completed: true } as any,
            { index: 1, uri: 'uA', instance: 0, completed: false } as any,
        ]
        primeSimpleReady({
            status: 'suspended',
            simpleLastInspected: 'uR@0',
            frames: previous,
            selectedFrameIndex: 1
        })
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([{ index: 0, uri: 'uR', instance: 0, completed: false } as any]))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)

        await useTraceStore.getState().simpleInspect(
            { key: 'uB@0', frameUri: 'uB', frameInstance: 0, stepType: 'out', label: 'uB' })

        expect(cancelTrace).toHaveBeenCalled() // an earlier node needs a fresh run
        expect(resume).toHaveBeenCalled() // run to the target with an inclusive breakpoint
        // The fresh root stack was never applied; the previous frames stay only as inert state.
        expect(useTraceStore.getState().frames).toBe(previous)
        expect(useTraceStore.getState().selectedFrameIndex).toBeNull()
        expect(useTraceStore.getState().variablesLoading).toBe(true)
    })

    it('clears the inspect loading window when resume fails, and allows retrying the same row', async () => {
        primeSimpleReady({ status: 'suspended', simpleLastInspected: 'uR@0' })
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([{ index: 0, uri: 'uR', instance: 0, completed: false } as any]))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockRejectedValue(new Error('resume boom'))

        await useTraceStore.getState().simpleInspect(
            { key: 'uB@0', frameUri: 'uB', frameInstance: 0, stepType: 'out', label: 'uB' })

        expect(useTraceStore.getState().variablesLoading).toBe(false)
        expect(useTraceStore.getState().selectedFrameIndex).toBeNull()
        expect(useTraceStore.getState().simpleSelectedKey).toBeNull()
        expect(useTraceStore.getState().error).toBe('resume boom')

        // Same row can be clicked again — a settled highlight would have been a no-op.
        resume.mockResolvedValue(undefined)
        await useTraceStore.getState().simpleInspect(
            { key: 'uB@0', frameUri: 'uB', frameInstance: 0, stepType: 'out', label: 'uB' })
        expect(resume).toHaveBeenCalledTimes(2)
        expect(useTraceStore.getState().simpleSelectedKey).toBe('uB@0')
        expect(useTraceStore.getState().variablesLoading).toBe(true) // handed off to a running resume
    })

    it('clears the inspect loading window when a step-at-target fails', async () => {
        // Restart lands on the clicked table's fresh entry, so inspect steps it out instead of run-to.
        primeSimpleReady({ status: 'error' })
        cancelTrace.mockResolvedValue(undefined)
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([
            { index: 0, uri: 'uR', instance: 0, completed: false } as any
        ]))
        step.mockRejectedValue(new Error('step boom'))

        await useTraceStore.getState().simpleInspect(
            { key: 'uR@0', frameUri: 'uR', frameInstance: 0, stepType: 'out', label: 'uR' })

        expect(step).toHaveBeenCalledWith('p1', 'out')
        expect(useTraceStore.getState().variablesLoading).toBe(false)
        expect(useTraceStore.getState().selectedFrameIndex).toBeNull()
        expect(useTraceStore.getState().simpleSelectedKey).toBeNull()
        expect(useTraceStore.getState().error).toBe('step boom')
    })

    it('restores suspended status when a socket-settle refresh fails, so the same row can be re-inspected', async () => {
        // A business inspect ran the target; a resume left status 'running' while its suspension is awaited.
        primeSimpleReady({
            status: 'running',
            selectedFrameIndex: null,
            variablesLoading: true,
            simpleSelectedKey: 'uB@0',
        })
        // The 'suspended' socket event delegates to refreshStack (it sets no status itself), and that fetch fails.
        getStack.mockRejectedValue(new Error('stack boom'))
        useTraceStore.getState().onSocketStatus('suspended')
        await new Promise(resolve => setTimeout(resolve, 0)) // let the fire-and-forget refresh reject

        // Without applyStack to settle it, status would stay a stale 'running' and wedge the guard below;
        // the failed refresh must restore the suspended status the socket already reported.
        expect(useTraceStore.getState().status).toBe('suspended')
        expect(useTraceStore.getState().variablesLoading).toBe(false)
        expect(useTraceStore.getState().error).toBe('stack boom')
        // Highlight stays so the same row can be re-inspected (no settled frame selected).
        expect(useTraceStore.getState().simpleSelectedKey).toBe('uB@0')
        expect(useTraceStore.getState().selectedFrameIndex).toBeNull()

        // The same row now retries instead of being blocked by 'running': the inspect enters its restart.
        cancelTrace.mockResolvedValue(undefined)
        startTrace.mockResolvedValue(suspended([{ index: 0, uri: 'uR', instance: 0, completed: false } as any]))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)

        await useTraceStore.getState().simpleInspect(
            { key: 'uB@0', frameUri: 'uB', frameInstance: 0, stepType: 'out', label: 'uB' })

        expect(cancelTrace).toHaveBeenCalled()
    })

    it('ignores a second inspect click while one is mid-flight, so it cannot cancel the first session', async () => {
        // The run-to branch neither raises `loading` nor flips status to 'running' until an awaited
        // breakpoint round-trip completes; without the single-flight guard a second click in that window
        // would restart and cancel the session the first inspect is about to resume.
        primeSimpleReady({ status: 'suspended' }, 0)
        const slowCancel = deferred<void>()
        cancelTrace.mockReturnValue(slowCancel.promise) // the first inspect's restart parks on cancelTrace
        getStack.mockRejectedValue(new Error('no session'))
        startTrace.mockResolvedValue(suspended([{ index: 0, uri: 'uR', instance: 0, completed: false } as any]))
        setBreakpoints.mockResolvedValue(undefined)
        resume.mockResolvedValue(undefined)

        const first = useTraceStore.getState().simpleInspect(
            { key: 'uB@0', frameUri: 'uB', frameInstance: 0, stepType: 'out', label: 'uB' })
        // A second click arrives while the first inspect is still parked inside its restart.
        await useTraceStore.getState().simpleInspect(
            { key: 'uC@0', frameUri: 'uC', frameInstance: 0, stepType: 'out', label: 'uC' })

        expect(cancelTrace).toHaveBeenCalledTimes(1) // the second click was a no-op — no second restart
        slowCancel.resolve()
        await first
    })
})
