import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import { Tooltip } from 'antd'
import { useTheme } from 'antd-style'
import { ProjectStatus } from '../../constants/project'
import { COMPILE_RELEVANT_STATUSES } from '../../constants/projectStatusMeta'
import { useLiveProjectStatus } from '../../hooks/useLiveProjectStatus'
import { type ProjectCompileState, type ProjectCompileStatus } from '../../services/projectStatus'
import { compileColorsOf } from './projectsTheme'
import { useSharedStyles } from './sharedStyles'
import { useStyles } from './CompileIndicator.styles'

interface CompileDotProps {
    state: ProjectCompileState
    showLabel?: boolean
    testId?: string
    tooltip?: string
    /** What the chip says instead of the state's own name — "Compiling 3 of 12", say. */
    label?: string | undefined
}

export const getCompileTooltip = (
    status: ProjectCompileStatus | null | undefined,
    fallbackState: ProjectCompileState,
    t: TFunction<'repository'>
): string => {
    const messages = status?.compilation?.messages
    const parts: string[] = []
    if (messages && messages.errors > 0) {
        parts.push(t('browser.compile.error_count', { count: messages.errors }))
    }
    if (messages && messages.warnings > 0) {
        parts.push(t('browser.compile.warning_count', { count: messages.warnings }))
    }
    return parts.length > 0 ? parts.join(', ') : t(`browser.compile.${fallbackState}`)
}

/**
 * Whether a compile state is worth showing to the user: compilation in progress, or a result carrying
 * warnings or errors. A clean ({@code ok}) or not-yet-compiled ({@code idle}) project shows nothing.
 */
export const isNoteworthyCompileState = (state: ProjectCompileState): boolean =>
    state === 'compiling' || state === 'warnings' || state === 'errors' || state === 'cancelled'

/**
 * Presentational compilation indicator: a coloured state dot in a rounded pill (optionally labelled),
 * encoding the compile state by hue. The compiling state pulses. Carries no data-fetching of its own.
 */
export const CompileDot = ({ state, showLabel, testId, tooltip, label: told }: CompileDotProps) => {
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    const token = useTheme()
    const { t } = useTranslation('repository')
    const label = told ?? t(`browser.compile.${state}`)
    const title = tooltip ?? label
    return (
        <Tooltip title={title}>
            <span aria-label={title} className={showLabel ? styles.chip : styles.bare} data-testid={testId} role="img">
                <span
                    aria-hidden
                    className={cx(shared.stateDot, state === 'compiling' && styles.dotPulse)}
                    style={{ background: compileColorsOf(token)[state] }}
                />
                {showLabel && <span>{label}</span>}
            </span>
        </Tooltip>
    )
}

interface RowCompileDotProps {
    status: ProjectStatus
    compileStatus?: ProjectCompileStatus | undefined
}

interface LiveCompileDotProps {
    projectId: string
    branch: string | null
    status: ProjectStatus
    compileStatus?: ProjectCompileStatus | undefined
    /** When the read carrying {@code compileStatus} started; an older push gives way to it. */
    statusReadAt?: number | undefined
}

/**
 * Compile dot beside the name of the one open project. Seeded from the compile status the project
 * detail already carries and kept live on the project's own status channel — the same dot, by the
 * same rules, as the list rows show.
 */
export const LiveCompileDot = ({ projectId, branch, status, compileStatus, statusReadAt }: LiveCompileDotProps) => {
    const { t } = useTranslation('repository')
    const live = COMPILE_RELEVANT_STATUSES.has(status)
    const shown = useLiveProjectStatus(projectId, branch, live, compileStatus ?? null, statusReadAt)
    const state = live ? shown?.compileState ?? 'idle' : 'idle'
    if (!isNoteworthyCompileState(state)) {
        return null
    }
    return <CompileDot state={state} testId={`compile-dot-${projectId}`} tooltip={getCompileTooltip(shown, state, t)} />
}

/**
 * Compile dot for a list row. Purely presentational: the projects page response bootstraps the
 * state, and the screen keeps it live from its one workspace-wide status subscription — a row never
 * subscribes on its own.
 */
export const RowCompileDot = ({ status, compileStatus }: RowCompileDotProps) => {
    const { t } = useTranslation('repository')
    const live = COMPILE_RELEVANT_STATUSES.has(status)

    const state = live ? compileStatus?.compileState ?? 'idle' : 'idle'
    if (!isNoteworthyCompileState(state)) {
        return null
    }
    return <CompileDot state={state} tooltip={getCompileTooltip(compileStatus, state, t)} />
}
