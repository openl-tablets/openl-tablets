import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { treeChildKey, useTraceStore } from 'store/traceStore'
import type { CallNodeView, DebugFrameView, StepValueView } from 'types/trace'
import TraceTree, { flatten } from 'containers/TraceView/components/TraceTree'
import { layOut } from 'testing/layOut'
import { layOutScroller } from 'testing/layOutScroller'

vi.mock('services/traceService', () => ({
    __esModule: true,
    default: {
        setBreakpoints: vi.fn().mockResolvedValue(undefined),
        resume: vi.fn().mockResolvedValue(undefined),
        getVariables: vi.fn().mockResolvedValue({ parameters: [], steps: [], errors: [] }),
        cancelTrace: vi.fn().mockResolvedValue(undefined),
        getStack: vi.fn().mockResolvedValue({ status: 'suspended', frames: [] }),
        getTreeChildren: vi.fn().mockResolvedValue({ children: [], total: 0 }),
    },
}))

// Counts how often the tree's styles are read, to prove the rows read none of their own.
const stylesReads = vi.hoisted(() => ({ count: 0 }))
vi.mock('containers/TraceView/components/TraceTree.styles', async importOriginal => {
    const actual = await importOriginal<typeof import('containers/TraceView/components/TraceTree.styles')>()
    return {
        ...actual,
        useStyles: () => {
            stylesReads.count += 1
            return actual.useStyles()
        },
    }
})

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

import traceService from 'services/traceService'

const resume = traceService.resume as ReturnType<typeof vi.fn>
const getVariables = traceService.getVariables as ReturnType<typeof vi.fn>
const cancelTrace = traceService.cancelTrace as ReturnType<typeof vi.fn>

const step = (ref: string, status: StepValueView['status'], label?: string): StepValueView =>
    ({ ref, label: label ?? ref, status })

const frame = (index: number, over: Partial<DebugFrameView> = {}): DebugFrameView => ({
    index,
    depth: index + 1,
    instance: 0,
    uri: `u${index}`,
    tableId: `t${index}`,
    name: `Frame${index}`,
    kind: 'spreadsheet',
    active: false,
    completed: false,
    error: false,
    steps: [],
    ...over,
})

describe('TraceTree', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        useTraceStore.getState().reset()
    })

    it('reads its styles once however deep the stack is, so a deep recursion does not freeze the tab', () => {
        // A recursion hundreds of tables deep: every frame is a row with a chevron, a dispatch badge and a
        // condition row. Each of them reading the styles copied the whole theme per row.
        const deep = Array.from({ length: 300 }, (_, i) => frame(i, {
            name: `Frame${i}`,
            active: i === 299,
            dispatch: { candidates: [{ label: 'v1', chosen: true }, { label: 'v2', chosen: false }] },
            steps: [
                { ref: 'C1', label: 'condition', status: 'executed', decision: 'matched' },
                step('R1', i === 299 ? 'current' : 'executed')
            ],
        }))
        useTraceStore.setState({ status: 'suspended', frames: deep, selectedFrameIndex: 299 })
        stylesReads.count = 0

        render(<TraceTree />)

        expect(screen.getAllByTestId('tree-dispatch')).toHaveLength(300)
        expect(stylesReads.count).toBeLessThan(10)
    })

    it('renders a frame with its steps and runs to a not-yet-reached step', async () => {
        useTraceStore.setState({
            projectId: 'p1',
            status: 'suspended',
            frames: [frame(0, {
                name: 'ROOT',
                active: true,
                steps: [step('R0C0', 'executed', '$Step1'), step('R1C0', 'pending', '$Step2')],
            })],
            selectedFrameIndex: 0,
        })

        render(<TraceTree />)
        expect(screen.getByText('ROOT')).toBeInTheDocument()
        expect(screen.getByText('$Step1')).toBeInTheDocument()
        expect(screen.getByText('$Step2')).toBeInTheDocument()

        // A pending step arms a one-shot breakpoint on that cell and resumes.
        await userEvent.click(screen.getByTestId('tree-step-0-R1C0'))
        await waitFor(() => expect(resume).toHaveBeenCalledWith('p1'))
        expect(useTraceStore.getState().breakpoints).toContain('u0#R1C0')
    })

    it('lists its rows as items of a tree and runs a step from the keyboard', async () => {
        useTraceStore.setState({
            projectId: 'p1',
            status: 'suspended',
            frames: [
                frame(0, { name: 'ROOT', steps: [step('R0C0', 'current', '$Call')] }),
                frame(1, { name: 'Child', active: true, steps: [step('R1C0', 'pending', '$Next')] }),
            ],
            selectedFrameIndex: 1,
        })

        render(<TraceTree />)
        const tree = screen.getByRole('tree', { name: 'tree.title' })
        expect(tree).toContainElement(screen.getByTestId('tree-frame-0'))
        // The frame picked is the selected item of the tree; every other row is an item that is not.
        expect(screen.getByTestId('tree-frame-1')).toHaveAttribute('aria-selected', 'true')
        expect(screen.getByTestId('tree-frame-0')).toHaveAttribute('aria-selected', 'false')
        expect(screen.getByTestId('tree-step-1-R1C0')).toHaveAttribute('aria-selected', 'false')
        expect(screen.getAllByRole('treeitem')).toHaveLength(4)
        expect(screen.queryAllByRole('button', { name: /ROOT|Child|\$Next/ })).toHaveLength(0)

        screen.getByTestId('tree-step-1-R1C0').focus()
        await userEvent.keyboard('{Enter}')
        await waitFor(() => expect(resume).toHaveBeenCalledWith('p1'))
        expect(useTraceStore.getState().breakpoints).toContain('u1#R1C0')
    })

    it('starts a new run fully collapsed instead of inheriting stale expansions', async () => {
        const child: CallNodeView = {
            uri: 'cu',
            name: 'ChildTable',
            instance: 0,
            kind: 'spreadsheet',
            durationMillis: 1,
            selfMillis: 1,
            steps: [],
        }
        useTraceStore.setState({
            status: 'suspended',
            frames: [frame(0, {
                name: 'ROOT',
                active: true,
                steps: [{ ...step('R0C0', 'executed', '$Step1'), children: [child], childrenTotal: 1 }],
            })],
            selectedFrameIndex: 0,
        })
        render(<TraceTree />)

        await userEvent.click(screen.getByTestId('tree-toggle-f0/R0C0'))
        expect(screen.getByText('ChildTable')).toBeInTheDocument()
        // The toggle carries an accessible name for screen readers, reflecting the action it performs.
        expect(screen.getByTestId('tree-toggle-f0/R0C0')).toHaveAttribute('aria-label', 'tree.collapse')

        // A replay/rerun bumps runId; row keys are positional, so the previous run's expansions must
        // not survive into the new run (pseudo-open chevrons then need two clicks to expand).
        act(() => {
            useTraceStore.setState({ runId: useTraceStore.getState().runId + 1 })
        })
        expect(screen.queryByText('ChildTable')).toBeNull()
        expect(screen.getByTestId('tree-toggle-f0/R0C0')).toHaveAttribute('aria-expanded', 'false')
        expect(screen.getByTestId('tree-toggle-f0/R0C0')).toHaveAttribute('aria-label', 'tree.expand')
    })

    it('badges a looped frame with its execution pass so stepping through a loop visibly advances', () => {
        useTraceStore.setState({
            status: 'suspended',
            frames: [frame(0, { name: 'ClaimCost', active: true, instance: 4, steps: [step('R0C0', 'current')] })],
            selectedFrameIndex: 0,
        })

        render(<TraceTree />)
        expect(screen.getByTestId('tree-pass-0')).toHaveTextContent('#5') // instance 4 → the 5th execution
    })

    it('does not badge a table executed only once', () => {
        useTraceStore.setState({
            status: 'suspended',
            frames: [frame(0, { name: 'Once', active: true, instance: 0 })],
            selectedFrameIndex: 0,
        })

        render(<TraceTree />)
        expect(screen.queryByTestId('tree-pass-0')).toBeNull()
    })

    it('renders the server-provided children page and marks the omitted rest with one more row', async () => {
        // The server caps inline children at its page size and reports the true total in childrenTotal; the
        // client renders what it received and shows a single "+N more" for what the server left out.
        const children = Array.from({ length: 100 }, (_, i) => ({
            uri: `uc${i}`,
            name: `Call${i}`,
            instance: i,
            kind: 'spreadsheet' as const,
            durationMillis: 1,
            selfMillis: 1,
            steps: [],
        }))
        useTraceStore.setState({
            status: 'suspended',
            frames: [frame(0, {
                name: 'ROOT',
                active: true,
                steps: [{ ...step('R0C0', 'executed', '$Loop'), children, childrenTotal: 150 }],
            })],
            selectedFrameIndex: 0,
        })

        render(<TraceTree />)
        await userEvent.click(screen.getByTestId('tree-toggle-f0/R0C0'))

        expect(screen.getByText('Call0')).toBeInTheDocument()
        expect(screen.getByText('Call99')).toBeInTheDocument() // the last server-provided branch
        expect(screen.getByText('tree.more')).toBeInTheDocument() // "+50 more" stands in for the omitted rest
    })

    it('drills the current step into the child frame so every level shows at once', () => {
        useTraceStore.setState({
            status: 'suspended',
            frames: [
                frame(0, { name: 'ROOT', steps: [
                    step('R0C0', 'executed', '$Step1'),
                    step('R1C0', 'current', '$Step2'),
                ]}),
                frame(1, { name: 'Child', active: true, kind: 'decisionTable', steps: [
                    step('R1', 'executed'),
                    step('R2', 'pending'),
                ]}),
            ],
            selectedFrameIndex: 1,
        })

        render(<TraceTree />)
        // The parent cells stay visible while the child frame is expanded under the current cell.
        expect(screen.getByText('$Step1')).toBeInTheDocument()
        expect(screen.getByText('$Step2')).toBeInTheDocument()
        expect(screen.getByText('Child')).toBeInTheDocument()
        expect(screen.getByTestId('tree-step-1-R1')).toBeInTheDocument()
        expect(screen.getByTestId('tree-step-1-R2')).toBeInTheDocument()
    })

    it('does not run to an executed step; it selects the frame to read the result', async () => {
        useTraceStore.setState({
            projectId: 'p1',
            status: 'suspended',
            frames: [frame(0, { name: 'ROOT', active: true, steps: [step('R0C0', 'executed', '$Step1')] })],
            selectedFrameIndex: null,
        })

        render(<TraceTree />)
        await userEvent.click(screen.getByTestId('tree-step-0-R0C0'))
        await waitFor(() => expect(getVariables).toHaveBeenCalled())
        expect(resume).not.toHaveBeenCalled()
        expect(useTraceStore.getState().breakpoints).not.toContain('u0#R0C0')
    })

    it('keeps an executed sub-call collapsed and expands its retained structure on demand', async () => {
        useTraceStore.setState({
            status: 'suspended',
            frames: [frame(0, {
                name: 'ROOT',
                active: true,
                steps: [{
                    ...step('R0C0', 'executed', '$CoveragePremium'),
                    children: [{
                        uri: 'u9',
                        name: 'CoveragePremium',
                        instance: 0,
                        kind: 'decisionTable',
                        durationMillis: 3.4,
                        selfMillis: 3.4,
                        steps: [step('R1', 'executed')],
                    }],
                }],
            })],
            selectedFrameIndex: 0,
        })

        render(<TraceTree />)
        // Collapsed by default — the returned branch is not drawn until asked for.
        expect(screen.queryByText('CoveragePremium')).not.toBeInTheDocument()

        await userEvent.click(screen.getByTestId('tree-toggle-f0/R0C0'))
        expect(screen.getByText('CoveragePremium')).toBeInTheDocument()
        expect(screen.getByText('R1')).toBeInTheDocument()
        // The rule can be replayed to directly, not only its table (key is uri#ref).
        expect(screen.getByTestId('tree-replay-u9#R1')).toBeInTheDocument()
    })

    it('renders the completed tree with a node timing and toggles Total/Self', async () => {
        useTraceStore.setState({
            status: 'completed',
            profiling: true,
            frames: [],
            tree: { uri: 'uRoot', name: 'ROOT', instance: 0, kind: 'spreadsheet', durationMillis: 42, selfMillis: 12, steps: [] },
        })
        render(<TraceTree />)
        // The empty live stack does not hide the tree; total time shows by default.
        expect(screen.getByText('ROOT')).toBeInTheDocument()
        expect(screen.getByText('42 ms')).toBeInTheDocument()

        // Switching to Self time shows the node's own time instead of the inclusive total.
        await userEvent.click(screen.getByText('tree.timeSelf'))
        expect(screen.getByText('12 ms')).toBeInTheDocument()
    })

    it('replays a returned node by restarting the trace and running to it', async () => {
        useTraceStore.setState({
            projectId: 'p1',
            tableId: 'tRoot',
            status: 'completed',
            frames: [],
            tree: { uri: 'uRoot', name: 'ROOT', instance: 3, kind: 'spreadsheet', durationMillis: 42, selfMillis: 42, steps: [] },
        })
        render(<TraceTree />)
        await userEvent.click(screen.getByTestId('tree-replay-uRoot'))
        // Replay restarts (terminate) and runs to this exact execution: the breakpoint targets its instance (@3).
        await waitFor(() => expect(traceService.setBreakpoints).toHaveBeenCalledWith('p1', ['uRoot@3']))
        await waitFor(() => expect(cancelTrace).toHaveBeenCalledWith('p1'))
        await waitFor(() => expect(resume).toHaveBeenCalledWith('p1'))
    })

    it('marks a step reference without duplicating it', async () => {
        useTraceStore.setState({
            status: 'suspended',
            frames: [frame(0, {
                name: 'ROOT',
                active: true,
                steps: [
                    step('R0C0', 'executed', '$Term'),
                    {
                        ...step('R2C0', 'executed', '$Value'),
                        children: [
                            {
                                uri: 'u0',
                                name: '$Term',
                                instance: 0,
                                kind: 'stepRef',
                                durationMillis: 0,
                                selfMillis: 0,
                                steps: [],
                                refStep: 'R0C0'
                            },
                            {
                                uri: 'u9',
                                name: 'SubPremium',
                                instance: 0,
                                kind: 'spreadsheet',
                                durationMillis: 3,
                                selfMillis: 3,
                                steps: []
                            },
                        ],
                    },
                ],
            })],
            selectedFrameIndex: 0,
        })

        render(<TraceTree />)
        await userEvent.click(screen.getByTestId('tree-toggle-f0/R2C0'))

        // The reference is marked as a link, never drawn as a duplicated branch: no replay, no timing.
        const reference = screen.getByTestId('tree-ref-f0/R2C0#0')
        expect(reference).toHaveTextContent('$Term')
        expect(reference).toHaveTextContent('tree.referenceTag')
        expect(reference.querySelector('[data-testid^="tree-replay"]')).toBeNull()
        // The real sub-call next to it still renders as a normal node.
        expect(screen.getByText('SubPremium')).toBeInTheDocument()
    })

    it('shows the empty state when there is no stack', () => {
        useTraceStore.setState({ status: null, frames: [], tree: null })
        render(<TraceTree />)
        expect(screen.getByText('debug.notSuspended')).toBeInTheDocument()
    })

    it('badges a version-dispatched frame with the number of versions', () => {
        useTraceStore.setState({
            status: 'suspended',
            frames: [frame(0, {
                name: 'RateRule',
                active: true,
                dispatch: { candidates: [
                    { label: 'effectiveDate: 01/01/2020', chosen: false },
                    { label: 'effectiveDate: 01/01/2021', chosen: true },
                ]},
            })],
            selectedFrameIndex: 0,
        })
        render(<TraceTree />)
        expect(screen.getByTestId('tree-dispatch')).toHaveTextContent('2')
    })

    it('shows execution time on an executed step', () => {
        useTraceStore.setState({
            status: 'completed',
            profiling: true,
            frames: [],
            tree: {
                uri: 'uRoot',
                name: 'ROOT',
                instance: 0,
                kind: 'spreadsheet',
                durationMillis: 20,
                selfMillis: 8,
                steps: [{ ref: 'R0C0', label: '$Slow', status: 'executed', durationMillis: 12, selfMillis: 12, children: [] }],
            },
        })
        render(<TraceTree />)
        // A step that does its own heavy work (no sub-call) still carries a time.
        expect(screen.getByText('$Slow')).toBeInTheDocument()
        expect(screen.getByText('12 ms')).toBeInTheDocument()
    })

    it('does not lend a completed frame time to a step that has none', () => {
        useTraceStore.setState({
            status: 'suspended',
            profiling: true,
            frames: [frame(0, {
                name: 'ROOT',
                active: true,
                completed: true,
                durationMillis: 42,
                selfMillis: 42,
                steps: [step('R0C0', 'pending', '$Divider')],
            })],
            selectedFrameIndex: 0,
        })
        render(<TraceTree />)
        // The completed frame shows its total; a step that never ran must not inherit that 42 ms.
        expect(screen.getByText('ROOT')).toBeInTheDocument()
        expect(screen.getByText('$Divider')).toBeInTheDocument()
        expect(screen.getAllByText('42 ms')).toHaveLength(1)
    })

    it('hides every timing when profiling is off — the run is not being measured', () => {
        useTraceStore.setState({
            status: 'completed',
            profiling: false,
            frames: [frame(0, {
                name: 'ROOT',
                active: true,
                completed: true,
                durationMillis: 42,
                selfMillis: 42,
                steps: [step('R0C0', 'executed', '$Step1')],
            })],
            selectedFrameIndex: 0,
        })
        render(<TraceTree />)
        // The tree itself stays browsable; only the durations and the Total/Self toggle disappear.
        expect(screen.getByText('ROOT')).toBeInTheDocument()
        expect(screen.getByText('$Step1')).toBeInTheDocument()
        expect(screen.queryByText('42 ms')).toBeNull()
        expect(screen.queryByTestId('trace-time-mode')).toBeNull()
    })

    const getTreeChildren = traceService.getTreeChildren as ReturnType<typeof vi.fn>

    const childNode = (name: string, instance: number) => ({
        uri: `u${name}`,
        name,
        instance,
        kind: 'spreadsheet' as const,
        durationMillis: 1,
        selfMillis: 1,
        steps: [],
    })

    const lazyTree = (childrenTotal: number) => ({
        uri: 'uRoot',
        name: 'ROOT',
        instance: 0,
        kind: 'spreadsheet' as const,
        durationMillis: 10,
        selfMillis: 5,
        steps: [{ ref: 'R0C0', label: '$Calc', status: 'executed' as const, childrenTotal }],
    })

    it("lazily fetches a tree step's sub-calls only when it is expanded", async () => {
        getTreeChildren.mockResolvedValueOnce({ children: [childNode('Child', 0)], total: 1 })
        useTraceStore.setState({ projectId: 'p1', status: 'completed', tree: lazyTree(1) })
        render(<TraceTree />)

        expect(getTreeChildren).not.toHaveBeenCalled()
        await userEvent.click(screen.getByTestId('tree-toggle-tree/R0C0'))

        await waitFor(() => expect(getTreeChildren).toHaveBeenCalledWith('p1', 'uRoot', 0, 'R0C0', 0, 100))
        expect(await screen.findByText('Child')).toBeInTheDocument()
    })

    it('pages in the next executions from a fetched offset when "+N more" is clicked', async () => {
        getTreeChildren
            .mockResolvedValueOnce({ children: [childNode('Call0', 0)], total: 2 })
            .mockResolvedValueOnce({ children: [childNode('Call1', 1)], total: 2 })
        useTraceStore.setState({ projectId: 'p1', status: 'completed', tree: lazyTree(2) })
        render(<TraceTree />)

        await userEvent.click(screen.getByTestId('tree-toggle-tree/R0C0'))
        expect(await screen.findByText('Call0')).toBeInTheDocument()

        await userEvent.click(screen.getByTestId('tree-more-tree/R0C0/more'))
        await waitFor(() => expect(getTreeChildren).toHaveBeenLastCalledWith('p1', 'uRoot', 0, 'R0C0', 1, 100))
        expect(await screen.findByText('Call1')).toBeInTheDocument()
    })

    // A decision-table node whose executed tree carries the legacy per-condition breakdown.
    const decisionTree = (): CallNodeView => ({
        uri: 'uDT',
        name: 'NonZeroValues',
        instance: 0,
        kind: 'decisionTable',
        durationMillis: 1,
        selfMillis: 1,
        steps: [
            { ref: 'c0', label: 'Condition: MC1, Rules: [R1]', status: 'executed', decision: 'unmatched' },
            { ref: 'c1', label: 'Condition: MC1, Rules: [R2]', status: 'executed', decision: 'matched' },
            { ref: 'R2', label: 'Returned rule: [R2]', status: 'executed', decision: 'returned' },
        ],
    })

    it('breaks a decision table into its conditions and returned rule, like the legacy detailed trace', () => {
        useTraceStore.setState({
            status: 'completed',
            profiling: true,
            showDetailed: true,
            frames: [],
            tree: decisionTree(),
        })
        render(<TraceTree />)

        // An unmatched condition shows a red cross, a matched one a green check — each with the legacy label.
        const unmatched = screen.getByTestId('tree-condition-tree/c0')
        const matched = screen.getByTestId('tree-condition-tree/c1')
        expect(unmatched).toHaveTextContent('Condition: MC1, Rules: [R1]')
        expect(unmatched.querySelector('[data-icon="close"]')).toBeInTheDocument()
        expect(matched.querySelector('[data-icon="check"]')).toBeInTheDocument()
        // The returned rule keeps the legacy title; its icon is the same rule icon the business tree uses.
        const returned = screen.getByTestId('tree-returned-tree/R2')
        expect(returned).toHaveTextContent('Returned rule: [R2]')
        expect(returned.querySelector('svg')).toBeInTheDocument()
    })

    it('keeps a decision table plain when Show detailed view is off, showing only its returned rule', () => {
        // Off (business-plain): the executed tree carries the conditions, but they stay hidden. The toggle
        // itself now lives in the toolbar's settings, not the tree.
        useTraceStore.setState({ status: 'completed', profiling: true, showDetailed: false, frames: [], tree: decisionTree() })
        render(<TraceTree />)

        expect(screen.queryByTestId('tree-condition-tree/c0')).not.toBeInTheDocument()
        expect(screen.queryByTestId('tree-condition-tree/c1')).not.toBeInTheDocument()
        expect(screen.getByText('Returned rule: [R2]')).toBeInTheDocument()
    })
})

describe('TraceTree drawn a screenful at a time', () => {
    /** How tall a row is drawn. */
    const ROW = 30
    /** How tall the tree is shown. */
    const VIEW = 300

    /** A sub-call made by a step of the live frame. */
    const call = (i: number): CallNodeView => ({
        uri: `u${i}`,
        name: `Call${i}`,
        instance: 0,
        kind: 'spreadsheet',
        durationMillis: 0,
        selfMillis: 0,
        steps: [],
    })

    /**
     * A live frame whose step `R2C0` made `count` calls, the last a reference to the step `refStep`, after the steps
     * given: by default its first step, `R0C0`, which the reference points at.
     */
    const loopFrame = (count: number, first = [step('R0C0', 'executed', '$Term')], refStep = 'R0C0'): DebugFrameView =>
        frame(0, {
            name: 'ROOT',
            active: true,
            steps: [
                ...first,
                {
                    ...step('R2C0', 'executed', '$Value'),
                    children: [
                        ...Array.from({ length: count }, (_, i) => call(i)),
                        { ...call(count), name: '$Term', kind: 'stepRef', refStep },
                    ],
                },
            ],
        })

    beforeEach(() => {
        vi.clearAllMocks()
        useTraceStore.getState().reset()
    })

    /**
     * Shows the tree of a frame laid out, with the calls of its step `R2C0` expanded: by default a frame of 500 calls.
     * `layOutMore` lays out what the test measures besides, over the layout of the tree.
     */
    const openLoop = async (shown = loopFrame(500), layOutMore?: () => void) => {
        const scroller = layOutScroller('trace-tree', VIEW, ROW)
        layOutMore?.()
        useTraceStore.setState({ status: 'suspended', frames: [shown], selectedFrameIndex: 0 })
        render(<TraceTree />)
        await userEvent.click(screen.getByTestId('tree-toggle-f0/R2C0'))
        return scroller
    }

    it('draws the rows in sight and keeps the room of the others', async () => {
        await openLoop()

        await waitFor(() => expect(screen.getByText('Call0')).toBeInTheDocument())
        expect(screen.queryByText('Call499')).not.toBeInTheDocument()
        expect(screen.getAllByRole('treeitem').length).toBeLessThan(50)
        // The frame, its two steps, the 500 calls and the reference keep their room, which the tree does not squeeze
        // to its own height: it scrolls as far as the rows would drawn whole.
        expect(screen.getByRole('tree')).toHaveStyle({ height: `${504 * ROW}px`, flexShrink: '0' })
    })

    it('brings the original step of a reference far out of sight into sight', async () => {
        const { scrolled, scrollTop } = await openLoop()
        await scrolled(504 * ROW - VIEW)
        const reference = await screen.findByTestId('tree-ref-f0/R2C0#500')
        expect(screen.queryByTestId('tree-step-0-R0C0')).not.toBeInTheDocument()

        await userEvent.click(reference)

        // The original step is the second row of the tree: it is brought into the middle of the tree, as far as the
        // tree scrolls up.
        await waitFor(() => expect(scrollTop()).toBe(0))
        await scrolled(0)
        expect(await screen.findByTestId('tree-step-0-R0C0')).toBeInTheDocument()
    })

    it('does not scroll later to the original of a reference that was not drawn when clicked', async () => {
        // The reference points at a step the frame does not show yet.
        const pointing = (first: StepValueView[]) => loopFrame(500, first, 'R9C9')
        const { scrolled, scrollTop } = await openLoop(pointing([]))
        await scrolled(503 * ROW - VIEW)
        await userEvent.click(await screen.findByTestId('tree-ref-f0/R2C0#500'))

        // The step comes only later, with the next stop.
        act(() => useTraceStore.setState({ frames: [pointing([step('R9C9', 'executed', '$Term')])] }))

        await waitFor(() => expect(screen.getByTestId('tree-ref-f0/R2C0#500')).toBeInTheDocument())
        expect(scrollTop()).toBe(503 * ROW - VIEW)
    })

    it('keeps the row holding the focus drawn while the tree scrolls away from it', async () => {
        const { scrolled } = await openLoop()
        act(() => screen.getByTestId('tree-step-0-R0C0').focus())

        await scrolled(300 * ROW)

        await waitFor(() => expect(screen.getByText('Call300')).toBeInTheDocument())
        expect(screen.queryByText('Call0')).not.toBeInTheDocument()
        expect(screen.getByTestId('tree-step-0-R0C0')).toHaveFocus()

        // Once the focus leaves the tree, the row is let go of like any other out of sight.
        const outside = document.createElement('button')
        document.body.append(outside)
        onTestFinished(() => outside.remove())
        act(() => outside.focus())
        await scrolled(301 * ROW)
        await waitFor(() => expect(screen.queryByTestId('tree-step-0-R0C0')).not.toBeInTheDocument())
    })

    it('lets go of the focused row once it goes away, so a row given its key later is not kept drawn', async () => {
        const { scrolled } = await openLoop()
        act(() => screen.getByTestId('tree-step-0-R0C0').focus())

        // The step goes away with the focus on it, and comes back as the frame moves on.
        act(() => useTraceStore.setState({ frames: [frame(0, { name: 'ROOT', active: true })] }))
        await waitFor(() => expect(screen.queryByTestId('tree-step-0-R0C0')).not.toBeInTheDocument())
        act(() => useTraceStore.setState({ frames: [loopFrame(500)] }))
        await scrolled(300 * ROW)

        await waitFor(() => expect(screen.getByText('Call300')).toBeInTheDocument())
        expect(screen.queryByTestId('tree-step-0-R0C0')).not.toBeInTheDocument()
    })

    it('keeps the rows as wide as the widest row drawn while the tree scrolls past it', async () => {
        // The tree is 400 pixels wide unless told otherwise. The row of the first call is 600 wide and overflows it while
        // drawn; the rows of the other calls fit.
        const isTree = (element: HTMLElement): boolean => element.getAttribute('role') === 'tree'
        const widthOf = (element: HTMLElement): number => Number.parseFloat(element.style.width) || 400
        const { scrolled } = await openLoop(loopFrame(500), () => {
            layOut(HTMLElement.prototype, 'clientWidth', function () {
                return isTree(this) ? widthOf(this) : 0
            })
            layOut(HTMLElement.prototype, 'scrollWidth', function () {
                const overflow = this.querySelector('[data-rowkey="f0/R2C0#0"]') ? 600 : 0
                return isTree(this) ? Math.max(widthOf(this), overflow) : 0
            })
        })
        await waitFor(() => expect(screen.getByRole('tree')).toHaveStyle({ width: '600px' }))

        await scrolled(300 * ROW)

        await waitFor(() => expect(screen.queryByText('Call0')).not.toBeInTheDocument())
        expect(screen.getByRole('tree')).toHaveStyle({ width: '600px' })
    })
})

describe('the rows of the trace tree', () => {
    const DEPTH = 6000

    const call = (i: number, steps: StepValueView[]): CallNodeView =>
        ({ uri: 'uR', name: `Call${i}`, instance: i, kind: 'spreadsheet', durationMillis: 0, selfMillis: 0, steps })

    it('lists an executed tree thousands of calls deep without running out of call stack', () => {
        // A rule that calls itself: every call is made by the one step of the call above, and every step is open.
        let deepest = call(DEPTH, [step('S1', 'executed')])
        for (let i = DEPTH - 1; i >= 0; i--) {
            deepest = call(i, [{ ...step('S1', 'executed'), children: [deepest] }])
        }
        const expanded = new Set<string>()
        let key = 'tree'
        for (let i = 0; i < DEPTH; i++) {
            expanded.add(`${key}/S1`)
            key = `${key}/S1#0`
        }

        const rows = flatten([], deepest, expanded, {}, {}, true)

        // A call and its step at every level, each a level deeper than the one before.
        expect(rows).toHaveLength(2 * (DEPTH + 1))
        expect(rows.slice(0, 4).map(row => [row.type, row.key, row.depth])).toEqual([
            ['callNode', 'tree', 0],
            ['callStep', 'tree/S1', 1],
            ['callNode', 'tree/S1#0', 2],
            ['callStep', 'tree/S1#0/S1', 3],
        ])
        expect(rows.at(-1)).toMatchObject({ type: 'callStep', depth: 2 * DEPTH + 1, nodeInstance: DEPTH })
    })

    it('lists a live stack thousands of frames deep without running out of call stack', () => {
        const frames = Array.from({ length: 2 * DEPTH }, (_, i) => frame(i, { steps: [step('S1', 'current')] }))

        const rows = flatten(frames, null, new Set(), {}, {}, true)

        expect(rows).toHaveLength(4 * DEPTH)
        expect(rows.slice(0, 3).map(row => [row.type, row.key, row.depth])).toEqual([
            ['frame', 'f0', 0],
            ['liveStep', 'f0/S1', 1],
            ['frame', 'f1', 2],
        ])
        expect(rows.at(-1)).toMatchObject({ type: 'liveStep', key: `f${2 * DEPTH - 1}/S1`, depth: 4 * DEPTH - 1 })
    })

    it('lists the calls of a step, what follows them, and then the frame the step drilled into, in that order', () => {
        const more = { ...step('S1', 'current'), children: [call(1, [step('A', 'executed')])], childrenTotal: 3 }
        const paged = { ...step('S2', 'executed'), childrenTotal: 2 }
        const frames = [
            frame(0, { uri: 'u0', steps: [more, paged] }),
            frame(1),
            frame(2, { steps: [step('B', 'executed')] }),
        ]
        const loadedKey = treeChildKey('u0', 0, 'S2')

        const rows = flatten(
            frames,
            null,
            new Set(['f0/S1', 'f0/S2']),
            { [loadedKey]: [call(7, [])] },
            { [loadedKey]: true },
            true
        )

        expect(rows.map(row => [row.type, row.key, row.depth])).toEqual([
            ['frame', 'f0', 0],
            ['liveStep', 'f0/S1', 1],
            ['callNode', 'f0/S1#0', 2],
            ['callStep', 'f0/S1#0/A', 3],
            ['more', 'f0/S1/more', 2],
            ['frame', 'f1', 2],
            ['frame', 'f2', 4],
            ['liveStep', 'f2/B', 5],
            ['liveStep', 'f0/S2', 1],
            ['callNode', 'f0/S2#0', 2],
            ['more', 'f0/S2/more', 2],
            ['loading', 'f0/S2/loading', 2],
        ])
    })
})
