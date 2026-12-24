import { MemoryRouter, Route, Routes } from 'react-router'
import { act, fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { Core, CytoscapeOptions } from 'cytoscape'
import { apiCall } from '../services'
import { openInEditor } from '../services/executionWindow'
import { ModuleGraphPage } from './ModuleGraphPage'
import type { ModuleGraph } from './moduleGraph'
import { MODULE_GRAPH } from './moduleGraph.fixture'

vi.mock('../services', () => ({ apiCall: vi.fn() }))
vi.mock('../services/config', () => ({ default: { CONTEXT: '/studio' } }))
vi.mock('../services/executionWindow', () => ({ openInEditor: vi.fn() }))

const drawn = vi.hoisted(() => ({ graphs: [] as Core[] }))

// The real Cytoscape, without the canvas jsdom does not have
vi.mock('./graphEngine', async importOriginal => {
    const engine = await importOriginal<typeof import('./graphEngine')>()
    return {
        ...engine,
        loadCytoscape: async () => {
            const cytoscape = await engine.loadCytoscape()
            // It warns of a box sized by its label, as every graph of the application is
            cytoscape.warnings(false)
            return (options: CytoscapeOptions) => {
                const { container, ...rest } = options
                const cy = cytoscape({ ...rest, headless: true, styleEnabled: true })
                if (container) {
                    drawn.graphs.push(cy)
                }
                return cy
            }
        },
    }
})

vi.mock('antd', async () => {
    const actual = await vi.importActual<typeof import('antd')>('antd')
    const MockSelect = (props: {
        options?: Array<{ label: string, value: string }>
        onChange?: (value?: string) => void
        value?: string
        'data-testid'?: string
    }) => (
        <select
            data-testid={props['data-testid']}
            onChange={event => props.onChange?.(event.target.value || undefined)}
            value={props.value ?? ''}
        >
            <option value="" />
            {(props.options ?? []).map(option => <option key={option.value} value={option.value}>{option.label}</option>)}
        </select>
    )
    return { ...actual, Select: MockSelect }
})

vi.mock('react-i18next', () => {
    const t = (key: string, values?: { name?: string, names?: string }) => {
        const named = values?.names ?? values?.name
        return named ? `${key} ${named}` : key
    }
    return { useTranslation: () => ({ t, i18n: { language: 'en' } }) }
})

const openPage = (query = '') => render(
    <MemoryRouter initialEntries={[`/projects/QUOTES/graph${query}`]}>
        <Routes><Route element={<ModuleGraphPage />} path="/projects/:projectId/graph" /></Routes>
    </MemoryRouter>
)

/** The graph as the server writes it: without the lists that are empty. */
const answered = (graph: ModuleGraph): unknown =>
    JSON.parse(JSON.stringify(graph, (_key, value: unknown) => (Array.isArray(value) && value.length === 0 ? undefined : value)))

const lastGraph = (): Core => drawn.graphs.at(-1)!

const openGraph = async (query?: string) => {
    vi.mocked(apiCall).mockResolvedValue(answered(MODULE_GRAPH))
    openPage(query)
    await screen.findByTestId('module-graph')
}

describe('ModuleGraphPage', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        drawn.graphs.length = 0
        vi.mocked(openInEditor).mockReturnValue(true)
    })

    it('opens at the module on screen, with the cells its dependencies are written in', async () => {
        await openGraph('?module=Main')

        expect(apiCall).toHaveBeenCalledWith('/projects/QUOTES/modules/graph', { method: 'GET' }, expect.anything())
        const panel = await screen.findByTestId('module-graph-panel')
        const row = within(panel).getByTestId('module-reference-Rates/Z*')
        expect(row).toHaveTextContent('Rates/Zone')
        expect(within(panel).getByTestId('module-reference-Nowhere')).toHaveTextContent('graph:modules.not_found')
        expect(within(panel).getByTestId('module-reference-Same')).toHaveTextContent('graph:modules.ambiguous')
        expect(lastGraph().getElementById('Quotes/Main').hasClass('highlighted')).toBe(true)
        expect(lastGraph().getElementById('Common/Types').hasClass('faded')).toBe(true)

        await userEvent.click(within(row).getByText('rules/Main.xlsx · Env!C5'))
        expect(openInEditor).toHaveBeenCalledWith('/studio/projects/QUOTES/modules/Main?table=ENV1&cell=C5')
        expect(screen.getByTestId('module-graph')).toBeInTheDocument()
    })

    it('opens at a module of another project, and names the project of the graph', async () => {
        await openGraph('?module=Rates/Zone')

        expect(within(screen.getByTestId('module-graph-panel')).getByRole('heading')).toHaveTextContent('Zone')
        expect(lastGraph().getElementById('Rates/Zone').hasClass('highlighted')).toBe(true)
        expect(document.title).toBe('graph:modules.title_of Quotes')
    })

    it('opens at the modules, with none picked, by the address alone', async () => {
        await openGraph()

        expect(lastGraph().getElementById('Rates/Zone').nonempty()).toBe(true)
        expect(screen.queryByTestId('module-graph-panel')).toBeNull()
    })

    it('leaves a link to the browser when no editor takes it, and when a tab of its own is asked for', async () => {
        await openGraph('?module=Main')
        const link = screen.getByRole('link', { name: /open_module/ })
        expect(link).toHaveAttribute('href', '/studio/projects/QUOTES/modules/Main')
        expect(link).toHaveAttribute('target', '_blank')

        // The answer of a dispatched click tells whether the browser follows the link
        expect(fireEvent.click(link)).toBe(false)
        expect(fireEvent.click(link, { ctrlKey: true })).toBe(true)
        expect(openInEditor).toHaveBeenCalledOnce()
        vi.mocked(openInEditor).mockReturnValue(false)
        expect(fireEvent.click(link)).toBe(true)
    })

    it('opens at the level of projects, and opens the projects into their modules', async () => {
        await openGraph('?level=projects')

        expect(lastGraph().nodes()).toHaveLength(4)
        await userEvent.click(screen.getByText('graph:modules.level_modules'))
        expect(lastGraph().getElementById('Rates/Zone').nonempty()).toBe(true)
    })

    it('tells a picked module by its project where the modules are not drawn', async () => {
        await openGraph('?module=Main')

        await userEvent.click(screen.getByText('graph:modules.level_projects'))
        const panel = screen.getByTestId('module-graph-panel')
        expect(within(panel).getByRole('heading')).toHaveTextContent('Quotes')
        expect(within(panel).getByText('graph:modules.auto_included')).toBeInTheDocument()
        expect(within(panel).getByText('graph:modules.not_opened')).toBeInTheDocument()

        await userEvent.click(within(panel).getByText('graph:modules.open_project'))
        expect(openInEditor).toHaveBeenCalledWith('/studio/projects/QUOTES')
    })

    it('walks from a module to the ones it uses, those of another project too', async () => {
        await openGraph('?module=Main')

        await userEvent.click(within(screen.getByTestId('module-graph-panel')).getByText('Rates/Zone'))
        const panel = screen.getByTestId('module-graph-panel')
        expect(within(panel).getByRole('heading')).toHaveTextContent('Zone')
        await userEvent.click(within(panel).getByText('graph:modules.open_module'))
        expect(openInEditor).toHaveBeenCalledWith('/studio/projects/RATES/modules/Zone')
    })

    it('walks to a module from the keyboard', async () => {
        await openGraph('?module=Main')

        within(screen.getByTestId('module-graph-panel')).getByRole('button', { name: 'Rates/Zone' }).focus()
        await userEvent.keyboard('{Enter}')

        expect(lastGraph().getElementById('Rates/Zone').hasClass('highlighted')).toBe(true)
    })

    it('says that the dependencies of a module that is not compiled are not known', async () => {
        await openGraph('?module=Main')

        await userEvent.selectOptions(screen.getByTestId('module-graph-search'), 'Common/Consts')
        expect(screen.getByText('graph:modules.not_compiled')).toBeInTheDocument()
        // The workspace has no such project to open
        expect(screen.queryByText('graph:modules.open_module')).toBeNull()
    })

    it('shows a circle and a name that finds no module at the level they are drawn at', async () => {
        await openGraph('?level=projects')

        const problems = screen.getByTestId('module-graph-problems')
        await userEvent.click(within(problems).getByText('graph:modules.problem_cycle Quotes/Helper → Quotes/Main → Quotes/Helper'))
        expect(lastGraph().nodes('.highlighted').map(node => node.id()).sort()).toEqual(['Quotes/Helper', 'Quotes/Main'])
        expect(screen.queryByTestId('module-graph-panel')).toBeNull()

        await userEvent.click(within(problems).getByText('graph:modules.problem_notFound Nowhere'))
        expect(within(screen.getByTestId('module-graph-panel')).getByRole('heading')).toHaveTextContent('Main')
    })

    it('picks what is tapped and lets go of it on a tap beside the graph', async () => {
        await openGraph('?module=Main')

        act(() => {
            lastGraph().getElementById('project:Rates').emit('tap')
        })
        expect(within(screen.getByTestId('module-graph-panel')).getByRole('heading')).toHaveTextContent('Rates')
        act(() => {
            lastGraph().emit('tap')
        })
        expect(screen.queryByTestId('module-graph-panel')).toBeNull()
    })

    it('counts only the compiled modules of a project', async () => {
        await openGraph('?module=Main')

        act(() => {
            lastGraph().getElementById('project:Common').emit('tap')
        })
        expect(screen.getByTestId('module-graph-panel')).toHaveTextContent('graph:modules.modules_count: 1')
    })

    it('draws the graph once more after a change of style, so no box stays blurred', async () => {
        await openGraph('?module=Main')
        const forceRender = vi.spyOn(lastGraph(), 'forceRender')

        lastGraph().emit('style')
        lastGraph().emit('render')
        lastGraph().emit('render')

        expect(forceRender).toHaveBeenCalledOnce()
    })

    it('hides and shows the legend', async () => {
        await openGraph('?module=Main')

        expect(screen.getByTestId('module-graph-legend')).toHaveTextContent('graph:modules.legend_module')
        await userEvent.click(screen.getByRole('button', { name: /graph:legend.show/ }))
        expect(screen.queryByTestId('module-graph-legend')).toBeNull()
    })

    it('says why the graph is not read', async () => {
        vi.mocked(apiCall).mockRejectedValue(new Error('The project is not opened.'))
        openPage()

        expect(await screen.findByText('graph:modules.load_failed')).toBeInTheDocument()
        expect(screen.getByText('The project is not opened.')).toBeInTheDocument()
    })

    it('says that there is nothing to draw', async () => {
        vi.mocked(apiCall).mockResolvedValue({})
        openPage()

        expect(await screen.findByText('graph:modules.empty')).toBeInTheDocument()
    })
})
