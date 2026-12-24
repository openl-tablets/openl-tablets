import { useEffect, useEffectEvent, useMemo, useRef, useState } from 'react'
import { Empty, Flex, Result, Segmented, Select, Space, Spin, Tag, theme, Typography } from 'antd'
import { ApartmentOutlined } from '@ant-design/icons'
import { useTranslation } from 'react-i18next'
import { useParams, useSearchParams } from 'react-router'
import type { Core } from 'cytoscape'
import { apiCall } from '../services'
import { errorMessage } from '../utils/errorMessage'
import { pressable } from '../utils/keyboardActivate'
import { type Cytoscape, GRAPH_API_OPTIONS, graphBoard, loadCytoscape, redrawAfterRestyle } from './graphEngine'
import { GraphFrame, GraphLegend, GraphSidePanel, GraphViewButtons, LegendButton, LegendMarker } from './GraphControls'
import {
    bringIntoSight,
    buildModuleElements,
    findModule,
    findProblems,
    type GraphLevel,
    type GraphProblem,
    layoutModuleGraph,
    type ModuleGraph,
    type ModuleGraphAnswer,
    modulesById,
    projectNodeId,
    readModuleGraph,
} from './moduleGraph'
import { buildModuleStyle, moduleGraphFills } from './moduleGraphStyle'
import { ModulePanel, ProjectPanel } from './ModuleGraphPanel'
import { graphPalette } from './tableGraphTheme'

/** The graph as read, with the engine that draws it. */
interface LoadedGraph {
    graph: ModuleGraph
    cytoscape: Cytoscape
}

/** What is drawn until the graph is read. */
const NO_GRAPH = readModuleGraph({})

/** The circle in one line: `A → B → A` for two members, and the members alone for more, whose order is not told. */
const problemNames = ({ kind, names }: GraphProblem): string =>
    (kind === 'cycle' && names.length <= 2 ? [...names, names[0]].join(' → ') : names.join(', '))

const Swatch = ({ background, border }: { background?: string, border?: string }) => (
    <span style={{ width: 12, height: 12, borderRadius: 3, background, border }} />
)

const Line = ({ border }: { border: string }) => <span style={{ width: 14, borderTop: border }} />

const ModuleGraphLegend = ({ level, onClose }: { level: GraphLevel, onClose: () => void }) => {
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const palette = graphPalette(token)
    const fills = moduleGraphFills(token)
    return (
        <GraphLegend onClose={onClose} testId="module-graph-legend">
            <Flex vertical gap={4}>
                {level === 'modules' && (
                    <>
                        <LegendMarker label={t('graph:modules.legend_module')}><Swatch background={fills.module} /></LegendMarker>
                        <LegendMarker label={t('graph:modules.legend_uncompiled')}><Swatch background={token.colorTextTertiary} /></LegendMarker>
                    </>
                )}
                <LegendMarker label={t('graph:modules.legend_project')}>
                    {level === 'modules'
                        ? <Swatch background={palette.areaBg} border={`1px dashed ${palette.dataModel}`} />
                        : <Swatch background={fills.project} />}
                </LegendMarker>
                <LegendMarker label={t(level === 'modules' ? 'graph:modules.legend_problem' : 'graph:modules.legend_not_opened')}>
                    <Swatch border={`2px dashed ${palette.problem}`} />
                </LegendMarker>
                {level === 'modules' && (
                    <LegendMarker label={t('graph:modules.legend_dependency')}><Line border={`2px solid ${palette.edge}`} /></LegendMarker>
                )}
                <LegendMarker label={t('graph:modules.legend_link')}><Line border={`2px dashed ${palette.dataModel}`} /></LegendMarker>
                <LegendMarker label={t('graph:modules.legend_auto')}><Line border={`3px solid ${palette.dataModel}`} /></LegendMarker>
                <LegendMarker label={t('graph:modules.legend_cycle')}><Line border={`2px dashed ${palette.problem}`} /></LegendMarker>
            </Flex>
        </GraphLegend>
    )
}

/**
 * How the modules a project is compiled with depend on each other, the modules of the projects it depends on included.
 *
 * The graph is read once and drawn at one of two levels: the projects alone, or each project opened into its modules.
 * A panel tells the cells of the Environment tables the dependencies of the picked module are written in, and a bar
 * under the graph lists the circles and the dependencies that are not found.
 *
 * The page has a window of its own and an address to share: `/projects/{id}/graph` opens at the modules,
 * `?module=Rates/Zone` at one of them, and `?level=projects` at the projects alone.
 */
export const ModuleGraphPage = () => {
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const palette = graphPalette(token)
    const { projectId = '' } = useParams()
    const [search] = useSearchParams()
    const moduleAsked = search.get('module')

    const [loaded, setLoaded] = useState<LoadedGraph>()
    const [failure, setFailure] = useState<string>()
    const [level, setLevel] = useState<GraphLevel>(search.get('level') === 'projects' ? 'projects' : 'modules')
    const [selectedId, setSelectedId] = useState<string>()
    const [cycle, setCycle] = useState<GraphProblem>()
    const [legendOpen, setLegendOpen] = useState(true)
    const boardRef = useRef<HTMLDivElement>(null)
    const cyRef = useRef<Core | null>(null)

    useEffect(() => {
        let current = true
        Promise.all([
            apiCall(`/projects/${encodeURIComponent(projectId)}/modules/graph`, { method: 'GET' }, GRAPH_API_OPTIONS) as Promise<ModuleGraphAnswer>,
            loadCytoscape(),
        ])
            .then(([answer, cytoscape]) => {
                if (current) {
                    const graph = readModuleGraph(answer)
                    setLoaded({ graph, cytoscape })
                    setSelectedId(findModule(graph, moduleAsked)?.id)
                }
            })
            .catch((error: unknown) => current && setFailure(errorMessage(error)))
        return () => {
            current = false
        }
    }, [projectId, moduleAsked])

    const graph = loaded?.graph ?? NO_GRAPH
    const modules = useMemo(() => modulesById(graph), [graph])
    const problems = useMemo(() => findProblems(graph), [graph])
    const elements = useMemo(() => buildModuleElements(graph, level), [graph, level])

    const pick = (id: string | undefined) => {
        setCycle(undefined)
        setSelectedId(id)
    }

    /** Draws the graph at another level. A picked module is told by its project where modules are not drawn. */
    const changeLevel = (next: GraphLevel) => {
        setLevel(next)
        const owner = selectedId === undefined ? undefined : modules.get(selectedId)
        pick(next === 'projects' && owner ? projectNodeId(owner.project.name) : selectedId)
    }

    const showProblem = (problem: GraphProblem) => {
        const isCycle = problem.kind === 'cycle'
        setLevel(problem.level)
        setCycle(isCycle ? problem : undefined)
        setSelectedId(isCycle ? undefined : problem.nodes[0])
    }

    // The taps are wired once for each graph drawn, so what a tap does is read when it happens
    const onTap = useEffectEvent(pick)

    useEffect(() => {
        if (!loaded || !boardRef.current) {
            return undefined
        }
        const maxWeight = Math.max(1, ...elements.map(element => Number(element.data['weight'] ?? 0)))
        const cy = loaded.cytoscape({ container: boardRef.current, elements, style: buildModuleStyle(maxWeight, token) })
        cyRef.current = cy
        redrawAfterRestyle(cy)
        layoutModuleGraph(cy, loaded.cytoscape)
        cy.on('tap', event => onTap(event.target === cy || !event.target.isNode() ? undefined : event.target.id()))
        return () => {
            cy.destroy()
            cyRef.current = null
        }
    }, [loaded, elements, token])

    // Brings the picked node with its neighbours, or the picked circle, out of the rest. A graph drawn anew, at another
    // level or in another theme, has nothing brought out yet.
    useEffect(() => {
        const cy = cyRef.current
        if (!cy) {
            return
        }
        cy.elements().removeClass('faded highlighted')
        const picked = cy.nodes().filter(node => (cycle ? cycle.nodes.includes(node.id()) : node.id() === selectedId))
        if (picked.empty()) {
            return
        }
        const whole = picked.union(picked.descendants())
        const shown = cycle ? whole.union(whole.edgesWith(whole)) : whole.closedNeighborhood()
        cy.elements().not(shown).not('.area').addClass('faded')
        picked.not('.area').addClass('highlighted')
        bringIntoSight(cy, shown)
    }, [selectedId, cycle, elements, token])

    const options = useMemo(() => graph.projects.flatMap(project => [
        { label: project.name, value: projectNodeId(project.name) },
        ...(level === 'modules' ? project.modules.map(module => ({ label: module.id, value: module.id })) : []),
    ]), [graph, level])

    const selectedModule = selectedId === undefined ? undefined : modules.get(selectedId)
    const selectedProject = graph.projects.find(project => projectNodeId(project.name) === selectedId)
    const edges = [...modules.values()].reduce((count, { module }) => count + module.dependencies.length, 0)

    const projectName = graph.projects[0]?.name
    const title = projectName ? t('graph:modules.title_of', { name: projectName }) : t('graph:modules.title')
    useEffect(() => {
        document.title = title
    }, [title])

    return (
        <Flex
            vertical
            gap="small"
            style={{ background: token.colorBgContainer, boxSizing: 'border-box', height: '100vh', padding: token.padding }}
        >
            <Space wrap>
                <ApartmentOutlined />
                <Typography.Text strong>{title}</Typography.Text>
                {loaded && (
                    <Typography.Text type="secondary">
                        {t('graph:modules.stats', { projects: graph.projects.length, modules: modules.size, edges })}
                    </Typography.Text>
                )}
            </Space>
            {!loaded && failure === undefined && <Spin />}
            {failure !== undefined && <Result status="error" subTitle={failure} title={t('graph:modules.load_failed')} />}
            {loaded && elements.length === 0 && <Empty description={t('graph:modules.empty')} />}
            {elements.length > 0 && (
                <>
                    <Space wrap size={12}>
                        <Select
                            allowClear
                            data-testid="module-graph-search"
                            onChange={(id?: string) => pick(id)}
                            options={options}
                            placeholder={t('graph:modules.search_placeholder')}
                            showSearch={{ optionFilterProp: 'label' }}
                            style={{ width: 300 }}
                            value={selectedModule || selectedProject ? selectedId : undefined}
                        />
                        <Segmented
                            data-testid="module-graph-level"
                            onChange={changeLevel}
                            value={level}
                            options={[
                                { label: t('graph:modules.level_modules'), value: 'modules' as const },
                                { label: t('graph:modules.level_projects'), value: 'projects' as const },
                            ]}
                        />
                        <GraphViewButtons cyRef={cyRef} />
                        <LegendButton onToggle={() => setLegendOpen(shown => !shown)} open={legendOpen} />
                    </Space>
                    <Flex flex={1} gap="small" style={{ minHeight: 0 }}>
                        <GraphFrame>
                            <div ref={boardRef} data-testid="module-graph" style={graphBoard(palette)} />
                            {legendOpen && <ModuleGraphLegend level={level} onClose={() => setLegendOpen(false)} />}
                        </GraphFrame>
                        {(selectedModule || selectedProject) && (
                            <GraphSidePanel testId="module-graph-panel">
                                {selectedModule && <ModulePanel onPick={pick} owner={selectedModule} />}
                                {selectedProject && <ProjectPanel onPick={pick} project={selectedProject} />}
                            </GraphSidePanel>
                        )}
                    </Flex>
                    {problems.length > 0 && (
                        <div data-testid="module-graph-problems">
                            <Typography.Text strong>{t('graph:modules.problems', { count: problems.length })}</Typography.Text>
                            <Flex wrap gap={4} style={{ maxHeight: 76, overflowY: 'auto' }}>
                                {problems.map(problem => {
                                    const label = t(`graph:modules.problem_${problem.kind}`,
                                        { names: problemNames(problem), from: problem.from })
                                    return (
                                        <Tag
                                            key={`${problem.kind} ${problem.from ?? ''} ${problem.names.join()}`}
                                            color={problem === cycle ? 'red' : 'default'}
                                            style={{ cursor: 'pointer', maxWidth: 480 }}
                                            {...pressable(() => showProblem(problem))}
                                        >
                                            <Typography.Text ellipsis={{ tooltip: label }} style={{ color: 'inherit', maxWidth: 460 }}>
                                                {label}
                                            </Typography.Text>
                                        </Tag>
                                    )
                                })}
                            </Flex>
                        </div>
                    )}
                </>
            )}
        </Flex>
    )
}
