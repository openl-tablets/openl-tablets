import React, { useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { Alert, Button, Empty, Flex, Pagination, Result, Space, Tag, Tooltip, Typography } from 'antd'
import { CheckOutlined, CloseOutlined, DownloadOutlined, SwapOutlined } from '@ant-design/icons'
import { useWindowVirtualizer } from '@tanstack/react-virtual'
import { useLaidOut } from 'hooks/useLaidOut'
import { ScreenMemory, useRemembered } from 'hooks/useRemembered'
import { useScrollMargin } from 'hooks/useScrollMargin'
import { useTranslation } from 'react-i18next'
import { ListTable, type ListTableColumn } from 'components/ListTable'
import { RunningCard } from 'components/RunningCard'
import { TableLink } from 'components/TableLink'
import {
    NumberFormatContext,
    type ReadLines,
    useValueStyles,
    ValueCell,
    valueLabel,
    type ValueStyles,
} from 'components/values/ParameterValues'
import { isComplexValue } from 'components/values/valueTree'
import { ALL_TESTS_ON_A_PAGE, TESTS_PAGE_SIZES } from 'constants/tests'
import {
    getTestCaseLines,
    getTestsSummary,
    getTestsSummaryWorkbook,
    readTestsSummary,
    XLSX_MEDIA_TYPE,
    type TestCaseValue,
    type TestsQuery,
} from 'services/execution'
import { isStillRunning } from 'services/taskResult'
import { isMissingExecution, isOutdatedExecution } from 'services/executionWindow'
import { savedTestsOptions } from 'store/settingsStore'
import type {
    TestAssertionResult,
    TestsSummary,
    TestStatus,
    TestTableResult,
    TestUnitResult,
} from 'types/execution'
import type { TraceParameterValue } from 'types/trace'
import { saveFile } from 'utils/download'
import { errorMessage } from 'utils/errorMessage'
import { isExactNumber } from 'utils/exactJson'
import { formatSmartNumber } from 'utils/smartNumber'
import { CompoundResultOption, CountSelect, FailuresOption } from './ResultOptions'
import { isFinished, useExecutionProgress, useQuietSpells } from './useExecutionProgress'
import { testsTopics } from './topics'
import { ExecutionErrors, ExecutionScreen, ExecutionWindowContext, nameOf, useStopExecution } from './ExecutionScreen'
import { useStyles as useScreenStyles } from './ExecutionScreen.styles'

const { Text, Title } = Typography

/** What the results say a case, or one comparison of it, ended as. */
const STATUS: Record<TestStatus, string> = {
    TR_OK: 'tests.passed',
    TR_NEQ: 'tests.failed',
    TR_EXCEPTION: 'tests.error',
}

/** The mark a comparison carries: a tick when the values matched, a cross when they did not. */
const StatusMark: React.FC<{ status: TestStatus, title: string }> = ({ status, title }) => (status === 'TR_OK'
    ? <Text title={title} type="success"><CheckOutlined /></Text>
    : <Text title={title} type="danger"><CloseOutlined /></Text>)

/** How many comparisons of a case did not match. */
const failureCount = (unit: TestUnitResult): number =>
    (unit.testAssertions ?? []).filter(assertion => assertion.status !== 'TR_OK').length

const showsExactly = ({ actualValue, expectedValue, actualLazy, expectedLazy }: TestAssertionResult): boolean => {
    if (actualLazy || expectedLazy || isComplexValue(actualValue) || isComplexValue(expectedValue)
        || isExactNumber(actualValue) || isExactNumber(expectedValue)) {
        return true
    }
    return typeof actualValue === 'number' && typeof expectedValue === 'number'
        && formatSmartNumber(actualValue) === formatSmartNumber(expectedValue)
}

/** The values of a test unit under the names of the columns they came from, context first. */
const inputsOf = (unit: TestUnitResult): TraceParameterValue[] =>
    [...(unit.contextParameters ?? []), ...(unit.parameters ?? [])]

/**
 * The columns of the results of one test table.
 *
 * A test table gives every case the same columns, so they are read from the first case that ran: what it was
 * given, and what the rule is expected to return. A case that failed also shows the value that was expected,
 * under the value that came out.
 *
 * A case that ended with an error compares nothing, so the compared values are read from the first case that
 * did compare something. Without that, a table whose first case threw would show no results at all.
 */
const columnsOf = (
    table: TestTableResult,
    compoundResult: boolean,
    t: (key: string) => string,
    readLines: ReadCaseLines,
    valueStyles: ValueStyles
): ListTableColumn<TestUnitResult>[] => {
    const units = table.testUnits ?? []
    const first = units[0]
    const inputs = first ? inputsOf(first) : []
    const assertions = units.find(unit => (unit.testAssertions ?? []).length > 0)?.testAssertions ?? []
    const key = table.tableId
    return [
        {
            key: 'id',
            fit: true,
            title: t('tests.id'),
            render: unit => (
                <Space size={4}>
                    <Text strong>{unit.id}</Text>
                    {!table.runTable && <StatusMark status={unit.status} title={t(STATUS[unit.status])} />}
                    {!table.runTable && failureCount(unit) > 0 && (
                        <Text strong type="danger">({failureCount(unit)})</Text>
                    )}
                </Space>
            ),
        },
        ...(units.some(unit => unit.description) ? [{
            key: 'description',
            title: t('tests.description'),
            render: (unit: TestUnitResult) => <Text type="secondary">{unit.description}</Text>,
        }] : []),
        ...inputs.map((input, index): ListTableColumn<TestUnitResult> => ({
            key: `input-${index}`,
            title: nameOf(input),
            render: unit => {
                const value = inputsOf(unit)[index]
                // The runtime context comes whole: only a value the case was given is read a level at a time.
                const parameter = index - (unit.contextParameters ?? []).length
                return (
                    <ValueCell
                        label={value ? valueLabel(value) : undefined}
                        lazy={value?.lazy ?? false}
                        path={`${key}-in-${unit.id}-${index}`}
                        readLines={readLines(table.tableId, unit.id, { of: 'parameter', index: parameter })}
                        styles={valueStyles}
                        value={value?.value}
                    />
                )
            },
        })),
        ...assertions.map((assertion, index): ListTableColumn<TestUnitResult> => ({
            key: `assertion-${index}`,
            // Two columns described alike are told apart by the fields they compare
            title: assertion.field
                ? `${assertion.description || t('tests.result')} (${assertion.field})`
                : assertion.description || t('tests.result'),
            render: unit => {
                const actual = unit.testAssertions?.[index]
                const failed = actual !== undefined && actual.status !== 'TR_OK'
                return (
                    <NumberFormatContext.Provider value={failed && showsExactly(actual) ? String : formatSmartNumber}>
                        <Space orientation="vertical" size={2}>
                            <Space align="start" size={4}>
                                {!table.runTable && actual && (
                                    <StatusMark status={actual.status} title={t(STATUS[actual.status])} />
                                )}
                                <ValueCell
                                    lazy={actual?.actualLazy ?? false}
                                    path={`${key}-out-${unit.id}-${index}`}
                                    readLines={readLines(table.tableId, unit.id, { of: 'assertion', index })}
                                    styles={valueStyles}
                                    value={actual?.actualValue}
                                />
                            </Space>
                            {failed && (
                                <Space align="start" size={4}>
                                    <Text type="secondary">{t('tests.expected')}</Text>
                                    <ValueCell
                                        lazy={actual.expectedLazy ?? false}
                                        path={`${key}-exp-${unit.id}-${index}`}
                                        readLines={readLines(table.tableId, unit.id, { of: 'expected', index })}
                                        styles={valueStyles}
                                        value={actual.expectedValue}
                                    />
                                </Space>
                            )}
                        </Space>
                    </NumberFormatContext.Provider>
                )
            },
        })),
        // A Run table states no expected values: what a case returned is its result, shown whether or not the
        // compound result is asked for.
        ...(compoundResult || table.runTable ? [{
            key: 'compound',
            title: table.runTable ? t('tests.result') : t('tests.compoundResult'),
            render: (unit: TestUnitResult) => (
                <Space align="start" size={4}>
                    {!table.runTable && <StatusMark status={unit.status} title={t(STATUS[unit.status])} />}
                    {/* A case that returned nothing to show, one that ended with an error, leaves the cell empty. */}
                    {unit.result && (
                        <ValueCell
                            label={valueLabel(unit.result)}
                            lazy={unit.result.lazy}
                            path={`${key}-whole-${unit.id}`}
                            readLines={readLines(table.tableId, unit.id, { of: 'result' })}
                            styles={valueStyles}
                            value={unit.result.value}
                        />
                    )}
                </Space>
            ),
        }] : []),
        ...(units.some(unit => (unit.errors ?? []).length > 0) ? [{
            key: 'errors',
            title: t('tests.error'),
            render: (unit: TestUnitResult) => <ExecutionErrors errors={unit.errors} />,
        }] : []),
    ]
}

/** Reads a value of a case of the run that has ended, a level at a time. */
type ReadCaseLines = (tableId: string, caseId: string, value: TestCaseValue) => ReadLines

/** How many cases of one test table are listed at a time. */
const CASES_PER_PAGE = 20

/** How tall the results of a table laid out with its cases in columns grow before they scroll inside. */
const TRANSPOSED_HEIGHT = '70vh'

/**
 * The results of the test units of one test table, laid out the way the table is written: a case to a row, or a
 * case to a column where the table is written transposed. The reader turns the results the other way round and back.
 *
 * A table lists its cases a page at a time, and the pager under it reaches the rest. A test table can hold
 * thousands of cases, and drawn at once, their rows are more than the browser can hold. It can compare thousands of
 * values in a case as well, so only the values in sight are drawn, the others as the reader scrolls to them.
 *
 * A table is drawn again only when what it shows changes: a choice of the reader is drawn once the results read
 * with it are there, not the moment it is made.
 */
const TestTable = React.memo<{
    table: TestTableResult
    projectId: string
    compoundResult: boolean
    readLines: ReadCaseLines
    /** The look of the values, read once by the window for every table it lists. */
    valueStyles: ValueStyles
    onOpenTable: (href: string) => boolean | void
    /** The reader turned the results of the table the other way round from how the table is written. */
    turned: boolean
    /** Turns the results of the table the other way round, or back. */
    onTurn: (tableId: string) => void
}>(function TestTable({ table, projectId, compoundResult, readLines, valueStyles, onOpenTable, turned, onTurn }) {
    const { t } = useTranslation('execution')
    // The page the reader turned to stays turned while the table is scrolled out of sight and back.
    const [page, setPage] = useRemembered(`${table.tableId}:cases-page`, () => 1)
    // The same columns for every page of the cases: the list keeps what it measured of them while the pages turn.
    const columns = useMemo(() => columnsOf(table, compoundResult, t, readLines, valueStyles),
        [compoundResult, readLines, t, table, valueStyles])
    const casesInColumns = (table.transposed ?? false) !== turned

    // A test table holds test cases; a Run table holds runs, because it states no expected values.
    const kind = table.runTable ? 'runs' : 'cases'
    const cases = table.numberOfTests === 0
        ? t(`tests.no_${kind}`)
        : t(`tests.${kind}`, { count: table.numberOfTests })
    const units = table.testUnits ?? []
    return (
        <Space orientation="vertical" size="small" style={{ width: '100%' }}>
            <Flex wrap align="baseline" gap="small">
                {/* The name carries the outcome of the whole table, green when every case passed. A Run table
                    states no expected values, so nothing there can pass or fail. A test table of a project the
                    tested one depends on opens in that project. */}
                <Title level={5} style={{ margin: 0 }}>
                    <TableLink
                        data-testid={`test-table-${table.tableId}`}
                        module={table.module}
                        onOpen={onOpenTable}
                        projectId={table.projectId ?? projectId}
                        tableId={table.tableId}
                        {...(!table.runTable && { type: table.numberOfFailures > 0 ? 'danger' : 'success' })}
                    >
                        {table.name}
                    </TableLink>
                </Title>
                <Tag>{cases}</Tag>
                {table.numberOfFailures > 0 && <Tag color="error">{table.numberOfFailures}</Tag>}
                {table.description && <Text type="secondary">{table.description}</Text>}
                {units.length > 0 && (
                    <Tooltip title={casesInColumns ? t('tests.casesInRows') : t('tests.casesInColumns')}>
                        <Button
                            aria-pressed={turned}
                            data-testid={`test-transpose-${table.tableId}`}
                            icon={<SwapOutlined />}
                            onClick={() => onTurn(table.tableId)}
                            size="small"
                            type={turned ? 'primary' : 'default'}
                        >
                            {t('tests.transpose')}
                        </Button>
                    </Tooltip>
                )}
            </Flex>
            {/* A table the screen is set to leave out keeps its name and its counts, and nothing more. The columns
                come from every case listed, so they stay the same from page to page. */}
            {units.length > 0 && (
                <NumberFormatContext.Provider value={formatSmartNumber}>
                    <ListTable<TestUnitResult>
                        columnsInSight
                        columns={columns}
                        data-testid={`test-results-${table.tableId}`}
                        maxHeight={casesInColumns ? TRANSPOSED_HEIGHT : undefined}
                        rowKey={unit => unit.id}
                        rows={units.slice((page - 1) * CASES_PER_PAGE, page * CASES_PER_PAGE)}
                        transposed={casesInColumns}
                    />
                </NumberFormatContext.Provider>
            )}
            {units.length > CASES_PER_PAGE && (
                <Pagination
                    align="end"
                    current={page}
                    data-testid={`test-cases-pagination-${table.tableId}`}
                    onChange={setPage}
                    pageSize={CASES_PER_PAGE}
                    showSizeChanger={false}
                    size="small"
                    total={units.length}
                />
            )}
        </Space>
    )
})

/** How tall a test table not drawn yet is taken to be, in pixels: its name and a page of its cases. */
const TABLE_ESTIMATE = 400

/** How many test tables beyond those in sight are drawn, above and below. */
const TABLES_AHEAD = 2

type TestTableProps = React.ComponentProps<typeof TestTable>

interface TestTablesProps extends Omit<TestTableProps, 'table' | 'turned'> {
    tables: TestTableResult[]
    /** The tables whose results the reader turned the other way round from how the table is written. */
    turned: ReadonlySet<string>
    /**
     * What the cases of a table are listed with, which the key of the table carries: a table set to list other cases
     * lists them from its first page again.
     */
    listedWith: string
}

/**
 * The test tables of a page of the results, drawn as the window scrolls to them.
 *
 * A page can hold every test table of the project, so only the tables in sight and a few around them are drawn;
 * a table keeps the room it takes, measured as it is drawn. Where the window has no layout to measure, every table
 * is drawn.
 */
const TestTables: React.FC<TestTablesProps> = ({ tables, listedWith, turned, ...shown }) => {
    const { styles } = useScreenStyles()
    const list = useRef<HTMLDivElement>(null)
    const laidOut = useLaidOut(document.documentElement, 'height')
    // Where the list begins on the page, under the title and the options of the window.
    const margin = useScrollMargin(list, undefined, laidOut)
    const keyOf = useCallback((table: TestTableResult) => `${table.tableId} ${listedWith}`, [listedWith])
    const getItemKey = useCallback((index: number) => (tables[index] ? keyOf(tables[index]) : index), [keyOf, tables])
    const virtualizer = useWindowVirtualizer({
        count: tables.length,
        enabled: laidOut,
        estimateSize: () => TABLE_ESTIMATE,
        getItemKey,
        overscan: TABLES_AHEAD,
        scrollMargin: margin,
        // The tables come into sight with the next frame rather than inside the scroll itself.
        useFlushSync: false,
    })

    if (!laidOut) {
        return tables.map(table => (
            <TestTable key={keyOf(table)} table={table} turned={turned.has(table.tableId)} {...shown} />
        ))
    }
    return (
        <div ref={list} className={styles.scrolledList} style={{ height: virtualizer.getTotalSize() }}>
            {virtualizer.getVirtualItems().map(item => {
                const table = tables[item.index]
                return table && (
                    <div
                        key={item.key}
                        ref={virtualizer.measureElement}
                        className={styles.scrolledEntry}
                        data-index={item.index}
                        style={{ transform: `translateY(${item.start - margin}px)` }}
                    >
                        <TestTable table={table} turned={turned.has(table.tableId)} {...shown} />
                    </div>
                )
            })}
        </div>
    )
}

/** What the screen shows to begin with: the settings of the user, as **My Settings** keep them. */
const savedQuery = (): Required<TestsQuery> => ({
    ...savedTestsOptions(),
    // The screen only reads the values, so a value with inner structure is read when it is asked for.
    lazyValues: true,
    page: 0,
})

interface TestsResultsProps {
    projectId: string
    /** The table whose tests ran, when a single table was asked for. */
    tableId?: string | undefined
    /** What the screen shows to begin with, when the panel that started the run has already asked. */
    options?: Partial<TestsQuery> | undefined
    onClose: () => void
}

/**
 * The results of a test run: every test table that ran, with the cases it holds.
 *
 * The window opens while the tests are still running and shows them as soon as they are there. Each case lists what
 * it was given, what the rule returned and, where they differ, what was expected: a case to a row, or to a column for
 * a table written transposed. The screen decides what it shows - only the failures, how many of them, the whole
 * returned value, how many tables to a page, which tables are turned the other way round - and the whole run can be
 * saved as a workbook.
 */
export const TestsResults: React.FC<TestsResultsProps> = ({ projectId, tableId, options, onClose }) => {
    const { t } = useTranslation('execution')
    const { openTable } = useContext(ExecutionWindowContext)
    const valueStyles = useValueStyles()
    const [query, setQuery] = useState<Required<TestsQuery>>(() => ({ ...savedQuery(), ...options }))
    const [summary, setSummary] = useState<TestsSummary | null>(null)
    // What the tables of the results read last remember while they are scrolled out of sight. Every read starts anew,
    // even one answering the same results: a table set to list other cases lists them from its first page.
    const [memory, setMemory] = useState(() => new Map<string, unknown>())
    // What the results on screen were read with. The columns follow it rather than what was just asked for, so a
    // column added while the results are read again does not stand empty over the results before.
    const [shownQuery, setShownQuery] = useState(query)
    // The tables the reader turned the other way round. They stay turned while the results are read again.
    const [turned, setTurned] = useState<ReadonlySet<string>>(() => new Set())
    const turn = useCallback((turnedId: string) => setTurned(current => {
        const next = new Set(current)
        if (!next.delete(turnedId)) {
            next.add(turnedId)
        }
        return next
    }), [])
    const readLines = useCallback<ReadCaseLines>(
        (tableId, caseId, value) => (path, offset) => getTestCaseLines(projectId, tableId, caseId, value, path, offset),
        [projectId]
    )
    const [failure, setFailure] = useState<string | null>(null)
    const [missing, setMissing] = useState(false)
    // Why the results are gone: the project changed since the tests started.
    const [outdated, setOutdated] = useState<string | null>(null)
    const [error, setError] = useState<string | null>(null)
    const [saving, setSaving] = useState(false)
    const { stopped, stopFailed, stopButton } = useStopExecution(projectId, 'tests')

    const topics = testsTopics(projectId, tableId)
    const progress = useExecutionProgress(topics.status, topics.results)

    const finished = isFinished(progress.status)
    const interrupted = stopped || progress.status === 'INTERRUPTED'
    const quietSpells = useQuietSpells(progress, summary === null && !missing && outdated === null && !stopped)

    // The run says when it has ended, and the results are read then. The screen also reads once as soon as it is
    // listening, for a run that ended before the window was there to hear about it, whenever the reader changes
    // the filters or page, and when the run has said nothing for a while.
    useEffect(() => {
        let active = true
        // Only a run that has said it ended is waited out while it publishes the results. A run still going on
        // answers one read, and the screen waits for the run to say more.
        const read = finished ? readTestsSummary : getTestsSummary
        read(projectId, query)
            .then(loaded => {
                if (active) {
                    setSummary(loaded)
                    setMemory(new Map())
                    setMissing(false)
                    setShownQuery(query)
                    setFailure(null)
                }
            })
            .catch(readError => {
                if (active && !isStillRunning(readError)) {
                    if (isMissingExecution(readError)) {
                        setMissing(true)
                    } else if (isOutdatedExecution(readError)) {
                        // The server dropped the results: those on screen are no longer to be read.
                        setSummary(null)
                        setOutdated(errorMessage(readError))
                    }
                    setFailure(errorMessage(readError))
                }
            })
        return () => {
            active = false
        }
    }, [projectId, query, progress.subscribed, finished, quietSpells])

    const save = () => {
        setSaving(true)
        getTestsSummaryWorkbook(projectId, query)
            .then(workbook => saveFile(workbook, 'test-results.xlsx', XLSX_MEDIA_TYPE))
            .catch(saveError => setError(errorMessage(saveError)))
            .finally(() => setSaving(false))
    }

    const update = (change: Partial<Required<TestsQuery>>) => setQuery(current => ({ ...current, page: 0, ...change }))

    if (summary === null) {
        const testsFailed = failure !== null || (finished && progress.status !== 'COMPLETED')
        let content = (
            <RunningCard
                data-testid="tests-running"
                description={progress.arrived > 0
                    ? t('tests.runningDone', { count: progress.arrived })
                    : t('tests.running')}
            />
        )
        const running = outdated === null && !interrupted && !missing && !testsFailed
        if (outdated !== null) {
            content = <Result data-testid="tests-outdated" status="warning" title={outdated} />
        } else if (interrupted) {
            content = <Result data-testid="tests-stopped" status="warning" title={t('tests.stopped')} />
        } else if (missing) {
            content = <Empty description={t('noResults')} />
        } else if (testsFailed) {
            content = <Result status="error" subTitle={progress.error ?? failure ?? undefined} title={t('tests.startFailed')} />
        }
        return (
            <ExecutionScreen extra={running && stopButton} onClose={onClose} title={t('tests.title')}>
                {stopFailed}
                {content}
            </ExecutionScreen>
        )
    }

    const tables = summary.testCases ?? []
    return (
        <ExecutionScreen
            onClose={onClose}
            title={t('tests.title')}
            extra={(
                <Button data-testid="tests-save" icon={<DownloadOutlined />} loading={saving} onClick={save}>
                    {t('tests.saveToExcel')}
                </Button>
            )}
            subtitle={t(summary.numberOfFailures > 0 ? 'tests.summaryFailed' : 'tests.summary', {
                tests: summary.numberOfTests,
                failures: summary.numberOfFailures,
                ms: Math.round(summary.executionTimeMs),
            })}
        >
            <Space orientation="vertical" size="middle" style={{ width: '100%' }}>
                {error && <Alert showIcon closable={{ onClose: () => setError(null) }} title={error} type="error" />}
                {/* The results on screen are the ones that were read last: say so when a new read failed. */}
                {failure && <Alert showIcon data-testid="tests-read-failed" title={failure} type="error" />}
                {/* A run that stopped by itself, when the project was compiled again, keeps the tests that ran. */}
                {progress.status === 'INTERRUPTED' && (
                    <Alert showIcon data-testid="tests-stopped" title={t('tests.stoppedPartial')} type="warning" />
                )}
                <Flex wrap align="center" gap="middle">
                    <FailuresOption
                        failures={query.failures}
                        failuresOnly={query.failuresOnly}
                        onChange={update}
                    />
                    <CompoundResultOption
                        checked={query.compoundResult}
                        onChange={compoundResult => update({ compoundResult })}
                    />
                    <CountSelect
                        allValue={ALL_TESTS_ON_A_PAGE}
                        counts={TESTS_PAGE_SIZES}
                        data-testid="tests-per-page"
                        label={t('tests.perPage')}
                        onChange={size => update({ size })}
                        value={query.size}
                    />
                </Flex>
                {tables.length === 0
                    ? <Empty description={t('tests.none')} />
                    : (
                        // What a table drawn again picks up from: the page of its cases and the values opened in it.
                        <ScreenMemory.Provider value={memory}>
                            <TestTables
                                compoundResult={shownQuery.compoundResult}
                                listedWith={`${shownQuery.failuresOnly} ${shownQuery.failures}`}
                                onOpenTable={openTable}
                                onTurn={turn}
                                projectId={projectId}
                                readLines={readLines}
                                tables={tables}
                                turned={turned}
                                valueStyles={valueStyles}
                            />
                        </ScreenMemory.Provider>
                    )}
                {query.size !== ALL_TESTS_ON_A_PAGE && summary.total > query.size && (
                    <Pagination
                        current={query.page + 1}
                        data-testid="tests-pagination"
                        onChange={page => setQuery(current => ({ ...current, page: page - 1 }))}
                        pageSize={query.size}
                        showSizeChanger={false}
                        showTotal={count => t('tests.total', { count })}
                        size="small"
                        total={summary.total}
                    />
                )}
            </Space>
        </ExecutionScreen>
    )
}

export default TestsResults
