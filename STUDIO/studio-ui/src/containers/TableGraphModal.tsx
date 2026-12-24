import React, { useCallback, useEffect, useEffectEvent, useMemo, useRef, useState } from 'react'
import { Button, Divider, Empty, Flex, Modal, Segmented, Select, Space, Spin, Tag, Tooltip, Typography, theme } from 'antd'
import {
    AimOutlined,
    BgColorsOutlined,
    CloseOutlined,
    ColumnWidthOutlined,
    ExportOutlined,
    PartitionOutlined,
    RetweetOutlined,
    RollbackOutlined,
    ZoomInOutlined,
    ZoomOutOutlined,
} from '@ant-design/icons'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import type { Core, Position } from 'cytoscape'
import { useGlobalEvents } from '../hooks'
import { apiCall, type ApiCallOptions } from '../services'
import { moduleRoute } from '../services/projectId'
import { getProjectProperties } from '../services/projects'
import { dimensionValue, versionLabel } from '../utils/tableVersion'
import { useDateFormats } from '../utils/dateFormat'
import { onActivate } from '../utils/keyboardActivate'
import {
    bridgeHiddenNodes,
    buildGraphModel,
    DATATYPE_KIND,
    DISPATCHER_KIND,
    type Exploration,
    exploredFrom,
    findCycles,
    type GraphCycle,
    type GraphNode,
    type GraphVocabulary,
    layoutBands,
    visibleNeighbours,
    vocabularyValue,
} from './tableGraph'
import { graphPalette, kindColor } from './tableGraphTheme'
import { type NodeSize, sizeNode, unsizeNode } from './tableGraphResize'
import { buildStyle, ERD_ZERO_OR_MANY, ERD_ZERO_OR_ONE, MONO } from './tableGraphStyle'
import { TableGraphResizeHandles } from './TableGraphResizeHandles'

/**
 * Cytoscape with its dagre layout. The two are loaded with the graph, from the server only the first time, so the entry
 * chunk of the application carries neither.
 */
const loadCytoscape = async () => {
    const [{ default: cytoscape }, { default: dagre }] = await Promise.all([import('cytoscape'), import('cytoscape-dagre')])
    cytoscape.use(dagre)
    return cytoscape
}

type Cytoscape = Awaited<ReturnType<typeof loadCytoscape>>

/**
 * Draws the graph once more after every change of style, so no box stays blurred.
 *
 * Cytoscape may draw a restyled box from a smaller picture it kept. Since 3.34.5 it loses the redraw with the sharp
 * one. Remove this once Cytoscape makes that redraw itself.
 */
const redrawAfterRestyle = (cy: Core) => {
    let restyled = false
    cy.on('style', () => {
        restyled = true
    })
    cy.on('render', () => {
        if (restyled) {
            restyled = false
            cy.forceRender()
        }
    })
}

const GRAPH_API_OPTIONS: ApiCallOptions = { throwError: true, suppressErrorPages: true }

// Upper bound on enumerated cycles, so a densely connected project cannot flood the UI.
const CYCLE_SEARCH_LIMIT = 100

/** What makes a chip or a text a button: it is pressed by a click, and from the keyboard by Enter or Space. */
const pressable = (action: () => void) => ({ role: 'button', tabIndex: 0, onClick: action, onKeyDown: onActivate(action) })

// A cycle longer than this many tables is shown truncated (…) in its chip; the full chain stays in the chip tooltip.
const CYCLE_LABEL_HEAD = 3

// The full call chain, closed back to the first table: A → B → C → A.
const cycleTooltip = (names: string[]): string => [...names, names[0] ?? ''].join(' → ')

const cycleLabel = (names: string[]): string => {
    if (names.length <= CYCLE_LABEL_HEAD) {
        return cycleTooltip(names)
    }
    return `${names.slice(0, CYCLE_LABEL_HEAD).join(' → ')} → … (${names.length})`
}

// Distinguishes tables that share a display name in the candidates bar — their location, else signature/kind.
const candidateLabel = (node: GraphNode): string => {
    const location = [node.file, node.pos].filter(Boolean).join(' · ')
    return location || node.signature || node.kind || node.id
}

/** The name a reader tells a node by: a version adds the dimensions that tell it from the others. */
const labelOf = (node: GraphNode | undefined): string | undefined =>
    node && versionLabel(node.name, node.dimensions)

const candidateTooltip = (node: GraphNode): string => [node.kind, node.project, candidateLabel(node)].filter(Boolean).join(' · ')

// The editor endpoint resolves tables in the active project only, so a table from a dependency project (a different
// project name) cannot be opened. Dispatcher nodes are synthetic and have no editor table at all.
const canOpenTable = (node: GraphNode | undefined, projectName?: string): boolean =>
    !!node && node.kind !== DISPATCHER_KIND && (!projectName || !node.project || node.project === projectName)

// the legend swatch is a narrow slot, and a two-glyph symbol must stay on one line in it
const ERD_MARKER = { fontFamily: MONO, fontSize: 12, whiteSpace: 'nowrap' as const }

// A faint blueprint dot-grid behind the graph, so nodes read as placed on a board rather than floating in a void.
const dotGrid = (colour: string): string => `radial-gradient(circle, ${colour} 1.1px, transparent 1.2px)`

/**
 * Detail passed by the editor via the {@code openTableGraphModal} event.
 */
interface TableGraphModalDetail {
    projectId: string
    /** Name of the opened project. Tables from other (dependency) projects in the graph cannot be opened in the editor. */
    projectName?: string
    /** Opened module name. Set from the module view to scope the graph to that module; absent at the project level. */
    module?: string
}

/** The editor keeps the open table in the URL fragment as `…table?id=<tableId>`; read it so the graph can preselect it. */
const tableIdFromHash = (): string | undefined => /[?&]id=([^&]+)/.exec(globalThis.location.hash)?.[1]

/**
 * The address of a table in the editor: its module and itself.
 *
 * <p>A node that names no module cannot be opened — there is no screen to read the table through.
 */
const tableAddress = (projectId: string, node?: GraphNode): string | null =>
    node?.module ? moduleRoute(projectId, node.module, node.id) : null

/**
 * TableGraphModal renders an interactive dependency graph of the current project's tables with Cytoscape: nodes are
 * coloured by table kind, sized by how widely they are used, cycles are highlighted, and a side panel lets the user
 * focus, explore and open tables.
 *
 * @example globalThis.dispatchEvent(new CustomEvent('openTableGraphModal', {detail: {projectId}}))
 */
export const TableGraphModal: React.FC = () => {
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const palette = useMemo(() => graphPalette(token), [token])
    const navigate = useNavigate()
    const { detail, close: handleClose } = useGlobalEvents<TableGraphModalDetail>('openTableGraphModal')

    const [visible, setVisible] = useState(false)
    const [loading, setLoading] = useState(false)
    const [error, setError] = useState(false)
    const [nodes, setNodes] = useState<GraphNode[]>([])
    const [cytoscape, setCytoscape] = useState<Cytoscape>()
    const [hiddenKinds, setHiddenKinds] = useState<Set<string>>(new Set())
    const [explore, setExplore] = useState<Exploration>()
    const [selectedId, setSelectedId] = useState<string>()
    const [searchName, setSearchName] = useState<string>()
    const [cycles, setCycles] = useState<GraphCycle[] | null>(null)
    const [activeCycle, setActiveCycle] = useState<GraphCycle>()
    const [legendOpen, setLegendOpen] = useState(true)
    // Which slice of tables the graph covers. Defaults to the opened module; the user can switch to the whole project.
    const [scope, setScope] = useState<'module' | 'project'>('project')
    // The names a business user reads the table properties by, keyed by their technical names.
    const [propertyNames, setPropertyNames] = useState<Map<string, string>>(new Map())
    // The graph as drawn, for the handles that resize its boxes.
    const [graph, setGraph] = useState<Core>()
    // The sizes the reader resized boxes to, by table id. They last while the dialog is open, a new scope and a new
    // appearance included, and are gone the next time it opens.
    const [sizes, setSizes] = useState<ReadonlyMap<string, NodeSize>>(new Map())
    // Where each resized box stood before its first resize on the graph as drawn, so Reset Size puts it back there.
    const homesRef = useRef(new Map<string, Position>())

    const containerRef = useRef<HTMLDivElement>(null)
    const cyRef = useRef<Core | null>(null)
    // The table open in the editor when the graph was launched, to preselect it once the graph is laid out.
    const pendingSelectRef = useRef<string | undefined>(undefined)
    // The opened project's name, read inside the cytoscape tap handler to skip opening foreign-project tables.
    const projectNameRef = useRef<string | undefined>(undefined)
    // Project id and module name kept for the scope-switch reload that fires after the initial load.
    const projectIdRef = useRef<string | undefined>(undefined)
    const moduleRef = useRef<string | undefined>(undefined)
    // Guards against a stale response overwriting a newer one when the scope is switched mid-request.
    const loadSeqRef = useRef(0)

    // Loads the graph for the given scope, fully resetting the view. The opened module is requested when scoped to it
    // (and known); the whole project otherwise.
    const loadGraph = useCallback((next: 'module' | 'project') => {
        const seq = (loadSeqRef.current += 1)
        setScope(next)
        setLoading(true)
        setError(false)
        setNodes([])
        setSelectedId(undefined)
        setSearchName(undefined)
        setExplore(undefined)
        setHiddenKinds(new Set())
        setCycles(null)
        setActiveCycle(undefined)
        const slice = next === 'module' && moduleRef.current ? `?module=${encodeURIComponent(moduleRef.current)}` : ''
        Promise.all([
            apiCall(`/projects/${projectIdRef.current}/tables/graph${slice}`, { method: 'GET' }, GRAPH_API_OPTIONS),
            loadCytoscape(),
        ])
            .then(([data, engine]: [GraphNode[], Cytoscape]) => {
                if (seq === loadSeqRef.current) {
                    setCytoscape(() => engine)
                    setNodes(Array.isArray(data) ? data : [])
                }
            })
            .catch(() => {
                if (seq === loadSeqRef.current) {
                    setNodes([])
                    setError(true)
                }
            })
            .finally(() => {
                if (seq === loadSeqRef.current) {
                    setLoading(false)
                }
            })
    }, [])

    useEffect(() => {
        const hasDetails = !!detail?.projectId
        setVisible(hasDetails)
        if (!hasDetails) {
            return undefined
        }
        projectIdRef.current = detail.projectId
        moduleRef.current = detail.module
        projectNameRef.current = detail.projectName
        // Preselect the table the user is editing; default to the opened module's slice when one is known.
        pendingSelectRef.current = tableIdFromHash()
        setSizes(new Map())
        loadGraph(detail.module ? 'module' : 'project')
        // Without the names, a dimension is shown by its technical name. The names of a project opened before, which
        // answer after it was left, are not those of the project shown.
        let current = true
        void getProjectProperties(detail.projectId)
            .then(properties => properties.map(({ name, displayName }): [string, string] => [name, displayName]))
            .catch((): [string, string][] => [])
            .then(names => {
                if (current) {
                    setPropertyNames(new Map(names))
                }
            })
        return () => {
            current = false
        }
    }, [detail, loadGraph])

    // A version is labelled by the dates it is told by, in the formats of the reader.
    const dateFormats = useDateFormats()
    const model = useMemo(() => buildGraphModel(nodes, dateFormats), [nodes, dateFormats])
    // Index tables by display name once; several tables can share a name, and the candidates bar lets the user pick.
    const byName = useMemo(() => {
        const index = new Map<string, GraphNode[]>()
        nodes.forEach(node => {
            const label = versionLabel(node.name, node.dimensions, dateFormats)
            const named = index.get(label)
            if (named) {
                named.push(node)
            } else {
                index.set(label, [node])
            }
        })
        return index
    }, [nodes, dateFormats])
    const nodeOptions = useMemo(() => [...byName.keys()].sort((a, b) => a.localeCompare(b)).map(name => ({ label: name, value: name })), [byName])
    const nameMatches = useMemo(() => (searchName ? byName.get(searchName) ?? [] : []), [byName, searchName])
    // Tables per kind, for the legend's counts (a kind with 0 tables is simply absent).
    const kindCounts = useMemo(() => {
        const counts = new Map<string, number>()
        nodes.forEach(node => counts.set(node.kind ?? '', (counts.get(node.kind ?? '') ?? 0) + 1))
        return counts
    }, [nodes])
    const maxWeight = useMemo(() => Math.max(1, ...[...model.dependents.values()].map(list => list.length)), [model])

    // Nodes that are currently shown, taking the kind filter and the "show only" exploration into account.
    const visibleIds = useMemo(() => {
        const scope = explore ? exploredFrom(explore, model) : new Set(model.byId.keys())
        return new Set([...scope].filter(id => !hiddenKinds.has(model.byId.get(id)?.kind ?? '')))
    }, [model, hiddenKinds, explore])

    // Tables removed by the kind filter — the only ones bridging may cross (an exploration boundary stays hard, so a
    // dispatcher never inherits a phantom edge to a node that one of its explore-hidden sibling versions points at).
    const kindHidden = useMemo(
        () => new Set([...model.byId.keys()].filter(id => hiddenKinds.has(model.byId.get(id)?.kind ?? ''))),
        [model, hiddenKinds]
    )

    /** Leaves the graph for the table itself, in the module the editor reads it through. */
    const openTable = useCallback((node?: GraphNode) => {
        const address = tableAddress(projectIdRef.current ?? '', node)
        if (address !== null) {
            handleClose()
            void navigate(address)
        }
    }, [handleClose, navigate])

    // The graph itself is built once and its taps are wired there, so the way out is read when a tap happens.
    const onOpenTable = useEffectEvent(openTable)

    // A graph built anew gives the boxes the reader resized their sizes again before it is laid out around them.
    const applySizes = useEffectEvent((cy: Core) => {
        sizes.forEach((size, id) => {
            const node = model.byId.get(id)
            if (node) {
                sizeNode(cy.getElementById(id), node, size)
            }
        })
    })

    // Create the Cytoscape instance whenever the graph changes; wire selection and open-on-double-tap.
    useEffect(() => {
        if (!visible || loading || !cytoscape || !containerRef.current || model.elements.length === 0) {
            return
        }
        const cy = cytoscape({ container: containerRef.current, elements: model.elements, style: buildStyle(maxWeight, token) })
        cyRef.current = cy
        redrawAfterRestyle(cy)
        // the graph is laid out anew, around the boxes at their sizes: that is where they stand now
        homesRef.current.clear()
        applySizes(cy)
        layoutBands(cy)
        setGraph(cy)

        // Preselect the table that was open in the editor (focuses and centres it via the selection effect).
        if (pendingSelectRef.current && model.byId.has(pendingSelectRef.current)) {
            setSelectedId(pendingSelectRef.current)
        }
        pendingSelectRef.current = undefined

        let lastTap = { id: '', time: 0 }
        cy.on('tap', 'node', event => {
            const id = event.target.id()
            // a subject area is a frame, not a table: tapping it selects nothing
            if (!model.byId.has(id)) {
                return
            }
            const now = Date.now()
            setSelectedId(id)
            setSearchName(undefined)
            setActiveCycle(undefined)
            // Double-tap opens the table, but only when it lives in the active project — foreign tables cannot be opened.
            if (id === lastTap.id && now - lastTap.time < 350) {
                if (canOpenTable(model.byId.get(id), projectNameRef.current)) {
                    onOpenTable(model.byId.get(id))
                }
                lastTap = { id: '', time: 0 }
            } else {
                lastTap = { id, time: now }
            }
        })
        cy.on('tap', event => {
            if (event.target === cy) {
                setSelectedId(undefined)
                setSearchName(undefined)
                setActiveCycle(undefined)
            }
        })
        return () => {
            cy.destroy()
            cyRef.current = null
            setGraph(undefined)
        }
    }, [visible, loading, cytoscape, model, maxWeight, token])

    // Apply the kind filter / exploration scope.
    useEffect(() => {
        const cy = cyRef.current
        if (!cy) {
            return
        }
        cy.batch(() => {
            cy.nodes().not('.area').forEach(node => {
                node.toggleClass('hidden', !visibleIds.has(node.id()))
            })
            // a subject area stands as long as it frames something
            cy.nodes('.area').forEach(area => {
                area.toggleClass('hidden', area.children().not('.hidden').empty())
            })
            // reconnect tables across the ones just hidden, so filtering a kind rebuilds links instead of cutting them
            cy.remove('edge.bridge')
            cy.add(bridgeHiddenNodes(visibleIds, kindHidden, model.dependencies))
        })
        // token is a dependency because a new theme builds a new Cytoscape instance, which starts with nothing
        // hidden and no bridges — the filter has to be laid over it again.
    }, [visibleIds, kindHidden, model, token])

    // Focus the selected table or the picked cycle: highlight it, fade the rest, and bring it into view.
    useEffect(() => {
        const cy = cyRef.current
        if (!cy) {
            return
        }
        cy.elements().removeClass('faded highlighted')
        if (activeCycle) {
            const ids = activeCycle.nodes
            const cycleEdges = ids.map((id, index) => `${id}->${ids[(index + 1) % ids.length] ?? ''}`)
            cy.batch(() => {
                cy.elements().not('.hidden').not('.area').addClass('faded')
                ids.forEach(id => cy.getElementById(id).removeClass('faded').addClass('highlighted'))
                cycleEdges.forEach(edgeId => cy.getElementById(edgeId).removeClass('faded'))
            })
            cy.animate({ center: { eles: cy.getElementById(ids[0] ?? '') }, zoom: Math.max(cy.zoom(), 1) }, { duration: 300 })
            return
        }
        if (!selectedId) {
            return
        }
        const node = cy.getElementById(selectedId)
        if (node.empty() || node.hasClass('hidden')) {
            return
        }
        const neighbourhood = node.closedNeighborhood()
        cy.elements().not(neighbourhood).not('.hidden').not('.area').addClass('faded')
        node.addClass('highlighted')
        cy.animate({ center: { eles: node }, zoom: Math.max(cy.zoom(), 1) }, { duration: 300 })
        // visibleIds is a dependency because a kind filter / exploration change re-hides nodes, and the fade set must be
        // recomputed against the new '.hidden' nodes — otherwise the previous highlight/fade is left stale. token is
        // one because a new theme builds a new instance, on which nothing is highlighted, faded or centred yet.
    }, [selectedId, activeCycle, visibleIds, token])

    // The bottom bars (cycles / name candidates) take vertical space from the graph; keep the canvas matched.
    useEffect(() => {
        cyRef.current?.resize()
    }, [cycles, nameMatches])

    const toggleKind = useCallback((kind: string) => {
        setHiddenKinds(prev => {
            const next = new Set(prev)
            if (next.has(kind)) {
                next.delete(kind)
            } else {
                next.add(kind)
            }
            return next
        })
    }, [])

    const keepSize = useCallback((id: string, size: NodeSize, from: Position) => {
        if (!homesRef.current.has(id)) {
            homesRef.current.set(id, from)
        }
        setSizes(previous => new Map(previous).set(id, size))
    }, [])

    /** Gives a box the reader resized its own size back, in the place it stood before it was resized. */
    const resetSize = (node: GraphNode) => {
        const element = cyRef.current?.getElementById(node.id)
        const home = homesRef.current.get(node.id)
        if (element?.nonempty()) {
            unsizeNode(element, node)
            if (home) {
                element.position(home)
            }
        }
        homesRef.current.delete(node.id)
        setSizes(previous => new Map([...previous].filter(([id]) => id !== node.id)))
    }

    const zoomBy = useCallback((factor: number) => {
        const cy = cyRef.current
        if (cy) {
            cy.zoom({ level: cy.zoom() * factor, renderedPosition: { x: cy.width() / 2, y: cy.height() / 2 } })
        }
    }, [])

    const selected = selectedId ? model.byId.get(selectedId) : undefined
    const currentProjectName = detail?.projectName
    // Resolve the panel's neighbour lists once per selection/filter change, not on every modal re-render.
    const selectedUses = useMemo(
        () => (selected && selected.kind !== DISPATCHER_KIND
            ? visibleNeighbours(selected.id, model.dependencies, visibleIds, kindHidden)
            : []),
        [selected, model, visibleIds, kindHidden]
    )
    const selectedUsedBy = useMemo(
        () => (selected ? visibleNeighbours(selected.id, model.dependents, visibleIds, kindHidden) : []),
        [selected, model, visibleIds, kindHidden]
    )
    const hasGraph = !loading && !error && model.elements.length > 0

    // The graph's vital signs, shown in the modal header: size, plus problem counts that reveal what they point at.
    const renderVitalSigns = () => (
        <Typography.Text style={{ fontWeight: 400, fontSize: 13 }} type="secondary">
            {t('graph:stats', model.stats)}
            {model.stats.cyclic > 0 && (
                <>
                    {' · '}
                    <Typography.Text
                        {...pressable(() => {
                            setCycles(findCycles(model.callDependencies, 2, CYCLE_SEARCH_LIMIT))
                            setActiveCycle(undefined)
                        })}
                        style={{ fontSize: 13, cursor: 'pointer' }}
                        type="danger"
                    >
                        {t('graph:stats_cyclic', model.stats)}
                    </Typography.Text>
                </>
            )}
            {model.stats.isolated > 0 && <>{' · '}{t('graph:stats_isolated', model.stats)}</>}
        </Typography.Text>
    )

    // A titled list of linked table names. The pick handler decides what choosing one does — focus it (uses / used by),
    // or, for a dispatcher, isolate that version's path.
    const renderIdLinks = (label: string, ids: string[], onPick: (id: string) => void) => (
        ids.length === 0 ? null : (
            <>
                <Divider size="small" />
                <Typography.Text strong>{label}</Typography.Text>
                <Space orientation="vertical" size={2} style={{ width: '100%' }}>
                    {ids.map(id => {
                        const name = labelOf(model.byId.get(id)) ?? id
                        return (
                            <Typography.Link key={id} onClick={() => onPick(id)} style={{ display: 'block', maxWidth: '100%' }}>
                                <Typography.Text ellipsis={{ tooltip: name }} style={{ color: 'inherit', maxWidth: '100%' }}>
                                    {name}
                                </Typography.Text>
                            </Typography.Link>
                        )
                    })}
                </Space>
            </>
        )
    )

    // The found cycles, shown as a bar under the graph. Each chip is clickable and highlights the cycle; long chains are
    // truncated with the full path kept in the chip tooltip.
    const renderCyclesBar = () => (
        <div data-testid="table-graph-cycles" style={{ borderTop: `1px solid ${token.colorSplit}`, marginTop: 8, paddingTop: 8 }}>
            <Space size={8}>
                <Typography.Text strong>
                    {cycles && cycles.length > 0 ? t('graph:cycles_found', { count: cycles.length }) : t('graph:cycles_none')}
                </Typography.Text>
                {cycles && cycles.length >= CYCLE_SEARCH_LIMIT && (
                    <Typography.Text type="secondary">{t('graph:cycles_more', { count: CYCLE_SEARCH_LIMIT })}</Typography.Text>
                )}
            </Space>
            {cycles && cycles.length > 0 && (
                <div style={{ height: 76, marginTop: 4, overflowY: 'auto' }}>
                    <Space wrap size={4}>
                        {cycles.map((cycle, index) => {
                            const names = cycle.nodes.map(id => labelOf(model.byId.get(id)) ?? id)
                            return (
                                <Tag
                                    key={cycle.id}
                                    color={activeCycle?.id === cycle.id ? 'red' : 'default'}
                                    data-testid={`table-graph-cycle-${index}`}
                                    style={{ cursor: 'pointer', userSelect: 'none' }}
                                    title={cycleTooltip(names)}
                                    {...pressable(() => {
                                        setActiveCycle(cycle)
                                        setSelectedId(undefined)
                                    })}
                                >
                                    {cycleLabel(names)}
                                </Tag>
                            )
                        })}
                    </Space>
                </div>
            )}
        </div>
    )

    // When a searched name maps to several tables, list them as a bar under the graph so the user can pick which one to
    // focus. Each chip shows the table's location (or signature) and highlights that table on click.
    const renderMatchesBar = () => (
        <div data-testid="table-graph-matches" style={{ borderTop: `1px solid ${token.colorSplit}`, marginTop: 8, paddingTop: 8 }}>
            <Typography.Text strong>{t('graph:search_matches', { count: nameMatches.length, name: searchName })}</Typography.Text>
            <div style={{ height: 76, marginTop: 4, overflowY: 'auto' }}>
                <Space wrap size={4}>
                    {nameMatches.map((node, index) => (
                        <Tag
                            key={node.id}
                            color={selectedId === node.id ? 'blue' : 'default'}
                            data-testid={`table-graph-match-${index}`}
                            {...pressable(() => setSelectedId(node.id))}
                            style={{ cursor: 'pointer', maxWidth: 260, userSelect: 'none' }}
                        >
                            <Typography.Text ellipsis={{ tooltip: candidateTooltip(node) }} style={{ color: 'inherit', maxWidth: 240 }}>
                                {candidateLabel(node)}
                            </Typography.Text>
                        </Tag>
                    ))}
                </Space>
            </div>
        </div>
    )

    // Summary meta read from the backend (signature, return type, location, properties), shown under the table name.
    const renderMeta = (node: GraphNode) => {
        const rows = [
            [t('graph:meta.signature'), node.signature],
            [t('graph:meta.returns'), node.returnType],
            [t('graph:meta.file'), node.file],
            [t('graph:meta.pos'), node.pos],
        ].filter((row): row is [string, string] => Boolean(row[1]))
        const properties = Object.entries(node.properties ?? {})
        if (rows.length === 0 && properties.length === 0) {
            return null
        }
        return (
            <>
                <Divider size="small" />
                {rows.length > 0 && (
                    <div style={{ fontSize: 12, display: 'grid', gridTemplateColumns: 'auto 1fr', columnGap: token.marginXS, rowGap: token.marginXXS }}>
                        {rows.map(([label, value]) => (
                            <React.Fragment key={label}>
                                <Typography.Text type="secondary">{label}</Typography.Text>
                                <Typography.Text ellipsis={{ tooltip: value }} style={{ fontFamily: MONO, fontSize: 11 }}>
                                    {value}
                                </Typography.Text>
                            </React.Fragment>
                        ))}
                    </div>
                )}
                {properties.length > 0 && (
                    <Space wrap size={4} style={{ marginTop: rows.length > 0 ? 8 : 0 }}>
                        {properties.map(([key, value]) => (
                            <Tag key={key} style={{ fontFamily: MONO }}>{`${key}: ${String(value)}`}</Tag>
                        ))}
                    </Space>
                )}
            </>
        )
    }

    // Walks to a table named by the data model. Unlike the "uses"/"used by" lists, which offer visible tables only,
    // a field can point outside the current exploration — leaving it on would select a table that is not drawn, so the
    // exploration is dropped and the target is shown on the full graph.
    const selectFromDataModel = (id: string) => {
        setSelectedId(id)
        if (!visibleIds.has(id)) {
            setExplore(undefined)
        }
    }

    // The values a vocabulary lists. Only a few of them travel with the graph, so a longer one is shown as its first
    // and last values with the gap marked, and the reader is pointed at the table for the rest.
    const renderVocabulary = (vocabulary: GraphVocabulary) => {
        const values = (vocabulary.valuesPreview ?? []).map(vocabularyValue)
        const gap = vocabulary.truncated ? Math.ceil(values.length / 2) : -1
        return (
            <>
                <Divider size="small" />
                <Flex align="center" gap="small" justify="space-between">
                    <Typography.Text strong>{t('graph:panel.values')}</Typography.Text>
                    <Typography.Text style={{ fontSize: 11 }} type="secondary">
                        {t('graph:panel.values_summary', { count: vocabulary.valueCount, type: vocabulary.valueType })}
                    </Typography.Text>
                </Flex>
                <Space wrap data-testid="graph-vocabulary-values" size={[4, 4]} style={{ width: '100%', marginTop: 4 }}>
                    {values.map((value, index) => (
                        <React.Fragment key={`${index}:${value}`}>
                            {index === gap && (
                                <Typography.Text style={{ fontFamily: MONO }} type="secondary">…</Typography.Text>
                            )}
                            <Tag style={{ fontFamily: MONO }}>{value}</Tag>
                        </React.Fragment>
                    ))}
                </Space>
                {vocabulary.truncated && (
                    <Typography.Text style={{ display: 'block', fontSize: 11, marginTop: 4 }} type="secondary">
                        {t('graph:panel.values_truncated', { count: vocabulary.valueCount })}
                    </Typography.Text>
                )}
            </>
        )
    }

    // A datatype's own structure: the datatype it extends and the fields it declares, or the values a vocabulary lists.
    // A field whose type is another datatype links to it, so the data model can be walked field by field.
    const renderDataModel = (node: GraphNode) => {
        const fields = node.fields ?? []
        return (
            <>
                {renderIdLinks(t('graph:panel.extends'), node.extends ? [node.extends] : [], selectFromDataModel)}
                {node.vocabulary && renderVocabulary(node.vocabulary)}
                {fields.length > 0 && (
                    <>
                        <Divider size="small" />
                        <Typography.Text strong>{t('graph:panel.fields')}</Typography.Text>
                        <Space orientation="vertical" size={2} style={{ width: '100%' }}>
                            {fields.map(field => {
                                const ref = field.ref
                                return (
                                    <div key={field.name} style={{ display: 'flex', gap: token.marginXS, fontSize: 12, width: '100%' }}>
                                        <Typography.Text ellipsis={{ tooltip: field.name }} style={{ maxWidth: 130 }}>
                                            {field.name}
                                        </Typography.Text>
                                        {ref ? (
                                            <Typography.Link onClick={() => selectFromDataModel(ref)} style={{ fontFamily: MONO, fontSize: 11 }}>
                                                {field.type}
                                            </Typography.Link>
                                        ) : (
                                            <Typography.Text style={{ fontFamily: MONO, fontSize: 11 }} type="secondary">
                                                {field.type}
                                            </Typography.Text>
                                        )}
                                    </div>
                                )
                            })}
                        </Space>
                    </>
                )}
            </>
        )
    }

    const renderNodeInfo = (node: GraphNode) => {
        const isDispatcher = node.kind === DISPATCHER_KIND
        const foreign = !isDispatcher && !canOpenTable(node, currentProjectName)
        // a dimension is named as the properties of a table name it, its value as the name of the version writes it
        const dims = Object.entries(node.dimensions ?? {})
            .map(([key, value]) => `${propertyNames.get(key) ?? key}: ${dimensionValue(value)}`)
        const label = labelOf(node)!
        return (
            <>
                <Typography.Title ellipsis={{ tooltip: label }} level={5} style={{ marginTop: 0, marginBottom: token.marginXS }}>
                    {label}
                </Typography.Title>
                <Space wrap size={4} style={{ marginBottom: 8 }}>
                    {node.kind && <Tag color={kindColor(token, node.kind)}>{node.kind}</Tag>}
                    {node.project && <Tag>{node.project}</Tag>}
                </Space>
                {dims.length > 0 && (
                    <div style={{ marginBottom: 8 }}>
                        <Typography.Text style={{ display: 'block', marginBottom: 2 }} type="secondary">
                            {t('graph:meta.business_dimension')}
                        </Typography.Text>
                        <Space wrap size={[4, 4]} style={{ width: '100%' }}>
                            {dims.map(dimension => (
                                <Tag key={dimension} color="gold" style={{ maxWidth: '100%' }}>
                                    <Typography.Text ellipsis={{ tooltip: dimension }} style={{ color: 'inherit', maxWidth: 220 }}>
                                        {dimension}
                                    </Typography.Text>
                                </Tag>
                            ))}
                        </Space>
                    </div>
                )}
                {renderMeta(node)}
                {renderDataModel(node)}
                <div style={{ marginTop: token.marginSM }}>
                    {isDispatcher && (
                        <Typography.Paragraph style={{ marginBottom: 8 }} type="secondary">
                            {t('graph:panel.dispatcher_hint')}
                        </Typography.Paragraph>
                    )}
                    {foreign && (
                        <Typography.Paragraph style={{ marginBottom: 8 }} type="secondary">
                            {t('graph:panel.external', { project: node.project })}
                        </Typography.Paragraph>
                    )}
                    {!isDispatcher && !foreign && (
                        <Button
                            disabled={!node.module}
                            icon={<ExportOutlined />}
                            onClick={() => openTable(node)}
                            size="small"
                            style={{ marginBottom: token.marginXS, marginRight: token.marginXS }}
                            type="primary"
                        >
                            {t('graph:panel.open')}
                        </Button>
                    )}
                    {sizes.has(node.id) && (
                        <Button
                            data-testid="table-graph-reset-size"
                            icon={<ColumnWidthOutlined />}
                            onClick={() => resetSize(node)}
                            size="small"
                            style={{ marginBottom: token.marginXS }}
                        >
                            {t('graph:panel.reset_size')}
                        </Button>
                    )}
                    <div style={{ display: 'flex', alignItems: 'center', gap: token.marginXS }}>
                        <Typography.Text type="secondary">{t('graph:panel.focus')}</Typography.Text>
                        <Space.Compact size="small">
                            <Button onClick={() => setExplore({ id: node.id, direction: 'DEPENDENCIES' })}>
                                {t('graph:panel.focus_uses')}
                            </Button>
                            <Button onClick={() => setExplore({ id: node.id, direction: 'DEPENDENTS' })}>
                                {t('graph:panel.focus_used_by')}
                            </Button>
                            <Button onClick={() => setExplore({ id: node.id, direction: 'BOTH' })}>
                                {t('graph:panel.focus_both')}
                            </Button>
                        </Space.Compact>
                    </div>
                </div>
                {isDispatcher
                    ? renderIdLinks(t('graph:panel.highlight_path'), model.dependencies.get(node.id) ?? [],
                        id => setExplore({ id: node.id, direction: 'DEPENDENCIES', via: id }))
                    : renderIdLinks(t('graph:panel.uses'), selectedUses, setSelectedId)}
                {renderIdLinks(t('graph:panel.dependents'), selectedUsedBy, setSelectedId)}
            </>
        )
    }

    // The schematic's key: decodes every colour and marker actually on the graph, and doubles as a per-kind filter.
    const renderLegend = () => {
        const marker = (swatch: React.ReactNode, label: string) => (
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <span style={{ width: 14, display: 'inline-flex', justifyContent: 'center', flex: '0 0 auto' }}>{swatch}</span>
                <Typography.Text style={{ fontSize: 12 }}>{label}</Typography.Text>
            </div>
        )
        return (
            <div
                data-testid="table-graph-legend"
                style={{
                    position: 'absolute',
                    top: token.marginXS,
                    left: token.marginXS,
                    zIndex: 2,
                    width: 210,
                    maxHeight: 'calc(100% - 16px)',
                    overflowY: 'auto',
                    background: palette.panelBg,
                    border: `1px solid ${palette.hairline}`,
                    borderRadius: 8,
                    boxShadow: palette.panelShadow,
                    padding: `${token.paddingXS}px ${token.paddingSM}px`,
                }}
            >
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 4 }}>
                    <Typography.Text strong style={{ fontSize: 11, letterSpacing: 0.5 }}>
                        {t('graph:legend.show').toUpperCase()}
                    </Typography.Text>
                    <Button icon={<CloseOutlined />} onClick={() => setLegendOpen(false)} size="small" type="text" />
                </div>
                <Space orientation="vertical" size={2} style={{ width: '100%' }}>
                    {model.kinds.map(kind => {
                        const hidden = hiddenKinds.has(kind)
                        return (
                            <button
                                key={kind}
                                onClick={() => toggleKind(kind)}
                                type="button"
                                style={{
                                    display: 'flex',
                                    alignItems: 'center',
                                    gap: 8,
                                    cursor: 'pointer',
                                    opacity: hidden ? 0.4 : 1,
                                    userSelect: 'none',
                                    width: '100%',
                                    border: 'none',
                                    background: 'none',
                                    padding: 0,
                                    font: 'inherit',
                                    textAlign: 'left',
                                }}
                            >
                                <span style={{ width: 12, height: 12, borderRadius: 3, background: kindColor(token, kind), flex: '0 0 auto' }} />
                                <Typography.Text ellipsis style={{ fontSize: 12, flex: 1, textDecoration: hidden ? 'line-through' : 'none' }}>
                                    {kind}
                                </Typography.Text>
                                <Typography.Text style={{ fontSize: 11, fontFamily: MONO }} type="secondary">
                                    {kindCounts.get(kind) ?? 0}
                                </Typography.Text>
                            </button>
                        )
                    })}
                </Space>
                <Divider size="small" />
                <Space orientation="vertical" size={4} style={{ width: '100%' }}>
                    {kindCounts.has(DISPATCHER_KIND)
                        && marker(<span style={{ width: 11, height: 11, border: `2px solid ${palette.dispatcher}` }} />, t('graph:legend.dispatcher'))}
                    {model.stats.isolated > 0
                        && marker(<span style={{ width: 11, height: 11, border: `2px dashed ${palette.problem}` }} />, t('graph:legend.isolated'))}
                    {marker(<span style={{ width: 14, height: 0, borderTop: `2px dashed ${palette.problem}` }} />, t('graph:legend.cycle'))}
                    {kindCounts.has(DATATYPE_KIND) && (
                        <>
                            {marker(
                                <span
                                    style={{
                                        width: 13,
                                        height: 11,
                                        background: palette.entityBg,
                                        position: 'relative',
                                        border: `1px solid ${palette.dataModel}`,
                                    }}
                                >
                                    <span
                                        style={{
                                            position: 'absolute',
                                            top: 3,
                                            left: 0,
                                            right: 0,
                                            borderTop: `1px solid ${palette.dataModel}`,
                                        }}
                                    />
                                </span>,
                                t('graph:legend.entity')
                            )}
                            {marker(
                                <span
                                    style={{
                                        width: 0,
                                        height: 0,
                                        borderLeft: '5px solid transparent',
                                        borderRight: '5px solid transparent',
                                        borderBottom: `8px solid ${palette.dataModel}`,
                                    }}
                                />,
                                t('graph:legend.extends')
                            )}
                            {marker(
                                <Typography.Text style={{ ...ERD_MARKER, color: palette.dataModel }}>{ERD_ZERO_OR_ONE}</Typography.Text>,
                                t('graph:legend.one')
                            )}
                            {marker(
                                <Typography.Text style={{ ...ERD_MARKER, color: palette.dataModel }}>{ERD_ZERO_OR_MANY}</Typography.Text>,
                                t('graph:legend.many')
                            )}
                            {marker(
                                <span style={{ width: 13, height: 11, border: `1px dashed ${palette.dataModel}`, background: palette.areaBg }} />,
                                t('graph:legend.area')
                            )}
                        </>
                    )}
                    {marker(
                        <span style={{ display: 'inline-flex', gap: 2, alignItems: 'center' }}>
                            <span style={{ width: 7, height: 11, border: `1px solid ${palette.weightThin}` }} />
                            <span style={{ width: 7, height: 11, border: `3px solid ${palette.weightThick}` }} />
                        </span>,
                        t('graph:legend.weight')
                    )}
                </Space>
                <Typography.Text style={{ fontSize: 11, display: 'block', marginTop: 8 }} type="secondary">
                    {t('graph:legend.hint')}
                </Typography.Text>
                <Typography.Text style={{ fontSize: 11, display: 'block', marginTop: 4 }} type="secondary">
                    {t('graph:legend.resize_hint')}
                </Typography.Text>
            </div>
        )
    }

    return (
        <Modal
            destroyOnHidden
            footer={null}
            onCancel={handleClose}
            open={visible}
            width="92vw"
            title={
                <Space wrap>
                    <Space>
                        <PartitionOutlined />
                        {t('graph:title')}
                    </Space>
                    {hasGraph && renderVitalSigns()}
                </Space>
            }
        >
            <Spin spinning={loading}>
                {!hasGraph ? (
                    <Empty description={error ? t('graph:load_failed') : t('graph:empty')} />
                ) : (
                    <div style={{ display: 'flex', flexDirection: 'column', height: '74vh' }}>
                        <Space wrap size={12} style={{ marginBottom: 8 }}>
                            <Select
                                allowClear
                                data-testid="table-graph-search"
                                options={nodeOptions}
                                placeholder={t('graph:search_placeholder')}
                                showSearch={{ optionFilterProp: 'label' }}
                                style={{ width: 260 }}
                                value={labelOf(selected) ?? searchName}
                                onChange={name => {
                                    setSearchName(name)
                                    setActiveCycle(undefined)
                                    const matches = name ? byName.get(name) ?? [] : []
                                    setSelectedId(matches.length === 1 ? matches[0]?.id : undefined)
                                }}
                            />
                            <Segmented
                                data-testid="table-graph-scope"
                                onChange={value => loadGraph(value as 'module' | 'project')}
                                value={scope}
                                options={[
                                    { label: t('graph:scope_module'), value: 'module', disabled: !detail?.module },
                                    { label: t('graph:scope_project'), value: 'project' },
                                ]}
                            />
                            <Space.Compact>
                                <Tooltip title={t('graph:fit')}>
                                    <Button icon={<AimOutlined />} onClick={() => cyRef.current?.fit(undefined, 30)} />
                                </Tooltip>
                                <Tooltip title={t('graph:zoom_in')}>
                                    <Button icon={<ZoomInOutlined />} onClick={() => zoomBy(1.2)} />
                                </Tooltip>
                                <Tooltip title={t('graph:zoom_out')}>
                                    <Button icon={<ZoomOutOutlined />} onClick={() => zoomBy(1 / 1.2)} />
                                </Tooltip>
                            </Space.Compact>
                            <Button
                                data-testid="table-graph-find-cycles"
                                icon={<RetweetOutlined />}
                                type={cycles === null ? 'default' : 'primary'}
                                onClick={() => {
                                    if (cycles === null) {
                                        setCycles(findCycles(model.callDependencies, 2, CYCLE_SEARCH_LIMIT))
                                    } else {
                                        setCycles(null)
                                        setActiveCycle(undefined)
                                    }
                                }}
                            >
                                {t('graph:find_cycles')}
                            </Button>
                            <Button
                                icon={<BgColorsOutlined />}
                                onClick={() => setLegendOpen(open => !open)}
                                type={legendOpen ? 'primary' : 'default'}
                            >
                                {t('graph:legend.show')}
                            </Button>
                            {explore && (
                                <Button icon={<RollbackOutlined />} onClick={() => setExplore(undefined)}>
                                    {t('graph:panel.back')}
                                </Button>
                            )}
                        </Space>
                        <div style={{ display: 'flex', flex: 1, minHeight: 0, gap: 8 }}>
                            {/* The frame of the canvas. It cuts the handles of a box panned past the canvas off with it,
                                and the handles inside it are placed in the coordinates the graph is drawn in. It clips
                                rather than hides, so a handle that takes the focus does not scroll the canvas away. */}
                            <div
                                style={{
                                    position: 'relative',
                                    flex: 1,
                                    minWidth: 0,
                                    overflow: 'clip',
                                    border: `1px solid ${palette.hairline}`,
                                    borderRadius: 8,
                                }}
                            >
                                <div
                                    ref={containerRef}
                                    data-testid="table-graph"
                                    style={{
                                        width: '100%',
                                        height: '100%',
                                        // The colour is the longhand on purpose: the `background` shorthand resets the
                                        // image and its size, and a theme switch rewrites the colour alone, which would
                                        // leave the board without its dot grid.
                                        backgroundColor: palette.canvas,
                                        backgroundImage: dotGrid(palette.dot),
                                        backgroundSize: '18px 18px',
                                    }}
                                />
                                {selected && graph && <TableGraphResizeHandles cy={graph} node={selected} onResize={keepSize} scale={sizes.get(selected.id)?.scale} />}
                                {legendOpen && renderLegend()}
                            </div>
                            {selected && (
                                <div style={{ width: 296, overflowY: 'auto', paddingLeft: 12, borderLeft: `1px solid ${palette.hairline}` }}>
                                    {renderNodeInfo(selected)}
                                </div>
                            )}
                        </div>
                        {nameMatches.length > 1 && renderMatchesBar()}
                        {cycles !== null && renderCyclesBar()}
                    </div>
                )}
            </Spin>
        </Modal>
    )
}
