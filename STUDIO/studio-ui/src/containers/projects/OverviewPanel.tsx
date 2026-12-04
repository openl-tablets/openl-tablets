import { useEffect, useMemo, useRef, useState, type ReactNode, type SyntheticEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { mavenArtifactOf, moduleRoute } from '../../services/projectId'
import { Alert, App, Button, Checkbox, Input, Segmented, Select, Tag, Tooltip, Typography, Upload } from 'antd'
import {
    ApartmentOutlined,
    ApiOutlined,
    CodeOutlined,
    DownOutlined,
    ExportOutlined,
    FileTextOutlined,
    FolderOutlined,
    FunctionOutlined,
    ImportOutlined,
    InfoCircleOutlined,
    LockOutlined,
    LoginOutlined,
    LogoutOutlined,
    ProductOutlined,
    QuestionCircleOutlined,
    RightOutlined,
    SwapOutlined,
    UnlockOutlined,
    UploadOutlined,
} from '@ant-design/icons'
import { createStyles } from 'antd-style'
import { ProjectStatus } from '../../constants/project'
import type { Project, ProjectDependency, ProjectModule } from '../../types/projects'
import { uploadFile, writeRootFile } from '../../services/files'
import { readFileText, readProjectFiles } from '../../services/keptReads'
import { getProjectIndex } from '../../services/projectIndex'
import { getProjects } from '../../services/repositories'
import {
    EMPTY_RULES_DESCRIPTOR,
    parseRulesDescriptor,
    serializeRulesDescriptor,
    type DeclaredDependency,
    type DescriptorOpenApi,
    type MethodFilter,
    type ModuleDeclaration,
    type OpenApiMode,
    type RulesDescriptor,
} from '../../services/rulesDescriptor'
import { MigrateButton, useDescriptorMigration } from './projectMigration'
import { repositoryFacetOf } from './projectListing'
import { OpenApiActions, useOpenApiActions } from './openApiActions'
import { makesOneModule } from './openApiModules'
import { errorHandler } from '../../utils/errorHandling'
import { errorMessage } from '../../utils/errorMessage'
import { EditableList, EditableStringList } from './EditableList'
import { EditToolbar } from './EditToolbar'
import { FieldError } from '../../components/FieldError'
import { PropertiesPatternHelpModal } from './PropertiesPatternHelpModal'
import { formatDateTime, useDateFormats } from '../../utils/dateFormat'
import { useSharedStyles } from './sharedStyles'
import { StatusPill } from './StatusIndicator'
import { ValueText } from './ValueText'
import { RepoBadge } from './RepoBadge'
import { DependencyList, LibraryList } from './DependencyList'
import { BranchSwitcher } from './BranchSwitcher'
import { GitCommitMessage } from './GitCommitMessage'
import { useProjectTags } from './useProjectTags'
import { shortRevision } from './revisions'

const useStyles = createStyles(({ css, token }) => ({
    panel: css`
        display: grid;
        grid-template-columns: 2fr 1fr;
        gap: 24px;
        padding: 16px;

        @media (max-width: 1100px) {
            grid-template-columns: 1fr;
        }
    `,
    left: css`
        display: flex;
        flex-direction: column;
        gap: 16px;
        min-width: 0;
    `,
    right: css`
        display: flex;
        flex-direction: column;
        gap: 20px;
        min-width: 0;
    `,
    lockBanner: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        padding: ${token.paddingXS}px ${token.paddingSM}px;
        border: 1px solid ${token.colorWarningBorder};
        border-radius: ${token.borderRadius}px;
        background: ${token.colorWarningBg};
        font-size: 14px;

        .anticon-lock {
            color: ${token.colorWarning};
        }
    `,
    lockUnlock: css`
        margin-left: auto;
    `,
    sectionTitle: css`
        display: flex;
        align-items: center;
        margin: 0 0 ${token.marginXS}px;
    `,
    sectionTitleText: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
        min-width: 0;

        .anticon {
            font-size: 13px;
        }
    `,
    /** A small info mark by the heading, its tooltip anchored to it rather than the whole block. */
    sectionHint: css`
        color: ${token.colorTextTertiary};

        &.anticon {
            font-size: 12px;
        }
    `,
    /** The help mark reads exactly like the info marks, but it is clickable — it opens a dialog. */
    sectionHelp: css`
        color: ${token.colorTextTertiary};
        cursor: pointer;

        &.anticon {
            font-size: 12px;
        }

        &:hover {
            color: ${token.colorText};
        }
    `,
    /** A section hint keeps the line breaks it is written with, so a multi-line note reads as written. */
    hintText: css`
        white-space: pre-line;
    `,
    /** What a section holds is stepped in, so it reads as part of the heading above it. */
    sectionBody: css`
        padding-left: 20px;
    `,
    /** The switcher ends the heading line, after whatever the section itself offers. */
    sectionSwitcher: css`
        display: inline-flex;
        align-items: center;
        flex: none;
        padding: 0;
        border: none;
        background: transparent;
        color: ${token.colorTextTertiary};
        cursor: pointer;

        .anticon {
            font-size: 10px;
        }
    `,
    /** Depends-on, used-by and the libraries stand one under the other in one column. */
    dependencyGroups: css`
        display: flex;
        flex-direction: column;
        gap: 12px;
    `,
    description: css`
        margin: 0;
        font-size: 14px;
        line-height: 1.6;
        color: ${token.colorTextSecondary};
    `,
    /** The modules stand on their own, so they are spaced instead of framed. */
    moduleRows: css`
        list-style: none;
        margin: 0;
        padding: 0;
        display: flex;
        flex-direction: column;
        gap: 12px;
    `,
    /**
     * A module reads in columns — its name, the path beside it, the switcher at the end — so a list of
     * them lines up like a table however long a single name or path is. It carries neither an icon nor a
     * frame: a list of framed rows is mostly lines, and the names are what is read.
     */
    moduleRow: css`
        display: flex;
        align-items: center;
        gap: 12px;
        min-width: 0;
    `,
    moduleName: css`
        flex: 1;
        min-width: 0;
    `,
    /** The path ends the row, and is cut rather than allowed to push the name out of the row. */
    modulePath: css`
        flex: none;
        max-width: 55%;
        color: ${token.colorTextTertiary};
        font-size: 12px;
        text-align: right;
    `,
    /** The switcher opens the row it stands before, as it does in a tree. */
    moduleToggle: css`
        flex: none;
        width: 20px;
        min-width: 20px;
        color: ${token.colorTextTertiary};

        .anticon {
            font-size: 9px;
        }
    `,
    moduleSwitcherSpace: css`
        flex: none;
        width: 20px;
    `,
    /** A matched module keeps the columns of the list and is stepped in, as a child row is. */
    matchedModule: css`
        padding-left: 16px;
    `,
    meta: css`
        margin: 0;
    `,
    metaRow: css`
        padding: ${token.paddingSM}px 0;
        border-top: 1px solid ${token.colorBorderSecondary};

        &:first-of-type {
            border-top: none;
            padding-top: 0;
        }
    `,
    copyAction: css`
        /* The copy affordance reads like the other row actions, not like a link. */
        .ant-typography-copy {
            color: ${token.colorTextTertiary};

            &:hover {
                color: ${token.colorText};
            }
        }
    `,
    metaLabelRow: css`
        display: flex;
        align-items: center;
        gap: 4px;
        min-height: 22px;
    `,
    metaValue: css`
        margin-top: 4px;
        font-size: 14px;
    `,
    metaSub: css`
        color: ${token.colorTextTertiary};
        font-size: 12px;
    `,
    /** Muted metadata value at the row's own size (repository, commit message) — colour only, size inherited. */
    metaMuted: css`
        color: ${token.colorTextTertiary};
    `,
    pattern: css`
        padding: ${token.paddingXXS}px ${token.paddingXS}px;
        border: 1px solid ${token.colorBorderSecondary};
        border-radius: ${token.borderRadiusSM}px;
        background: ${token.colorFillQuaternary};
        /* The value sits in a <code>, so drop its user-agent monospace and keep the tab's font. */
        font-family: inherit;
        word-break: break-all;
    `,
    /** Includes and excludes read as two columns of text — no box, just the two lists side by side. */
    filterPanel: css`
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: 16px;

        @media (max-width: 640px) {
            grid-template-columns: 1fr;
        }
    `,
    filterPanelCompact: css`
        flex: 1;
        min-width: 0;
    `,
    filterColumn: css`
        display: flex;
        flex-direction: column;
        gap: 4px;
        min-width: 0;
    `,
    /** One group of the Dependencies section: depends-on, used-by or the libraries, under its label. */
    dependencyColumn: css`
        display: flex;
        flex-direction: column;
        gap: ${token.marginXS}px;
        min-width: 0;
    `,
    dependencyLabel: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;

        .anticon {
            font-size: 12px;
        }
    `,
    moduleFields: css`
        display: flex;
        align-items: center;
        gap: 8px;
        min-width: 0;
    `,
    moduleNameField: css`
        flex: none;
        width: 40%;
    `,
    /** The flag ends the row and keeps its label on one line, whatever the fields before it take. */
    moduleCompileOnly: css`
        flex: none;
        white-space: nowrap;
    `,
    dependencyFields: css`
        display: flex;
        align-items: center;
        gap: 12px;
        min-width: 0;
    `,
    dependencySelect: css`
        flex: 1;
        min-width: 0;
    `,
    filterEditLabel: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
        margin-bottom: 4px;
        color: ${token.colorTextTertiary};
        font-size: 12px;

        .anticon {
            font-size: 12px;
        }
    `,
    /** The edit controls sit at the top of the tab, not hidden below the content. */
    editBar: css`
        display: flex;
        justify-content: flex-end;
        gap: 8px;
    `,
    /** Values of a labelled column (include/exclude, depends-on, used-by) step in under their label,
     * so the line sits under the label text — past its icon — rather than directly under the icon. */
    filterValues: css`
        margin-left: ${12 + token.marginXS}px;
    `,
    moduleFilter: css`
        display: flex;
        align-items: stretch;
    `,
    openapi: css`
        margin: 0;
        display: flex;
        flex-direction: column;
        gap: 8px;
    `,
    openapiRow: css`
        display: flex;
        flex-direction: column;
        gap: 2px;
        min-width: 0;
    `,
    openapiValue: css`
        min-width: 0;
        word-break: break-all;
    `,
    /** The file picker fills the row, with the upload beside it. */
    openapiFileRow: css`
        display: flex;
        align-items: center;
        gap: 8px;
        min-width: 0;
    `,
    openapiFileSelect: css`
        flex: 1;
        min-width: 0;
    `,
    /** A mode of the toggle with its info mark beside the caption. */
    openapiModeOption: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
    `,
    /** In the editing view the label and its field share one line. */
    openapiEditRow: css`
        display: flex;
        align-items: center;
        gap: 12px;
        min-width: 0;
    `,
    openapiEditLabel: css`
        flex: none;
        width: 140px;
    `,
    openapiEditValue: css`
        flex: 1;
        min-width: 0;
        margin: 0;
    `,
}))

/** A part of the overview, folded away by its own heading when the reader has no use for it. */
const Section = ({ icon, title, action, hint, hintTestId, onHelp, helpLabel, helpTestId, children }: { icon?: ReactNode; title: string; action?: ReactNode; hint?: string | undefined; hintTestId?: string; onHelp?: (() => void) | undefined; helpLabel?: string | undefined; helpTestId?: string; children: ReactNode }) => {
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    const [open, setOpen] = useState(true)
    // The help mark sits with the heading but opens a dialog rather than folding the section, so its click
    // and keyboard activation are kept from reaching the surrounding toggle.
    const openHelp = (event: SyntheticEvent) => {
        event.stopPropagation()
        onHelp?.()
    }
    return (
        <section>
            <h3 className={cx(shared.microLabel, styles.sectionTitle)}>
                <button
                    aria-expanded={open}
                    className={shared.sectionToggle}
                    onClick={() => setOpen(shown => !shown)}
                    type="button"
                >
                    <span className={styles.sectionTitleText}>
                        {icon}
                        {title}
                        {hint && (
                            <Tooltip title={<span className={styles.hintText}>{hint}</span>}>
                                <InfoCircleOutlined className={styles.sectionHint} data-testid={hintTestId} />
                            </Tooltip>
                        )}
                        {onHelp && (
                            <Tooltip title={helpLabel}>
                                <QuestionCircleOutlined
                                    aria-label={helpLabel}
                                    className={styles.sectionHelp}
                                    data-testid={helpTestId}
                                    onClick={openHelp}
                                    onKeyDown={event => (event.key === 'Enter' || event.key === ' ') && openHelp(event)}
                                    role="button"
                                    tabIndex={0}
                                />
                            </Tooltip>
                        )}
                    </span>
                </button>
                {action}
                <button
                    aria-expanded={open}
                    aria-label={title}
                    className={styles.sectionSwitcher}
                    onClick={() => setOpen(shown => !shown)}
                    type="button"
                >
                    {open ? <DownOutlined /> : <RightOutlined />}
                </button>
            </h3>
            {open && <div className={styles.sectionBody}>{children}</div>}
        </section>
    )
}

/**
 * The two columns a module reads in: its name, and the path it is taken from beside it.
 *
 * Both are cut with an ellipsis instead of widening their column, so a long name or a deep path never
 * pushes the column beside it out of line.
 *
 * A pattern that names no module of its own is read by what it does — it stands for the modules it
 * matched.
 */
const ModuleCells = ({ compileOnly, module, modulesDefault, projectId }: { compileOnly?: boolean | undefined, module: ProjectModule, modulesDefault?: boolean | undefined, projectId?: string | undefined }) => {
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    // A project that declares no modules of its own takes the engine's defaults: those read as the rules
    // and the tests found automatically, not as a "pattern". A pattern the file does declare keeps its own
    // name, or, unnamed, reads by what it matched.
    const patternHeading = () => {
        if (!modulesDefault) {
            return t('browser.overview.modules_pattern')
        }
        return module.path?.startsWith('tests/')
            ? t('browser.overview.modules_auto_tests')
            : t('browser.overview.modules_auto')
    }
    const name = module.name || (module.modules ? patternHeading() : '')
    // Only a module of its own opens in the editor. A pattern stands for the modules it matched, and those are
    // the rows that link.
    const opens = projectId !== undefined && module.name !== undefined && module.name !== '' && !module.modules
    return (
        <>
            {opens ? (
                <Link
                    className={cx(shared.valueText, shared.ellipsis, styles.moduleName)}
                    data-testid={`module-open-${name}`}
                    title={t('browser.overview.module_open')}
                    to={moduleRoute(projectId, module.name ?? '')}
                >
                    {name}
                </Link>
            ) : (
                <span className={cx(shared.valueText, shared.ellipsis, styles.moduleName)} title={name}>{name}</span>
            )}
            {compileOnly && (
                <Tag
                    className={shared.chipTag}
                    data-testid={`module-compile-only-${name}`}
                    title={t('browser.overview.module_compile_only_hint')}
                >
                    {t('browser.overview.module_compile_only_tag')}
                </Tag>
            )}
            <span className={cx(shared.ellipsis, shared.valueText, styles.modulePath)} title={module.path}>
                {module.path}
            </span>
        </>
    )
}

/**
 * One module of the project, as its {@code rules.xml} declares it.
 *
 * A declaration whose path is a pattern stands for the files it matched. Those are the modules a reader
 * opens, so they are shown from the start; the switcher folds them away when the list is in the way.
 */
const ModuleRow = ({ declaration, module, modulesDefault, projectId }: { declaration?: ModuleDeclaration | undefined, module: ProjectModule, modulesDefault?: boolean | undefined, projectId?: string | undefined }) => {
    const { t } = useTranslation('repository')
    const { styles, cx } = useStyles()
    const [open, setOpen] = useState(true)
    const compileOnly = declaration?.webstudioConfiguration?.compileThisModuleOnly === true
    const filter = declaration?.methodFilter
    const matched = module.modules
    const testId = module.path ?? module.name
    const toggleTitle = t(open ? 'browser.overview.modules_matched_hide' : 'browser.overview.modules_matched_show')
    return (
        <>
            <li className={styles.moduleRow} data-testid={`module-${testId}`}>
                {matched && matched.length > 0 ? (
                    <Tooltip title={toggleTitle}>
                        <Button
                            aria-expanded={open}
                            aria-label={toggleTitle}
                            className={styles.moduleToggle}
                            data-testid={`module-matched-${testId}`}
                            icon={open ? <DownOutlined /> : <RightOutlined />}
                            onClick={() => setOpen(shown => !shown)}
                            size="small"
                            type="text"
                        />
                    </Tooltip>
                ) : (
                    // The place of the switcher is kept, so every row starts where the others do.
                    <span className={styles.moduleSwitcherSpace} data-testid={matched ? `module-unmatched-${testId}` : undefined} />
                )}
                <ModuleCells compileOnly={compileOnly} module={module} modulesDefault={modulesDefault} projectId={projectId} />
            </li>
            {/* The module's own method filter, declared in rules.xml alongside it. */}
            {filter && (
                <li className={cx(styles.moduleRow, styles.moduleFilter)} data-testid={`module-filter-${testId}`}>
                    <span className={styles.moduleSwitcherSpace} />
                    <FilterPanel compact filter={filter} />
                </li>
            )}
            {open && matched?.map(matchedModule => (
                <li
                    key={matchedModule.path ?? matchedModule.name}
                    className={cx(styles.moduleRow, styles.matchedModule)}
                    data-testid={`module-matched-item-${matchedModule.path ?? matchedModule.name}`}
                >
                    <span className={styles.moduleSwitcherSpace} />
                    {/* The engine gives every module a pattern matched the flag the pattern declares. */}
                    <ModuleCells compileOnly={compileOnly} module={matchedModule} projectId={projectId} />
                </li>
            ))}
        </>
    )
}

/**
 * The editable fields of one declared module: its name, its rules-root path (which may be a pattern) and
 * whether opening it compiles it alone.
 */
const ModuleFields = ({ module, onChange, testId }: {
    module: ModuleDeclaration
    onChange: (module: ModuleDeclaration) => void
    testId: string
}) => {
    const { t } = useTranslation('repository')
    const { styles } = useStyles()
    return (
        <div className={styles.moduleFields}>
            <Input
                className={styles.moduleNameField}
                data-testid={testId}
                onChange={event => onChange({ ...module, name: event.target.value })}
                placeholder={t('browser.overview.module_name')}
                size="small"
                value={module.name}
            />
            <Input
                data-testid={`${testId}-path`}
                onChange={event => onChange({ ...module, path: event.target.value })}
                placeholder={t('browser.overview.module_path')}
                size="small"
                value={module.path}
            />
            <Checkbox
                checked={module.webstudioConfiguration?.compileThisModuleOnly === true}
                className={styles.moduleCompileOnly}
                data-testid={`${testId}-compile-only`}
                title={t('browser.overview.module_compile_only_hint')}
                onChange={event => onChange({
                    ...module,
                    webstudioConfiguration: { compileThisModuleOnly: event.target.checked },
                })}
            >
                {t('browser.overview.module_compile_only')}
            </Checkbox>
        </div>
    )
}

/** What tells the projects a dependency of the project can name. A local project has no repository of its own. */
interface DependentProject {
    name: string
    repository: string
    branch: string
    local: boolean
}

/**
 * The names of the projects a dependency of the project can name.
 *
 * A project of its own repository counts only when the branch of the project holds it. The server tells them,
 * by the exact name of the branch. A project of another repository counts on any branch, so the projects the
 * tree lists are enough. Every project counts for a local project.
 *
 * A deleted project and a project named as the project itself are left out.
 */
const dependencyCandidates = async ({ name, repository, branch, local }: DependentProject): Promise<string[]> => {
    const [own, index] = await Promise.all([
        local
            ? []
            : getProjects(
                { unpaged: true, fields: 'name', repositories: [repository], branch },
                { throwError: true, suppressErrorPages: true }
            ).then(page => page.content),
        getProjectIndex(),
    ])
    const others = index.projects.filter(candidate =>
        candidate.status !== ProjectStatus.Deleted && (local || repositoryFacetOf(candidate) !== repository))
    const names = new Set([...own, ...others].map(candidate => candidate.name))
    names.delete(name)
    return [...names].sort((left, right) => left.localeCompare(right))
}

/**
 * The dependency pointing at the project, or at none once the project is cleared. A dependency without a project is
 * a library, which includes no project automatically, so it drops the flag its hidden checkbox can no longer clear.
 */
export const withProject = (dependency: DeclaredDependency, name?: string): DeclaredDependency => ({
    ...dependency,
    name: name ?? '',
    autoIncluded: !!name && dependency.autoIncluded,
})

/**
 * The editable fields of one declared dependency, on one line: the project it points at, chosen from the
 * other projects, the Maven coordinates it names, and the auto-included flag of a project. A dependency with
 * coordinates and no project is a library.
 */
const DependencyFields = ({ dependency, names, onChange, testId }: {
    dependency: DeclaredDependency
    names: string[]
    onChange: (dependency: DeclaredDependency) => void
    testId: string
}) => {
    const { t } = useTranslation('repository')
    const { styles } = useStyles()
    // The declared project keeps its place in the list even if the workspace no longer has it.
    const options = [...new Set([...names, dependency.name].filter(Boolean))].map(name => ({ label: name, value: name }))
    return (
        <div className={styles.dependencyFields}>
            <Select
                allowClear
                className={styles.dependencySelect}
                data-testid={testId}
                onChange={value => onChange(withProject(dependency, value))}
                options={options}
                placeholder={t('browser.overview.dependency_name')}
                showSearch={{ optionFilterProp: 'label' }}
                size="small"
                value={dependency.name || undefined}
            />
            <Input
                className={styles.dependencySelect}
                data-testid={`${testId}-maven`}
                onChange={event => onChange({ ...dependency, mavenArtifact: event.target.value || undefined })}
                placeholder={t('browser.overview.dependency_maven_artifact')}
                size="small"
                value={dependency.mavenArtifact ?? ''}
            />
            {dependency.name && (
                <Checkbox
                    checked={dependency.autoIncluded}
                    data-testid={`${testId}-auto`}
                    onChange={event => onChange({ ...dependency, autoIncluded: event.target.checked })}
                >
                    {t('browser.overview.dependency_auto_included')}
                </Checkbox>
            )}
        </div>
    )
}

/**
 * Applies a change to the OpenAPI settings of a draft. A mode alone keeps the draft alive so the toggle
 * works before a file is picked; the serializer drops a configuration that names no file or module.
 */
const editOpenApi = (
    current: RulesDescriptor,
    editDraft: (change: Partial<RulesDescriptor>) => void,
    change: Partial<NonNullable<RulesDescriptor['openapi']>>
) => {
    const next = { ...current.openapi, ...change }
    const hasValue = [next.path, next.modelModuleName, next.algorithmModuleName].some(value => value?.trim())
        || next.mode !== undefined
    editDraft({ openapi: hasValue ? next : undefined })
}

/** The includes and excludes of a method filter, each an editable list; empties drop the filter. */
const EditableFilter = ({ filter, onChange }: { filter: MethodFilter | undefined, onChange: (filter: MethodFilter | undefined) => void }) => {
    const { t } = useTranslation('repository')
    const { styles } = useStyles()
    const includes = filter?.includes ?? []
    const excludes = filter?.excludes ?? []
    const update = (next: MethodFilter) =>
        onChange(next.includes.length === 0 && next.excludes.length === 0 ? undefined : next)
    return (
        <div className={styles.filterPanel}>
            <div className={styles.filterColumn}>
                <span className={styles.filterEditLabel}><LoginOutlined /> {t('browser.overview.exposed_includes')}</span>
                <EditableStringList items={includes} onChange={values => update({ includes: values, excludes })} testId="edit-include" />
            </div>
            <div className={styles.filterColumn}>
                <span className={styles.filterEditLabel}><LogoutOutlined /> {t('browser.overview.exposed_excludes')}</span>
                <EditableStringList items={excludes} onChange={values => update({ includes, excludes: values })} testId="edit-exclude" />
            </div>
        </div>
    )
}

/**
 * A method filter as one panel of two columns — the includes beside the excludes — each a list of
 * patterns, rather than a scatter of chips.
 */
const FilterPanel = ({ filter, compact }: { filter: MethodFilter, compact?: boolean }) => {
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    const column = (icon: ReactNode, labelKey: string, patterns: string[]) => (
        <div className={styles.filterColumn}>
            <span className={cx(shared.microLabel, styles.dependencyLabel)}>{icon} {t(labelKey)}</span>
            <ul className={cx(shared.linedList, styles.filterValues)}>
                {patterns.map(pattern => <li key={pattern} className={cx(shared.valueText, shared.linedItem)}>{pattern}</li>)}
            </ul>
        </div>
    )
    return (
        <div className={cx(styles.filterPanel, compact && styles.filterPanelCompact)}>
            {filter.includes.length > 0 && column(<LoginOutlined />, 'browser.overview.exposed_includes', filter.includes)}
            {filter.excludes.length > 0 && column(<LogoutOutlined />, 'browser.overview.exposed_excludes', filter.excludes)}
        </div>
    )
}

/** What rules.xml declares for each module, indexed by its rules-root path. */
const declarationsByPath = (declarations: ModuleDeclaration[]): Record<string, ModuleDeclaration> =>
    Object.fromEntries(declarations.filter(module => module.path).map(module => [module.path, module]))

/**
 * What a descriptor section reads and edits: the working copy shown, and how a change lands in the draft.
 *
 * <p>`namesClash` tells that the edit generates the rules and the data types into modules of one name, which the
 * save refuses.
 */
interface DescriptorEditor {
    editing: boolean
    shown: RulesDescriptor
    namesClash: boolean
    editDraft: (change: Partial<RulesDescriptor>) => void
}

/**
 * The rules.xml of a project as the overview edits it: read on mount and on reload, edited as a working
 * copy, and written back with everything the editor does not manage preserved.
 *
 * Editing is only offered once the file has been read — a failed read must not let a save overwrite a
 * real rules.xml from an empty base, silently dropping everything it declared.
 *
 * An edit under way ends only by its own Save or Cancel: nothing it does reaches the project before the
 * save, and a reload of the same project refreshes the read view underneath it without dropping it.
 */
const useRulesDescriptor = (project: Project, reloadToken: number | undefined, onSaved: () => void) => {
    const { t } = useTranslation('repository')
    const { notification } = App.useApp()
    const [rules, setRules] = useState<RulesDescriptor>(EMPTY_RULES_DESCRIPTOR)
    const [fileExists, setFileExists] = useState(false)
    // The paths of the files of the project, read with the descriptor: they say whether rules.xml is there, and the
    // OpenAPI section picks a specification from them.
    const [files, setFiles] = useState<string[]>([])
    const [state, setState] = useState<'loading' | 'ready' | 'error'>('loading')
    const [editing, setEditing] = useState(false)
    const [draft, setDraft] = useState<RulesDescriptor>(EMPTY_RULES_DESCRIPTOR)
    const [saving, setSaving] = useState(false)
    // The OpenAPI specification picked from the file system, waiting for the save that writes it into the
    // project: until a save takes it, cancelling the edit leaves the project as it was.
    const [stagedUpload, setStagedUpload] = useState<File | null>(null)
    // The projects a dependency can be chosen from, read while editing.
    const [projectNames, setProjectNames] = useState<string[]>([])
    // The project the descriptor on screen belongs to; another one starts from nothing, the same one is
    // only refreshed.
    const readFor = useRef<string | null>(null)
    // How many saves have written this descriptor, so a read that started before one can tell that its
    // text is older than what is now in the file.
    const saves = useRef(0)
    // Whether the shown descriptor is being replaced by a fresh read of the same project.
    const [refreshing, setRefreshing] = useState(false)

    /** Leaves the edit: the file it staged goes with it, since only a save ever writes one. */
    const endEditing = () => {
        setEditing(false)
        setStagedUpload(null)
    }

    useEffect(() => {
        let cancelled = false
        // Re-reading the same project keeps what is already shown: dropping back to the loading state would
        // take the Edit and Migrate buttons away and put them back, which reads as a flicker, not as
        // progress. The reload the re-read belongs to shows itself over the whole project.
        const sameProject = readFor.current === project.id
        if (!sameProject) {
            readFor.current = project.id
            setState('loading')
            // Another project is another descriptor, so an edit of the previous one has nothing to save here.
            endEditing()
        }
        // The buttons keep their place through the re-read, but not their offer: an edit started here would
        // take its draft from the descriptor about to be replaced and save it back over the newer one. An
        // edit already under way keeps both draft and offer — it ends by its own Save or Cancel, and is
        // saved over the base it was started from; a text this read brings while the save runs is dropped,
        // so the base can never move under a save.
        setRefreshing(sameProject)
        const savesAtRead = saves.current
        // The first read of a project may take what its page kept; reading it again asks the server.
        readProjectFiles(project.id, { fresh: sameProject })
            .then(nodes => {
                // The files are kept even when rules.xml cannot be read: the OpenAPI section still finds a
                // specification among them. Only a failed listing clears them.
                const paths = nodes.filter(node => node.type === 'file').map(node => node.path)
                if (!cancelled) {
                    setFiles(paths)
                }
                return paths.includes('rules.xml')
            }, (e: unknown) => {
                if (!cancelled) {
                    setFiles([])
                }
                throw e
            })
            .then(async exists => {
                const xml = exists ? await readFileText(project.id, 'rules.xml', { fresh: sameProject }) : ''
                if (cancelled) {
                    return
                }
                if (saves.current === savesAtRead) {
                    setFileExists(exists)
                    setRules(parseRulesDescriptor(xml))
                }
                setState('ready')
                setRefreshing(false)
            })
            .catch(() => {
                if (!cancelled) {
                    setRules(EMPTY_RULES_DESCRIPTOR)
                    setState('error')
                    setRefreshing(false)
                }
            })
        return () => { cancelled = true }
    }, [project.id, reloadToken])

    const editDraft = (change: Partial<RulesDescriptor>) => setDraft(previous => ({ ...previous, ...change }))

    // The projects a dependency can name are read again when the project moves to another branch during the
    // edit, and an answer for an earlier branch is dropped.
    const { name, repository, branch } = project
    const local = project.status === ProjectStatus.Local
    useEffect(() => {
        if (!editing) {
            return undefined
        }
        let cancelled = false
        setProjectNames([])
        dependencyCandidates({ name, repository, branch, local })
            .then(names => {
                if (!cancelled) {
                    setProjectNames(names)
                }
            })
            .catch((error: unknown) => {
                errorHandler.logError(error instanceof Error ? error : new Error(String(error)))
            })
        return () => { cancelled = true }
    }, [editing, name, repository, branch, local])

    const startEditing = () => {
        setDraft(rules)
        setEditing(true)
    }

    /**
     * Writes the picked OpenAPI specification into the project, and says whether the save may go on.
     *
     * Only a file the draft still names is written: a later pick replaced it, and writing it anyway would
     * leave the project with a specification nothing refers to.
     */
    const writeStagedUpload = async (): Promise<boolean> => {
        if (stagedUpload === null || draft.openapi?.path !== stagedUpload.name) {
            return true
        }
        try {
            await uploadFile(project.id, '', stagedUpload, stagedUpload.name)
            return true
        } catch (e) {
            notification.error({ title: t('browser.overview.openapi_upload_failed'), description: errorMessage(e) })
            return false
        }
    }

    const saveEditing = async () => {
        setSaving(true)
        try {
            if (!await writeStagedUpload()) {
                return
            }
            const xml = serializeRulesDescriptor(draft)
            await writeRootFile(project.id, 'rules.xml', xml, fileExists ? 'overwrite' : 'create')
            // The file now says what this save wrote, so a read that started before it is answering a
            // question this save has answered better: its text is dropped rather than put back. A save
            // that failed wrote nothing, and leaves the read that was in flight to answer.
            saves.current += 1
            // Adopt the saved text at once, so the read view shows it without waiting for the reload and a
            // second save writes over the file that now exists rather than re-creating it from nothing.
            setRules(draft)
            setFileExists(true)
            endEditing()
            onSaved()
        } catch (e) {
            notification.error({ title: t('browser.overview.save_failed'), description: errorMessage(e) })
        } finally {
            setSaving(false)
        }
    }

    // What a module declares — its method filter, whether it compiles on its own — is in the file rather
    // than in the resolved module, so it is indexed by path and shown on the row it belongs to.
    const declaredModules = useMemo(() => declarationsByPath(rules.moduleDeclarations), [rules.moduleDeclarations])

    const shown = editing ? draft : rules
    // Refused only where the edit makes the names one, as the server refuses them: names saved so stay editable.
    const editor: DescriptorEditor = { editing, shown, namesClash: makesOneModule(rules.openapi, shown.openapi), editDraft }
    return {
        state,
        refreshing,
        editing,
        saving,
        fileExists,
        files,
        projectNames,
        declaredModules,
        editor,
        startEditing,
        cancelEditing: endEditing,
        saveEditing,
        staged: stagedUpload,
        stageUpload: (file: File) => setStagedUpload(file),
    }
}

/**
 * Whether the project can be brought to the current rules.xml conventions, and the action that does it.
 *
 * <p>A project whose workbooks sit in the root has no rules.xml; writing one would switch module discovery
 * to the {@code rules/}/{@code tests/} patterns and lose those workbooks, so a migrate — which moves them
 * under {@code rules/} first — is offered and is required before the descriptor can be edited. A project
 * that already has a rules.xml is offered a migrate only when it would actually be rewritten.
 */
const useProjectMigration = (project: Project, reloadToken: number | undefined, onMigrated: () => void) => {
    const { t } = useTranslation('repository')
    const { modal } = App.useApp()
    const canWrite = project.capabilities?.canWrite ?? false
    const { migration, migrating, run } = useDescriptorMigration(project.id, canWrite, reloadToken, onMigrated)

    // The root workbooks must move under rules/ before a rules.xml exists, so editing is blocked until then.
    const mustMigrateBeforeEditing = migration.rulesXml.movableRootModules.length > 0
    // A rewrite that would turn undeclared workbooks into modules is refused by the server. The button is
    // shown but disabled, so the reason stays visible without firing a doomed request.
    const blockedModules = migration.rulesXml.newModules
    const migrationBlocked = blockedModules.length > 0
    const rewriteHint = mustMigrateBeforeEditing
        ? 'browser.overview.migrate_before_edit'
        : 'browser.overview.migrate_rewrite_hint'
    const migrateTooltip = migrationBlocked
        ? t('browser.overview.migrate_blocked', { modules: blockedModules.join(', ') })
        : t(rewriteHint)

    const migrate = () => {
        if (migrationBlocked) {
            return
        }
        modal.confirm({
            title: t('browser.overview.migrate'),
            content: mustMigrateBeforeEditing
                ? t('browser.overview.migrate_move_confirm', { count: migration.rulesXml.movableRootModules.length })
                : t('browser.overview.migrate_rewrite_confirm'),
            okText: t('browser.overview.migrate'),
            onOk: () => run('rulesXml', t('browser.overview.migrate_failed')),
        })
    }

    return {
        canMigrate: migration.rulesXml.migratable,
        mustMigrateBeforeEditing,
        migrationBlocked,
        migrating,
        migrate,
        migrateTooltip,
    }
}

/** The banner naming who holds the project locked, with the unlock at hand for whoever may use it. */
const LockBanner = ({ project, onUnlock }: { project: Project, onUnlock: () => void }) => {
    useDateFormats()
    const { t } = useTranslation('repository')
    const { styles } = useStyles()
    if (!project.lockInfo) {
        return null
    }
    return (
        <div className={styles.lockBanner}>
            <LockOutlined />
            <span>
                {t('browser.locked_by', {
                    by: project.lockInfo.lockedBy,
                    at: formatDateTime(project.lockInfo.lockedAt) ?? project.lockInfo.lockedAt,
                })}
            </span>
            {project.capabilities?.canUnlock && (
                <Button className={styles.lockUnlock} icon={<UnlockOutlined />} onClick={onUnlock} size="small" type="text">
                    {t('browser.overview.unlock')}
                </Button>
            )}
        </div>
    )
}

/** The description of the project, as rules.xml declares it. */
const DescriptionSection = ({ editor }: { editor: DescriptorEditor }) => {
    const { t } = useTranslation('repository')
    const { styles } = useStyles()
    const { editing, shown, editDraft } = editor
    if (!editing && !shown.description) {
        return null
    }
    return (
        <Section icon={<FileTextOutlined />} title={t('browser.overview.description')}>
            {editing
                ? (
                    <Input.TextArea
                        data-testid="edit-description"
                        onChange={event => editDraft({ description: event.target.value })}
                        rows={3}
                        value={shown.description}
                    />
                )
                : <p className={styles.description}>{shown.description}</p>}
        </Section>
    )
}

/**
 * The modules: the declared ones are edited only when rules.xml declares them; when they are auto-discovered
 * (empty rules.xml) they are shown read-only, since editing entries the engine derives makes no sense.
 */
const ModulesSection = ({ declaredModules, editor, modules, modulesDefault, hasRulesXml, projectId }: {
    declaredModules: Record<string, ModuleDeclaration>
    editor: DescriptorEditor
    modules: ProjectModule[]
    modulesDefault: boolean
    hasRulesXml: boolean
    projectId: string
}) => {
    const { t } = useTranslation('repository')
    const { styles } = useStyles()
    const { editing, shown, editDraft } = editor
    // Modules can be edited only when rules.xml declares them. Auto-discovered ones (empty rules.xml) are
    // resolved by the engine, so they stay read-only even while the rest of the descriptor is edited.
    const modulesEditable = hasRulesXml && !modulesDefault
    const asDeclarations = editing && modulesEditable
    if (!editing && modules.length === 0) {
        return null
    }
    return (
        <Section
            hint={!editing && modulesDefault ? t('browser.overview.default_hint') : undefined}
            hintTestId="modules-default"
            icon={<ProductOutlined />}
            title={t('browser.overview.modules', { count: asDeclarations ? shown.moduleDeclarations.length : modules.length })}
        >
            {asDeclarations
                ? (
                    // The declared modules — name and rules-root — are edited; each keeps its own
                    // method filter, and the engine resolves any wildcard after the save.
                    <EditableList
                        items={shown.moduleDeclarations}
                        newItem={() => ({ name: '', path: '' })}
                        onChange={moduleDeclarations => editDraft({ moduleDeclarations })}
                        renderItem={(module, set, id) => <ModuleFields module={module} onChange={set} testId={id} />}
                        testId="edit-module"
                    />
                )
                : (
                    <>
                        {editing && (
                            <Alert
                                data-testid="modules-readonly"
                                style={{ marginBottom: 8 }}
                                title={t('browser.overview.modules_auto_note')}
                                type="info"
                            />
                        )}
                        <ul className={styles.moduleRows}>
                            {modules.map(module => (
                                <ModuleRow
                                    key={module.path ?? module.name}
                                    declaration={module.path ? declaredModules[module.path] : undefined}
                                    module={module}
                                    modulesDefault={modulesDefault}
                                    projectId={projectId}
                                />
                            ))}
                        </ul>
                    </>
                )}
        </Section>
    )
}

/** The version patterns, with the full pattern description a dialog away. */
const VersionPatternsSection = ({ editor, onHelp }: { editor: DescriptorEditor, onHelp: () => void }) => {
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { cx } = useStyles()
    const { editing, shown, editDraft } = editor
    if (!editing && shown.versionPatterns.length === 0) {
        return null
    }
    return (
        <Section
            helpLabel={t('browser.overview.pattern_help_open')}
            helpTestId="pattern-help-open"
            icon={<SwapOutlined />}
            onHelp={onHelp}
            title={t('browser.overview.version_patterns')}
        >
            {editing
                ? (
                    <EditableStringList
                        items={shown.versionPatterns}
                        onChange={versionPatterns => editDraft({ versionPatterns })}
                        testId="edit-version-pattern"
                    />
                )
                : (
                    <ul className={shared.linedList}>
                        {shown.versionPatterns.map(pattern => (
                            <li key={pattern} className={cx(shared.valueText, shared.linedItem)}>{pattern}</li>
                        ))}
                    </ul>
                )}
        </Section>
    )
}

/** The properties file name processor class, when the project names one. */
const ProcessorSection = ({ editor }: { editor: DescriptorEditor }) => {
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    const { editing, shown, editDraft } = editor
    if (!editing && !shown.propertiesFileNameProcessor) {
        return null
    }
    return (
        <Section icon={<FunctionOutlined />} title={t('browser.overview.properties_processor')}>
            {editing
                ? (
                    <Input
                        data-testid="edit-processor"
                        onChange={event => editDraft({ propertiesFileNameProcessor: event.target.value })}
                        value={shown.propertiesFileNameProcessor ?? ''}
                    />
                )
                : <code className={cx(shared.valueText, styles.pattern)}>{shown.propertiesFileNameProcessor}</code>}
        </Section>
    )
}

/** The methods the project exposes when deployed, as its method filter declares them. */
const ExposedMethodsSection = ({ editor }: { editor: DescriptorEditor }) => {
    const { t } = useTranslation('repository')
    const { editing, shown, editDraft } = editor
    if (!editing && !shown.exposedMethods) {
        return null
    }
    return (
        <Section
            hint={t(editing ? 'browser.overview.exposed_hint_edit' : 'browser.overview.exposed_hint')}
            hintTestId="exposed-methods-hint"
            icon={<CodeOutlined />}
            title={t('browser.overview.exposed_methods')}
        >
            {editing
                ? <EditableFilter filter={shown.exposedMethods} onChange={exposedMethods => editDraft({ exposedMethods })} />
                : shown.exposedMethods && <FilterPanel filter={shown.exposedMethods} />}
        </Section>
    )
}

/** The projects this one depends on — the declared list while editing — and the projects using it. */
const DependenciesSection = ({ editor, dependsOn, usedBy, libraries, projectNames }: {
    editor: DescriptorEditor
    dependsOn: ProjectDependency[]
    usedBy: ProjectDependency[]
    libraries: string[]
    projectNames: string[]
}) => {
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    const { editing, shown, editDraft } = editor
    if (!editing && dependsOn.length === 0 && usedBy.length === 0 && libraries.length === 0) {
        return null
    }
    return (
        <Section icon={<ApartmentOutlined />} title={t('browser.overview.dependencies')}>
            {editing
                ? (
                    // Editing the declared depends-on; used-by is derived from other projects
                    // and is not part of this file.
                    <EditableList
                        items={shown.dependencies}
                        newItem={() => ({ name: '', autoIncluded: false })}
                        onChange={dependencies => editDraft({ dependencies })}
                        testId="edit-dependency"
                        renderItem={(dependency, set, id) => (
                            <DependencyFields dependency={dependency} names={projectNames} onChange={set} testId={id} />
                        )}
                    />
                )
                : (
                    <div className={styles.dependencyGroups}>
                        {dependsOn.length > 0 && (
                            <div className={styles.dependencyColumn}>
                                <span className={cx(shared.microLabel, styles.dependencyLabel)}>
                                    <ExportOutlined /> {t('browser.overview.depends_on')}
                                </span>
                                <DependencyList deps={dependsOn} />
                            </div>
                        )}
                        {usedBy.length > 0 && (
                            <div className={styles.dependencyColumn}>
                                <span className={cx(shared.microLabel, styles.dependencyLabel)}>
                                    <ImportOutlined /> {t('browser.overview.used_by')}
                                </span>
                                <DependencyList deps={usedBy} />
                            </div>
                        )}
                        {libraries.length > 0 && (
                            <div className={styles.dependencyColumn}>
                                <span className={cx(shared.microLabel, styles.dependencyLabel)}>
                                    <CodeOutlined /> {t('browser.overview.libraries')}
                                </span>
                                <LibraryList libraries={libraries} />
                            </div>
                        )}
                    </div>
                )}
        </Section>
    )
}

/**
 * The classpath (source path) entries. Declared entries are edited; the engine defaults (an empty
 * classpath) are shown read-only, since editing entries the engine derives makes no sense — a library is
 * added by dropping its file in the standard folder instead.
 */
const SourcesSection = ({ editor, sources, sourcesDefault, hasRulesXml }: {
    editor: DescriptorEditor
    sources: string[]
    sourcesDefault: boolean
    hasRulesXml: boolean
}) => {
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { cx } = useStyles()
    const { editing, shown, editDraft } = editor
    // Editable only when rules.xml declares its own classpath. The engine defaults (no rules.xml, or one
    // with an empty classpath) stay read-only even while the rest of the descriptor is edited.
    const sourcesEditable = hasRulesXml && !sourcesDefault
    if (!editing && sources.length === 0) {
        return null
    }
    return (
        <Section
            hint={!editing && sourcesDefault ? t('browser.overview.sources_default_hint') : undefined}
            hintTestId="sources-default"
            icon={<FolderOutlined />}
            title={t('browser.overview.sources')}
        >
            {editing && sourcesEditable
                ? (
                    // Editing the file's own declared classpath entries.
                    <EditableStringList items={shown.sources} onChange={values => editDraft({ sources: values })} testId="edit-source" />
                )
                : (
                    <>
                        {editing && (
                            <Alert
                                data-testid="sources-readonly"
                                style={{ marginBottom: 8 }}
                                title={t('browser.overview.sources_auto_note')}
                                type="info"
                            />
                        )}
                        <ul className={shared.linedList}>
                            {sources.map(source => (
                                <li key={source} className={cx(shared.valueText, shared.linedItem)}>{source}</li>
                            ))}
                        </ul>
                    </>
                )}
        </Section>
    )
}

/** The files of the project an OpenAPI specification can be picked from. */
const isOpenApiFile = (path: string): boolean => /\.(json|yaml|yml)$/i.test(path)

/**
 * The names the engine reads a specification from without being told to, in the order it looks for them.
 *
 * <p>A descriptor naming one of these for reconciliation says no more than the engine does by itself, so the
 * model drops the block when it is written — and a project whose specification is one of these declares
 * nothing, while reading it all the same.
 */
const DEFAULT_OPENAPI_FILES = ['openapi.yaml', 'openapi.yml', 'openapi.json']

/**
 * The OpenAPI settings, edited in place the way the legacy editor configured them: the specification is
 * picked from the project files or from the file system, and the mode says whether the project is
 * validated against it or its tables are generated from it. The module names only matter for generation,
 * so they only show for it.
 *
 * A specification picked from the file system reaches the project with the save that keeps it, not with
 * the picking.
 */
const OpenApiSection = ({ editor, projectId, files: projectFiles, staged, onPicked, canWrite, onWritten }: {
    editor: DescriptorEditor
    projectId: string
    /**
     * The paths of the files of the project, read with the descriptor whenever the project reloads: writing the
     * specification adds the very file the section looks for, and rules.xml, read again by then, need not name it.
     */
    files: string[]
    staged: File | null
    onPicked: (file: File) => void
    canWrite: boolean
    onWritten: () => void
}) => {
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    const { editing, shown, editDraft } = editor
    // What a specification can be picked from, and what says whether a project declaring nothing still has one the
    // engine reads.
    const files = useMemo(() => projectFiles.filter(isOpenApiFile), [projectFiles])
    const openApi = useOpenApiActions(projectId, onWritten)

    // What the engine reads: the block the descriptor declares, or the file it falls back to without one.
    const byDefault = shown.openapi ? undefined : DEFAULT_OPENAPI_FILES.find(name => files.includes(name))
    const effective: DescriptorOpenApi | undefined = shown.openapi
        ?? (byDefault === undefined ? undefined : { path: byDefault, mode: 'RECONCILIATION' })

    // A project that declares no specification still has the section, so long as the reader may write one:
    // writing the specification the rules answer to is how a project comes to have one at all, and it was
    // the first thing the old dialog offered. A reader who cannot write is shown nothing to act on.
    if (!editing && !effective && !canWrite) {
        return null
    }

    const mode = shown.openapi?.mode ?? 'RECONCILIATION'
    const modeLabel = (labelKey: string, hintKey: string) => (
        <span className={styles.openapiModeOption}>
            {t(labelKey)}
            <Tooltip title={t(hintKey)}>
                <InfoCircleOutlined className={styles.sectionHint} />
            </Tooltip>
        </span>
    )

    const pick = (file: File) => {
        onPicked(file)
        editOpenApi(shown, editDraft, { path: file.name })
    }

    // A picked file is not in the project yet, so it is offered beside the ones that are.
    const pickable = staged !== null && !files.includes(staged.name)
        ? [...files, staged.name].sort((left, right) => left.localeCompare(right))
        : files

    const row = (label: string, value: string) => (
        <div className={styles.openapiRow}>
            <dt className={shared.microLabel}>{label}</dt>
            <dd className={cx(shared.valueText, styles.openapiValue)}>{value}</dd>
        </div>
    )
    const editRow = (label: string, value: ReactNode) => (
        <div className={styles.openapiEditRow}>
            <dt className={cx(shared.microLabel, styles.openapiEditLabel)}>{label}</dt>
            <dd className={styles.openapiEditValue}>{value}</dd>
        </div>
    )
    // The rules and the data types are generated into a module each, so one name for both is refused where it is
    // entered, under both fields, as the Editor refused it.
    const namesFault = editor.namesClash ? t('browser.overview.openapi_names_same') : null
    const moduleRow = (testId: string, label: string, value: string, onChange: (value: string) => void) =>
        editRow(label, (
            <>
                <Input data-testid={testId} onChange={event => onChange(event.target.value)} size="small" value={value} />
                <FieldError message={namesFault} testId={`${testId}-error`} />
            </>
        ))

    const actions = canWrite && !editing
        ? (
            <>
                <OpenApiActions
                    onGenerate={() => void openApi.generateTables(effective ?? {})}
                    onWrite={() => void openApi.writeSchema()}
                    openapi={effective}
                    running={openApi.running}
                />
                {openApi.generationDialog}
            </>
        )
        : undefined

    const readOnlyView = effective
        ? (
            <dl className={styles.openapi}>
                {effective.path && row(t('browser.overview.openapi_path'), effective.path)}
                {effective.mode && row(t('browser.overview.openapi_mode'), t(effective.mode === 'GENERATION'
                    ? 'browser.overview.openapi_generation'
                    : 'browser.overview.openapi_reconciliation'))}
                {effective.algorithmModuleName
                    && row(t('browser.overview.openapi_algorithm'), effective.algorithmModuleName)}
                {effective.modelModuleName && row(t('browser.overview.openapi_model'), effective.modelModuleName)}
            </dl>
        )
        : <span className={shared.microLabel} data-testid="openapi-none">{t('browser.overview.openapi_none')}</span>

    return (
        <Section
            action={actions}
            hint={!editing && byDefault !== undefined ? t('browser.overview.openapi_by_default') : undefined}
            hintTestId="openapi-by-default"
            icon={<ApiOutlined />}
            title={t('browser.overview.openapi')}
        >
            {editing
                ? (
                    <dl className={styles.openapi}>
                        {editRow(t('browser.overview.openapi_path'), (
                            <span className={styles.openapiFileRow}>
                                <Select
                                    allowClear
                                    className={styles.openapiFileSelect}
                                    data-testid="edit-openapi-path"
                                    options={pickable.map(file => ({ label: file, value: file }))}
                                    placeholder={t('browser.overview.openapi_pick')}
                                    showSearch={{ optionFilterProp: 'label' }}
                                    size="small"
                                    value={shown.openapi?.path || undefined}
                                    // Clearing the file removes the whole configuration: without a
                                    // specification the mode and the modules stand for nothing.
                                    onChange={path => (path
                                        ? editOpenApi(shown, editDraft, { path })
                                        : editDraft({ openapi: undefined }))}
                                />
                                <Upload
                                    accept=".json,.yaml,.yml"
                                    beforeUpload={file => { pick(file); return false }}
                                    showUploadList={false}
                                >
                                    <Tooltip title={t('browser.overview.openapi_upload')}>
                                        <Button
                                            aria-label={t('browser.overview.openapi_upload')}
                                            data-testid="edit-openapi-upload"
                                            icon={<UploadOutlined />}
                                            size="small"
                                        />
                                    </Tooltip>
                                </Upload>
                            </span>
                        ))}
                        {editRow(t('browser.overview.openapi_mode'), (
                            <Segmented
                                data-testid="edit-openapi-mode"
                                onChange={value => editOpenApi(shown, editDraft, { mode: value as OpenApiMode })}
                                size="small"
                                value={mode}
                                options={[
                                    { label: modeLabel('browser.overview.openapi_reconciliation', 'browser.overview.openapi_reconciliation_hint'), value: 'RECONCILIATION' },
                                    { label: modeLabel('browser.overview.openapi_generation', 'browser.overview.openapi_generation_hint'), value: 'GENERATION' },
                                ]}
                            />
                        ))}
                        {mode === 'GENERATION' && (
                            <>
                                {moduleRow('edit-openapi-algorithm', t('browser.overview.openapi_algorithm'), shown.openapi?.algorithmModuleName ?? '', algorithmModuleName => editOpenApi(shown, editDraft, { algorithmModuleName }))}
                                {moduleRow('edit-openapi-model', t('browser.overview.openapi_model'), shown.openapi?.modelModuleName ?? '', modelModuleName => editOpenApi(shown, editDraft, { modelModuleName }))}
                            </>
                        )}
                    </dl>
                )
                : readOnlyView}
        </Section>
    )
}

/**
 * The identity of the project on the right: status, where it lives, its last change and its tags.
 *
 * A project that can only be read, downloaded from the Maven repository, has no status of the workspace: it tells
 * the coordinates it was downloaded by instead.
 */
const MetaColumn = ({ project, repoLabel, repoType, supportsBranches, canEditTags, tagsContent, tagsAction, onChanged, onBranchSwitching, busy }: {
    project: Project
    repoLabel: string
    repoType?: string | undefined
    supportsBranches: boolean
    canEditTags: boolean
    tagsContent: ReactNode
    tagsAction: ReactNode
    onChanged: () => void | Promise<unknown>
    onBranchSwitching?: ((busy: boolean) => void) | undefined
    busy: boolean
}) => {
    useDateFormats()
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { styles } = useStyles()
    const tags = Object.entries(project.tags ?? {})
    const date = formatDateTime(project.modifiedAt)
    const coordinates = project.readOnly ? mavenArtifactOf(project.id) : undefined

    const metaRow = (label: string, value: ReactNode, action?: ReactNode) => (
        <div className={styles.metaRow}>
            <div className={styles.metaLabelRow}>
                <span className={shared.microLabel}>{label}</span>
                {action}
            </div>
            <div className={styles.metaValue}>{value}</div>
        </div>
    )

    return (
        <div className={styles.right} data-testid="overview-right">
            <dl className={styles.meta}>
                {!project.readOnly && metaRow(t('browser.overview.status'), (
                    // The project's own screen phrases a status its own way — see STATUS_META.
                    <StatusPill status={project.status} />
                ))}
                {metaRow(t('browser.overview.repository'), <RepoBadge className={styles.metaMuted} name={repoLabel} type={repoType} />)}
                {coordinates && metaRow(
                    t('maven:view.coordinates'),
                    <ValueText data-testid="overview-coordinates">{coordinates}</ValueText>
                )}
                {project.path && metaRow(t('browser.overview.path'), <ValueText>{project.path}</ValueText>)}
                {supportsBranches && project.branch && metaRow(t('browser.overview.branch'), (
                    <BranchSwitcher
                        currentBranch={project.branch}
                        currentBranchDefault={project.branchDefault}
                        currentBranchProtected={project.branchProtected}
                        data-testid="overview-branch"
                        disabled={busy}
                        onBusyChange={onBranchSwitching}
                        onSwitched={onChanged}
                        projectId={project.id}
                        repositoryId={project.repository}
                    />
                ))}
                {project.revision && metaRow(
                    t('browser.overview.revision'),
                    <ValueText>{shortRevision(project.revision)}</ValueText>,
                    // The shown value is shortened, so copying hands over the whole one.
                    <Typography.Text
                        className={styles.copyAction}
                        copyable={{
                            text: project.revision,
                            tooltips: [t('browser.overview.copy_revision'), t('browser.overview.revision_copied')],
                        }}
                    />
                )}
                {(project.modifiedBy || date) && metaRow(t('browser.overview.last_change'), (
                    <>
                        {project.modifiedBy}
                        {date && <div className={styles.metaSub}>{date}</div>}
                    </>
                ))}
                {project.comment && metaRow(t('browser.overview.comment'), (
                    <GitCommitMessage className={styles.metaMuted} message={project.comment} />
                ))}
                {(tags.length > 0 || canEditTags) && metaRow(
                    t('browser.overview.tags'),
                    tagsContent,
                    tagsAction
                )}
            </dl>
        </div>
    )
}

interface OverviewPanelProps {
    project: Project
    repoLabel: string
    repoType?: string | undefined
    supportsBranches?: boolean
    onUnlock: () => void
    /**
     * Called after the project switched to another branch, so the workspace reloads it. The promise it
     * returns says when the reloaded project is on screen.
     */
    onChanged?: () => void | Promise<unknown>
    /** Whether a branch switch — request and reload — is running, so the project can be marked busy. */
    onBranchSwitching?: ((busy: boolean) => void) | undefined
    /**
     * Whether the project is already busy with an operation of its own, so this tab offers no second one.
     * The veil over the project takes the clicks, but not the keyboard, which reaches the branch switcher.
     */
    busy?: boolean
    /** Bumped when the project reloads, so the descriptor text is read from rules.xml again. */
    reloadToken?: number
}

/**
 * The project Overview tab: the lock state, and identity metadata on the right, with
 * descriptive sections on the left. Every section and metadata field is driven by the project model and
 * omitted entirely when it has no value — no placeholders or dashes. Depends-on and used-by entries link
 * to the referenced projects.
 */
export const OverviewPanel = ({
    project,
    repoLabel,
    repoType,
    supportsBranches = true,
    onUnlock,
    onChanged,
    onBranchSwitching,
    busy = false,
    reloadToken,
}: OverviewPanelProps) => {
    const { styles } = useStyles()
    const { t } = useTranslation('repository')
    const [patternHelpOpen, setPatternHelpOpen] = useState(false)
    const descriptor = useRulesDescriptor(project, reloadToken, () => onChanged?.())
    const migration = useProjectMigration(project, reloadToken, () => onChanged?.())

    const canWrite = project.capabilities?.canWrite ?? false
    // Tags live in a project file, so the right to edit them is the right to write the project.
    const canEditTags = canWrite
    const { action: tagsAction, content: tagsContent } = useProjectTags({
        canEdit: canEditTags,
        onSaved: () => onChanged?.(),
        projectId: project.id,
        tags: project.tags ?? {},
    })
    // The sections turn into fields off the edit alone, so an edit under way always keeps the toolbar
    // that ends it: a re-read that fails, a migration that becomes due or a write right lost in between
    // must not stand the user in a form with no Save and no Cancel.
    const editBar = descriptor.editing || (canWrite && descriptor.state === 'ready')
    return (
        <div className={styles.panel} data-testid="overview-panel">
            <div className={styles.left} data-testid="overview-left">
                {editBar && (
                    <div className={styles.editBar}>
                        {(descriptor.editing || !migration.mustMigrateBeforeEditing) && (
                            <EditToolbar
                                disabled={migration.migrating}
                                disabledEdit={descriptor.refreshing}
                                // A draft generating into one module for both is refused under the names, not saved.
                                disabledSave={descriptor.editor.namesClash}
                                editing={descriptor.editing}
                                labels={{ edit: t('browser.overview.edit'), save: t('browser.overview.save'), cancel: t('browser.overview.cancel') }}
                                onCancel={descriptor.cancelEditing}
                                onEdit={descriptor.startEditing}
                                onSave={() => void descriptor.saveEditing()}
                                saving={descriptor.saving}
                                testId="overview"
                            />
                        )}
                        {migration.canMigrate && !descriptor.editing && (
                            <MigrateButton
                                disabled={migration.migrationBlocked || descriptor.refreshing}
                                label={t('browser.overview.migrate')}
                                loading={migration.migrating}
                                onClick={migration.migrate}
                                testId="overview-migrate"
                                tooltip={migration.migrateTooltip}
                            />
                        )}
                    </div>
                )}
                {descriptor.state === 'error' && (
                    <Alert
                        showIcon
                        data-testid="overview-descriptor-error"
                        title={t('browser.overview.descriptor_read_failed')}
                        type="warning"
                    />
                )}
                <LockBanner onUnlock={onUnlock} project={project} />
                <DescriptionSection editor={descriptor.editor} />
                <ModulesSection
                    declaredModules={descriptor.declaredModules}
                    editor={descriptor.editor}
                    hasRulesXml={descriptor.fileExists}
                    modules={project.descriptor?.modules ?? []}
                    modulesDefault={project.descriptor?.modulesDefault ?? false}
                    projectId={project.id}
                />
                <VersionPatternsSection editor={descriptor.editor} onHelp={() => setPatternHelpOpen(true)} />
                <ProcessorSection editor={descriptor.editor} />
                <ExposedMethodsSection editor={descriptor.editor} />
                <DependenciesSection
                    dependsOn={project.dependencies ?? []}
                    editor={descriptor.editor}
                    libraries={project.libraries ?? []}
                    projectNames={descriptor.projectNames}
                    usedBy={project.usedBy ?? []}
                />
                {/* Sources and OpenAPI sit at the very bottom, below what the project is made of. */}
                <SourcesSection
                    editor={descriptor.editor}
                    hasRulesXml={descriptor.fileExists}
                    sources={project.descriptor?.sources ?? []}
                    sourcesDefault={project.descriptor?.sourcesDefault ?? false}
                />
                <OpenApiSection
                    canWrite={canWrite}
                    editor={descriptor.editor}
                    files={descriptor.files}
                    onPicked={descriptor.stageUpload}
                    onWritten={() => onChanged?.()}
                    projectId={project.id}
                    staged={descriptor.staged}
                />
            </div>
            <MetaColumn
                busy={busy}
                canEditTags={canEditTags}
                onBranchSwitching={onBranchSwitching}
                onChanged={() => onChanged?.()}
                project={project}
                repoLabel={repoLabel}
                repoType={repoType}
                supportsBranches={supportsBranches}
                tagsAction={tagsAction}
                tagsContent={tagsContent}
            />
            <PropertiesPatternHelpModal onClose={() => setPatternHelpOpen(false)} open={patternHelpOpen} />
        </div>
    )
}
