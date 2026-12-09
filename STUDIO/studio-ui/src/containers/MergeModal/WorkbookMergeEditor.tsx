import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import {
    Alert,
    Button,
    Flex,
    Modal,
    Popover,
    Space,
    Spin,
    Tabs,
    Typography,
} from 'antd'
import {
    QuestionCircleOutlined,
} from '@ant-design/icons'
import { useTranslation } from 'react-i18next'
import {
    getConflictWorkbook,
    mergeConflictWorkbook,
    PALETTE_CONFLICT,
} from '../../services/compare'
import { errorMessage } from '../../utils/errorMessage'
import { openConflictCompareWindow } from '../projects/compare'
import { basename } from '../projects/projectPaths'
import { sidesOf, useCellStyles } from '../ComparePage/ComparisonPanes.styles'
import { ColumnTitles } from './MergeColumns'
import type { Side } from './textMerge'
import type {
    ConflictSheet,
    ConflictWorkbook,
    MergedWorkbook,
} from './types'
import {
    choicesOf,
    decisionOf,
    decisionsOf,
    isByCells,
    isConflicting,
    isWhole,
    progressOf,
    type CellDecisions,
    type WorkbookDecisions,
} from './workbookMerge'
import {
    type CellMarks,
    type Decide,
    type ChooseCells,
    SheetLabel,
    SheetTables,
    WholeSheetPart,
    Legend,
    PalettePart,
} from './WorkbookMergeParts'

interface WorkbookMergeEditorProps {
    projectId: string
    /** The conflicted workbook, by its path. */
    filePath: string
    /** The workbook as it was merged here before: the editor starts from its conflicts and the decisions made. */
    merged?: MergedWorkbook | undefined
    /** What names your and their version beside the titles of their columns, such as their branches. */
    versionLabels?: Partial<Record<Side, React.ReactNode>> | undefined
    /** Takes the merged workbook once every conflict is resolved. */
    onApply: (merged: MergedWorkbook) => void
    onCancel: () => void
}

/**
 * Merges a conflicted workbook in place, table by table, laid out as the merge of a text file is: your version on the
 * left, the result in the middle and their version on the right.
 *
 * The workbook is shown sheet by sheet, each sheet with conflicts on a tab of its own. What only one branch changed,
 * and what both changed in ways the merge combines, is merged already and not shown. A table both branches changed in
 * ways the merge cannot combine is a conflict: the user takes it whole from your version, from their version, or from
 * the base version, without the changes of either branch. A sheet whose conflict lies outside its tables is taken whole the same
 * way, and the comparison of the workbook tells what each branch changed in it. Any conflicting sheet can be taken
 * whole at once.
 *
 * A table only some cells of which conflict comes merged cell by cell: the result shows it with the cells only one
 * branch changed merged, and the user chooses the version of each conflicting cell or of the whole table, or types the
 * value of any cell in the cell itself. Taking the table whole stays possible.
 *
 * The workbook is merged on the server once every conflict is resolved. A merge still under way when the window
 * closes is dropped.
 */
export const WorkbookMergeEditor: React.FC<WorkbookMergeEditorProps> = ({
    projectId,
    filePath,
    merged: earlier,
    versionLabels,
    onApply,
    onCancel,
}) => {
    const { t } = useTranslation()
    // A workbook merged here before is shown as it was: the versions of a conflict do not change.
    const [workbook, setWorkbook] = useState<ConflictWorkbook | null>(earlier?.workbook ?? null)
    const [decisions, setDecisions] = useState<WorkbookDecisions>(earlier?.decisions ?? {})
    const [cellDecisions, setCellDecisions] = useState<CellDecisions>(earlier?.cellDecisions ?? {})
    const [error, setError] = useState<string | null>(null)
    const [applyError, setApplyError] = useState<string | null>(null)
    const [applying, setApplying] = useState(false)
    // The sheet shown, and the table shown on each sheet of tables, from 0.
    const [picked, setPicked] = useState<string>()
    const [shownTables, setShownTables] = useState<Record<string, number>>({})
    const open = useRef(true)
    // The marks of the changed cells are read once for every table the editor draws. They are kept by their class
    // names, which stay the same while the theme does, so a table not decided again is not drawn again.
    const { styles: cellStyles } = useCellStyles()
    const { changedFrame, conflict, restyled, merged, chosen, edited, picked: pickedMark } = cellStyles
    const { openTop, openRight, openBottom, openLeft } = cellStyles
    const marks = useMemo<CellMarks>(() => ({
        changedFrame,
        conflict,
        restyled,
        merged,
        chosen,
        edited,
        picked: pickedMark,
        sides: sides => sidesOf({ openTop, openRight, openBottom, openLeft }, sides),
    }), [changedFrame, conflict, restyled, merged, chosen, edited, pickedMark, openTop, openRight, openBottom, openLeft])

    useEffect(() => {
        open.current = true
        return () => {
            open.current = false
        }
    }, [])

    useEffect(() => {
        if (earlier) {
            return undefined
        }
        let cancelled = false
        getConflictWorkbook(projectId, filePath)
            .then(answer => {
                if (!cancelled) {
                    setWorkbook(answer)
                }
            })
            .catch((readError: unknown) => {
                if (!cancelled) {
                    setError(errorMessage(readError) || t('merge:workbook.load_failed'))
                }
            })
        return () => {
            cancelled = true
        }
    }, [projectId, filePath, earlier, t])

    const progress = useMemo(() => workbook && progressOf(workbook, decisions, cellDecisions),
        [workbook, decisions, cellDecisions])
    const resolved = !!progress && progress.resolved === progress.count
    // A sheet the merge takes by itself leaves nothing to look at or decide, so only the conflicts are gone through.
    const sheets = useMemo(() => workbook?.sheets.filter(isConflicting) ?? [], [workbook])
    // The editor opens on the first conflicting sheet, and each sheet on its first conflicting table.
    const sheet = sheets.find(item => item.name === picked) ?? sheets[0]
    const tableOf = (item: ConflictSheet) => Math.min(shownTables[item.name] ?? 0, item.tables.length - 1)
    const shownTable = sheet && !isWhole(sheet) ? sheet.tables[tableOf(sheet)] : undefined
    const compare = useCallback(() => openConflictCompareWindow(projectId, filePath), [projectId, filePath])
    const showTable = useCallback((name: string, index: number) => {
        setShownTables(current => ({ ...current, [name]: index }))
    }, [])

    // One function for every conflict, so a table redraws only when its own decision changes.
    const decide = useCallback<Decide>((id, side) => {
        setApplyError(null)
        setDecisions(current => {
            const next = { ...current }
            if (side) {
                next[id] = side
            } else {
                delete next[id]
            }
            return next
        })
    }, [])

    // One function for every table merged cell by cell, so a table redraws only when its own choices change.
    const chooseCells = useCallback<ChooseCells>((id, choose) => {
        setApplyError(null)
        setCellDecisions(current => ({ ...current, [id]: choose(choicesOf(current, id)) }))
    }, [])

    const apply = async () => {
        if (!workbook || !resolved) {
            return
        }
        setApplying(true)
        setApplyError(null)
        try {
            const { whole, byCells } = decisionsOf(workbook, decisions, cellDecisions)
            const file = await mergeConflictWorkbook(projectId, filePath, whole, byCells)
            // Every decision is kept, the ones a sheet taken whole stands for included, for Edit to show them again.
            if (open.current) {
                onApply({ file, decisions, cellDecisions, workbook })
            }
        } catch (mergeError: unknown) {
            setApplyError(errorMessage(mergeError) || t('merge:workbook.apply_failed'))
        } finally {
            setApplying(false)
        }
    }

    // Whether a table of the workbook is merged cell by cell, which the result lets the reader edit.
    const editable = !!shownTable && isByCells(shownTable, decisions)

    return (
        <Modal
            centered
            destroyOnHidden
            open
            onCancel={onCancel}
            // The three columns take the width of the window. The tables scroll inside the dialog, under the titles
            // of the columns, which keeps its buttons within the window.
            // A wide table scrolls in its own column, so the dialog scrolls down alone: the gutters of the columns
            // reach a little past its edges, which would give it a scroll across that moves nothing.
            styles={{ body: { maxHeight: '72vh', overflowY: 'auto', overflowX: 'hidden' } }}
            width="96vw"
            footer={(
                <Flex align="center" gap="small" justify="space-between">
                    {/* A merge the server refuses is told beside Apply, in sight however far the tables scroll. */}
                    {applyError
                        ? <Alert showIcon data-testid="workbook-merge-apply-error" title={applyError} type="error" />
                        : (
                            <Typography.Text data-testid="workbook-merge-progress" type="secondary">
                                {progress && t('merge:editor.progress', progress)}
                            </Typography.Text>
                        )}
                    <Space>
                        <Button onClick={onCancel}>{t('merge:buttons.cancel')}</Button>
                        <Button
                            data-testid="workbook-merge-apply"
                            disabled={!resolved}
                            loading={applying}
                            onClick={apply}
                            type="primary"
                        >
                            {t('merge:editor.apply')}
                        </Button>
                    </Space>
                </Flex>
            )}
            title={(
                <Flex vertical gap="small">
                    <Space size={4}>
                        {t('merge:workbook.title', { name: basename(filePath) })}
                        <Popover
                            placement="bottomLeft"
                            title={t('merge:workbook.legend')}
                            trigger="click"
                            content={(
                                <Legend
                                    testId="workbook-merge-legend"
                                    rows={[[
                                        { key: 'conflict', frame: marks.conflict, label: t('merge:workbook.legend_conflict') },
                                        { key: 'merged', frame: marks.merged, label: t('merge:workbook.legend_merged') },
                                        { key: 'chosen', frame: marks.chosen, label: t('merge:workbook.legend_chosen') },
                                        { key: 'edited', frame: marks.edited, label: t('merge:workbook.legend_edited') },
                                    ], [
                                        { key: 'changed', frame: marks.changedFrame, label: t('merge:workbook.legend_changed') },
                                        { key: 'restyled', frame: marks.restyled, label: t('merge:workbook.legend_restyled') },
                                    ]]}
                                />
                            )}
                        >
                            <Button
                                aria-label={t('merge:workbook.legend')}
                                data-testid="workbook-merge-legend-open"
                                icon={<QuestionCircleOutlined />}
                                size="small"
                                type="text"
                            />
                        </Popover>
                    </Space>
                    <ColumnTitles
                        versionLabels={versionLabels}
                        resultHint={editable
                            ? <Typography.Text type="secondary">{t('merge:workbook.edit_hint')}</Typography.Text>
                            : undefined}
                    />
                </Flex>
            )}
        >
            {error && <Alert showIcon data-testid="workbook-merge-error" title={error} type="error" />}
            {!error && !workbook && <Spin description={t('merge:workbook.loading')} />}
            {workbook && (
                <Flex vertical gap="small">
                    {/* The palette belongs to the whole workbook, so it stands above the sheets. */}
                    {workbook.palette && (
                        <PalettePart decision={decisionOf(decisions, PALETTE_CONFLICT)} onDecide={decide} />
                    )}
                    <Tabs
                        activeKey={sheet?.name ?? ''}
                        onChange={setPicked}
                        items={sheets.map(item => ({
                            key: item.name,
                            label: <SheetLabel cellDecisions={cellDecisions} decisions={decisions} sheet={item} />,
                            children: isWhole(item)
                                ? (
                                    <WholeSheetPart
                                        decision={decisionOf(decisions, item.name)}
                                        onCompare={compare}
                                        onDecide={decide}
                                        sheet={item}
                                    />
                                )
                                : (
                                    <SheetTables
                                        cellDecisions={cellDecisions}
                                        decisions={decisions}
                                        index={tableOf(item)}
                                        marks={marks}
                                        onChooseCells={chooseCells}
                                        onDecide={decide}
                                        onGo={showTable}
                                        sheet={item}
                                    />
                                ),
                        }))}
                    />
                </Flex>
            )}
        </Modal>
    )
}

export default WorkbookMergeEditor
