import type { Core, ElementDefinition, LayoutOptions, NodeCollection } from 'cytoscape'
import type { DagreLayoutOptions } from 'cytoscape-dagre'
import type { DatatypeField } from 'types/tables'
import type { DateFormats } from 'utils/dateFormat'
import { versionLabel } from 'utils/tableVersion'

// Dagre-specific options (rankDir, nodeSep, rankSep) live in cytoscape-dagre's own DagreLayoutOptions, not in the
// base @types/cytoscape LayoutOptions union; typing the constant with it keeps these fields type-checked.
export const GRAPH_LAYOUT: DagreLayoutOptions = {
    name: 'dagre',
    rankDir: 'LR',
    nodeSep: 18,
    rankSep: 70,
    animate: false,
}

/**
 * A field a datatype declares, as the graph reports it. A field whose type is another datatype of the graph names
 * that datatype's node in {@code ref}; a field of a simple type carries its type only.
 */
interface GraphField extends DatatypeField {
    ref?: string
    collection?: boolean
}

/** One value of a vocabulary. A vocabulary narrows a simple type, so a value is always a JSON scalar. */
type VocabularyValue = string | number | boolean | null

/**
 * The values a vocabulary declares, as the graph reports them. Only a few of them are previewed: a longer vocabulary
 * comes back as its first three and last three values, and says so through {@code truncated}. The whole list is in the
 * table itself.
 */
export interface GraphVocabulary {
    valueType: string
    valueCount: number
    /** absent when the vocabulary lists no values at all: the graph leaves an empty list out */
    valuesPreview?: VocabularyValue[]
    truncated: boolean
}

/**
 * A single table of the dependency graph, as returned by the project/table graph endpoints.
 */
export interface GraphNode {
    id: string
    name: string
    kind?: string
    project?: string
    /** The module the table is written in, which the editor opens it through. */
    module?: string
    dependencies?: string[]
    dependents?: string[]
    // summary meta, shown in the side panel on click
    tableType?: string
    returnType?: string
    signature?: string
    file?: string
    pos?: string
    properties?: Record<string, unknown>
    // values of the dimension properties this version is selected by, by technical name; absent unless versioned
    dimensions?: Record<string, unknown>
    // data model of a datatype node: the datatype it extends and the fields it declares
    extends?: string
    fields?: GraphField[]
    // values of a vocabulary node, absent for a regular datatype
    vocabulary?: GraphVocabulary
}

/**
 * Kind of the technical node that stands for an OpenMethodDispatcher — the generated table that selects one overloaded
 * version at runtime. Matches {@code ProjectTablesGraphService.DISPATCHER_KIND} on the backend.
 */
export const DISPATCHER_KIND = 'Dispatcher'

/** Kind of a datatype table — a datatype or a vocabulary — the only node kind that carries a data model. */
export const DATATYPE_KIND = 'Datatype'

/** How many members — fields or values — an entity box lists before the rest are counted in one line. */
const ENTITY_ROWS = 12

/** How wide a line of an entity box grows before it is cut, in characters of its monospaced font. */
export const ENTITY_LINE_CHARS = 56

/** The size of the monospaced font an entity box is written in, in px. */
export const ENTITY_FONT_SIZE = 10

/** How wide a character of the monospaced fonts of an entity box is, in em: the widest of them, so that none wraps. */
export const MONO_CHAR_WIDTH = 0.62

const ELLIPSIS = '…'

/**
 * What an entity box has room for: how many characters a line holds, at least two, and how many lines its members take
 * under the name and the rule, at least one.
 *
 * A box of its own size holds {@link ENTITY_LINE_CHARS} characters a line and thirteen member lines: up to thirteen
 * members, or {@link ENTITY_ROWS} and a count of the rest.
 */
export interface EntityRoom {
    lineChars: number
    memberLines: number
}

/** The room of an entity box of its own size. */
const DEFAULT_ROOM: EntityRoom = { lineChars: ENTITY_LINE_CHARS, memberLines: ENTITY_ROWS + 1 }

/** Cuts a line that would stretch the entity box past the characters a line holds. */
const clip = (line: string, chars: number): string =>
    line.length > chars ? line.slice(0, chars - 1) + ELLIPSIS : line

/** States how many members the box leaves out, in the place they were left out of. */
const more = (count: number): string => `${ELLIPSIS} +${count} more`

/** A value of a vocabulary as the box prints it; an empty cell of the table prints as nothing. */
export const vocabularyValue = (value: VocabularyValue): string => String(value ?? '')

/**
 * The values of a vocabulary, one a line. A truncated preview marks the values it leaves out between its first and its
 * last values.
 *
 * A box with fewer lines than that lists the first values it has room for, never past the gap of a truncated preview,
 * and counts the rest in its last line.
 */
const vocabularyRows = (vocabulary: GraphVocabulary, room: EntityRoom): string[] => {
    const values = (vocabulary.valuesPreview ?? []).map(vocabularyValue)
    // the preview is the first and the last values of the vocabulary: the rest were dropped between them
    const head = vocabulary.truncated ? Math.ceil(values.length / 2) : values.length
    const rows = vocabulary.truncated
        ? [...values.slice(0, head), more(vocabulary.valueCount - values.length), ...values.slice(head)]
        : values
    if (rows.length <= room.memberLines) {
        return rows
    }
    // only the first values follow one another, so a box short of room lists them alone
    const shown = values.slice(0, Math.min(room.memberLines - 1, head))
    return [...shown, more(vocabulary.valueCount - shown.length)]
}

/** The share of a line of {@link ENTITY_LINE_CHARS} characters the name column keeps however long the types are. */
const NAME_COLUMN_CHARS = 32

/**
 * Fields as the two columns of an ER entity: the name, then the type it holds.
 *
 * The fields that do not fit the lines of the box are counted in the last line. A name is cut only when it does not
 * fit beside the longest type, and keeps a share of a line however long the types are.
 */
const fieldRows = (fields: GraphField[], room: EntityRoom): string[] => {
    const fits = fields.length <= room.memberLines
    const shown = fits ? fields : fields.slice(0, room.memberLines - 1)
    // the names take what the line leaves after the longest type, and never less than their share of a line
    const share = Math.floor(room.lineChars * NAME_COLUMN_CHARS / ENTITY_LINE_CHARS)
    const left = room.lineChars - 2 - Math.max(0, ...shown.map(field => field.type.length))
    const width = Math.min(Math.max(share, left), Math.max(0, ...shown.map(field => field.name.length)))
    const rows = shown.map(field => `${column(field.name, width)}  ${field.type}`)
    return fits ? rows : [...rows, more(fields.length - shown.length)]
}

/** One cell of the name column: padded to the column width, or cut when it is wider than the column. */
const column = (name: string, width: number): string =>
    name.length > width ? name.slice(0, width - 1) + ELLIPSIS : name.padEnd(width)

/**
 * The label of a datatype node, drawn as the entity box of an ER diagram: the name of the type, a rule, and the
 * members below it — the fields of a datatype, the values of a vocabulary. A vocabulary is titled with the type it
 * narrows ({@code Region: String}), which is what sets it apart from a datatype at a glance.
 *
 * A box lists a bounded number of members and cuts an over-long line, so one wide type cannot take over the canvas.
 * Whatever it leaves out is counted in place, and the side panel lists the members in full.
 *
 * A box the reader resized is given its room: its lines hold as many characters, and its members as many lines, as fit
 * in it.
 */
export const entityLabel = (node: GraphNode, room: EntityRoom = DEFAULT_ROOM): string => {
    const vocabulary = node.vocabulary
    const lines = [clip(vocabulary ? `${node.name}: ${vocabulary.valueType}` : node.name, room.lineChars)]
    const members = (vocabulary ? vocabularyRows(vocabulary, room) : fieldRows(node.fields ?? [], room))
        .map(line => clip(line, room.lineChars))
    if (members.length > 0) {
        const width = Math.max(...[...lines, ...members].map(line => line.length))
        lines.push('─'.repeat(width), ...members)
    }
    return lines.join('\n')
}

/** Id of the box that frames the data model of one project. Prefixed so it can never clash with a table id. */
export const areaId = (project: string): string => `area:${project}`

/** Space left between two bands of the canvas, so a reader never has to tell them apart by their contents. */
const BAND_GAP = 90

/**
 * Lays the graph out one band at a time and stacks the bands, so the call graph and the data model never overlap:
 * the callable tables come first, then the data model of each project, framed as a subject area.
 *
 * Each band is laid out on its own — the two layers are unrelated, and a shared layout would interleave them.
 */
export const layoutBands = (cy: Core): void => {
    const entities = cy.nodes('.entity')
    const bands = [cy.nodes().not(entities).not('.area'), ...areaBands(entities)].filter(band => band.nonempty())
    bands.forEach(band => band.union(band.edgesWith(band)).layout(PART_LAYOUT).run())

    let top = 0
    bands.forEach(band => {
        const box = band.boundingBox()
        band.shift({ x: -box.x1, y: top - box.y1 })
        top += box.h + BAND_GAP
    })
    cy.fit(undefined, 30)
}

/** The entities of one project make one band, so a subject area is never split across the canvas. */
const areaBands = (entities: NodeCollection): NodeCollection[] =>
    [...new Set(entities.map(entity => entity.data('parent') as string | undefined))]
        .map(area => (area ? entities.filter(entity => entity.data('parent') === area) : entities.filter(entity => !entity.data('parent'))))

/** Lays out a part of a graph. The parts are placed by hand once they are all laid out, so none is fitted to the canvas. */
export const PART_LAYOUT = { ...GRAPH_LAYOUT, fit: false } as unknown as LayoutOptions

interface GraphModel {
    elements: ElementDefinition[]
    byId: Map<string, GraphNode>
    /** id -> ids of tables it depends on (forward edges, filtered to the node set) */
    dependencies: Map<string, string[]>
    /** id -> ids of tables it calls: the dependencies without the data model, for the cycle hunt */
    callDependencies: Map<string, string[]>
    /** id -> ids of tables that depend on it (reverse edges, computed) */
    dependents: Map<string, string[]>
    /** distinct table kinds present, sorted */
    kinds: string[]
    stats: { nodes: number, edges: number, cyclic: number, isolated: number }
}

/**
 * Finds the edges between distinct tables that take part in a cycle, using Tarjan's strongly connected components: an
 * edge is cyclic when its endpoints share an SCC of size &gt; 1. Self-loops (recursion) are handled by the caller.
 */
const findCycleEdges = (ids: string[], dependencies: Map<string, string[]>): Set<string> => {
    let index = 0
    const idx = new Map<string, number>()
    const low = new Map<string, number>()
    const onStack = new Set<string>()
    const stack: string[] = []
    const component = new Map<string, number>()
    let componentId = 0

    const connect = (v: string): void => {
        idx.set(v, index)
        low.set(v, index)
        index += 1
        stack.push(v)
        onStack.add(v)
        for (const w of dependencies.get(v) ?? []) {
            if (!idx.has(w)) {
                connect(w)
                low.set(v, Math.min(low.get(v) ?? 0, low.get(w) ?? 0))
            } else if (onStack.has(w)) {
                low.set(v, Math.min(low.get(v) ?? 0, idx.get(w) ?? 0))
            }
        }
        if (low.get(v) === idx.get(v)) {
            let w = ''
            do {
                w = stack.pop() ?? ''
                onStack.delete(w)
                component.set(w, componentId)
            } while (w !== v)
            componentId += 1
        }
    }

    ids.forEach(v => {
        if (!idx.has(v)) {
            connect(v)
        }
    })

    const componentSize = new Map<number, number>()
    component.forEach(c => componentSize.set(c, (componentSize.get(c) ?? 0) + 1))

    const cycleEdges = new Set<string>()
    dependencies.forEach((targets, source) => targets.forEach(target => {
        const sameComponent = component.get(source) === component.get(target)
        if (sameComponent && (componentSize.get(component.get(source) ?? -1) ?? 0) > 1) {
            cycleEdges.add(`${source}->${target}`)
        }
    }))
    return cycleEdges
}

/**
 * How a data model edge is drawn: {@code extends} is a generalization, {@code field} a relationship whose cardinality
 * is read at the end it points at — {@code many} for a field holding a collection, {@code one} otherwise. Returns
 * undefined for a plain call between tables, which is not part of the data model.
 *
 * The graph draws one edge per pair of datatypes, so a datatype declaring several fields of the same type gets one
 * relationship covering them all — many as soon as one of them is a collection. Inheritance outranks a field of the
 * parent's own type. The side panel lists every field separately, whatever the canvas merges.
 */
const dataModelEdge = (source: GraphNode | undefined, target: string): string[] | undefined => {
    if (!source) {
        return undefined
    }
    if (source.extends === target) {
        return ['extends']
    }
    const fields = (source.fields ?? []).filter(entry => entry.ref === target)
    if (fields.length === 0) {
        return undefined
    }
    return ['field', fields.some(field => field.collection) ? 'many' : 'one']
}

/**
 * Builds the Cytoscape elements and the lookup maps for a list of graph nodes. Reverse adjacency (dependents) is
 * computed so the UI can show "used by" even when the project graph only carries forward dependencies.
 */
export const buildGraphModel = (nodes: GraphNode[], patterns?: DateFormats): GraphModel => {
    const byId = new Map(nodes.map(node => [node.id, node]))
    const ids = [...byId.keys()]
    const idSet = new Set(ids)
    const dependencies = new Map<string, string[]>(ids.map(id => [id, []]))
    const dependents = new Map<string, string[]>(ids.map(id => [id, []]))
    const selfLoops = new Set<string>()

    const link = (from: string, to: string): void => {
        if (!idSet.has(from) || !idSet.has(to)) {
            return
        }
        if (from === to) {
            // a table that calls itself (recursion): drawn as a self-loop, kept out of the dependency counts
            selfLoops.add(from)
            return
        }
        if (!dependencies.get(from)!.includes(to)) {
            dependencies.get(from)!.push(to)
        }
        if (!dependents.get(to)!.includes(from)) {
            dependents.get(to)!.push(from)
        }
    }

    nodes.forEach(node => {
        (node.dependencies ?? []).forEach(target => link(node.id, target))
        // table-explore responses also carry dependents (who uses this node) — reverse them into the same maps
        ;(node.dependents ?? []).forEach(source => link(source, node.id))
    })

    // Cycles are a call-graph problem. Two datatypes referring to each other by a field is ordinary modelling, and a
    // datatype cannot inherit in a circle at all, so the data model is left out of the cycle hunt entirely.
    const callDependencies = new Map<string, string[]>(
        [...dependencies].map(([source, targets]) => [source, targets.filter(target => !dataModelEdge(byId.get(source), target))])
    )
    const cycleEdges = findCycleEdges(ids, callDependencies)
    const elements: ElementDefinition[] = []
    const areas = new Map<string, string>()
    let isolated = 0

    nodes.forEach(node => {
        const used = dependents.get(node.id)!.length
        const uses = dependencies.get(node.id)!.length
        // A datatype built from no other datatype is a flat datatype, not a table nobody uses: the graph carries no
        // rule-to-datatype links, so it cannot tell an unused datatype from a used one. Never mark one as isolated.
        const orphan = used === 0 && uses === 0 && !selfLoops.has(node.id) && node.kind !== DATATYPE_KIND
        if (orphan) {
            isolated += 1
        }
        // a datatype is drawn as the entity box of an ER diagram, so its label carries the members it declares
        const entity = node.kind === DATATYPE_KIND
        // the data model of one project is framed as a subject area, the way an ER diagram groups its entities
        const area = entity && node.project ? areaId(node.project) : undefined
        if (area && !areas.has(area)) {
            areas.set(area, node.project!)
        }
        const element: ElementDefinition = {
            data: {
                id: node.id,
                label: entity ? entityLabel(node) : versionLabel(node.name, node.dimensions, patterns),
                kind: node.kind ?? '',
                weight: used,
                ...(area ? { parent: area } : {}),
            },
        }
        const classes: string[] = []
        if (entity) {
            classes.push('entity')
        }
        if (orphan) {
            classes.push('isolated')
        }
        if (node.kind === DISPATCHER_KIND) {
            classes.push('dispatcher')
        }
        if (classes.length > 0) {
            element.classes = classes.join(' ')
        }
        elements.push(element)
    })

    let edges = 0
    dependencies.forEach((targets, source) => targets.forEach(target => {
        edges += 1
        const id = `${source}->${target}`
        const element: ElementDefinition = { data: { id, source, target } }
        const dataModel = dataModelEdge(byId.get(source), target)
        const cyclic = cycleEdges.has(id)
        if (dataModel || cyclic) {
            element.classes = [...(dataModel ?? []), ...(cyclic ? ['cycle'] : [])].join(' ')
        }
        elements.push(element)
    }))

    // A table calling itself is recursion — a red self-loop, kept out of the counters. A datatype with a field of its
    // own type is an ordinary self-relationship instead, and keeps the data model's notation.
    selfLoops.forEach(id => {
        const dataModel = dataModelEdge(byId.get(id), id)
        elements.push({
            data: { id: `${id}->${id}`, source: id, target: id },
            classes: (dataModel ?? ['cycle']).join(' '),
        })
    })

    // the subject areas come last: cytoscape sizes a parent around the children that name it
    areas.forEach((project, id) => elements.push({ data: { id, label: project }, classes: 'area' }))

    const cyclicNodes = new Set<string>()
    cycleEdges.forEach(edge => edge.split('->').forEach(id => cyclicNodes.add(id)))

    const kinds = [...new Set(nodes.map(node => node.kind).filter((kind): kind is string => Boolean(kind)))]
        .sort((a, b) => a.localeCompare(b))

    return {
        elements,
        byId,
        dependencies,
        callDependencies,
        dependents,
        kinds,
        stats: { nodes: nodes.length, edges, cyclic: cyclicNodes.size, isolated },
    }
}

/** What a "show only" exploration follows from a table: what it uses, what uses it, or both. */
export interface Exploration {
    id: string
    direction: 'DEPENDENCIES' | 'DEPENDENTS' | 'BOTH'
    /** The one version a dispatcher is followed through; the others of its versions are left out. */
    via?: string
}

/**
 * The tables an exploration reaches from the table it starts at, that table included.
 *
 * <p>From a dispatcher explored through one of its versions only that version is followed, and it is then followed in
 * full.
 */
export const exploredFrom = (explore: Exploration, model: Pick<GraphModel, 'dependencies' | 'dependents'>): Set<string> => {
    const seen = new Set([explore.id])
    const queue = [explore.id]
    // Iterate with for-of (it keeps yielding items pushed during the walk) instead of Array.shift() (O(n)).
    for (const current of queue) {
        let next: string[] = []
        if (explore.direction !== 'DEPENDENTS') {
            next.push(...(model.dependencies.get(current) ?? []))
        }
        if (explore.direction !== 'DEPENDENCIES') {
            next.push(...(model.dependents.get(current) ?? []))
        }
        if (explore.via && current === explore.id) {
            next = next.filter(id => id === explore.via)
        }
        next.filter(id => !seen.has(id)).forEach(id => {
            seen.add(id)
            queue.push(id)
        })
    }
    return seen
}

/**
 * Resolves a table's neighbours in a relation map (uses or used-by) to the visible tables only, bridging across the
 * tables that were filtered out by kind ({@code passThrough}). Tables hidden for any other reason — e.g. excluded by a
 * "show only" exploration — act as a hard boundary and are not crossed, so a dispatcher never inherits an edge that
 * actually belongs to one of its hidden sibling versions. When nothing is bridged it returns the direct visible
 * neighbours.
 */
export const visibleNeighbours = (
    id: string,
    relations: Map<string, string[]>,
    visible: Set<string>,
    passThrough: Set<string>
): string[] => {
    const result = new Set<string>()
    const walked = new Set<string>()
    const queue = [id]
    // Iterate with for-of (it keeps yielding items pushed during the walk) instead of Array.shift(), which is O(n).
    for (const current of queue) {
        if (!walked.has(current)) {
            walked.add(current)
            ;(relations.get(current) ?? []).forEach(next => {
                if (visible.has(next)) {
                    result.add(next)
                } else if (passThrough.has(next)) {
                    queue.push(next)
                }
            })
        }
    }
    result.delete(id)
    return [...result]
}

/**
 * Builds bridge edges that reconnect visible tables across the kind-filtered ones ({@code passThrough}). When a kind is
 * hidden (e.g. a dispatcher), its incoming and outgoing links would otherwise be cut; bridging restores the transitive
 * connection (caller &#8594; version). Only those tables are bridged — tables excluded by an exploration are a hard
 * boundary — and direct links between visible tables are left untouched.
 */
export const bridgeHiddenNodes = (
    visible: Set<string>,
    passThrough: Set<string>,
    dependencies: Map<string, string[]>
): ElementDefinition[] => {
    const bridges: ElementDefinition[] = []
    const added = new Set<string>()
    visible.forEach(source => {
        const direct = new Set((dependencies.get(source) ?? []).filter(dep => visible.has(dep)))
        visibleNeighbours(source, dependencies, visible, passThrough).forEach(target => {
            const key = `${source}->${target}`
            if (!direct.has(target) && !added.has(key)) {
                added.add(key)
                bridges.push({ data: { id: `bridge:${key}`, source, target }, classes: 'bridge' })
            }
        })
    })
    return bridges
}

/** A simple call cycle: tables that, following their dependencies, lead back to the first one (e.g. A &#8594; B &#8594; C &#8594; A). */
export interface GraphCycle {
    /** stable key for the cycle */
    id: string
    /** the tables on the cycle, in call order; the last one calls back into the first */
    nodes: string[]
}

/**
 * Finds simple call cycles in the dependency graph. Direct self-recursion (a table calling itself) is excluded — it is
 * drawn as a self-loop instead. Each cycle is reported once, rooted at its smallest member, so rotations are not
 * duplicated. The search is bounded by {@code limit} cycles and a step budget so a densely connected graph cannot hang
 * the UI.
 */
export const findCycles = (dependencies: Map<string, string[]>, minNodes = 2, limit = 100): GraphCycle[] => {
    const cycles: GraphCycle[] = []
    let steps = 0
    const stepLimit = 200_000

    const explore = (start: string, current: string, path: string[], onPath: Set<string>): void => {
        if (cycles.length >= limit || steps >= stepLimit) {
            return
        }
        steps += 1
        ;(dependencies.get(current) ?? []).forEach(next => {
            if (next === start && path.length >= minNodes && cycles.length < limit) {
                cycles.push({ id: path.join('>'), nodes: [...path] })
            } else if (next > start && !onPath.has(next)) {
                onPath.add(next)
                path.push(next)
                explore(start, next, path, onPath)
                path.pop()
                onPath.delete(next)
            }
        })
    }

    ;[...dependencies.keys()].sort((a, b) => a.localeCompare(b)).forEach(start => explore(start, start, [start], new Set([start])))
    return cycles
}
