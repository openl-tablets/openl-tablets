import { MemoryRouter } from 'react-router'
import React from 'react'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { TableGraphModal } from 'containers/TableGraphModal'
import { buildStyle } from 'containers/tableGraphStyle'
import { ENTITY_LINE_CHARS } from 'containers/tableGraph'
import * as services from 'services'
import { getProjectProperties } from 'services/projects'
import { formatLocalDateTime } from 'utils/dateFormat'
import cytoscape from 'cytoscape'
import dagre from 'cytoscape-dagre'
import { useThemeMode } from 'antd-style'
import { AppThemeProvider } from 'providers/AppThemeProvider'
import type { MockedFunction } from 'vitest'
import { theme } from 'antd'

const cyMocks = vi.hoisted(() => {
    const nodeAddClass = vi.fn()
    const nodeRemoveClass = vi.fn()
    const chain = { removeClass: vi.fn(), addClass: vi.fn(), not: vi.fn() }
    chain.removeClass.mockReturnValue(chain)
    chain.addClass.mockReturnValue(chain)
    chain.not.mockReturnValue(chain)
    const nodeStyle = vi.fn()
    const nodeRemoveStyle = vi.fn()
    const nodePosition = vi.fn(() => ({ x: 100, y: 50 }))
    const nodeVisible = vi.fn(() => true)
    const nodeWidth = vi.fn(() => 50)
    const node = {
        empty: () => false,
        nonempty: () => true,
        visible: nodeVisible,
        hasClass: () => false,
        addClass: nodeAddClass,
        removeClass: nodeRemoveClass,
        closedNeighborhood: () => ({}),
        // a box 60 × 20 px on the screen, 50 × 10 px inside its padding in the graph, centred at (100, 50)
        renderedPosition: () => ({ x: 100, y: 50 }),
        renderedOuterWidth: () => 60,
        renderedOuterHeight: () => 20,
        position: nodePosition,
        width: nodeWidth,
        height: () => 10,
        style: nodeStyle,
        removeStyle: nodeRemoveStyle,
        data: vi.fn(),
    }
    nodeRemoveClass.mockReturnValue(node)
    // An empty node collection that answers everything the band layout asks of one.
    const collection: Record<string, unknown> = {}
    Object.assign(collection, {
        not: () => collection,
        union: () => collection,
        edgesWith: () => collection,
        filter: () => collection,
        children: () => collection,
        map: () => [],
        forEach: () => undefined,
        nonempty: () => false,
        empty: () => true,
        layout: () => ({ run: vi.fn() }),
        boundingBox: () => ({ x1: 0, y1: 0, x2: 0, y2: 0, w: 0, h: 0 }),
        shift: vi.fn(),
    })
    return {
        nodeAddClass,
        nodeStyle,
        nodeRemoveStyle,
        nodePosition,
        nodeVisible,
        nodeWidth,
        getElementById: vi.fn(() => node),
        on: vi.fn(),
        off: vi.fn(),
        forceRender: vi.fn(),
        destroyed: vi.fn(() => false),
        pan: vi.fn(() => ({ x: 0, y: 0 })),
        panBy: vi.fn(),
        // the canvas element, at the top left of the page
        container: vi.fn(() => ({ getBoundingClientRect: () => ({ left: 0, top: 0 }) })),
        destroy: vi.fn(),
        animate: vi.fn(),
        batch: vi.fn((fn: () => void) => fn()),
        zoom: vi.fn(() => 1),
        width: vi.fn(() => 800),
        height: vi.fn(() => 600),
        fit: vi.fn(),
        layout: vi.fn(() => ({ run: vi.fn() })),
        nodes: vi.fn(() => collection),
        elements: vi.fn(() => chain),
        add: vi.fn(),
        remove: vi.fn(),
        resize: vi.fn(),
    }
})

vi.mock('services', () => ({ apiCall: vi.fn() }))
vi.mock('services/projects', () => ({ getProjectProperties: vi.fn(() => Promise.resolve([])) }))

const navigate = vi.fn()
vi.mock('react-router', async importOriginal => ({
    ...(await importOriginal<typeof import('react-router')>()),
    useNavigate: () => navigate,
}))

vi.mock('cytoscape-dagre', () => ({ default: vi.fn() }))

vi.mock('cytoscape', () => {
    const cy = Object.assign(
        vi.fn(() => ({
            on: cyMocks.on,
            off: cyMocks.off,
            forceRender: cyMocks.forceRender,
            destroyed: cyMocks.destroyed,
            pan: cyMocks.pan,
            panBy: cyMocks.panBy,
            container: cyMocks.container,
            destroy: cyMocks.destroy,
            animate: cyMocks.animate,
            batch: cyMocks.batch,
            zoom: cyMocks.zoom,
            width: cyMocks.width,
            height: cyMocks.height,
            fit: cyMocks.fit,
            layout: cyMocks.layout,
            nodes: cyMocks.nodes,
            elements: cyMocks.elements,
            getElementById: cyMocks.getElementById,
            add: cyMocks.add,
            remove: cyMocks.remove,
            resize: cyMocks.resize,
        })),
        { use: vi.fn() }
    )
    return { default: cy }
})

// AntD's Modal leave-animation never ends in jsdom; replace it with an `open`-gated wrapper. Select is replaced with
// a native <select> so option selection is straightforward in jsdom.
vi.mock('antd', async () => {
    const actual = await vi.importActual<typeof import('antd')>('antd')
    const MockModal = ({
        open,
        title,
        children,
    }: {
        open?: boolean
        title?: React.ReactNode
        children?: React.ReactNode
    }) => (open ? (
        <div role="dialog">
            {title}
            {children}
        </div>
    ) : null)
    const MockSelect = (props: {
        options?: Array<{ label: string, value: string }>
        onChange?: (value?: string) => void
        'data-testid'?: string
    }) => (
        <select data-testid={props['data-testid']} onChange={event => props.onChange?.(event.target.value || undefined)}>
            <option value="" />
            {(props.options ?? []).map(option => (
                <option key={option.value} value={option.value}>{option.label}</option>
            ))}
        </select>
    )
    return { ...actual, Modal: MockModal, Select: MockSelect }
})

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en' } }) }
})

const mockApiCall = services.apiCall as MockedFunction<typeof services.apiCall>
const mockCytoscape = cytoscape as unknown as MockedFunction<(options: { elements: Array<{ data: { id: string } }> }) => unknown>

/** Flips the appearance from inside the provider, the way the header's switcher does. */
const ThemeFlip = () => {
    const { setThemeMode, themeMode } = useThemeMode()

    return <button onClick={() => setThemeMode(themeMode === 'dark' ? 'light' : 'dark')} type="button">flip</button>
}

const dispatchOpen = async (detail: { projectId: string, projectName?: string, module?: string } | null) => {
    await act(async () => {
        window.dispatchEvent(new CustomEvent('openTableGraphModal', { detail }))
    })
}

/** A press of the primary button of the first pointer, on the right handle of Alpha. */
const PRESS = { pointerId: 1, isPrimary: true, button: 0, clientX: 200, clientY: 100 }

describe('TableGraphModal', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        // a test that hides the box or narrows it gets it back as it was
        cyMocks.nodeVisible.mockReset()
        cyMocks.nodeWidth.mockReset()
        cyMocks.width.mockReset()
        window.location.hash = ''
    })

    /** Opens the graph of the one table Alpha, selects it, and answers its right handle, ready to be dragged. */
    const openOnAlpha = async (): Promise<HTMLElement> => {
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'Alpha' }] as never)
        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Alpha')
        const right = await screen.findByTestId('table-graph-resize-1:0')
        right.setPointerCapture = vi.fn()
        return right
    }

    it('does not render without an event, nor load Cytoscape', () => {
        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
        expect(cytoscape.use).not.toHaveBeenCalled()
    })

    it('loads the project graph and renders it with cytoscape', async () => {
        mockApiCall.mockResolvedValueOnce([
            { id: 'a', name: 'A' },
            { id: 'b', name: 'B', dependencies: ['a'] },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })

        await waitFor(() => expect(screen.getByTestId('table-graph')).toBeInTheDocument())
        expect(mockApiCall).toHaveBeenCalledWith('/projects/proj-1/tables/graph', { method: 'GET' }, expect.anything())

        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        const options = mockCytoscape.mock.calls[0]?.[0]
        const ids = (options?.elements ?? []).map(element => element.data.id)
        expect(ids).toEqual(expect.arrayContaining(['a', 'b', 'b->a']))
    })

    it('says the graph failed when Cytoscape does not load, and loads it again on the next opening', async () => {
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'A' }] as never)
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'A' }] as never)
        vi.mocked(cytoscape.use).mockImplementationOnce(() => {
            throw new Error('The chunk did not load')
        })

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })

        expect(await screen.findByText('graph:load_failed')).toBeInTheDocument()
        expect(mockCytoscape).not.toHaveBeenCalled()

        await dispatchOpen(null)
        await dispatchOpen({ projectId: 'proj-1' })

        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        expect(cytoscape.use).toHaveBeenLastCalledWith(dagre)
        expect(screen.queryByText('graph:load_failed')).not.toBeInTheDocument()
    })

    it('scopes the graph to the opened module when one is given', async () => {
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'A' }] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1', module: 'My Module' })

        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        expect(mockApiCall).toHaveBeenCalledWith('/projects/proj-1/tables/graph?module=My%20Module', { method: 'GET' }, expect.anything())
    })

    it('rebuilds the whole-project graph when the scope is switched', async () => {
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'A' }] as never)
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'A' }, { id: 'b', name: 'B' }] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        // launched from a module → first request is module-scoped
        await dispatchOpen({ projectId: 'proj-1', module: 'M1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        expect(mockApiCall).toHaveBeenCalledWith('/projects/proj-1/tables/graph?module=M1', { method: 'GET' }, expect.anything())

        await userEvent.click(screen.getByText('graph:scope_project'))

        // switching scope reloads the whole project
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith('/projects/proj-1/tables/graph', { method: 'GET' }, expect.anything()))
    })

    it('highlights and centers the table picked from the search box', async () => {
        mockApiCall.mockResolvedValueOnce([
            { id: 'a', name: 'Alpha' },
            { id: 'b', name: 'Beta', dependencies: ['a'] },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Beta')

        expect(cyMocks.getElementById).toHaveBeenCalledWith('b')
        expect(cyMocks.nodeAddClass).toHaveBeenCalledWith('highlighted')
        expect(cyMocks.animate).toHaveBeenCalled()
    })

    it('offers the candidates when a searched name maps to several tables and focuses the picked one', async () => {
        mockApiCall.mockResolvedValueOnce([
            { id: 'x1', name: 'Shared', file: 'rules/A.xlsx', pos: 'B2:C3' },
            { id: 'x2', name: 'Shared', file: 'rules/B.xlsx', pos: 'D4:E5' },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Shared')

        // both tables are offered as candidates; the ambiguous name alone focuses none of them
        const matches = await screen.findByTestId('table-graph-matches')
        expect(matches).toHaveTextContent('rules/A.xlsx · B2:C3')
        expect(matches).toHaveTextContent('rules/B.xlsx · D4:E5')
        expect(cyMocks.getElementById).not.toHaveBeenCalledWith('x1')

        // Picked from the keyboard, as a button is
        screen.getByTestId('table-graph-match-1').focus()
        await userEvent.keyboard('{Enter}')

        expect(cyMocks.getElementById).toHaveBeenCalledWith('x2')
        expect(cyMocks.nodeAddClass).toHaveBeenCalledWith('highlighted')
    })

    it('treats a dispatcher as technical: no editor link, offers version paths instead', async () => {
        mockApiCall.mockResolvedValueOnce([
            { id: 'd', name: 'mySPR', kind: 'Dispatcher', dependencies: ['a', 'b'] },
            { id: 'a', name: 'mySPR', dimensions: { state: ['AR'] } },
            { id: 'b', name: 'mySPR', dimensions: { state: ['AZ'] } },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'mySPR')

        // the versions it picks from are told apart by their dimensions, and the search stands on the dispatcher
        const linked = (label: string) => screen.getAllByText(label).some(element => element.closest('a') !== null)
        expect(linked('mySPR [state=AR]')).toBe(true)
        expect(linked('mySPR [state=AZ]')).toBe(true)
        expect(screen.getByTestId('table-graph-search')).toHaveValue('mySPR')
        expect(screen.queryByText('graph:panel.open')).not.toBeInTheDocument()
        expect(screen.getByText('graph:panel.dispatcher_hint')).toBeInTheDocument()
        expect(screen.getByText('graph:panel.highlight_path')).toBeInTheDocument()
    })

    it('finds call cycles and highlights the one picked from the list', async () => {
        mockApiCall.mockResolvedValueOnce([
            { id: 'a', name: 'A', dependencies: ['b'] },
            { id: 'b', name: 'B', dependencies: ['c'] },
            { id: 'c', name: 'C', dependencies: ['a'] },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        await userEvent.click(screen.getByTestId('table-graph-find-cycles'))

        const cycle = await screen.findByTestId('table-graph-cycle-0')
        expect(cycle).toHaveTextContent('A → B → C → A')

        expect(cycle).toHaveAttribute('role', 'button')
        cycle.focus()
        await userEvent.keyboard(' ')
        expect(cyMocks.nodeAddClass).toHaveBeenCalledWith('highlighted')
    })

    it('shows summary meta for the selected table', async () => {
        mockApiCall.mockResolvedValueOnce([
            {
                id: 'a',
                name: 'A',
                signature: 'foo(int n)',
                returnType: 'String',
                file: 'rules/Main.xlsx',
                pos: 'B2:C4',
                properties: { state: 'AZ' },
                dimensions: { state: ['AR'], effectiveDate: '2020-01-01T00:00:00.000' },
            },
        ] as never)
        vi.mocked(getProjectProperties).mockResolvedValueOnce([
            { name: 'state', displayName: 'US States' },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        // a version is found and titled by the dimensions that tell it from the others
        const label = `A [state=AR, effectiveDate=${formatLocalDateTime('2020-01-01T00:00:00.000')}]`
        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), label)

        expect(screen.getAllByText(label).length).toBeGreaterThan(0)
        expect(screen.getByText('foo(int n)')).toBeInTheDocument()
        expect(screen.getByText('rules/Main.xlsx')).toBeInTheDocument()
        expect(screen.getByText('state: AZ')).toBeInTheDocument()
        // a dimension is named as the property definitions name it, or by its technical name without one
        expect(screen.getByText('US States: AR')).toBeInTheDocument()
        expect(screen.getByText(`effectiveDate: ${formatLocalDateTime('2020-01-01T00:00:00.000')}`)).toBeInTheDocument()
    })

    it('names the dimensions as the project shown names them when a project opened before answers late', async () => {
        const node = { id: 'a', name: 'A', file: 'rules/Main.xlsx', pos: 'B2:C4', dimensions: { state: ['AR'] } }
        mockApiCall.mockResolvedValue([node] as never)
        let answerFirst: (properties: never) => void = () => {}
        vi.mocked(getProjectProperties)
            .mockReturnValueOnce(new Promise(resolve => {
                answerFirst = resolve
            }))
            .mockResolvedValueOnce([{ name: 'state', displayName: 'US States' }] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await dispatchOpen(null)
        await dispatchOpen({ projectId: 'proj-2' })
        await act(async () => {
            answerFirst([{ name: 'state', displayName: 'Old States' }] as never)
        })

        await userEvent.selectOptions(await screen.findByTestId('table-graph-search'), 'A [state=AR]')

        expect(await screen.findByText('rules/Main.xlsx')).toBeInTheDocument()
        expect(screen.getByText('US States: AR')).toBeInTheDocument()
    })

    it('shows the data model of the selected datatype and follows a field to its datatype', async () => {
        mockApiCall.mockResolvedValueOnce([
            {
                id: 'policy',
                name: 'Policy',
                kind: 'Datatype',
                dependencies: ['vehicle', 'driver'],
                extends: 'vehicle',
                fields: [
                    { name: 'drivers', type: 'Driver[]', ref: 'driver', collection: true },
                    { name: 'number', type: 'String' },
                ],
            },
            { id: 'vehicle', name: 'Vehicle', kind: 'Datatype' },
            { id: 'driver', name: 'Driver', kind: 'Datatype' },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Policy')

        expect(screen.getByText('graph:panel.extends')).toBeInTheDocument()
        expect(screen.getByText('drivers')).toBeInTheDocument()
        // a field of a simple type is listed too, but is not a link to another table
        expect(screen.getByText('String')).toBeInTheDocument()

        await userEvent.click(screen.getByText('Driver[]'))

        expect(cyMocks.getElementById).toHaveBeenCalledWith('driver')
    })

    it('shows the values of the selected vocabulary, and where the ones it leaves out are', async () => {
        mockApiCall.mockResolvedValueOnce([
            {
                id: 'score',
                name: 'Score',
                kind: 'Datatype',
                tableType: 'Vocabulary',
                vocabulary: { valueType: 'Integer', valueCount: 8, valuesPreview: [100, 200, 300, 600, 700, 800], truncated: true },
            },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        // the node is drawn as an entity box listing the values, not as a bare name
        const label = mockCytoscape.mock.calls[0]?.[0]?.elements?.[0]?.data as unknown as { label: string }
        expect(label.label.split('\n')).toEqual(['Score: Integer', '──────────────', '100', '200', '300', '… +2 more', '600', '700', '800'])

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Score')

        expect(screen.getByText('graph:panel.values')).toBeInTheDocument()
        expect(screen.getByTestId('graph-vocabulary-values')).toHaveTextContent('100200300…600700800')
        // the whole vocabulary does not travel with the graph, so the panel points at the table for the rest
        expect(screen.getByText('graph:panel.values_truncated')).toBeInTheDocument()
        // a vocabulary lists values instead of fields
        expect(screen.queryByText('graph:panel.fields')).not.toBeInTheDocument()
    })

    it('leaves the exploration when a field points to a datatype outside it', async () => {
        mockApiCall.mockResolvedValueOnce([
            {
                id: 'policy',
                name: 'Policy',
                kind: 'Datatype',
                dependencies: ['driver'],
                fields: [{ name: 'drivers', type: 'Driver[]', ref: 'driver', collection: true }],
            },
            { id: 'driver', name: 'Driver', kind: 'Datatype' },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Policy')
        // nothing uses Policy, so this exploration shows Policy alone — Driver is filtered out of the graph
        await userEvent.click(screen.getByText('graph:panel.focus_used_by'))
        expect(screen.getByText('graph:panel.back')).toBeInTheDocument()

        await userEvent.click(screen.getByText('Driver[]'))

        // the exploration is dropped, so the datatype the field points to is drawn instead of silently missing
        expect(screen.queryByText('graph:panel.back')).not.toBeInTheDocument()
    })

    it('preselects the table open in the editor from the URL fragment', async () => {
        window.location.hash = '#repo/proj/module/table?id=a'
        mockApiCall.mockResolvedValueOnce([
            { id: 'a', name: 'Alpha' },
            { id: 'b', name: 'Beta', dependencies: ['a'] },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        // the node named in the fragment becomes active without any user interaction
        await waitFor(() => expect(cyMocks.getElementById).toHaveBeenCalledWith('a'))
        expect(cyMocks.nodeAddClass).toHaveBeenCalledWith('highlighted')
    })

    it('opens a table in the editor, in the module it is read through, and closes the graph', async () => {
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'A', module: 'My Module' }] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1', projectName: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'A')
        await userEvent.click(screen.getByText('graph:panel.open'))

        expect(navigate).toHaveBeenCalledWith('/projects/proj-1/modules/My%20Module?table=a')
        // a table the editor can open takes it there and dismisses the modal
        await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    })

    it('opens a table tapped twice on the graph', async () => {
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'A', module: 'My Module' }] as never)
        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1', projectName: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        const tapNode = cyMocks.on.mock.calls.findLast(([event, selector]) => event === 'tap' && selector === 'node')?.[2]
        const tap = { target: { id: () => 'a' } }

        act(() => tapNode(tap))
        act(() => tapNode(tap))

        expect(navigate).toHaveBeenCalledWith('/projects/proj-1/modules/My%20Module?table=a')
    })

    it('cannot open a table no module of the project holds', async () => {
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'A' }] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1', projectName: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'A')

        // There is no screen to read it through, so the way in is offered but refuses.
        expect(screen.getByText('graph:panel.open').closest('button')).toBeDisabled()
    })

    it('does not offer Open for a table from another project', async () => {
        mockApiCall.mockResolvedValueOnce([
            { id: 'a', name: 'A', project: 'OtherProject' },
        ] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1', projectName: 'CurrentProject' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'A')

        expect(screen.queryByText('graph:panel.open')).not.toBeInTheDocument()
        expect(screen.getByText('graph:panel.external')).toBeInTheDocument()
    })

    it('lays the filter and the selection back over a graph a theme switch rebuilt', async () => {
        localStorage.clear()
        mockApiCall.mockResolvedValueOnce([
            { id: 'a', name: 'Alpha' },
            { id: 'b', name: 'Beta', dependencies: ['a'] },
        ] as never)

        render(
            <AppThemeProvider>
                <MemoryRouter><TableGraphModal /><ThemeFlip /></MemoryRouter>
            </AppThemeProvider>
        )
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Alpha')

        const builds = mockCytoscape.mock.calls.length
        cyMocks.remove.mockClear()
        cyMocks.nodeAddClass.mockClear()

        await userEvent.click(screen.getByText('flip'))

        // A new appearance means new colours on the canvas, so the instance is built afresh...
        await waitFor(() => expect(mockCytoscape.mock.calls.length).toBeGreaterThan(builds))
        // ...and it starts with nothing hidden and nothing highlighted, so both must be laid over it again.
        await waitFor(() => expect(cyMocks.remove).toHaveBeenCalledWith('edge.bridge'))
        expect(cyMocks.nodeAddClass).toHaveBeenCalledWith('highlighted')
    })

    it('draws the graph once more after a change of style, so no box stays blurred', async () => {
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'Alpha' }] as never)
        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        const emit = (name: string) => cyMocks.on.mock.calls.find(([event]) => event === name)?.[1]()

        emit('render')
        emit('style')
        emit('style')
        expect(cyMocks.forceRender).not.toHaveBeenCalled()

        emit('render')
        expect(cyMocks.forceRender).toHaveBeenCalledOnce()

        // the extra draw changes no style, so it asks for no other
        emit('render')
        expect(cyMocks.forceRender).toHaveBeenCalledOnce()
    })

    it('resizes the selected table by the handles on its sides, and gives it its size and its place back', async () => {
        mockApiCall.mockResolvedValueOnce([
            { id: 'a', name: 'Alpha' },
            { id: 'b', name: 'Beta', dependencies: ['a'] },
        ] as never)
        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        expect(screen.queryByTestId('table-graph-resize-1:0')).not.toBeInTheDocument()
        cyMocks.on.mockClear()

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Alpha')

        // a table block is resized by its sides; the box is on the canvas at (70, 40)
        const right = await screen.findByTestId('table-graph-resize-1:0')
        expect(screen.getAllByTestId(/^table-graph-resize-/)).toHaveLength(2)
        expect(right).toHaveStyle({ left: '126px', top: '46px' })
        expect(cyMocks.on).toHaveBeenCalledWith('render', expect.any(Function))
        expect(screen.queryByTestId('table-graph-reset-size')).not.toBeInTheDocument()

        // dragged 20 px right while the graph pans 20 px left under it: the edge is 40 px further on the graph
        right.setPointerCapture = vi.fn()
        fireEvent.pointerDown(right, { pointerId: 1, isPrimary: true, button: 0, clientX: 200, clientY: 100 })
        cyMocks.pan.mockReturnValueOnce({ x: -20, y: 0 })
        fireEvent.pointerMove(right, { pointerId: 1, clientX: 220, clientY: 130 })
        fireEvent.pointerUp(right, { pointerId: 1, clientX: 220, clientY: 130 })

        expect(cyMocks.nodePosition).toHaveBeenCalledWith({ x: 120, y: 50 })
        expect(cyMocks.nodeStyle).toHaveBeenLastCalledWith(expect.objectContaining({ width: 90, 'text-wrap': 'wrap' }))
        expect(cyMocks.nodeStyle).toHaveBeenLastCalledWith(expect.not.objectContaining({ height: expect.anything() }))

        cyMocks.nodePosition.mockClear()
        await userEvent.click(await screen.findByTestId('table-graph-reset-size'))

        expect(cyMocks.nodeRemoveStyle).toHaveBeenCalledWith('width height text-max-width text-wrap text-overflow-wrap')
        expect(cyMocks.nodePosition).toHaveBeenCalledWith({ x: 100, y: 50 })
        expect(screen.queryByTestId('table-graph-reset-size')).not.toBeInTheDocument()
    })

    it('resizes an entity box by its corners and edges, and keeps the size over a rebuilt graph', async () => {
        localStorage.clear()
        mockApiCall.mockResolvedValueOnce([
            { id: 'policy', name: 'Policy', kind: 'Datatype', fields: [{ name: 'premium', type: 'Double' }] },
        ] as never)
        render(
            <AppThemeProvider>
                <MemoryRouter><TableGraphModal /><ThemeFlip /></MemoryRouter>
            </AppThemeProvider>
        )
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Policy')

        const corner = await screen.findByTestId('table-graph-resize-1:1')
        expect(screen.getAllByTestId(/^table-graph-resize-/)).toHaveLength(8)
        corner.setPointerCapture = vi.fn()
        fireEvent.pointerDown(corner, { pointerId: 1, isPrimary: true, button: 0, clientX: 200, clientY: 100 })
        fireEvent.pointerMove(corner, { pointerId: 1, clientX: 240, clientY: 130 })
        fireEvent.pointerUp(corner, { pointerId: 1 })

        // the box grows from 50 × 10 to 90 × 40 and its top left corner stays in place
        expect(cyMocks.nodePosition).toHaveBeenCalledWith({ x: 120, y: 65 })
        expect(cyMocks.nodeStyle).toHaveBeenLastCalledWith({ 'width': 90, 'height': 40, 'text-max-width': '90px' })
        expect(await screen.findByTestId('table-graph-reset-size')).toBeInTheDocument()

        // a new appearance builds the graph anew, and the box gets its size again before it is laid out
        cyMocks.nodeStyle.mockClear()
        cyMocks.nodePosition.mockClear()
        const builds = mockCytoscape.mock.calls.length
        await userEvent.click(screen.getByText('flip'))
        await waitFor(() => expect(mockCytoscape.mock.calls.length).toBeGreaterThan(builds))
        expect(cyMocks.nodeStyle).toHaveBeenCalledWith(expect.objectContaining({ width: 90, height: 40 }))

        // the graph was laid out around the box at its size, so a reset leaves it where it stands
        await userEvent.click(screen.getByTestId('table-graph-reset-size'))
        expect(cyMocks.nodeRemoveStyle).toHaveBeenCalled()
        expect(cyMocks.nodePosition).not.toHaveBeenCalledWith(expect.anything())
    })

    it('resizes by the primary button alone, and keeps a drag the selection left unfinished', async () => {
        mockApiCall.mockResolvedValueOnce([
            { id: 'a', name: 'Alpha' },
            { id: 'b', name: 'Beta', dependencies: ['a'] },
        ] as never)
        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Alpha')
        const right = await screen.findByTestId('table-graph-resize-1:0')
        right.setPointerCapture = vi.fn()

        fireEvent.pointerDown(right, { pointerId: 1, isPrimary: true, button: 2, clientX: 200, clientY: 100 })
        fireEvent.pointerMove(right, { pointerId: 1, clientX: 240, clientY: 100 })
        expect(cyMocks.nodeStyle).not.toHaveBeenCalled()

        // another table picked while the handle is held: the box keeps the size it reached, and the other has none
        fireEvent.pointerDown(right, { pointerId: 1, isPrimary: true, button: 0, clientX: 200, clientY: 100 })
        fireEvent.pointerMove(right, { pointerId: 1, clientX: 240, clientY: 100 })
        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Beta')
        expect(screen.queryByTestId('table-graph-reset-size')).not.toBeInTheDocument()

        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Alpha')
        expect(await screen.findByTestId('table-graph-reset-size')).toBeInTheDocument()
    })

    it('follows the pointer that started the drag alone', async () => {
        const right = await openOnAlpha()

        // a second finger on the handle neither moves the edge nor ends the drag of the first one
        fireEvent.pointerDown(right, PRESS)
        fireEvent.pointerMove(right, { pointerId: 2, clientX: 240, clientY: 100 })
        fireEvent.pointerUp(right, { pointerId: 2 })
        expect(cyMocks.nodeStyle).not.toHaveBeenCalled()

        fireEvent.pointerMove(right, { pointerId: 1, clientX: 210, clientY: 100 })
        expect(cyMocks.nodeStyle).toHaveBeenLastCalledWith(expect.objectContaining({ width: 60 }))
        expect(screen.queryByTestId('table-graph-reset-size')).not.toBeInTheDocument()
        fireEvent.lostPointerCapture(right, { pointerId: 1 })
        expect(await screen.findByTestId('table-graph-reset-size')).toBeInTheDocument()
    })

    it('keeps a drag from a pointer of another kind on another handle', async () => {
        const right = await openOnAlpha()
        const left = screen.getByTestId('table-graph-resize--1:0')
        left.setPointerCapture = vi.fn()

        // the mouse drags the right edge, and a finger on the left handle, primary of its kind, takes nothing over
        fireEvent.pointerDown(right, PRESS)
        fireEvent.pointerMove(right, { pointerId: 1, clientX: 210, clientY: 100 })
        fireEvent.pointerDown(left, { pointerId: 2, isPrimary: true, button: 0, clientX: 70, clientY: 100 })
        fireEvent.pointerUp(left, { pointerId: 2 })
        expect(screen.queryByTestId('table-graph-reset-size')).not.toBeInTheDocument()

        fireEvent.pointerUp(right, { pointerId: 1 })
        expect(await screen.findByTestId('table-graph-reset-size')).toBeInTheDocument()
        expect(cyMocks.nodeStyle).toHaveBeenLastCalledWith(expect.objectContaining({ width: 60 }))
    })

    it('ends a drag when the box is hidden under it, and keeps the size it reached', async () => {
        const right = await openOnAlpha()
        const redraw = cyMocks.on.mock.calls.findLast(([event]) => event === 'render')?.[1] as () => void

        fireEvent.pointerDown(right, PRESS)
        fireEvent.pointerMove(right, { pointerId: 1, clientX: 210, clientY: 100 })
        cyMocks.nodeVisible.mockReturnValue(false)
        act(redraw)
        expect(screen.queryByTestId('table-graph-resize-1:0')).not.toBeInTheDocument()
        expect(await screen.findByTestId('table-graph-reset-size')).toBeInTheDocument()
        cyMocks.nodeVisible.mockReturnValue(true)

        // shown again, the box no longer follows the pointer of the drag that ended
        act(redraw)
        const shown = await screen.findByTestId('table-graph-resize-1:0')
        cyMocks.nodeStyle.mockClear()
        fireEvent.pointerMove(shown, { pointerId: 1, clientX: 260, clientY: 100 })
        expect(cyMocks.nodeStyle).not.toHaveBeenCalled()
    })

    it('resizes by the arrow keys along the edges of a focused handle', async () => {
        const right = await openOnAlpha()
        expect(right).toBe(screen.getByRole('button', { name: 'resize.right' }))
        expect(right).toHaveAttribute('type', 'button')
        expect(right).toHaveAttribute('aria-roledescription', 'resize.handle')
        expect(screen.getByRole('button', { name: 'resize.left' })).toBeInTheDocument()
        // a handle that takes the focus past the edge of the canvas does not scroll the canvas
        expect(screen.getByTestId('table-graph').parentElement).toHaveStyle({ overflow: 'clip' })

        // an arrow across the edge leaves the box be, and so does one with a modifier key, left to the browser
        fireEvent.keyDown(right, { key: 'ArrowUp' })
        expect(fireEvent.keyDown(right, { key: 'ArrowRight', altKey: true })).toBe(true)
        fireEvent.keyDown(right, { key: 'ArrowRight', ctrlKey: true })
        fireEvent.keyDown(right, { key: 'ArrowRight', metaKey: true })
        fireEvent.keyDown(right, { key: 'ArrowRight', shiftKey: true })
        expect(cyMocks.nodeStyle).not.toHaveBeenCalled()

        // one along the edge moves it a line of text
        fireEvent.keyDown(right, { key: 'ArrowRight' })

        expect(cyMocks.nodePosition).toHaveBeenCalledWith({ x: 105, y: 50 })
        expect(cyMocks.nodeStyle).toHaveBeenLastCalledWith(expect.objectContaining({ width: 60 }))
        expect(await screen.findByTestId('table-graph-reset-size')).toBeInTheDocument()
        // the handle is in sight of the canvas, so the graph stays where it is
        expect(cyMocks.panBy).not.toHaveBeenCalled()
    })

    it('pans a handle the focus lands on past the edge of the canvas back into sight', async () => {
        const right = await openOnAlpha()
        // the right edge of the box, at 130 px, lies past a canvas 120 px wide
        cyMocks.width.mockReturnValue(120)

        fireEvent.focus(right)
        expect(cyMocks.panBy).toHaveBeenCalledWith({ x: -18, y: 0 })

        // a handle in sight takes the focus where it is
        cyMocks.panBy.mockClear()
        fireEvent.focus(screen.getByTestId('table-graph-resize--1:0'))
        expect(cyMocks.panBy).not.toHaveBeenCalled()
    })

    it('takes neither a key nor a drag for a resize when the box shrinks no more', async () => {
        const right = await openOnAlpha()

        // a block already narrower than the least size keeps its width
        cyMocks.nodeWidth.mockReturnValue(25)
        fireEvent.keyDown(right, { key: 'ArrowLeft' })
        fireEvent.pointerDown(right, PRESS)
        fireEvent.pointerMove(right, { pointerId: 1, clientX: 180, clientY: 100 })
        fireEvent.pointerUp(right, { pointerId: 1 })

        expect(cyMocks.nodeStyle).not.toHaveBeenCalled()
        expect(screen.queryByTestId('table-graph-reset-size')).not.toBeInTheDocument()
    })

    it('forgets the sizes of the boxes when the graph is opened again', async () => {
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'Alpha' }] as never)
        mockApiCall.mockResolvedValueOnce([{ id: 'a', name: 'Alpha' }] as never)
        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalled())
        await userEvent.selectOptions(screen.getByTestId('table-graph-search'), 'Alpha')
        const edge = await screen.findByTestId('table-graph-resize-1:0')
        edge.setPointerCapture = vi.fn()
        fireEvent.pointerDown(edge, { pointerId: 1, isPrimary: true, button: 0, clientX: 0, clientY: 0 })
        fireEvent.pointerMove(edge, { pointerId: 1, clientX: 10, clientY: 0 })
        fireEvent.pointerUp(edge, { pointerId: 1 })
        expect(await screen.findByTestId('table-graph-reset-size')).toBeInTheDocument()

        await dispatchOpen(null)
        cyMocks.nodeStyle.mockClear()
        await dispatchOpen({ projectId: 'proj-1' })
        await waitFor(() => expect(mockCytoscape).toHaveBeenCalledTimes(2))

        expect(cyMocks.nodeStyle).not.toHaveBeenCalled()
    })

    it('shows the empty state when there are no tables', async () => {
        mockApiCall.mockResolvedValueOnce([] as never)

        render(<MemoryRouter><TableGraphModal /></MemoryRouter>)
        await dispatchOpen({ projectId: 'proj-1' })

        await waitFor(() => expect(screen.getByText('graph:empty')).toBeInTheDocument())
        expect(mockCytoscape).not.toHaveBeenCalled()
    })
})

describe('buildStyle', () => {
    it('lets a table block grow to 240 px, and an entity box as wide as its longest line cut at 56 characters', () => {
        const rules = buildStyle(1, theme.getDesignToken())
        expect(rules.find(rule => rule.selector === 'node')).toMatchObject({
            style: { 'text-wrap': 'ellipsis', 'text-max-width': '240px' },
        })
        // An entity box has room for its longest line: 56 characters of 10 px monospace, 0.62 em at the widest.
        expect(ENTITY_LINE_CHARS).toBe(56)
        expect(rules.find(rule => rule.selector === 'node.entity')).toMatchObject({
            style: { 'font-size': 10, 'text-max-width': '348px' },
        })
    })
})
