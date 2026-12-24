import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { layOutScroller } from 'testing/layOutScroller'
import type { CallNodeView } from 'types/trace'
import SimpleTraceTree, { collectErrorPath, flattenSimple } from './SimpleTraceTree'

// A single mutable store snapshot the selector-based useTraceStore reads from.
const { store } = vi.hoisted(() => ({
    store: {
        current: {},
    },
}))

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (key: string) => key }) }))

vi.mock('store', () => ({
    useTraceStore: (selector: (s: Record<string, unknown>) => unknown) => selector(store.current),
    treeChildKey: (uri: string, instance: number, step: string) => JSON.stringify([uri, instance, step]),
}))

const inspect = vi.fn()
const loadBranch = vi.fn()

const callNode = (uri: string, instance: number, steps: object[] = [], extra: object = {}): object =>
    ({ uri, name: uri, instance, kind: 'spreadsheet', durationMillis: 0, selfMillis: 0, steps, ...extra })

// Root uR: S1 called uA twice, S2 made one call (uB), S3 called nothing; S0 and S0b are static
// description cells. All sub-calls are already downloaded — the component never fetches.
const sampleTree = () => callNode('uR', 0, [
    { ref: 'S0', label: '$Description$S1', status: 'executed', constant: true },
    { ref: 'S1', label: '$Value$S1', status: 'executed', childrenTotal: 2 },
    { ref: 'S0b', label: '$Description$S2', status: 'executed', constant: true },
    { ref: 'S2', label: '$Value$S2', status: 'executed', childrenTotal: 1 },
    { ref: 'S3', label: '$Value$S3', status: 'executed' },
])

const sampleChildren = () => ({
    [JSON.stringify(['uR', 0, 'S1'])]: [
        callNode('uA', 0, [{ ref: 'SA', status: 'executed' }]),
        callNode('uA', 1, [{ ref: 'SA', status: 'executed' }]),
    ],
    [JSON.stringify(['uR', 0, 'S2'])]: [callNode('uB', 0, [{ ref: 'SB', status: 'executed' }])],
})

const setStore = (extra: Record<string, unknown> = {}): void => {
    store.current = {
        simpleTree: sampleTree(),
        simpleChildren: sampleChildren(),
        simpleBranchState: {},
        simpleTreeReleased: false,
        loadSimpleBranch: loadBranch,
        simpleReady: true,
        simpleLoading: false,
        simpleSelectedKey: null,
        simpleInspect: inspect,
        simpleRun: vi.fn(),
        status: 'completed',
        error: undefined,
        showDetailed: false,
        setShowDetailed: vi.fn(),
        ...extra,
    }
}

describe('SimpleTraceTree', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('asks to run before a tree exists', () => {
        setStore({ simpleTree: null, simpleReady: false })
        render(<SimpleTraceTree />)

        expect(screen.getByText('simple.preparing')).toBeInTheDocument()
    })

    it('offers a retry instead of "Preparing" when a run failed with no tree', async () => {
        // A transient failure returns no tree; the business view has no toolbar Run button, so the tree
        // panel must surface the error and an in-place retry rather than an indefinite "Preparing…".
        const simpleRun = vi.fn()
        setStore({ simpleTree: null, simpleReady: false, status: 'error', error: 'Boom', simpleRun })
        render(<SimpleTraceTree />)

        expect(screen.queryByText('simple.preparing')).not.toBeInTheDocument()
        expect(screen.getByTestId('simple-tree-error')).toHaveTextContent('Boom')

        await userEvent.click(screen.getByTestId('simple-retry'))
        expect(simpleRun).toHaveBeenCalledTimes(1)
    })

    it('shows a single calculation progress while the one request runs — no per-page count', () => {
        // One request runs the whole calculation and returns the tree; there is nothing to page, so the
        // meaningless "N of M" line is gone — just that the calculation is running.
        setStore({ simpleTree: null, simpleReady: false, simpleLoading: true })
        render(<SimpleTraceTree />)

        expect(screen.getByTestId('simple-tree-progress')).toHaveTextContent('simple.calculating')
    })

    it('renders the root open with its steps, and deeper branches collapsed', () => {
        setStore()
        render(<SimpleTraceTree />)

        expect(screen.getByTestId('simple-node-tree')).toHaveTextContent('uR')
        expect(screen.getByTestId('simple-step-tree/S1')).toHaveTextContent('$Value$S1')
        // The calls S1 made stay collapsed until expanded.
        expect(screen.queryByTestId('simple-node-tree/S1#0')).not.toBeInTheDocument()
        // The only buttons are the expand/collapse toggles — no replay controls (an advanced-mode feature).
        expect(screen.queryAllByRole('button')
            .every(b => (b.getAttribute('data-testid') ?? '').startsWith('simple-toggle-'))).toBe(true)
    })

    it('opens the error path of a recursion thousands of calls deep without running out of call stack', () => {
        // A rule that called itself until the stack ran out: every call fails, and the whole path is opened.
        let deepest = callNode('uR', 2000, [{ ref: 'S1', label: '$Next = ERROR', status: 'executed' }],
            { name: 'R = ERROR' })
        for (let i = 1999; i >= 0; i--) {
            deepest = callNode('uR', i, [{
                ref: 'S1',
                label: '$Next = ERROR',
                status: 'executed',
                children: [deepest],
            }], { name: 'R = ERROR' })
        }
        const open = new Set(['tree'])
        const failed: { path?: string, depth: number } = { depth: -1 }

        // The rows are listed rather than drawn: drawing thousands of them under jsdom took most of a minute.
        collectErrorPath(deepest as CallNodeView, open, {}, failed)
        const { rows } = flattenSimple(deepest as CallNodeView, {}, { state: {}, released: false }, open, {}, true)

        expect(rows.filter(row => row.type === 'node')).toHaveLength(2001)
        expect(rows.filter(row => row.type === 'step')).toHaveLength(2001)
        expect(rows.at(-1)).toMatchObject({ type: 'step', key: failed.path })
    })

    it('opens the whole path to the error on a failed run, so the failing node shows at once', () => {
        // On a failed run every node and step on the path to the error reads "= ERROR"; the tree opens that
        // path so the deepest failing node is visible without hunting through collapsed branches.
        const errorTree = () => callNode('uR', 0, [
            { ref: 'S0', label: '$Base = 2', status: 'executed' },
            { ref: 'S1', label: '$ManualRates = ERROR', status: 'executed', children: [
                callNode('uManual', 0, [
                    { ref: 'C0', label: '$Validation = ERROR', status: 'executed', children: [
                        callNode('uValidate', 0, [
                            { ref: 'L0', label: '$Result = ERROR', status: 'executed' },
                        ], { name: 'uValidate = ERROR' }),
                    ]},
                ], { name: 'uManual = ERROR' }),
            ]},
        ], { name: 'uR = ERROR' })
        setStore({ simpleTree: errorTree(), simpleChildren: {}, status: 'error' })
        render(<SimpleTraceTree />)

        // The deepest failing table is visible — its whole ancestor path was opened automatically.
        const failing = screen.getByTestId('simple-node-tree/S1#0/C0#0')
        expect(failing).toHaveTextContent('uValidate = ERROR')
        // The step that finished before the error is still there, at the top, not forced anywhere.
        const finished = screen.getByTestId('simple-step-tree/S0')
        expect(finished).toHaveTextContent('$Base')
        // Failed rows paint the whole label red (data-failed); a finished sibling stays unmarked.
        expect(failing).toHaveAttribute('data-failed', 'true')
        expect(finished).not.toHaveAttribute('data-failed')
    })

    it('leaves a clean run collapsed below the root — nothing to open', () => {
        setStore()
        render(<SimpleTraceTree />)

        // No "= ERROR" anywhere, so only the root opens; S1's calls stay collapsed.
        expect(screen.queryByTestId('simple-node-tree/S1#0')).not.toBeInTheDocument()
    })

    it('expands a step from the downloaded snapshot, with no backend involved', async () => {
        setStore()
        render(<SimpleTraceTree />)

        await userEvent.click(screen.getByTestId('simple-toggle-tree/S1'))

        expect(screen.getByTestId('simple-node-tree/S1#0')).toHaveTextContent('uA')
        expect(screen.getByTestId('simple-node-tree/S1#1')).toHaveTextContent('uA')
    })

    it('does not badge a looped call with its execution pass — that is an advanced-mode detail', async () => {
        setStore()
        render(<SimpleTraceTree />)

        await userEvent.click(screen.getByTestId('simple-toggle-tree/S1'))

        // uA runs twice; the advanced tree marks the 2nd pass "#2", but the business view stays plain.
        expect(screen.getByTestId('simple-node-tree/S1#1')).not.toHaveTextContent('#2')
    })

    const S1 = JSON.stringify(['uR', 0, 'S1'])

    it('loads the calls of a deep step from the kept tree when it is expanded, showing that they load', async () => {
        // The first view left S1's calls out: the step reports their count, and they load on expand.
        const tree = () => callNode('uR', 0, [{ ref: 'S1', label: '$Value$S1', status: 'executed', childrenTotal: 2 }])
        const root = tree()
        setStore({ simpleTree: root, simpleChildren: {} })
        const { rerender } = render(<SimpleTraceTree />)

        await userEvent.click(screen.getByTestId('simple-toggle-tree/S1'))

        expect(loadBranch).toHaveBeenCalledWith('uR', 0, 'S1')
        setStore({ simpleTree: root, simpleChildren: {}, simpleBranchState: { [S1]: 'loading' } })
        rerender(<SimpleTraceTree />)
        expect(screen.getByTestId('simple-loading-tree/S1/loading')).toHaveTextContent('tree.loading')

        setStore({ simpleTree: root, simpleChildren: sampleChildren() })
        rerender(<SimpleTraceTree />)
        expect(screen.getByTestId('simple-node-tree/S1#1')).toHaveTextContent('uA')
        expect(loadBranch).toHaveBeenCalledTimes(1)
    })

    it('offers the next calls of a step that is loaded in part', async () => {
        const partTree = () => callNode('uR', 0, [
            { ref: 'S1', label: '$Value$S1', status: 'executed', childrenTotal: 5, children: [
                callNode('uA', 0, [{ ref: 'SA', status: 'executed' }]),
                callNode('uA', 1, [{ ref: 'SA', status: 'executed' }]),
            ]},
        ])
        setStore({ simpleTree: partTree(), simpleChildren: {} })
        render(<SimpleTraceTree />)

        await userEvent.click(screen.getByTestId('simple-toggle-tree/S1'))

        expect(screen.getByTestId('simple-node-tree/S1#1')).toHaveTextContent('uA')
        expect(loadBranch).not.toHaveBeenCalled() // the calls here are shown; the rest wait for the reader
        // The calls left out are not lost: they load on a click.
        await userEvent.click(screen.getByTestId('simple-more-tree/S1/more'))
        expect(loadBranch).toHaveBeenCalledWith('uR', 0, 'S1')
    })

    const loop = (count: number, failedAt?: number) => callNode('uR', 0, [
        { ref: 'S1', label: '$Value$S1', status: 'executed', children: Array.from({ length: count }, (_, i) =>
            callNode('uA', i, [], i === failedAt ? { name: 'uA = ERROR' } : {})) },
    ], failedAt === undefined ? {} : { name: 'uR = ERROR' })

    it('shows the calls of a long loop a page at a time, without loading what is already here', async () => {
        const root = loop(150)
        setStore({ simpleTree: root, simpleChildren: {} })
        render(<SimpleTraceTree />)

        await userEvent.click(screen.getByTestId('simple-toggle-tree/S1'))

        expect(screen.getByTestId('simple-node-tree/S1#99')).toBeInTheDocument()
        expect(screen.queryByTestId('simple-node-tree/S1#100')).not.toBeInTheDocument()
        await userEvent.click(screen.getByTestId('simple-more-tree/S1/more'))
        expect(screen.getByTestId('simple-node-tree/S1#149')).toBeInTheDocument()
        expect(screen.queryByTestId('simple-more-tree/S1/more')).not.toBeInTheDocument()
        expect(loadBranch).not.toHaveBeenCalled()
    })

    it('shows a failed iteration of a long loop on its error path', () => {
        setStore({ simpleTree: loop(150, 120), simpleChildren: {} })
        render(<SimpleTraceTree />)

        expect(screen.getByTestId('simple-node-tree/S1#120')).toHaveTextContent('uA = ERROR')
    })

    describe('drawn a screenful at a time', () => {
        /** How tall a row is drawn. */
        const ROW = 30
        /** How tall the tree is shown. */
        const VIEW = 300

        it('opens a run that failed deep in a loop with its failed call in sight, drawing only the rows around it', async () => {
            const { scrollTop } = layOutScroller('simple-tree', VIEW, ROW)
            setStore({ simpleTree: loop(6000, 4999), simpleChildren: {} })
            render(<SimpleTraceTree />)

            // The root, its step and the 5000 calls up to the failed one: the failed call is the last of them.
            await waitFor(() => expect(scrollTop()).toBe(5001 * ROW + ROW / 2 - VIEW / 2))
            expect(await screen.findByTestId('simple-node-tree/S1#4999')).toHaveTextContent('uA = ERROR')
            expect(screen.queryByTestId('simple-node-tree/S1#0')).not.toBeInTheDocument()
            expect(screen.getAllByRole('treeitem').length).toBeLessThan(50)
        })

        it('brings a failed call into sight once the branch it fails in has loaded', async () => {
            const { scrollTop } = layOutScroller('simple-tree', VIEW, ROW)
            // The first view holds only the failed step, which reports its calls; the server keeps them.
            const root = callNode('uR', 0, [
                { ref: 'S1', label: '$Value$S1 = ERROR', status: 'executed', childrenTotal: 6000 },
            ], { name: 'uR = ERROR' })
            setStore({ simpleTree: root, simpleChildren: {} })
            const { rerender } = render(<SimpleTraceTree />)
            await waitFor(() => expect(loadBranch).toHaveBeenCalledWith('uR', 0, 'S1'))

            // The calls arrive: the 5000th failed, with no failed step of its own.
            setStore({
                simpleTree: root,
                simpleChildren: {
                    [JSON.stringify(['uR', 0, 'S1'])]: Array.from({ length: 6000 }, (_, i) =>
                        callNode('uA', i, [], i === 4999 ? { name: 'uA = ERROR' } : {})),
                },
            })
            rerender(<SimpleTraceTree />)

            await waitFor(() => expect(scrollTop()).toBe(5001 * ROW + ROW / 2 - VIEW / 2))
            expect(await screen.findByTestId('simple-node-tree/S1#4999')).toHaveTextContent('uA = ERROR')
        })

        it('lets the browser leave the place of the reader to the tree', () => {
            layOutScroller('simple-tree', VIEW, ROW)
            setStore({ simpleTree: loop(6000), simpleChildren: {} })
            render(<SimpleTraceTree />)

            expect(screen.getByTestId('simple-tree').style.overflowAnchor).toBe('none')
        })

        it('leaves a clean run where it starts', async () => {
            const { scrollTop } = layOutScroller('simple-tree', VIEW, ROW)
            setStore({ simpleTree: loop(6000), simpleChildren: {} })
            render(<SimpleTraceTree />)

            await userEvent.click(screen.getByTestId('simple-toggle-tree/S1'))

            expect(await screen.findByTestId('simple-node-tree/S1#0')).toBeInTheDocument()
            expect(scrollTop()).toBe(0)
        })
    })

    it('stops offering to load the calls of a released tree', async () => {
        const root = callNode('uR', 0, [{ ref: 'S1', label: '$Value$S1', status: 'executed', childrenTotal: 2 }])
        setStore({ simpleTree: root, simpleChildren: {}, simpleTreeReleased: true })
        render(<SimpleTraceTree />)

        await userEvent.click(screen.getByTestId('simple-toggle-tree/S1'))

        expect(loadBranch).not.toHaveBeenCalled()
        expect(screen.getByText('tree.more')).toBeInTheDocument() // still says how many calls there are
        expect(screen.queryByTestId('simple-more-tree/S1/more')).not.toBeInTheDocument() // but loads nothing
    })

    it('opens the error path into a branch that loads after the first view', () => {
        // The failed step's calls were left out of the first view: they load at once, and their error path opens.
        const failed = () => callNode('uR', 0, [
            { ref: 'S1', label: '$Value = ERROR', status: 'executed', childrenTotal: 1 },
        ], { name: 'uR = ERROR' })
        const root = failed()
        setStore({ simpleTree: root, simpleChildren: {} })
        const { rerender } = render(<SimpleTraceTree />)

        expect(loadBranch).toHaveBeenCalledWith('uR', 0, 'S1')
        setStore({ simpleTree: root, simpleChildren: {
            [S1]: [callNode('uA', 0, [{ ref: 'SA', label: '$Fail = ERROR', status: 'executed' }],
                { name: 'uA = ERROR' })],
        } })
        rerender(<SimpleTraceTree />)

        expect(screen.getByTestId('simple-step-tree/S1#0/SA')).toHaveTextContent('$Fail = ERROR')
    })

    it('shows a failed iteration past the first page of a branch that loads after the first view', () => {
        const root = callNode('uR', 0, [
            { ref: 'S1', label: '$Value = ERROR', status: 'executed', childrenTotal: 150 },
        ], { name: 'uR = ERROR' })
        setStore({ simpleTree: root, simpleChildren: {} })
        const { rerender } = render(<SimpleTraceTree />)

        setStore({ simpleTree: root, simpleChildren: {
            [S1]: Array.from({ length: 150 }, (_, i) => callNode('uA', i, [], i === 120 ? { name: 'uA = ERROR' } : {})),
        } })
        rerender(<SimpleTraceTree />)

        expect(screen.getByTestId('simple-node-tree/S1#120')).toHaveTextContent('uA = ERROR')
    })

    const decisionTree = () => {
        const dt = callNode('uDT', 0, [
            { ref: 'c0', label: 'Condition: MC1, Rules: [R1]', status: 'executed', decision: 'unmatched' },
            { ref: 'R2', label: 'Returned rule: [R2]', status: 'executed', decision: 'returned' },
        ], { kind: 'decisionTable' })
        return callNode('uR', 0, [{ ref: 'S1', label: '$Value$S1', status: 'executed', children: [dt] }])
    }

    const expandDecisionTable = async (): Promise<void> => {
        await userEvent.click(screen.getByTestId('simple-toggle-tree/S1')) // reveal the DT node
        await userEvent.click(screen.getByTestId('simple-toggle-tree/S1#0')) // expand the DT node
    }

    it('hides a decision table’s conditions in the business view by default, keeping the returned rule', async () => {
        setStore({ simpleTree: decisionTree(), simpleChildren: {} })
        render(<SimpleTraceTree />)

        await expandDecisionTable()

        // Default off — the business view shows only the returned rule, not the per-condition breakdown.
        expect(screen.queryByText('Condition: MC1, Rules: [R1]')).not.toBeInTheDocument()
        expect(screen.getByText('Returned rule: [R2]')).toBeInTheDocument()
    })

    it('inspects the owning decision-table frame when a returned-rule row is clicked, not an empty step', async () => {
        // A DT breakdown row is not a spreadsheet cell — it has no step-inputs. Clicking it must inspect the
        // DT frame (whose Details carry the rule's result), with focus undefined so the frame variables load
        // instead of the empty step-inputs a focus would trigger.
        setStore({ simpleTree: decisionTree(), simpleChildren: {} })
        render(<SimpleTraceTree />)

        await expandDecisionTable()
        await userEvent.click(screen.getByTestId('simple-step-tree/S1#0/R2'))

        expect(inspect).toHaveBeenCalledWith(expect.objectContaining({
            key: 'uDT@0', // the DT frame, not a step focus
            selectionKey: 'tree/S1#0/R2', // the clicked row keeps its own highlight
            frameUri: 'uDT',
            frameInstance: 0,
            stepType: 'out',
        }))
        expect(inspect.mock.calls.at(-1)?.[0]?.focus).toBeUndefined() // frame view, so variables load
    })

    it('reveals a decision table’s conditions when Show detailed trace is on', async () => {
        setStore({ simpleTree: decisionTree(), simpleChildren: {}, showDetailed: true })
        render(<SimpleTraceTree />)

        await expandDecisionTable()

        // The business view still profiles, so the conditions are already in the tree — the toggle shows them
        // as informational rows (a red cross for the unmatched one), never as clickable steps.
        const condition = screen.getByTestId('simple-condition-tree/S1#0/c0')
        expect(condition).toHaveTextContent('Condition: MC1, Rules: [R1]')
        expect(condition.querySelector('[data-icon="close"]')).toBeInTheDocument()
        expect(screen.queryByTestId('simple-step-tree/S1#0/c0')).not.toBeInTheDocument()
        expect(screen.getByText('Returned rule: [R2]')).toBeInTheDocument()
    })

    it('inspects a call on click: runs it and reads its inputs and result', async () => {
        setStore()
        render(<SimpleTraceTree />)

        await userEvent.click(screen.getByTestId('simple-node-tree'))

        expect(inspect).toHaveBeenCalledWith(expect.objectContaining(
            { key: 'uR@0', frameUri: 'uR', frameInstance: 0, stepType: 'out' }))
        // A call keeps the plain frame view — no step focus.
        expect(inspect.mock.calls[0]?.[0]?.focus).toBeUndefined()
    })

    it('runs a clicked step in place within its owning table, focused on the step', async () => {
        setStore()
        render(<SimpleTraceTree />)

        // Every step — with or without calls of its own — executes within its owner; Details then shows
        // the owner's inputs and the step's value, like the classic trace did for a spreadsheet cell.
        await userEvent.click(screen.getByTestId('simple-step-tree/S2'))

        expect(inspect).toHaveBeenCalledWith(expect.objectContaining({
            key: 'uR#S2@0',
            frameUri: 'uR',
            frameInstance: 0,
            stepType: 'over',
            focus: { ref: 'S2', label: '$Value$S2', ownerUri: 'uR', ownerInstance: 0 },
        }))

        await userEvent.click(screen.getByTestId('simple-step-tree/S3'))

        expect(inspect).toHaveBeenLastCalledWith(expect.objectContaining(
            { key: 'uR#S3@0', stepType: 'over' }))
    })

    // A step whose formula reuses another step's result appears in the tree as a stepRef node.
    const referencingTree = () => callNode('uR', 0, [
        { ref: 'S1', label: '$Value$S1', status: 'executed', childrenTotal: 2 }, // original, called uA twice
        { ref: 'S2', label: '$Value$S2', status: 'executed', children: [
            {
                uri: 'uR',
                name: '$Value$S1',
                instance: 0,
                kind: 'stepRef',
                durationMillis: 0,
                selfMillis: 0,
                steps: [],
                refStep: 'S1'
            }, // reuses S1
        ]},
    ])

    it('renders a referenced step inline in the business view — expandable and inspectable in place', async () => {
        // The advanced tree shows a dead REF link to the original; the business view draws the referenced
        // step right here so its subtree and value are one expand/click away, no hunt for the original.
        setStore({ simpleTree: referencingTree() })
        render(<SimpleTraceTree />)

        await userEvent.click(screen.getByTestId('simple-toggle-tree/S2')) // reveal the reference under S2
        const ref = screen.getByTestId('simple-step-tree/S2#0')
        expect(ref).toHaveTextContent('$Value$S1') // drawn as the referenced step, not a bare link
        expect(ref).toHaveTextContent('tree.referenceTag') // still marked as a reference

        // It carries the original's own subtree: expanding it reveals S1's two calls inline — no jump.
        await userEvent.click(screen.getByTestId('simple-toggle-tree/S2#0'))
        expect(screen.getByTestId('simple-node-tree/S2#0#0')).toHaveTextContent('uA')
        expect(screen.getByTestId('simple-node-tree/S2#0#1')).toHaveTextContent('uA')

        // Clicking it inspects the original step in place, with the reference row's own selection key so
        // only this row highlights (not the original occurrence elsewhere).
        await userEvent.click(screen.getByTestId('simple-step-tree/S2#0'))
        expect(inspect).toHaveBeenCalledWith(expect.objectContaining({
            key: 'uR#S1@0',
            selectionKey: 'tree/S2#0',
            frameUri: 'uR',
            stepType: 'over',
            focus: expect.objectContaining({ ref: 'S1', ownerUri: 'uR', ownerInstance: 0 }),
        }))
    })

    it('shows a static cell and reads it by running its owning table through', async () => {
        setStore()
        render(<SimpleTraceTree />)

        // The description cell is a tree row like any step…
        expect(screen.getByTestId('simple-step-tree/S0')).toHaveTextContent('$Description$S1')

        // …but it has no line to run to, so a click runs the whole owning table instead, while the
        // selection key stays this cell's own so only its row highlights.
        await userEvent.click(screen.getByTestId('simple-step-tree/S0'))

        expect(inspect).toHaveBeenCalledWith(expect.objectContaining({
            key: 'uR@0',
            selectionKey: 'uR#S0@0',
            frameUri: 'uR',
            frameInstance: 0,
            stepType: 'out',
            focus: expect.objectContaining({ ref: 'S0', label: '$Description$S1' }),
        }))
    })

    it('highlights only the clicked static cell — not the owner or its sibling static cells', () => {
        // Old bug: a static cell shared the owning table's run key, so selecting one lit up every static
        // cell of the table and the owner node. The selection now keys off the cell's own row.
        setStore({ simpleSelectedKey: 'uR@0' }) // the owner's run key
        const first = render(<SimpleTraceTree />)
        const ownerHighlighted = screen.getByTestId('simple-node-tree').className
        first.unmount()

        setStore({ simpleSelectedKey: 'uR#S0@0' }) // one static cell's own key
        render(<SimpleTraceTree />)
        const owner = screen.getByTestId('simple-node-tree').className
        const clicked = screen.getByTestId('simple-step-tree/S0').className
        const sibling = screen.getByTestId('simple-step-tree/S0b').className

        expect(owner).not.toBe(ownerHighlighted) // the owner is no longer co-highlighted
        expect(clicked).not.toBe(sibling) // only the clicked static cell is highlighted
    })

    it('highlights the row whose values are being shown', async () => {
        setStore({ simpleSelectedKey: 'uA@0' })
        render(<SimpleTraceTree />)
        await userEvent.click(screen.getByTestId('simple-toggle-tree/S1'))

        // Class names are hashed and merged, so the selection reads as the styling difference between
        // twin rows that are identical in every way except that one is selected.
        const selected = screen.getByTestId('simple-node-tree/S1#0')
        const twin = screen.getByTestId('simple-node-tree/S1#1')
        expect(selected.className).not.toBe(twin.className)
    })
})
