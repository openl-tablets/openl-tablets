import { create } from 'zustand'
import { notification } from 'services/popups'
import type {
    CallNodeView,
    DebugError,
    DebugFrameVariables,
    DebugFrameView,
    DebugStackView,
    DebugStatus,
    DispatchInfo,
    ProfileSummaryView,
    RawTableView,
    StepType,
    StepValueView,
    TraceParameterValue,
    WatchView,
} from 'types/trace'
import { ApiHttpError, EmptyError } from 'services/apiCall'
import traceService from 'services/traceService'
import { walkDepthFirst } from 'utils/depthFirst'
import { errorMessageOr } from 'utils/errorMessage'
import { isTraceExecutionTerminal } from 'utils/traceExecutionStatus'

/** Cap on rows fetched per table; the backend slices and reports totalRows when more rows exist. */
const MAX_TABLE_ROWS = 500

/** The `startTrace` request shape, derived from the service so it stays in sync without duplication. */
type LaunchOptions = Parameters<typeof traceService.startTrace>[1]

/**
 * Base launch options shared by every start: the table plus the current module / test-range / input scoping.
 * Callers add the mode-specific flags (stopAtEntry, profiling, includeTree) as overrides.
 */
const launchOptions = (
    scope: { tableId: string; fromModule: string | null; testRanges: string | null; inputJson: string | null },
    overrides: Partial<LaunchOptions>
): LaunchOptions => ({
    tableId: scope.tableId,
    ...(scope.fromModule ? { fromModule: scope.fromModule } : {}),
    ...(scope.testRanges ? { testRanges: scope.testRanges } : {}),
    ...(scope.inputJson ? { inputJson: scope.inputJson } : {}),
    ...overrides,
})

/** Execution-order range of a call or step in the simple-mode tree: where it starts and where its subtree ends. */
interface SimpleOrderRange {
    pre: number
    end: number
}

/** Where the subtree of the last inspected row ends in the execution order, if a row was inspected. */
const inspectedEnd = (ranges: Record<string, SimpleOrderRange>, key: string | null): number | null =>
    key === null ? null : ranges[key]?.end ?? null

/**
 * Whether a row is still reached by resuming the suspended run. Execution can only move forward: a row is reachable
 * when it starts after everything the previous inspection already ran, its own subtree included. Anything else, an
 * earlier row or a sub-call of the inspected one, has executed and needs a fresh run.
 */
const reachedByResuming = (status: DebugStatus | null, last: number | null, order: SimpleOrderRange | null): boolean =>
    status === 'suspended' && last !== null && order !== null && order.pre > last

/**
 * A clicked step, remembered so the Details panel can present the suspension as that step — like the
 * classic trace did: the owning table's inputs as Parameters, the step's own value as `return`.
 */
export interface SimpleStepFocus {
    /** Step reference within its owning table (`R2C3`-style). */
    ref: string
    /** Display name of the step (its `$...` cell name). */
    label: string
    /** The owning table, to locate its frame on the suspended stack. */
    ownerUri: string
    ownerInstance: number
}

/** Where the loading of a step's calls stands: under way, or nothing more to load. */
export type SimpleBranchState = 'loading' | 'ended'

/** A tree row the simple mode inspects: its breakpoint key plus the frame the suspension lands in. */
export interface SimpleInspectTarget {
    /** Breakpoint key: `uri@instance` for a call, `uri#ref@instance` for a step. */
    key: string
    /** URI of the frame the suspension stops in (the call itself, or the step's owning table). */
    frameUri: string
    /** Execution index of that frame. */
    frameInstance: number
    /** The step that completes the target after the stop: `out` runs a call to its exit, `over` runs a step. */
    stepType: Extract<StepType, 'out' | 'over'>
    /** Display label for the one-shot breakpoint. */
    label?: string
    /** Set when the clicked row is a step, so Details shows the step rather than the paused frame. */
    focus?: SimpleStepFocus
    /**
     * Unique identity of the clicked tree row, for the selection highlight. Distinct from {@link key}:
     * several rows can share one run key — every static cell of a table runs the same table through — so
     * the highlight must key off the row itself, not the run target, or all of them would light up.
     */
    selectionKey?: string
}

interface DebugState {
    // Route params
    projectId: string | null
    tableId: string | null
    fromModule: string | null
    testRanges: string | null
    inputJson: string | null

    // Session state
    status: DebugStatus | null
    /** Identity of the watched debug session; socket events of any other session are dropped. */
    sessionId: string | null
    frames: DebugFrameView[]
    /** The whole executed call tree once the trace finishes (profiling mode); shown instead of the empty stack. */
    tree: CallNodeView | null
    /** Lazily-fetched children of expanded tree steps, keyed by `treeChildKey(uri, instance, step)`; paged. */
    treeChildren: Record<string, CallNodeView[]>
    /** Tree steps currently fetching their next page of children, so the row can show a spinner. */
    treeLoading: Record<string, boolean>
    /** Bounded hot-spots overview of a finished profiling run (slowest tables by own time); null otherwise. */
    profile: ProfileSummaryView | null
    debugError: DebugError | null
    selectedFrameIndex: number | null
    variables: DebugFrameVariables | null
    variablesLoading: boolean
    /** Increments on every suspension so views that depend on the current line (table highlight) refresh. */
    stackVersion: number
    /** Increments each time a new run starts, so views can drop per-run UI state (tree expansions). */
    runId: number
    breakpoints: string[]
    breakpointLabels: Record<string, string>
    /** A one-shot breakpoint set by runTo; dropped on the next suspension so "run to here" leaves none behind. */
    transientBreakpoint: string | null
    /** Profiling mode: retain the executed call tree so returned branches stay browsable. Toggling restarts. */
    profiling: boolean
    /** Cells watched across the run, by name or ref. Applied on the next run, since a watch captures from the start. */
    watches: string[]
    /** The watched cells' values across the run, or null before they are fetched. */
    watch: WatchView | null
    /** Raw table grids cached by tableId for the session; the structure is immutable while suspended. */
    rawTableCache: Record<string, RawTableView>

    // Simple (business) mode: a full profiled run whose upper levels arrive at once and whose deep branches load
    // from the tree the server keeps after the run; a row is inspected by re-running.
    /** Whether the advanced debugger UI is shown; the simple business view is the default. */
    advanced: boolean
    /** The executed call tree of the last simple-mode run. Immutable once captured — re-runs never touch it. */
    simpleTree: CallNodeView | null
    /** Session id of the run that recorded the tree; the server keeps the tree under it for the branches. */
    simpleRunId: string | null
    /** The sub-calls of the steps loaded on expand, keyed by `treeChildKey(uri, instance, step)`. */
    simpleChildren: Record<string, CallNodeView[]>
    /**
     * Steps whose calls are loading, so the row shows it, or that the kept tree has no more calls of, so their rows
     * stop offering to load them; by the same key.
     */
    simpleBranchState: Record<string, SimpleBranchState>
    /** True once the server reports the kept tree released: no branch loads until the trace runs again. */
    simpleTreeReleased: boolean
    /**
     * Execution-order ranges by breakpoint key, deciding whether a click can resume or must restart. Null after a
     * branch loaded: the order is numbered again on the next click, not on every load.
     */
    simpleOrder: Record<string, SimpleOrderRange> | null
    /** True once the tree has arrived and is browsable. */
    simpleReady: boolean
    /** True while the simple run executes and its tree arrives. */
    simpleLoading: boolean
    /** Breakpoint key of the row whose values are being shown, for the selection highlight. */
    simpleSelectedKey: string | null
    /**
     * Breakpoint key of the last inspected row; a row starting after its subtree can be resumed to, else restart.
     * A key rather than a position: a branch loaded later renumbers the rows after it.
     */
    simpleLastInspected: string | null
    /** The clicked step when the last inspection was a step, so Details presents the step, not the frame. */
    simpleFocus: SimpleStepFocus | null
    /**
     * The table a business-view click is inspecting. When running to it stops on a deeper frame — an error
     * parked the run inside a table it called — the clicked table is still on the stack as an ancestor, so it
     * stays selected instead of the unrelated frame the suspend landed on. Null for a step inspection.
     */
    simpleInspectFrame: { uri: string; instance: number } | null
    /**
     * True when the run started to inspect a business-view row settled without the row's table on the stack.
     * The run re-executes the rules, and it can stop before the row: a stack overflow comes at a different
     * depth on each run. The Details panel then says so and shows why the run stopped.
     */
    simpleUnreached: boolean

    /** Show the decision-table per-condition breakdown in both trees; off shows only the returned rule. */
    showDetailed: boolean

    // UI
    loading: boolean
    error: string | null

    // Actions
    setRouteParams: (params: {
        projectId: string
        tableId: string
        fromModule?: string | null
        testRanges?: string | null
        inputJson?: string | null
        advanced?: boolean
    }) => void
    start: () => Promise<void>
    refreshStack: () => Promise<void>
    selectFrame: (index: number) => Promise<void>
    /** Load a table's raw grid, returning the cached copy when already fetched this session. */
    loadRawTable: (tableId: string) => Promise<RawTableView>
    stepInto: () => Promise<void>
    stepOver: () => Promise<void>
    stepOut: () => Promise<void>
    resume: () => Promise<void>
    pause: () => Promise<void>
    /** Run execution to a node (table/cell/rule breakpoint key) without leaving a permanent breakpoint. */
    runTo: (key: string, label?: string) => Promise<void>
    /** Turn profiling on/off; restarts the trace since the executed tree can only be captured from the start. */
    setProfiling: (value: boolean) => Promise<void>
    /** Re-run the whole trace from the top with the current table, input, profiling, and watches. */
    rerun: () => Promise<void>
    /** Replay a returned branch: restart from the top and run to that table so it is live again, with values. */
    replayNode: (uri: string, label?: string) => Promise<void>
    /** Replace the watch set. Applied on the next collect/run, since a watch captures from the start. */
    setWatchCells: (cells: string[]) => Promise<void>
    /** Run the whole trace to completion collecting the watched cells, then fetch the series. */
    collectWatch: () => Promise<void>
    /** Fetch the watched cells' values gathered so far. */
    fetchWatch: () => Promise<void>
    terminate: () => Promise<void>
    loadBreakpoints: () => Promise<void>
    toggleBreakpoint: (uri: string, label?: string) => Promise<void>
    onSocketStatus: (status: DebugStatus, message?: string, sessionId?: string | null) => void
    fetchTerminalError: () => Promise<void>
    fetchLazyParameter: (parameterId: number) => Promise<TraceParameterValue>
    /** Fetch the next page of a tree step's executed sub-calls (lazy executed-tree loading). */
    fetchTreeChildren: (uri: string, instance: number, step: string) => Promise<void>
    /** Toggle the decision-table condition breakdown shown in both trees (business and advanced). */
    setShowDetailed: (value: boolean) => void
    /** Simple mode Run: execute the whole trace recording its tree, then download its upper levels for browsing. */
    simpleRun: () => Promise<void>
    /** Simple mode click: re-run execution through the clicked row so its inputs and result become readable. */
    simpleInspect: (target: SimpleInspectTarget) => Promise<void>
    /** Load the next part of a step's branch from the kept tree; the calculation does not run again. */
    loadSimpleBranch: (uri: string, instance: number, step: string) => Promise<void>
    reset: () => void
}

/** Cache key for a tree step's lazily-fetched children: the frame's (uri, instance) plus the step ref. */
export const treeChildKey = (uri: string, instance: number, step: string): string =>
    JSON.stringify([uri, instance, step])

/**
 * Put a tree back together from a flat list the server sends (`treeNodes`, or a branch). Each call is attached to
 * the step of its parent that made it, in the order of the list, which is the order the calls ran. The list holds no
 * nesting of its own, so a tree thousands of calls deep is rebuilt without recursion. A node names its dispatch by
 * position in `dispatches`, and gets that dispatch back.
 *
 * Returns the calls that name no parent: the root of `treeNodes`, or the calls of the step a branch was loaded for.
 */
const callsFromNodes = (nodes: CallNodeView[], dispatches?: DispatchInfo[] | null): CallNodeView[] => {
    const rebuilt = nodes.map(node => ({
        ...node,
        steps: node.steps.map(step => ({ ...step })),
        ...(node.dispatchIndex == null ? {} : { dispatch: dispatches?.[node.dispatchIndex] ?? null }),
    }))
    // The steps of a parent by reference, read once per parent, so attaching a call costs the same however many
    // steps its parent has.
    const stepsOf = new Map<CallNodeView, Map<string, StepValueView>>()
    const stepOf = (parent: CallNodeView, ref: string): StepValueView | undefined => {
        let steps = stepsOf.get(parent)
        if (!steps) {
            steps = new Map(parent.steps.map(step => [step.ref, step]))
            stepsOf.set(parent, steps)
        }
        return steps.get(ref)
    }
    const tops: CallNodeView[] = []
    for (const node of rebuilt) {
        const parent = node.parent == null ? undefined : rebuilt[node.parent]
        const step = parent && node.parentStep != null ? stepOf(parent, node.parentStep) : undefined
        if (step) {
            step.children ??= []
            step.children.push(node)
        } else if (node.parent == null) {
            tops.push(node)
        }
    }
    return tops
}

/** The root of the tree a business-view run sends (`treeNodes`), or null for an empty list. */
export const treeFromNodes = (nodes: CallNodeView[], dispatches?: DispatchInfo[] | null): CallNodeView | null =>
    callsFromNodes(nodes, dispatches)[0] ?? null

/**
 * Number every call and step of a fully downloaded tree in execution order. `pre` is the position where
 * the row starts executing and `end` the last position inside it, so a click can only be reached by
 * resuming when its `pre` lies after the whole subtree of the previously inspected row — anything at or
 * before that point (including the row's own sub-calls) has already executed and needs a restart. A tree
 * thousands of calls deep is numbered without running out of call stack.
 */
export const buildSimpleOrder = (
    root: CallNodeView,
    children: Record<string, CallNodeView[]>
): Record<string, SimpleOrderRange> => {
    const order: Record<string, SimpleOrderRange> = {}
    let counter = 0
    walkDepthFirst(later => {
        const visitStep = (node: CallNodeView, step: StepValueView): void => {
            const stepPre = counter
            counter += 1
            const kids = step.children ?? children[treeChildKey(node.uri, node.instance, step.ref)] ?? []
            later(...kids.map(kid => () => visit(kid)), () => {
                order[`${node.uri}#${step.ref}@${node.instance}`] = { pre: stepPre, end: counter - 1 }
            })
        }
        const visit = (node: CallNodeView): void => {
            // A step reference is not an execution of its own — the original step already holds its range.
            if (node.kind === 'stepRef') {
                return
            }
            const pre = counter
            counter += 1
            later(...node.steps.map(step => () => visitStep(node, step)), () => {
                order[`${node.uri}@${node.instance}`] = { pre, end: counter - 1 }
            })
        }
        visit(root)
    })
    return order
}

/** The business-mode snapshot fields at rest, so a fresh run or a view switch returns the view to its Run prompt. */
const SIMPLE_SNAPSHOT_RESET = {
    simpleTree: null,
    simpleRunId: null,
    simpleChildren: {},
    simpleBranchState: {},
    simpleTreeReleased: false,
    simpleOrder: {},
    simpleReady: false,
    simpleLoading: false,
    simpleSelectedKey: null,
    simpleLastInspected: null,
    simpleFocus: null,
    simpleInspectFrame: null,
    simpleUnreached: false,
}

const initialState = {
    projectId: null,
    tableId: null,
    fromModule: null,
    testRanges: null,
    inputJson: null,
    status: null,
    sessionId: null,
    frames: [],
    tree: null,
    treeChildren: {},
    treeLoading: {},
    profile: null,
    debugError: null,
    selectedFrameIndex: null,
    variables: null,
    variablesLoading: false,
    stackVersion: 0,
    runId: 0,
    breakpoints: [],
    breakpointLabels: {},
    transientBreakpoint: null,
    profiling: false,
    watches: [],
    watch: null,
    rawTableCache: {},
    advanced: false,
    ...SIMPLE_SNAPSHOT_RESET,
    showDetailed: false,
    loading: false,
    error: null,
}

// A settled run whose frames can still be inspected: paused at a step, or finished (completed/failed) with
// the root frame still published — so the final result is readable after a run to completion, not only at a stop.
const isInspectable = (status: DebugStatus | null): boolean =>
    status === 'suspended' || status === 'completed' || status === 'error'

/**
 * The frame a settled stack puts in focus: the current or failing one at the top, the root call once the run
 * completed, and none while the stack cannot be inspected.
 */
const focusedFrame = (status: DebugStatus, topIndex: number | null): number | null => {
    if (!isInspectable(status) || topIndex === null) {
        return null
    }
    return status === 'completed' ? 0 : topIndex
}

/**
 * Whether the top frame is paused exactly at an inspected target, so that one step finishes it: a call at its
 * fresh entry, or the owning frame already on the line of the clicked step.
 */
const pausedAtTarget = (
    top: DebugFrameView | undefined,
    frameUri: string,
    frameInstance: number,
    stepType: SimpleInspectTarget['stepType'],
    focus: SimpleStepFocus | undefined
): boolean =>
    top?.uri === frameUri && top.instance === frameInstance && !top.completed
        && (stepType === 'over' ? top.location?.ref === focus?.ref : !top.location)

/**
 * The table a business-view inspection targets: the clicked call, or the owner of the clicked step. Null with
 * no inspection under way.
 */
const inspectedTable = (
    inspectFrame: DebugState['simpleInspectFrame'],
    focus: SimpleStepFocus | null
): { uri: string; instance: number } | null =>
    inspectFrame ?? (focus ? { uri: focus.ownerUri, instance: focus.ownerInstance } : null)

/**
 * Tells a failed request in a notification, its message or the fallback. An expired session is not told: the sign-in
 * prompt answers it, and a toast would only cover that prompt.
 */
const notifyFailure = (error: unknown, fallback: string): void => {
    if (!(error instanceof EmptyError)) {
        notification.error({ title: errorMessageOr(error, fallback) })
    }
}

/**
 * What a failed request shows in the panel: its message or the fallback, with what else the failure sets. An expired
 * session shows nothing: the sign-in prompt answers it, and the panel under the prompt keeps what it showed.
 */
const failure = (error: unknown, fallback: string, sets: Partial<DebugState> = {}): Partial<DebugState> =>
    (error instanceof EmptyError ? {} : { ...sets, error: errorMessageOr(error, fallback) })

/** Sub-calls requested per lazy /tree/children page; the server caps a page at this size too. */
const TREE_PAGE_SIZE = 100

export const useTraceStore = create<DebugState>((set, get) => {
    // True only while a quiet inspect restart cancels the old session and starts a fresh one, so the old
    // session's 'terminated' socket echo can be ignored instead of blanking the panel mid-restart.
    let restarting = false

    // True while a business-view inspect is mid-flight. Its run-to branch raises no `loading` flag and only
    // flips status to 'running' after an awaited breakpoint round-trip, so without this guard a second row
    // click in that window would start an overlapping inspect that cancels the first one's session.
    let inspecting = false

    // True from a business-view click until the run it starts settles: parked at the row, or ended before it.
    // Only that settle can tell the row was not reached; a later one (a session reaped, a project edited) cannot.
    let awaitingRow = false

    // True while a run to a node or a replay is under way: a second click meanwhile would resume the session past
    // the node, or start another session over the one the first click starts. No replay starts during a run to a
    // node either: that run would resume the session the replay starts.
    let runningTo = false
    let replaying = false

    // The breakpoint writes on their way, sent one after another so the backend takes them in the order they were made.
    let breakpointWrites: Promise<unknown> = Promise.resolve()
    // The toggles whose writes have not answered yet, oldest first, and the set the backend confirmed before them.
    let pendingToggles: { id: number; uri: string; added: boolean }[] = []
    let confirmedBreakpoints: string[] = []
    let toggleCount = 0

    /** A breakpoint set with one toggle applied. */
    const withToggle = (set: string[], toggle: { uri: string; added: boolean }): string[] => {
        if (!toggle.added) return set.filter(b => b !== toggle.uri)
        return set.includes(toggle.uri) ? set : [...set, toggle.uri]
    }

    /** Apply a freshly fetched stack, auto-selecting the current (top) frame when suspended. */
    const applyStack = (stack: DebugStackView): void => {
        const topIndex = stack.frames.length > 0 ? stack.frames.length - 1 : null
        // While suspended (or stopped at an error) the frame of interest is the current/failing one at the top;
        // once the run completes, the result to surface is the root call at index 0 — not whichever deep frame
        // the last suspend happened to leave published.
        let focusIndex = focusedFrame(stack.status, topIndex)
        // In the business view a click inspects one table. If running to it stopped on a deeper frame — an
        // error parked the run inside a table it called — keep the clicked table selected (still on the stack
        // as an ancestor) so its own table and inputs show, not the unrelated frame the suspend landed on.
        const inspectFrame = get().simpleInspectFrame
        const target = inspectedTable(inspectFrame, get().simpleFocus)
        const targetIndex = target
            ? stack.frames.findLastIndex(frame => frame.uri === target.uri && frame.instance === target.instance)
            : -1
        if (inspectFrame && !get().advanced && focusIndex !== null && targetIndex >= 0) {
            focusIndex = targetIndex
        }
        // The inspected row's table may be missing from the stack the click settles on: the run stopped before
        // reaching it. The focus then stays on the frame the run stopped in, so the panel can show why it
        // stopped, and nothing is paused at the row, so the next click starts a fresh run. A run that ended
        // before the row has already said so, and the stack it ends with cannot reach it either.
        const missed = awaitingRow && !get().advanced && target !== null && targetIndex < 0
        awaitingRow = false
        const transient = get().transientBreakpoint
        set({
            ...(missed ? { simpleUnreached: true, simpleLastInspected: null } : {}),
            status: stack.status,
            // Every stack response names its session; remembering it lets socket events be attributed.
            ...(stack.sessionId ? { sessionId: stack.sessionId } : {}),
            frames: stack.frames,
            tree: stack.tree ?? null,
            // A run without a tree yet (starting/running/rerun) invalidates any browsed sub-calls from the
            // previous run; keep them only while browsing the completed tree.
            ...(stack.tree ? {} : { treeChildren: {}, treeLoading: {} }),
            profile: stack.profile ?? null,
            debugError: stack.error ?? null,
            selectedFrameIndex: focusIndex,
            variables: null,
            variablesLoading: false,
            stackVersion: get().stackVersion + 1,
            transientBreakpoint: null,
        })
        // Drop the one-shot run-to breakpoint once execution settles — whether it stopped there, stopped
        // at another breakpoint, or ran to the end without reaching it (a conditionally-skipped target).
        // applyStack only runs on a settled (non-running) stack, so clearing it here leaves none behind.
        // Remove it only if still present — a plain toggle would re-add a transient the user cleared meanwhile.
        if (transient && get().breakpoints.includes(transient)) {
            void get().toggleBreakpoint(transient)
        }
        if (focusIndex !== null) {
            void get().selectFrame(focusIndex)
        }
        // Watches accumulate as cells execute, so refresh the series on every stop (step/resume/completion),
        // not only on Collect — the panel then tracks the value as the user steps through.
        if (get().watches.length > 0) {
            void get().fetchWatch()
        }
    }

    /** Takes one step. A step that answers after the trace started again belongs to the run before: it is dropped. */
    const runStep = async (step: () => Promise<DebugStackView>): Promise<void> => {
        const { projectId, runId } = get()
        if (!projectId) return
        set({ loading: true, error: null })
        try {
            const stack = await step()
            if (get().runId === runId) {
                applyStack(stack)
            }
        } catch (error) {
            if (get().runId === runId) {
                set(failure(error, 'Step failed'))
            }
        } finally {
            if (get().runId === runId) {
                set({ loading: false })
            }
        }
    }

    /**
     * Mark the beginning of a new run: clear transient flags and bump runId so views drop their
     * per-run UI state (tree expansions). Every path that launches a run must go through this.
     */
    const beginRun = (extra: Partial<DebugState> = {}): void =>
        set({ loading: true, error: null, runId: get().runId + 1, ...extra })

    /** Restart the session from the top with the current settings, re-applying the user's breakpoints. */
    /**
     * Run to a node (its breakpoint key) without leaving a permanent breakpoint: add a one-shot breakpoint unless the
     * user already pinned one here, then resume. applyStack drops it on the next suspension. Only meaningful while
     * paused.
     */
    const runToNode = async (key: string, label?: string): Promise<void> => {
        if (runningTo || get().status !== 'suspended') return
        runningTo = true
        try {
            if (!get().breakpoints.includes(key)) {
                await get().toggleBreakpoint(key, label)
                set({ transientBreakpoint: key })
            }
            // The breakpoint may still be on its way behind earlier writes: the run waits until the backend has it,
            // and does not start when the backend refused it.
            await breakpointWrites
            if (get().breakpoints.includes(key)) {
                await get().resume()
            }
        } finally {
            runningTo = false
        }
    }

    const restart = async (): Promise<void> => {
        const { projectId, breakpoints } = get()
        if (!projectId) return
        await get().terminate()
        await get().start()
        // A fresh session has no breakpoints; re-apply the ones the user had set.
        if (breakpoints.length > 0) {
            try {
                await traceService.setBreakpoints(projectId, breakpoints)
            } catch {
                // best-effort: the user can re-add them
            }
        }
    }

    /**
     * Restart the session for a business-mode inspect WITHOUT blanking the panel — and without ever painting
     * the root. The backend session is cancelled and a fresh one started at the root entry, but that root
     * stack is NOT applied to the panel: the previously inspected table stays on screen until the target
     * inspection settles. The fresh stack is returned so the caller can decide how to reach the target from
     * the root, instead of reading it from the (still previous) displayed frames.
     *
     * <p>This is what keeps navigating flicker-free on a deep call tree: the panel goes straight from the
     * previous table to the target's, never flashing the root and its parameters in between. Unlike
     * {@link restart} it never routes through {@code terminate}, which clears the stack.
     */
    const restartQuietly = async (): Promise<DebugStackView | null> => {
        const { projectId, tableId, fromModule, testRanges, inputJson } = get()
        if (!projectId || !tableId) return null
        restarting = true
        // Bump the run id and raise loading so any late echo — the cancelled session's, or the fresh
        // session's own entry suspension — is dropped instead of painting the root mid-restart.
        beginRun({ status: 'pending' })
        try {
            try {
                // The cancel keeps the tree of the business-view run: its deep branches still load after the click.
                await traceService.cancelTrace(projectId)
            } catch {
                // The fresh session started next supersedes it.
            }
            let stack: DebugStackView
            try {
                stack = await traceService.getStack(projectId)
            } catch {
                stack = await traceService.startTrace(projectId, launchOptions(
                    { tableId, fromModule, testRanges, inputJson },
                    { stopAtEntry: true, ...(get().profiling ? { profiling: true } : {}) }
                ))
            }
            // Apply the fresh session's identity and status ONLY — never its root stack, so the panel keeps
            // the previous table until the target inspection settles.
            set({ status: stack.status, ...(stack.sessionId ? { sessionId: stack.sessionId } : {}) })
            return stack
        } catch (error) {
            set(failure(error, 'Failed to restart trace', { status: 'error' }))
            return null
        } finally {
            set({ loading: false })
            restarting = false
        }
    }

    /** The execution order of the rows shown, numbered again once branches loaded since it was last numbered. */
    const numberedOrder = (): Record<string, SimpleOrderRange> => {
        const { simpleOrder, simpleTree, simpleChildren } = get()
        if (simpleOrder) {
            return simpleOrder
        }
        const order = simpleTree ? buildSimpleOrder(simpleTree, simpleChildren) : {}
        set({ simpleOrder: order })
        return order
    }

    // Apply a terminal socket status (completed/error/terminated): clear the live frames, focus and selection,
    // show an immediate summary from the socket, and fetch the settled stack or the full error. A quiet-restart
    // 'terminated' echo is ignored so the panel keeps the last table between the cancel and the fresh stack.
    const applyTerminalSocketStatus = (status: DebugStatus, message?: string): void => {
        if (restarting) return
        // A business-view click runs to its row and parks there. A run that ends instead never reached the row,
        // so the clicked row stays selected and Details says it was not reached. A session that is terminated
        // did not run to an end, and one that ends after a click settled says nothing about that row.
        const unreached = awaitingRow && !get().advanced && status !== 'terminated'
        awaitingRow = false
        set({
            status,
            frames: [],
            selectedFrameIndex: null,
            variables: null,
            variablesLoading: false,
            debugError: status === 'error' && message ? { summary: message } : null,
            // Nothing is paused any more, so the next click cannot resume from here. With no row unreached, drop
            // the focus and selection too: otherwise the settled root renders as a focused step (blank Details),
            // and the still-selected row cannot be re-inspected (a re-click is a no-op on the selected key).
            simpleLastInspected: null,
            ...(unreached ? { simpleUnreached: true } : { simpleFocus: null, simpleSelectedKey: null }),
        })
        if (status === 'error') {
            void get().fetchTerminalError()
        } else if (status === 'completed') {
            // A finished run still has a readable stack: the root call with its steps and result — plus, when
            // profiling, the executed tree and the hot-spots profile. A terminated session is gone (for
            // example when toggling profiling restarts it), so it is never fetched.
            void get().refreshStack()
        }
    }

    return {
        ...initialState,

        setRouteParams: ({ projectId, tableId, fromModule, testRanges, inputJson, advanced }) => {
            set({
                projectId,
                tableId,
                fromModule: fromModule ?? null,
                testRanges: testRanges ?? null,
                inputJson: inputJson ?? null,
                // The launch fixes the mode (Advanced tracer checkbox of the launch dialog); the view no longer
                // toggles it. Default off — the business view.
                ...(advanced !== undefined && { advanced }),
            })
        },

        start: async () => {
            const { projectId, tableId, fromModule, testRanges, inputJson } = get()
            if (!projectId || !tableId) return
            beginRun({ status: 'pending' })
            const token = get().runId
            try {
                // Attach to a session already created by the launcher; otherwise start a new one.
                let stack: DebugStackView
                try {
                    stack = await traceService.getStack(projectId)
                } catch {
                    stack = await traceService.startTrace(projectId, launchOptions(
                        { tableId, fromModule, testRanges, inputJson },
                        { stopAtEntry: true, ...(get().profiling ? { profiling: true } : {}) }
                    ))
                }
                // A Run (simpleRun) or another start may have superseded this attach while it was in flight;
                // applying this now-stale entry stack would overwrite the fresh run's frames and session id.
                if (get().runId !== token) return
                applyStack(stack)
            } catch (error) {
                // A failure of a superseded start is not the fresh run's: it must not mark that run failed.
                if (get().runId === token) {
                    set(failure(error, 'Failed to start trace', { status: 'error' }))
                }
            } finally {
                // The fresh run hides its own spinner once it has its answer.
                if (get().runId === token) {
                    set({ loading: false })
                }
            }
        },

        refreshStack: async () => {
            const { projectId, runId } = get()
            if (!projectId) return
            try {
                const stack = await traceService.getStack(projectId)
                // A newer run (rerun/restart bumps runId) or a project switch may have started while this
                // fetch was in flight; its result is stale, so dropping it keeps the newer run's frames and
                // tree instead of overwriting them with a finished run's settled stack.
                if (get().projectId !== projectId || get().runId !== runId) return
                applyStack(stack)
            } catch (error) {
                // applyStack never ran, so a business inspect's loading window would otherwise stick. The
                // 'suspended' socket event that triggers this refresh leaves status at 'running' (from the
                // resume) for applyStack to settle; with no applyStack, restore 'suspended' here so the stale
                // 'running' does not block a business inspect from retrying the highlighted row. The
                // completed/error refreshes set their terminal status before calling in, so they are untouched.
                set({
                    ...failure(error, 'Failed to load stack'),
                    variablesLoading: false,
                    ...(get().status === 'running' ? { status: 'suspended' as const } : {}),
                })
            }
        },

        loadRawTable: async (tableId) => {
            const { projectId, rawTableCache } = get()
            if (!projectId) throw new Error('No project ID')
            const cached = rawTableCache[tableId]
            if (cached) return cached
            const raw = await traceService.getRawTable(projectId, tableId, MAX_TABLE_ROWS, true)
            set(s => ({ rawTableCache: { ...s.rawTableCache, [tableId]: raw } }))
            return raw
        },

        selectFrame: async (index) => {
            const { projectId, status, stackVersion, advanced, simpleFocus, simpleUnreached } = get()
            if (!projectId) return
            set({ selectedFrameIndex: index })
            // A focused step in the business view shows only its own inputs, result and cell — all from the
            // step-inputs endpoint. The heavy frame-variables payload (every cell value, the grid, the
            // decision breakdown) is never rendered for a focused step, so don't fetch it. A step the run did
            // not reach has no inputs: the panel shows the errors of the frame the run stopped in instead.
            if (!advanced && simpleFocus && !simpleUnreached) {
                set({ variables: null, variablesLoading: false })
                return
            }
            if (!isInspectable(status)) {
                set({ variables: null, variablesLoading: false })
                return
            }
            set({ variablesLoading: true, variables: null })
            // A slow variables response is stale if the user picked another frame or execution advanced
            // to a new suspension in the meantime; dropping it avoids showing one frame's data under another.
            const isStale = () => get().selectedFrameIndex !== index || get().stackVersion !== stackVersion
            try {
                const variables = await traceService.getVariables(projectId, index)
                if (isStale()) return
                set({ variables, variablesLoading: false })
            } catch (error) {
                if (isStale()) return
                notifyFailure(error, 'Failed to load variables')
                set({ variables: null, variablesLoading: false })
            }
        },

        stepInto: () => runStep(() => traceService.step(get().projectId!, 'into')),
        stepOver: () => runStep(() => traceService.step(get().projectId!, 'over')),
        stepOut: () => runStep(() => traceService.step(get().projectId!, 'out')),

        resume: async () => {
            const { projectId } = get()
            if (!projectId) return
            // Drop stale variables, but leave variablesLoading alone on the happy path: a business inspect
            // may already be spinning with no frame selected until the next stack settles — clearing the
            // flag would flash the empty "no selection" panel mid-run. On failure there is no settle, so
            // clear the spinner here.
            set({ status: 'running', variables: null })
            try {
                await traceService.resume(projectId)
            } catch (error) {
                set({ status: 'suspended', ...failure(error, 'Resume failed'), variablesLoading: false })
            }
        },

        pause: async () => {
            const { projectId } = get()
            if (!projectId) return
            try {
                await traceService.pause(projectId)
            } catch (error) {
                set(failure(error, 'Pause failed'))
            }
        },

        runTo: async (key, label) => {
            // A replay runs to its node itself, in the session it starts: a run to another node meanwhile would
            // resume that session instead.
            if (replaying) return
            await runToNode(key, label)
        },

        setProfiling: async (value) => {
            if (!get().projectId || get().profiling === value) return
            // The executed tree can only be captured from the start, so switching restarts the session.
            set({ profiling: value })
            await restart()
        },

        /**
         * Re-run the whole trace from the top with the current table, input, profiling, and watches. The rules may
         * have been edited since the tables were read, so the tables are read again with the run.
         */
        rerun: async () => {
            set({ rawTableCache: {} })
            await restart()
        },

        replayNode: async (uri, label) => {
            // A replay ends the session first: one clicked while a start or a step loads would end the session on
            // its way.
            if (!get().projectId || replaying || runningTo || get().loading) return
            replaying = true
            // The executed tree has structure only, so to inspect a returned branch we re-run to it: restart
            // from the top, then run to that table, where it becomes the live frame again with its values.
            try {
                await get().terminate()
                await get().start()
                await runToNode(uri, label)
            } finally {
                replaying = false
            }
        },

        setWatchCells: async (cells) => {
            const { projectId, watch, watches } = get()
            // Drop any already-collected series for cells that are no longer watched, so removing a watch
            // clears its values instead of leaving stale rows on screen.
            const series = watch ? watch.series.filter(s => cells.includes(s.name)) : []
            set({ watches: cells, watch: watch ? { ...watch, series } : null })
            if (!projectId) return
            // Applies to the running session immediately (like breakpoints), so a cell added mid-debug is
            // captured as stepping reaches it; on the next start it captures from the beginning of the run.
            try {
                await traceService.setWatches(projectId, cells)
            } catch (error) {
                notifyFailure(error, 'Failed to update watches')
                set({ watches, watch })
                return
            }
            if (cells.length > 0) await get().fetchWatch()
        },

        collectWatch: async () => {
            const { projectId, tableId, fromModule, testRanges, inputJson } = get()
            if (!projectId || !tableId) return
            beginRun()
            try {
                // Run the whole trace to completion (not the full tree) so every execution is captured.
                await get().terminate()
                const stack = await traceService.startTrace(projectId, launchOptions(
                    { tableId, fromModule, testRanges, inputJson },
                    { stopAtEntry: false, includeTree: false }
                ))
                applyStack(stack)
                await get().fetchWatch()
            } catch (error) {
                set(failure(error, 'Failed to collect watches'))
            } finally {
                set({ loading: false })
            }
        },

        fetchWatch: async () => {
            const { projectId } = get()
            if (!projectId) return
            try {
                set({ watch: await traceService.getWatch(projectId) })
            } catch {
                // Best effort: the panel keeps whatever it last showed.
            }
        },

        terminate: async () => {
            const { projectId } = get()
            if (!projectId) return
            try {
                await traceService.cancelTrace(projectId)
                set({ status: 'terminated', frames: [], selectedFrameIndex: null, variables: null, variablesLoading: false })
            } catch (error) {
                notifyFailure(error, 'Failed to terminate')
            }
        },

        loadBreakpoints: async () => {
            const { projectId, breakpointLabels } = get()
            if (!projectId) return
            try {
                const uris = await traceService.getBreakpoints(projectId)
                const labels = { ...breakpointLabels }
                uris.forEach(uri => {
                    if (!labels[uri]) labels[uri] = uri.substring(uri.lastIndexOf('/') + 1) || uri
                })
                set({ breakpoints: uris, breakpointLabels: labels })
            } catch {
                // breakpoints are best-effort
            }
        },

        toggleBreakpoint: async (uri, label) => {
            const { projectId, breakpoints, breakpointLabels } = get()
            if (!projectId) return
            const has = breakpoints.includes(uri)
            const next = has ? breakpoints.filter(b => b !== uri) : [...breakpoints, uri]
            const labels = { ...breakpointLabels }
            if (has) {
                delete labels[uri]
            } else {
                labels[uri] = label || uri.substring(uri.lastIndexOf('/') + 1) || uri
            }
            set({ breakpoints: next, breakpointLabels: labels })
            // Each write sends the set the backend confirmed with this toggle only, so a write never takes along a
            // toggle whose own write is still on its way or was refused. When no toggle is on its way, the set shown
            // is the set the backend has.
            if (pendingToggles.length === 0) confirmedBreakpoints = breakpoints
            const id = ++toggleCount
            const toggle = { id, uri, added: !has }
            pendingToggles.push(toggle)
            const write = breakpointWrites.then(async () => {
                const sent = withToggle(confirmedBreakpoints, toggle)
                await traceService.setBreakpoints(projectId, sent)
                confirmedBreakpoints = sent
            })
            breakpointWrites = write.catch(() => undefined)
            try {
                await write
            } catch (error) {
                notifyFailure(error, 'Failed to update breakpoints')
                // Only this toggle is undone: what is shown is the confirmed set with the toggles still on their way.
                pendingToggles = pendingToggles.filter(other => other.id !== id)
                const current = get()
                if (current.projectId === projectId) {
                    const shown = pendingToggles.reduce(
                        (set, pending) => withToggle(set, pending),
                        confirmedBreakpoints
                    )
                    const shownLabels = { ...current.breakpointLabels }
                    if (shown.includes(uri)) {
                        shownLabels[uri] = shownLabels[uri] ?? breakpointLabels[uri] ?? label ?? uri
                    } else {
                        delete shownLabels[uri]
                    }
                    set({ breakpoints: shown, breakpointLabels: shownLabels })
                }
            } finally {
                pendingToggles = pendingToggles.filter(other => other.id !== id)
            }
        },

        onSocketStatus: (status, message, sessionId) => {
            // Sessions of the same user and table share one socket topic, so a stale session reaped in
            // the background reports its termination here too — such foreign events must not touch the
            // session this window is watching.
            const own = get().sessionId
            if (sessionId != null && own != null && sessionId !== own) {
                return
            }
            if (status === 'suspended') {
                // A quiet inspect restart parks the fresh session at its entry; that suspension echo must
                // not paint the root — the previous table stays until the target inspection settles.
                if (restarting) return
                // A synchronous step applies the authoritative stack from its own response; the WS
                // notification for that same suspension would only trigger a duplicate stack+variables fetch.
                if (get().loading) return
                void get().refreshStack()
            } else if (status === 'running') {
                // Same guard as 'suspended': a synchronous step owns the status via its own response, so
                // ignore the WS 'running' for that in-flight transition rather than clobbering the settled state.
                if (get().loading) return
                set({ status: 'running' })
            } else if (isTraceExecutionTerminal(status)) {
                applyTerminalSocketStatus(status, message)
            }
        },

        fetchTerminalError: async () => {
            const { projectId } = get()
            if (!projectId) return
            try {
                // The session is still readable after it errors; the stack carries the cleaned, located error.
                const stack = await traceService.getStack(projectId)
                if (stack.error) {
                    set({ debugError: stack.error })
                }
            } catch {
                // Best effort: keep the socket summary if the fetch fails.
            }
        },

        fetchLazyParameter: async (parameterId) => {
            const { projectId } = get()
            if (!projectId) throw new Error('No project ID')
            const result = await traceService.getParameterValue(projectId, parameterId)
            const patch = (p?: TraceParameterValue | null): TraceParameterValue | null =>
                (p?.parameterId === parameterId ? { ...p, value: result.value } : p) ?? null
            // The variables shown now, not those of when the value was asked for: the user may have stepped on.
            set(({ variables }) => (variables
                ? {
                    variables: {
                        ...variables,
                        parameters: variables.parameters.map(p =>
                            p.parameterId === parameterId ? { ...p, value: result.value } : p),
                        context: patch(variables.context),
                        result: patch(variables.result),
                    },
                }
                : {}))
            return result
        },

        setShowDetailed: (value) => set({ showDetailed: value }),

        simpleRun: async () => {
            const { projectId, tableId, fromModule, testRanges, inputJson } = get()
            if (!projectId || !tableId || get().simpleLoading) return
            const previousRun = get().simpleRunId
            awaitingRow = false
            beginRun({ ...SIMPLE_SNAPSHOT_RESET, simpleLoading: true })
            if (previousRun) {
                // The tree of this window's previous run is no longer shown; the trees of other windows stay.
                void traceService.releaseTree(projectId, previousRun).catch(() => undefined)
            }
            const token = get().runId
            try {
                // The simple run debugs with no breakpoints, so it always reaches the end in one go. Clear them
                // on the server unconditionally — a launch-based business run never loads breakpoints into client
                // state, so a stale one a previous advanced session left server-side would otherwise park the run
                // mid-way with no controls to resume.
                set({ breakpoints: [], breakpointLabels: {}, transientBreakpoint: null })
                try {
                    await traceService.setBreakpoints(projectId, [])
                } catch {
                    // Best effort: the fresh session started below has no breakpoints anyway.
                }
                await get().terminate()
                set({ status: 'running' })
                // One full profiled run: the response arrives once the whole calculation has finished,
                // carrying the upper levels of the executed tree as one list (fullTree); the deep branches load
                // on expand from the tree the server keeps for this run. Detailed titles (signature, result, cell
                // values) are the business view's default; the advanced debugger never asks for either,
                // keeping its tree shallow and lazily paged.
                const stack = await traceService.startTrace(projectId, launchOptions(
                    { tableId, fromModule, testRanges, inputJson },
                    // Run through a rule error instead of parking on it, so a failed run still returns the whole
                    // executed tree (with the failed branch marked `= ERROR`) rather than showing nothing.
                    { stopAtEntry: false, profiling: true, detailedTitles: true, fullTree: true, breakOnErrors: false }
                ))
                if (get().runId !== token) return
                applyStack(stack)
                const tree = treeFromNodes(stack.treeNodes ?? [], stack.treeDispatches)
                if (tree) {
                    // The order is numbered when a row is first clicked, not as the tree arrives.
                    set({ simpleTree: tree, simpleRunId: stack.sessionId ?? null, simpleOrder: null, simpleReady: true })
                }
            } catch (error) {
                if (get().runId === token) {
                    set(failure(error, 'Failed to run the trace', { status: 'error' }))
                }
            } finally {
                if (get().runId === token) {
                    set({ loading: false, simpleLoading: false })
                }
            }
        },

        simpleInspect: async ({ key, frameUri, frameInstance, stepType, label, focus, selectionKey }) => {
            const { projectId, simpleReady, simpleLoading, loading, status } = get()
            if (!projectId || !simpleReady || simpleLoading || loading || status === 'running' || inspecting) return
            // Clicking the row already settled on screen is a no-op. A failed or abandoned inspect leaves
            // the highlight without a selected frame — allow the same row to retry. A row the run did not
            // reach can be tried again too: the next run may get there.
            const clickedKey = selectionKey ?? key
            if (get().simpleSelectedKey === clickedKey && get().selectedFrameIndex !== null
                && !get().simpleUnreached) return
            // Single-flight: hold the guard across the whole inspect (its run-to branch neither raises
            // `loading` nor flips status to 'running' until after an awaited round-trip).
            inspecting = true
            const clearInspectLoading = (): void => {
                awaitingRow = false
                set({
                    variablesLoading: false,
                    simpleSelectedKey: null,
                    simpleInspectFrame: null,
                    simpleFocus: null,
                    simpleUnreached: false,
                })
            }
            try {
                const ranges = numberedOrder()
                const order = ranges[key] ?? null
                const last = inspectedEnd(ranges, get().simpleLastInspected)
                // The highlight follows the clicked row (selectionKey); the run follows the target (key). A
                // table row also records its frame, so an error deep in the table it called keeps the clicked
                // table selected rather than the throwing frame; a focused step tracks its owner instead.
                // Drop the previous frame from the panel immediately: restartQuietly keeps the last table on
                // purpose to avoid flashing the root, but when that last table is the throwing child, holding
                // it until settle looks like a flicker of the error table before the clicked ancestor appears.
                set({
                    simpleSelectedKey: clickedKey,
                    simpleLastInspected: order ? key : null,
                    simpleFocus: focus ?? null,
                    simpleInspectFrame: focus ? null : { uri: frameUri, instance: frameInstance },
                    simpleUnreached: false,
                    selectedFrameIndex: null,
                    variables: null,
                    variablesLoading: true
                })
                const canResume = reachedByResuming(status, last, order)
                let freshStack: DebugStackView | null = null
                if (!canResume) {
                    freshStack = await restartQuietly()
                    if (freshStack?.status !== 'suspended') {
                        clearInspectLoading()
                        return
                    }
                }
                // Execute in place only when paused exactly at the target: a call at its fresh entry (the
                // root right after a restart), or the owning frame already ON the clicked step's line (the
                // very next step after the previously inspected one). There the target's own entry point is
                // already behind us, so an inclusive breakpoint would never fire — one step finishes it.
                // A quiet restart leaves the previous table on the panel, so read the fresh root from the
                // returned stack rather than the (still previous) displayed frames.
                const top = (freshStack?.frames ?? get().frames).at(-1)
                // From here the run goes to the row: the next stack it settles on, or its end, answers the click.
                awaitingRow = true
                if (pausedAtTarget(top, frameUri, frameInstance, stepType, focus)) {
                    await (stepType === 'over' ? get().stepOver() : get().stepOut())
                } else {
                    // An inclusive one-shot breakpoint: the engine runs the target and suspends right after
                    // it executed, its inputs and result on the stack — a single stop, no follow-up steps.
                    await get().runTo(`after:${key}`, label)
                }
                // Success either selected a frame (step) or handed off to a running resume that settles via
                // the socket. Anything else left the loading window with nowhere to land, unless the run
                // already ended before the row, which Details reports.
                if (get().selectedFrameIndex === null && get().status !== 'running' && !get().simpleUnreached) {
                    clearInspectLoading()
                }
            } catch {
                clearInspectLoading()
            } finally {
                inspecting = false
            }
        },

        loadSimpleBranch: async (uri, instance, step) => {
            const key = treeChildKey(uri, instance, step)
            const { projectId, simpleRunId: run, simpleChildren, simpleBranchState, simpleTreeReleased } = get()
            if (!projectId || !run || simpleBranchState[key] || simpleTreeReleased) {
                return
            }
            const offset = simpleChildren[key]?.length ?? 0
            const settle = (state: Record<string, SimpleBranchState>, ended: boolean) => {
                const { [key]: _done, ...rest } = state
                return ended ? { ...rest, [key]: 'ended' as const } : rest
            }
            set(s => ({ simpleBranchState: { ...s.simpleBranchState, [key]: 'loading' } }))
            try {
                const branch = await traceService.getTreeNode(projectId, run, uri, instance, step, offset)
                // A new Run replaced the tree meanwhile: its calls carry the same (uri, instance) keys, so a branch
                // of the previous run would land under them.
                if (get().simpleRunId !== run) {
                    return
                }
                const calls = callsFromNodes(branch.nodes, branch.dispatches)
                set(s => ({
                    simpleChildren: { ...s.simpleChildren, [key]: [...(s.simpleChildren[key] ?? []), ...calls] },
                    // A loaded branch adds rows to the execution order, numbered again on the next click.
                    simpleOrder: null,
                    // A step the tree sent no calls of has no more: asking again would bring nothing.
                    simpleBranchState: settle(s.simpleBranchState, calls.length === 0),
                }))
            } catch (error) {
                if (get().simpleRunId === run) {
                    set(s => ({
                        simpleBranchState: settle(s.simpleBranchState, false),
                        // A released tree answers no branch any more: stop asking until the trace runs again.
                        ...(error instanceof ApiHttpError && error.status === 404 ? { simpleTreeReleased: true } : {}),
                    }))
                    notifyFailure(error, 'Failed to load sub-calls')
                }
            }
        },

        fetchTreeChildren: async (uri, instance, step) => {
            const key = treeChildKey(uri, instance, step)
            const { projectId, treeChildren, treeLoading, stackVersion } = get()
            // Ignore while a page for this step is already in flight, so a double-click can't page twice.
            if (!projectId || treeLoading[key]) {
                return
            }
            const offset = treeChildren[key]?.length ?? 0
            set(s => ({ treeLoading: { ...s.treeLoading, [key]: true } }))
            try {
                const page = await traceService.getTreeChildren(projectId, uri, instance, step, offset, TREE_PAGE_SIZE)
                // Drop a page that arrives after a re-run: instance indices restart at 0, so the same (uri,
                // instance) key would otherwise be reused by the new run's node at that position, pinning the
                // previous run's sub-calls with no refetch. The step stops waiting all the same, or its spinner would
                // stay and keep it from ever being asked again.
                if (get().stackVersion !== stackVersion) {
                    set(s => ({ treeLoading: { ...s.treeLoading, [key]: false } }))
                    return
                }
                set(s => ({
                    treeChildren: { ...s.treeChildren, [key]: [...(s.treeChildren[key] ?? []), ...(page.children ?? [])] },
                    treeLoading: { ...s.treeLoading, [key]: false },
                }))
            } catch (error) {
                set(s => ({ treeLoading: { ...s.treeLoading, [key]: false } }))
                notifyFailure(error, 'Failed to load sub-calls')
            }
        },

        reset: () => {
            awaitingRow = false
            set(initialState)
        },
    }
})
