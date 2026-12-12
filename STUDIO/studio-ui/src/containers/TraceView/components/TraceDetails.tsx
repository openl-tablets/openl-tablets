import React, { useEffect, useMemo, useState } from 'react'
import { Spin, Empty, Alert, Card } from 'antd'
import { useTranslation } from 'react-i18next'
import { useTraceStore } from 'store'
import traceService from 'services/traceService'
import type { DebugFrameView, MessageDescription, StepInputsView } from 'types/trace'
import TraceParameters, { SingleParameter } from './TraceParameters'
import TraceTableView from './TraceTableView'
import SpreadsheetGrid from './SpreadsheetGrid'
import DecisionPanel from './DecisionPanel'
import CopyJsonButton from './CopyJsonButton'
import { useStyles } from './TraceDetails.styles'
import { errorMessage } from 'utils/errorMessage'

/**
 * Component for displaying trace errors/warnings.
 */
/** Map a message severity to the matching Ant Design Alert type. */
const alertType = (severity: MessageDescription['severity']): 'error' | 'warning' | 'info' => {
    if (severity === 'ERROR') {
        return 'error'
    }
    if (severity === 'WARNING') {
        return 'warning'
    }
    return 'info'
}

const TraceErrors: React.FC<{ errors?: MessageDescription[] | undefined }> = ({ errors }) => {
    const { t } = useTranslation('trace')
    const { styles } = useStyles()

    if (!errors || errors.length === 0) {
        return null
    }

    return (
        <Card className={styles.errorsCard} size="small" title={t('details.errors')}>
            {/* Two messages may tell the same summary at the same place: a message is keyed by its place. */}
            {errors.map((error, index) => (
                <Alert
                    key={`${index}-${error.summary}`}
                    showIcon
                    style={{ marginBottom: 8 }}
                    title={error.summary}
                    type={alertType(error.severity)}
                    description={
                        <>
                            {error.detail && <div>{error.detail}</div>}
                            {error.sourceLocation && (
                                <div className={styles.errorLocation}>
                                    {error.sourceLocation}
                                </div>
                            )}
                        </>
                    }
                />
            ))}
        </Card>
    )
}

/**
 * What a focused step shows: its cell, the values its formula consumed, its own returned value and its own errors.
 *
 * The cell address comes from the live step outline of the owning frame. A static cell is absent there, so the step
 * inputs, which address every cell including static ones, stand in for it.
 */
const stepDetailsOf = (owner: DebugFrameView | undefined, ref: string, step: StepInputsView | null) => ({
    cell: owner?.steps?.find(s => s.ref === ref)?.cell ?? step?.cell ?? undefined,
    parameters: step?.inputs ?? undefined,
    result: step?.result ?? undefined,
    errors: step?.errors ?? undefined,
})

/**
 * Right panel: the selected stack frame's table and frozen variables.
 *
 * In the simple mode a clicked step keeps its own identity here: the panel is titled by the step, shows
 * the step's inputs and result, and renders the step's OWNING table with its cell highlighted — never
 * the frame the suspension happens to be paused in.
 */
const TraceDetails: React.FC = () => {
    const { t } = useTranslation('trace')
    const { styles, cx } = useStyles()
    const frames = useTraceStore(s => s.frames)
    const selectedFrameIndex = useTraceStore(s => s.selectedFrameIndex)
    const variables = useTraceStore(s => s.variables)
    const variablesLoading = useTraceStore(s => s.variablesLoading)
    const advanced = useTraceStore(s => s.advanced)
    const focus = useTraceStore(s => (s.advanced ? null : s.simpleFocus))
    const projectId = useTraceStore(s => s.projectId)
    const stackVersion = useTraceStore(s => s.stackVersion)
    const unreached = useTraceStore(s => !s.advanced && s.simpleUnreached)
    // The element the details scroll in, of which the traced table draws only the rows in sight.
    const [scroller, setScroller] = useState<HTMLDivElement | null>(null)

    // Context is shown alongside the input parameters. Memoized so the parameter tree and its copy button
    // keep a stable prop reference and don't re-render on every unrelated store change.
    const allParameters = useMemo(() => {
        const parameters = variables?.parameters
        const context = variables?.context ?? undefined
        return context ? [...(parameters || []), context] : parameters
    }, [variables])

    // A focused step is presented from its owning table's frame: the deepest published frame of that
    // table anchors the traced-table view, the step's cell highlight, and the step-inputs fetch.
    const ownerIndex = useMemo(() => {
        if (!focus) {
            return -1
        }
        for (let i = frames.length - 1; i >= 0; i -= 1) {
            const candidate = frames[i]
            if (candidate?.uri === focus.ownerUri && candidate.instance === focus.ownerInstance) {
                return i
            }
        }
        return -1
    }, [focus, frames])

    // A focused step is self-contained: its inputs in the formula's own terms ($LimitIndex, MaxLimit,
    // currentFinancialData…), its own returned value, and its cell address all come from one endpoint —
    // the heavy frame-variables payload is never fetched. Re-fetched on every settle since a later stop
    // records more values.
    const [stepInputs, setStepInputs] = useState<StepInputsView | null>(null)
    const [stepInputsLoading, setStepInputsLoading] = useState(false)
    // Why the values of the focused step could not be read: told in their place, never shown as a step without any.
    const [stepInputsFailure, setStepInputsFailure] = useState<string | null>(null)
    useEffect(() => {
        setStepInputsFailure(null)
        if (!focus || !projectId || ownerIndex < 0) {
            setStepInputs(null)
            setStepInputsLoading(false)
            return undefined
        }
        let cancelled = false
        // Drop the previous step's payload before the new fetch: during the loading window its cell would
        // otherwise still drive highlightCell (a wrong cell briefly lit), and its inputs/result stay stale.
        setStepInputs(null)
        setStepInputsLoading(true)
        traceService.getStepInputs(projectId, ownerIndex, focus.ref)
            .then(step => {
                if (!cancelled) setStepInputs(step)
            })
            .catch((error: unknown) => {
                if (!cancelled) {
                    setStepInputs(null)
                    setStepInputsFailure(errorMessage(error))
                }
            })
            .finally(() => {
                if (!cancelled) setStepInputsLoading(false)
            })
        return () => {
            cancelled = true
        }
    }, [focus, projectId, ownerIndex, stackVersion])

    // The run started for a business-view click stopped before the clicked row: nothing of the row can be
    // shown, only why the run stopped — the errors of the frame it stopped in. A run that ended with an error
    // and no frame left reports it in the window's error banner.
    if (unreached) {
        return (
            <div className={cx(styles.scroller, styles.body)} data-testid="debug-details-not-reached">
                <Alert
                    showIcon
                    description={t('details.notReachedHint')}
                    title={t('details.notReached')}
                    type="warning"
                />
                {variablesLoading ? (
                    <div className={styles.detailsCentered}>
                        <Spin description={t('loadingDetails')} />
                    </div>
                ) : (
                    <TraceErrors errors={variables?.errors} />
                )}
            </div>
        )
    }

    // A business-view click clears the frame while it re-runs to the target, so the previous (often the
    // throwing child) table is not held on screen. Show a spinner for that window instead of "no selection".
    if (selectedFrameIndex === null) {
        if (variablesLoading) {
            return (
                <div className={cx(styles.scroller, styles.body, styles.detailsCentered)} data-testid="debug-details-loading">
                    <Spin description={t('loadingDetails')} />
                </div>
            )
        }
        return (
            <div className={cx(styles.scroller, styles.body, styles.detailsCentered)}>
                <Empty
                    description={t('details.noSelection')}
                    image={Empty.PRESENTED_IMAGE_SIMPLE}
                />
            </div>
        )
    }

    const frame = frames[selectedFrameIndex]
    const result = variables?.result ?? undefined
    const errors = variables?.errors

    const stepView = focus && ownerIndex >= 0 ? focus : null
    // A focused step is presented like the classic trace presented a spreadsheet cell, sharpened to the
    // step itself: the Parameters are the values its formula consumed and the Result is the step's own
    // returned value (already named `return`) — both from the single step-inputs payload.
    // Only the advanced view shows a title, and it never has a focused step (focus is forced to null there),
    // so the title is always the frame's name — never a step label.
    const title = frame?.name
    const tableIndex = stepView ? ownerIndex : selectedFrameIndex
    // A focused step shows its own error — the step the run failed on carries it — so clicking the failing
    // step explains why it failed, not only the whole table's frame, like the advanced view shows both.
    const {
        cell: highlightCell,
        parameters: shownParameters,
        result: shownResult,
        errors: shownErrors,
    } = stepView
        ? stepDetailsOf(frames[ownerIndex], stepView.ref, stepInputs)
        : { cell: undefined, parameters: allParameters, result, errors }
    const hasErrors = (shownErrors?.length ?? 0) > 0
    // A focused step is self-contained from step-inputs; only the frame view waits on the variables payload.
    const loadingDetails = stepView ? stepInputsLoading : variablesLoading
    const stepFailed = stepView !== null && stepInputsFailure !== null

    return (
        <div ref={setScroller} className={styles.scroller} data-testid="debug-details">
            <div className={styles.body}>
                {/* The business view already names the rule in the tree; a title here would just duplicate it. */}
                {advanced && title && <span className={styles.frameTitle}>{title}</span>}
                {/* Parameters and Result/Errors come first, so they stay reachable above a large traced table.
                    A failed frame or step has no return value — show the error in Result's place instead of an
                    empty Result plus a second Errors block below the table (same layout in both views). */}
                {loadingDetails && (
                    <div className={styles.detailsCentered}>
                        <Spin description={t('loadingDetails')} />
                    </div>
                )}
                {!loadingDetails && stepFailed && (
                    <Alert
                        showIcon
                        description={stepInputsFailure}
                        title={t('details.stepFailed')}
                        type="error"
                    />
                )}
                {!loadingDetails && !stepFailed && (
                    <>
                        <TraceParameters
                            copyButton={<CopyJsonButton data={shownParameters} tooltipKey="copy.parameters" />}
                            emptyText={t('details.noParameters')}
                            parameters={shownParameters}
                            title={t('details.parameters')}
                        />
                        {hasErrors ? (
                            <TraceErrors errors={shownErrors} />
                        ) : (
                            <SingleParameter
                                copyButton={<CopyJsonButton data={shownResult} tooltipKey="copy.result" />}
                                emptyText={t('details.noResult')}
                                parameter={shownResult}
                                title={t('details.result')}
                            />
                        )}
                    </>
                )}
                {/* Source table: the owning table of a focused step (its cell highlighted), else the frame's. */}
                {/* The business view mutes everything but the highlighted calculation, like the legacy trace. */}
                <TraceTableView
                    dimOthers={!advanced}
                    frameIndex={tableIndex}
                    highlightCell={highlightCell}
                    scroller={scroller}
                />
                {!loadingDetails && (
                    <>
                        {/* The frame-level panels belong to the frame view; a focused step keeps its own
                            identity and shows only its inputs, result, and owning table. They are an advanced
                            detail: the business view already shows the steps and the decision breakdown in the
                            tree, so the extra grid/decision table below the traced table would just duplicate it. */}
                        {advanced && !stepView && frame?.kind === 'spreadsheet' && (
                            <SpreadsheetGrid
                                columns={variables?.gridColumns}
                                frameUri={frame.uri}
                                rows={variables?.gridRows}
                                steps={variables?.steps}
                            />
                        )}
                        {/* For decision tables, always offer the rule-fired breakpoint; the firing is
                            explained once a rule fires. */}
                        {advanced && !stepView && frame?.kind === 'decisionTable' && (
                            <DecisionPanel
                                decision={variables?.decision ?? null}
                                frameName={frame.name}
                                frameUri={frame.uri}
                                ruleNames={variables?.ruleNames ?? null}
                            />
                        )}
                    </>
                )}
            </div>
        </div>
    )
}

export default TraceDetails
