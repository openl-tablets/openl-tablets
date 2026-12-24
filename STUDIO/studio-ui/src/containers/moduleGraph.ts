import type { CollectionReturnValue, Core, ElementDefinition, LayoutOptions } from 'cytoscape'
import type { Cytoscape } from './graphEngine'
import { GRAPH_LAYOUT, PART_LAYOUT } from './tableGraph'
import { joinClasses } from '../utils/joinClasses'

/** A dependency as a row of an Environment table writes it. */
export interface ModuleReference {
    text: string
    /** Ids of the modules the name finds; empty when there is a problem. */
    modules: string[]
    problem?: 'notFound' | 'ambiguous'
    file: string
    sheet?: string
    cell?: string
    tableId?: string
}

export interface GraphModule {
    /** The project and the module: `Project/Module`. */
    id: string
    name: string
    path: string
    dependencies: string[]
    dependents: string[]
    references: ModuleReference[]
    notCompiled?: boolean
}

export interface ProjectLink {
    name: string
    autoIncluded?: boolean
    notOpened?: boolean
}

export interface GraphProject {
    name: string
    /** Absent when the workspace has no project to open. */
    projectId?: string
    dependencies: ProjectLink[]
    dependents: string[]
    modules: GraphModule[]
}

/** How the modules a project is compiled with, and their projects, depend on each other. The project itself is first. */
export interface ModuleGraph {
    projects: GraphProject[]
    projectCycles: string[][]
    moduleCycles: string[][]
}

type Sparse<T, K extends keyof T> = Omit<T, K> & Partial<Pick<T, K>>

/** The graph as the server answers it: it leaves an empty list out. */
export type ModuleGraphAnswer = Partial<Omit<ModuleGraph, 'projects'>> & {
    projects?: (Sparse<Omit<GraphProject, 'modules'>, 'dependencies' | 'dependents'> & {
        modules?: (Sparse<Omit<GraphModule, 'references'>, 'dependencies' | 'dependents'> & {
            references?: Sparse<ModuleReference, 'modules'>[]
        })[]
    })[]
}

/** The graph with every list the answer left out. */
export const readModuleGraph = ({ projects = [], projectCycles = [], moduleCycles = [] }: ModuleGraphAnswer): ModuleGraph => ({
    projects: projects.map(project => ({
        dependencies: [],
        dependents: [],
        ...project,
        modules: (project.modules ?? []).map(module => ({
            dependencies: [],
            dependents: [],
            ...module,
            references: (module.references ?? []).map(reference => ({ modules: [], ...reference })),
        })),
    })),
    projectCycles,
    moduleCycles,
})

/** What the graph is drawn of: the projects alone, or each of them opened into its modules. */
export type GraphLevel = 'modules' | 'projects'

/** Id of the node of a project. Prefixed so it can never clash with the id of a module. */
export const projectNodeId = (name: string): string => `project:${name}`

/** A module of the graph with the project it belongs to. */
export interface OwnedModule {
    project: GraphProject
    module: GraphModule
}

export const modulesById = (graph: ModuleGraph): Map<string, OwnedModule> =>
    new Map(graph.projects.flatMap(project => project.modules.map(module => [module.id, { project, module }])))

/** The module a name stands for: a module of the project the graph is of, or `Project/Module` of any project. */
export const findModule = (graph: ModuleGraph, name: string | null): GraphModule | undefined =>
    graph.projects[0]?.modules.find(module => module.name === name)
        ?? graph.projects.flatMap(project => project.modules).find(module => module.id === name)

/** Whether both nodes are in one circle. */
const inOneCycle = (cycles: string[][], one: string, other: string): boolean =>
    cycles.some(cycle => cycle.includes(one) && cycle.includes(other))

const moduleNode = (module: GraphModule, parent: string): ElementDefinition => ({
    data: { id: module.id, label: module.name, parent, weight: module.dependents.length },
    classes: joinClasses(
        module.notCompiled ? 'uncompiled' : 'module',
        module.references.some(reference => reference.problem) && 'problem'
    ),
})

/**
 * The nodes and the edges of the graph.
 *
 * At the level of modules, a project is a frame around its modules. A project none of whose modules are compiled, and
 * one the workspace does not have, is a box at either level. The dependencies between projects are drawn at both.
 */
export const buildModuleElements = (graph: ModuleGraph, level: GraphLevel): ElementDefinition[] => {
    const notOpened = [...new Set(graph.projects.flatMap(project =>
        project.dependencies.filter(link => link.notOpened).map(link => link.name)))]
    const nodes = graph.projects.flatMap((project): ElementDefinition[] => {
        const id = projectNodeId(project.name)
        const framed = level === 'modules' && project.modules.length > 0
        return [
            {
                data: { id, label: project.name, weight: project.dependents.length },
                classes: framed ? 'area' : 'project',
            },
            ...(framed ? project.modules.map(module => moduleNode(module, id)) : []),
        ]
    })
    const links = graph.projects.flatMap(project => project.dependencies.map((link): ElementDefinition => {
        const source = projectNodeId(project.name)
        const target = projectNodeId(link.name)
        return {
            data: { id: `${source}->${target}`, source, target },
            classes: joinClasses('link', link.autoIncluded && 'auto',
                inOneCycle(graph.projectCycles, project.name, link.name) && 'cycle'),
        }
    }))
    const edges = level === 'projects' ? [] : graph.projects.flatMap(project => project.modules.flatMap(module =>
        module.dependencies.map((target): ElementDefinition => ({
            data: { id: `${module.id}->${target}`, source: module.id, target },
            classes: joinClasses(inOneCycle(graph.moduleCycles, module.id, target) && 'cycle'),
        }))))
    return [
        ...nodes,
        ...notOpened.map(name => ({ data: { id: projectNodeId(name), label: name, weight: 0 }, classes: 'project problem' })),
        ...links,
        ...edges,
    ]
}

/** A graph of a few boxes is not blown up to fill the canvas. */
const MAX_FIT_ZOOM = 1.5

/**
 * Projects opened into their modules stand under each other: their frames are wide already, and a row of them would be
 * too long to read at the size that fits the canvas.
 */
const projectLayout = (opened: boolean): LayoutOptions =>
    ({ ...GRAPH_LAYOUT, rankDir: opened ? 'TB' : 'LR', nodeSep: 50, rankSep: 70 }) as unknown as LayoutOptions

const GRID_LAYOUT: LayoutOptions = { name: 'grid', fit: false, condense: true, avoidOverlap: true, avoidOverlapPadding: 14 }

/**
 * Lays the graph out in two steps: the modules inside each project, then the projects, each a box of the size its
 * modules take.
 *
 * Dagre places no edge that ends at a frame, so a single layout would put a project nothing but such an edge leads to
 * anywhere. The modules of a project that do not use each other stand in a grid instead of one long column.
 */
export const layoutModuleGraph = (cy: Core, cytoscape: Cytoscape): void => {
    cy.nodes('.area').forEach(area => {
        const modules = area.children()
        const inner = modules.edgesWith(modules)
        modules.union(inner).layout(inner.empty() ? GRID_LAYOUT : PART_LAYOUT).run()
    })
    const projects = cy.nodes().orphans()
    const boxes = cytoscape({
        headless: true,
        styleEnabled: true,
        elements: [
            ...projects.map(project => {
                const { w, h } = project.boundingBox()
                return { data: { id: project.id(), w, h } }
            }),
            ...cy.edges('.link').map(link => ({ data: { source: link.source().id(), target: link.target().id() } })),
        ],
        style: [{ selector: 'node', style: { width: 'data(w)', height: 'data(h)', shape: 'rectangle' } }],
    })
    boxes.layout(projectLayout(cy.nodes('.area').nonempty())).run()
    projects.forEach(project => {
        const { x1, y1, w, h } = project.boundingBox()
        const place = boxes.getElementById(project.id()).position()
        const moved = project.isParent() ? project.children() : project
        moved.shift({ x: place.x - x1 - w / 2, y: place.y - y1 - h / 2 })
    })
    boxes.destroy()
    cy.fit(undefined, 30)
    if (cy.zoom() > MAX_FIT_ZOOM) {
        cy.zoom(MAX_FIT_ZOOM)
        cy.center()
    }
}

/**
 * Moves the view to the elements, and only when it does not show them all already.
 *
 * The zoom is kept while the elements fit the view, so a single box is not blown up to fill the canvas.
 */
export const bringIntoSight = (cy: Core, elements: CollectionReturnValue): void => {
    // The panel beside the canvas opens with the first pick, and Cytoscape learns of the narrower canvas later
    cy.resize()
    const view = cy.extent()
    const box = elements.boundingBox()
    const inSight = box.x1 >= view.x1 && box.x2 <= view.x2 && box.y1 >= view.y1 && box.y2 <= view.y2
    if (!inSight) {
        const fits = box.w <= view.w && box.h <= view.h
        cy.animate({ ...(fits ? { center: { eles: elements } } : { fit: { eles: elements, padding: 30 } }), duration: 300 })
    }
}

/** What a reader has to look at: a circle, a name that finds no module, or a project that is not open. */
export interface GraphProblem {
    kind: 'cycle' | 'notFound' | 'ambiguous' | 'notOpened'
    /** The level the problem is drawn at. */
    level: GraphLevel
    /** The nodes it is about, the first of them the one to show. */
    nodes: string[]
    /** The names of the nodes of a circle, or the name that finds nothing. */
    names: string[]
    /** Who writes the name that finds nothing. */
    from?: string
}

/** Every problem of the graph: the circles first, then the names that find nothing. */
export const findProblems = (graph: ModuleGraph): GraphProblem[] => [
    ...graph.projectCycles.map((names): GraphProblem =>
        ({ kind: 'cycle', level: 'projects', nodes: names.map(projectNodeId), names })),
    ...graph.moduleCycles.map((ids): GraphProblem => ({ kind: 'cycle', level: 'modules', nodes: ids, names: ids })),
    ...graph.projects.flatMap(project => project.dependencies.filter(link => link.notOpened).map((link): GraphProblem =>
        ({ kind: 'notOpened', level: 'projects', nodes: [projectNodeId(project.name)], names: [link.name], from: project.name }))),
    ...graph.projects.flatMap(project => project.modules).flatMap(module =>
        // A module can write one name in several cells, which is one problem
        [...new Map(module.references.map(({ text, problem }) => [text, problem]))].flatMap(([text, problem]): GraphProblem[] =>
            (problem ? [{ kind: problem, level: 'modules', nodes: [module.id], names: [text], from: module.id }] : []))),
]
