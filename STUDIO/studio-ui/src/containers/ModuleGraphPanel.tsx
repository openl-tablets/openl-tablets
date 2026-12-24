import type { MouseEvent, ReactNode } from 'react'
import { Button, Space, Tag, theme, Typography } from 'antd'
import { ExportOutlined } from '@ant-design/icons'
import { useTranslation } from 'react-i18next'
import CONFIG from '../services/config'
import { openInEditor } from '../services/executionWindow'
import { moduleRoute, projectRoute } from '../services/projectId'
import { NodeLink, PanelPart } from './GraphControls'
import { type GraphProject, type ModuleReference, type OwnedModule, projectNodeId } from './moduleGraph'
import { MONO } from './tableGraphStyle'

/** Leads to another node of the graph. */
interface NodePicker {
    onPick: (nodeId: string) => void
}

/**
 * A link out of the graph to a screen of OpenL Studio. A plain click sends the editor the graph was opened from there, and
 * the graph stays. Where there is no such editor, and with a key that asks for a tab or a window, the screen opens beside.
 */
const studioLink = (route: string) => {
    const href = `${CONFIG.CONTEXT}${route}`
    return {
        href,
        target: '_blank',
        onClick: (event: MouseEvent) => {
            const besideAsked = event.ctrlKey || event.metaKey || event.shiftKey
            if (!besideAsked && openInEditor(href)) {
                event.preventDefault()
            }
        },
    }
}

const Heading = ({ title, children }: { title: string, children?: ReactNode }) => (
    <>
        <Typography.Title ellipsis={{ tooltip: title }} level={5} style={{ marginTop: 0 }}>{title}</Typography.Title>
        <Space wrap size={4}>{children}</Space>
    </>
)

/** The place a dependency is written at, as `Main.xlsx · Env!C5`. */
const placeOf = ({ file, sheet, cell }: ModuleReference): string =>
    [file, [sheet, cell].filter(Boolean).join('!')].filter(Boolean).join(' · ')

/** One row of an Environment table: the modules it finds, or why it finds none, and the cell it is written in. */
const Reference = ({ reference, owner, onPick }: { reference: ModuleReference, owner: OwnedModule } & NodePicker) => {
    const { t } = useTranslation()
    const { project, module } = owner
    const { projectId } = project
    const { tableId } = reference
    const place = <Typography.Text style={{ color: 'inherit', fontFamily: MONO, fontSize: 11 }}>{placeOf(reference)}</Typography.Text>
    return (
        <div data-testid={`module-reference-${reference.text}`}>
            {reference.modules.map(id => <div key={id}><NodeLink label={id} onClick={() => onPick(id)} /></div>)}
            {reference.problem && (
                <Space size={4}>
                    <Typography.Text type="danger">{reference.text}</Typography.Text>
                    <Tag color="error">
                        {t(reference.problem === 'ambiguous' ? 'graph:modules.ambiguous' : 'graph:modules.not_found')}
                    </Tag>
                </Space>
            )}
            <div>
                {projectId && tableId ? (
                    <Typography.Link
                        underline
                        {...studioLink(moduleRoute(projectId, module.name, tableId, reference.cell, 'linked'))}
                        title={t('graph:modules.open_reference')}
                        type="secondary"
                    >
                        {place}
                    </Typography.Link>
                ) : <Typography.Text type="secondary">{place}</Typography.Text>}
            </div>
        </div>
    )
}

/** What the graph knows about a module: its place, what it depends on and by which cells, and what depends on it. */
export const ModulePanel = ({ owner, onPick }: { owner: OwnedModule } & NodePicker) => {
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const { project, module } = owner
    const { projectId } = project
    return (
        <>
            <Heading title={module.name}>
                <Tag color="blue">{t('graph:modules.module')}</Tag>
                <Tag>{project.name}</Tag>
            </Heading>
            <div style={{ marginBlock: token.marginXS }}>
                <Typography.Text style={{ fontFamily: MONO, fontSize: 11 }} type="secondary">{module.path}</Typography.Text>
            </div>
            {projectId && (
                <Button icon={<ExportOutlined />} size="small" type="primary" {...studioLink(moduleRoute(projectId, module.name))}>
                    {t('graph:modules.open_module')}
                </Button>
            )}
            {module.notCompiled && (
                <Typography.Paragraph style={{ marginTop: token.marginXS }} type="secondary">{t('graph:modules.not_compiled')}</Typography.Paragraph>
            )}
            <PanelPart title={t('graph:modules.depends_on')}>
                {module.references.map(reference => (
                    <Reference
                        key={`${placeOf(reference)} ${reference.text}`}
                        onPick={onPick}
                        owner={owner}
                        reference={reference}
                    />
                ))}
            </PanelPart>
            <PanelPart title={t('graph:modules.used_by')}>
                {module.dependents.map(id => <NodeLink key={id} label={id} onClick={() => onPick(id)} />)}
            </PanelPart>
        </>
    )
}

/** What the graph knows about a project: the projects it declares dependencies on, and those that depend on it. */
export const ProjectPanel = ({ project, onPick }: { project: GraphProject } & NodePicker) => {
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const { projectId } = project
    const compiled = project.modules.filter(module => !module.notCompiled).length
    return (
        <>
            <Heading title={project.name}>
                <Tag color="cyan">{t('graph:modules.project')}</Tag>
            </Heading>
            <div style={{ marginBlock: token.marginXS }}>
                <Typography.Text type="secondary">{t('graph:modules.modules_count')}: {compiled}</Typography.Text>
            </div>
            {projectId && (
                <Button icon={<ExportOutlined />} size="small" type="primary" {...studioLink(projectRoute(projectId))}>
                    {t('graph:modules.open_project')}
                </Button>
            )}
            <PanelPart title={t('graph:modules.depends_on')}>
                {project.dependencies.map(link => (
                    <Space key={link.name} size={4}>
                        <NodeLink label={link.name} onClick={() => onPick(projectNodeId(link.name))} />
                        {link.autoIncluded && <Tag>{t('graph:modules.auto_included')}</Tag>}
                        {link.notOpened && <Tag color="error">{t('graph:modules.not_opened')}</Tag>}
                    </Space>
                ))}
            </PanelPart>
            <PanelPart title={t('graph:modules.used_by')}>
                {project.dependents.map(name => <NodeLink key={name} label={name} onClick={() => onPick(projectNodeId(name))} />)}
            </PanelPart>
        </>
    )
}
