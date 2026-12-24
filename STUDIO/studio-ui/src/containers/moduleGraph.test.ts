import cytoscape, { type ElementDefinition } from 'cytoscape'
import dagre from 'cytoscape-dagre'
import { bringIntoSight, buildModuleElements, findProblems, type GraphLevel, layoutModuleGraph, type ModuleGraph, readModuleGraph } from './moduleGraph'
import { MODULE_GRAPH } from './moduleGraph.fixture'

cytoscape.use(dagre)

const byId = (elements: ElementDefinition[]) => new Map(elements.map(element => [element.data.id, element]))

/** The graph laid out by the real engine, with boxes of the size the page gives them. */
const laidOut = (graph: ModuleGraph, level: GraphLevel) => {
    const cy = cytoscape({
        headless: true,
        styleEnabled: true,
        elements: buildModuleElements(graph, level),
        style: [{ selector: 'node', style: { width: 80, height: 20 } }],
    })
    layoutModuleGraph(cy, cytoscape)
    return cy
}

describe('readModuleGraph', () => {
    it('puts back the lists the answer leaves out', () => {
        const modules = [{ id: 'Quotes/Main', name: 'Main', path: 'Main.xlsx' }]

        expect(readModuleGraph({ projects: [{ name: 'Quotes', modules }, { name: 'Closed' }] })).toEqual({
            projects: [
                { name: 'Quotes', dependencies: [], dependents: [], modules: [{ ...modules[0], dependencies: [], dependents: [], references: [] }] },
                { name: 'Closed', dependencies: [], dependents: [], modules: [] },
            ],
            projectCycles: [],
            moduleCycles: [],
        })
        expect(readModuleGraph({}).projects).toEqual([])
    })
})

describe('buildModuleElements', () => {
    it('frames the modules of each project at the level of modules', () => {
        const elements = byId(buildModuleElements(MODULE_GRAPH, 'modules'))

        expect(elements.get('project:Quotes')?.classes).toBe('area')
        expect(elements.get('Quotes/Main')?.data['parent']).toBe('project:Quotes')
        expect(elements.get('Quotes/Main')?.classes).toBe('module problem')
        expect(elements.get('Common/Consts')?.classes).toBe('uncompiled')
        expect(elements.get('Quotes/Main->Rates/Zone')?.classes).toBe('')
        expect(elements.get('Quotes/Main->Quotes/Helper')?.classes).toBe('cycle')
    })

    it('draws the projects alone at the level of projects, with the links both levels have', () => {
        const elements = byId(buildModuleElements(MODULE_GRAPH, 'projects'))

        expect([...elements.keys()]).toEqual(['project:Quotes', 'project:Rates', 'project:Common', 'project:Lost', 'project:Quotes->project:Rates', 'project:Quotes->project:Common', 'project:Quotes->project:Lost'])
        expect(elements.get('project:Quotes')?.classes).toBe('project')
        expect(elements.get('project:Lost')?.classes).toBe('project problem')
        expect(elements.get('project:Quotes->project:Common')?.classes).toBe('link auto')
    })

    it('marks the links between projects of a circle', () => {
        const elements = byId(buildModuleElements({ ...MODULE_GRAPH, projectCycles: [['Quotes', 'Rates']] }, 'projects'))

        expect(elements.get('project:Quotes->project:Rates')?.classes).toBe('link cycle')
    })
})

describe('layoutModuleGraph', () => {
    it('keeps the projects apart and puts a project under the one that depends on it', () => {
        const cy = laidOut(MODULE_GRAPH, 'modules')
        const boxes = cy.nodes().orphans().map(node => ({ id: node.id(), ...node.boundingBox() }))

        boxes.forEach((one, index) => boxes.slice(index + 1).forEach(other => {
            const apart = one.x2 <= other.x1 || other.x2 <= one.x1 || one.y2 <= other.y1 || other.y2 <= one.y1
            expect(apart, `${one.id} and ${other.id} overlap`).toBe(true)
        }))
        const top = (id: string) => cy.getElementById(id).boundingBox().y1
        // Nothing but the link between the projects leads to Common
        expect(top('project:Common')).toBeGreaterThan(top('project:Quotes'))
        expect(top('project:Lost')).toBeGreaterThan(top('project:Quotes'))
    })

    it('lays the projects alone out', () => {
        const cy = laidOut(MODULE_GRAPH, 'projects')

        expect(new Set(cy.nodes().map(node => `${Math.round(node.position('x'))}:${Math.round(node.position('y'))}`)).size).toBe(4)
    })
})

describe('bringIntoSight', () => {
    it('leaves a view that shows the elements as it is, and moves the one that does not', () => {
        const cy = laidOut(MODULE_GRAPH, 'modules')
        const animate = vi.spyOn(cy, 'animate').mockReturnValue(cy)
        const main = cy.getElementById('Quotes/Main')
        const { x1, y1, x2, y2 } = main.boundingBox()
        const extent = vi.spyOn(cy, 'extent')

        extent.mockReturnValue({ x1: x1 - 1, y1: y1 - 1, x2: x2 + 1, y2: y2 + 1, w: x2 - x1 + 2, h: y2 - y1 + 2 })
        bringIntoSight(cy, main)
        expect(animate).not.toHaveBeenCalled()

        // Out of sight, though the view has room for it: the zoom stays
        extent.mockReturnValue({ x1: x2, y1, x2: x2 + 500, y2: y1 + 500, w: 500, h: 500 })
        bringIntoSight(cy, main)
        expect(animate).toHaveBeenLastCalledWith({ center: { eles: main }, duration: 300 })

        extent.mockReturnValue({ x1: x1 + 1, y1, x2, y2, w: x2 - x1 - 1, h: y2 - y1 })
        bringIntoSight(cy, main)
        expect(animate).toHaveBeenLastCalledWith({ fit: { eles: main, padding: 30 }, duration: 300 })
    })

    it('measures the canvas as it is now, not as it was before the panel opened', () => {
        const cy = laidOut(MODULE_GRAPH, 'modules')
        const resize = vi.spyOn(cy, 'resize')
        const extent = vi.spyOn(cy, 'extent')

        bringIntoSight(cy, cy.getElementById('Quotes/Main'))

        expect(resize.mock.invocationCallOrder[0]).toBeLessThan(extent.mock.invocationCallOrder[0] ?? 0)
    })
})

describe('findProblems', () => {
    it('lists the circles, the projects that are not open and the names that find no module', () => {
        expect(findProblems({ ...MODULE_GRAPH, projectCycles: [['Quotes', 'Rates']] })).toEqual([
            { kind: 'cycle', level: 'projects', nodes: ['project:Quotes', 'project:Rates'], names: ['Quotes', 'Rates'] },
            { kind: 'cycle', level: 'modules', nodes: ['Quotes/Helper', 'Quotes/Main'], names: ['Quotes/Helper', 'Quotes/Main'] },
            { kind: 'notOpened', level: 'projects', nodes: ['project:Quotes'], names: ['Lost'], from: 'Quotes' },
            { kind: 'notFound', level: 'modules', nodes: ['Quotes/Main'], names: ['Nowhere'], from: 'Quotes/Main' },
            { kind: 'ambiguous', level: 'modules', nodes: ['Quotes/Main'], names: ['Same'], from: 'Quotes/Main' },
        ])
    })

    it('tells a name that a module writes in two cells once', () => {
        const twice = MODULE_GRAPH.projects.map(project => ({
            ...project,
            modules: project.modules.map(module => ({ ...module, references: [...module.references, ...module.references] })),
        }))

        expect(findProblems({ ...MODULE_GRAPH, projects: twice })).toEqual(findProblems(MODULE_GRAPH))
    })
})
