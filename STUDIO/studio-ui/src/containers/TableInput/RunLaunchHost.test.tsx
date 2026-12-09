import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { getProject } from 'services/repositories'
import {
    getRunResult,
    getRunResultWorkbook,
    getTestsSummaryWorkbook,
    readRunResult,
    readRunResultWorkbook,
    readTestsSummaryWorkbook,
    runTests,
    startRun,
} from 'services/execution'
import { ResultNotReadyError } from 'services/taskResult'
import { getTableInput, getTableInputCases } from 'services/tables'
import type { TableInput } from 'types/tables'
import { saveFile } from 'utils/download'
import { ExactNumber } from 'utils/exactJson'
import { RunLaunchHost } from 'containers/TableInput/RunLaunchHost'
import { currentExecution } from 'services/executionWindow'

vi.mock('services/repositories', () => ({ getProject: vi.fn() }))

vi.mock('services/tables', () => ({
    getTableInput: vi.fn(),
    getTableInputCase: vi.fn(),
    getTableInputCases: vi.fn(),
    TEST_CASES_PAGE_SIZE: 25,
}))

vi.mock('services/execution', () => ({
    startRun: vi.fn(),
    runTests: vi.fn(),
    getRunResult: vi.fn(),
    getRunResultWorkbook: vi.fn(),
    getTestsSummaryWorkbook: vi.fn(),
    readRunResult: vi.fn(),
    readRunResultWorkbook: vi.fn(),
    readTestsSummaryWorkbook: vi.fn(),
    XLSX_MEDIA_TYPE: 'application/xlsx',
}))

// The panel listens for the run; here it is told at once that the run has ended.
// The panel forgets what the last run reported before it starts another one.
const { reset, progress } = vi.hoisted(() => ({
    reset: vi.fn(),
    progress: {
        current: { status: 'COMPLETED', error: null as string | null, subscribed: true },
    },
}))

// How many spells the run has said nothing for: a test that needs one sets it.
const quiet = vi.hoisted(() => ({ spells: 0 }))

vi.mock('containers/execution/useExecutionProgress', () => ({
    useExecutionProgress: () => ({ ...progress.current, arrived: 0, reset }),
    useQuietSpells: () => quiet.spells,
    isFinished: (status: string | null) => status !== null && ['COMPLETED', 'INTERRUPTED', 'ERROR'].includes(status),
}))

vi.mock('utils/download', () => ({ saveFile: vi.fn() }))

// The static notification renders outside the tree and schedules a timer; the tests assert on the run.
vi.mock('antd', async importOriginal => {
    const actual = await importOriginal<typeof import('antd')>()
    const { withStaticApp } = await import('testing/staticAntdApp')
    return withStaticApp({ ...actual, notification: { ...actual.notification, error: vi.fn() } })
})

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

const projectRead = getProject as ReturnType<typeof vi.fn>
const inputRead = getTableInput as ReturnType<typeof vi.fn>
const casesRead = getTableInputCases as ReturnType<typeof vi.fn>
const run = startRun as ReturnType<typeof vi.fn>
const tests = runTests as ReturnType<typeof vi.fn>
const result = readRunResult as ReturnType<typeof vi.fn>
const workbook = readRunResultWorkbook as ReturnType<typeof vi.fn>
const testsWorkbook = readTestsSummaryWorkbook as ReturnType<typeof vi.fn>
// The one read the panel makes while the execution has not said it ended.
const resultProbe = getRunResult as ReturnType<typeof vi.fn>
const workbookProbe = getRunResultWorkbook as ReturnType<typeof vi.fn>
const testsWorkbookProbe = getTestsSummaryWorkbook as ReturnType<typeof vi.fn>
const save = saveFile as ReturnType<typeof vi.fn>

const anchor = { left: 10, top: 20, width: 40, height: 30 }

const ruleTable: TableInput = {
    tableId: 't1',
    name: 'Premium',
    parameters: [{ name: 'age', description: 'int', lazy: false, schema: { type: 'integer' } }],
}

const testTable: TableInput = { tableId: 't1', name: 'PremiumTest' }

const open = (detail: Record<string, unknown> = {}) => act(async () => {
    window.dispatchEvent(new CustomEvent('openRunLaunch', {
        detail: { projectId: 'p1', tableId: 't1', kind: 'Rules', moduleName: 'Main', anchor, ...detail },
    }))
    await new Promise(resolve => setTimeout(resolve, 20))
})

describe('RunLaunchHost', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        progress.current = { status: 'COMPLETED', error: null, subscribed: true }
        quiet.spells = 0
        projectRead.mockResolvedValue({ id: 'real-p1', name: 'P' })
        run.mockResolvedValue(undefined)
        tests.mockResolvedValue(undefined)
        result.mockResolvedValue({ tableName: 'Premium', result: { premium: 100 } })
        workbook.mockResolvedValue(new Blob(['x']))
        testsWorkbook.mockResolvedValue(new Blob(['x']))
        resultProbe.mockResolvedValue({ tableName: 'Premium', result: { premium: 100 } })
        workbookProbe.mockResolvedValue(new Blob(['x']))
        testsWorkbookProbe.mockResolvedValue(new Blob(['x']))
        casesRead.mockResolvedValue({
            total: 2,
            content: [
                { id: '1', parameters: [{ name: 'age', description: 'Age', lazy: false, value: 25 }] },
                { id: '2', parameters: [{ name: 'age', description: 'Age', lazy: false, value: 70 }] },
            ],
        })
        localStorage.clear()
        // The results window opens at the click.
        vi.spyOn(window, 'open').mockReturnValue({ location: { pathname: '' }, focus: vi.fn() } as unknown as Window)
    })

    afterEach(() => {
        vi.restoreAllMocks()
    })

    it('runs a rule table with the input the panel collected and opens the window it reports in', async () => {
        inputRead.mockResolvedValue(ruleTable)
        render(<RunLaunchHost />)

        await open()
        await userEvent.click(await screen.findByTestId('edit-age'))
        await userEvent.type(screen.getByTestId('input-age'), '42{enter}')
        await userEvent.click(screen.getByTestId('run-start'))

        await waitFor(() => expect(run).toHaveBeenCalledTimes(1))
        const [projectId, tableId, inputJson] = run.mock.calls[0] as [string, string, string]
        expect(projectId).toBe('real-p1')
        expect(tableId).toBe('t1')
        expect(JSON.parse(inputJson)).toEqual({ params: { age: 42 } })
        await waitFor(() => expect(currentExecution()).toEqual(expect.objectContaining({ kind: 'run', projectId: 'real-p1' })))
        await waitFor(() => expect(screen.queryByTestId('run-start')).toBeNull())
        expect(window.open).toHaveBeenCalledWith('', 'execution_results', expect.any(String))
    })

    it('runs every case of a test table, and reports them as a test run', async () => {
        inputRead.mockResolvedValue(testTable)
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        await screen.findByTestId('test-cases')
        await userEvent.click(screen.getByTestId('run-start'))

        await waitFor(() => expect(tests).toHaveBeenCalledWith('real-p1', { tableId: 't1' }))
        await waitFor(() => expect(currentExecution()).toEqual(expect.objectContaining({ kind: 'tests', projectId: 'real-p1' })))
        await waitFor(() => expect(screen.queryByTestId('run-start')).toBeNull())
    })

    it('offers a Run table its cases and a run into a file, with no options of a test run', async () => {
        inputRead.mockResolvedValue(testTable)
        render(<RunLaunchHost />)

        await open({ kind: 'Run' })
        await screen.findByTestId('test-cases')

        // A Run table states no expected values: its cases run rather than pass or fail, and the file holds a run.
        expect(screen.getByTestId('run-into-file')).toHaveTextContent('run.intoFile')
        expect(screen.queryByTestId('tests-failures-only')).toBeNull()
        expect(screen.queryByTestId('tests-compound-result')).toBeNull()
        await userEvent.click(screen.getByTestId('run-start'))
        await waitFor(() => expect(tests).toHaveBeenCalledWith('real-p1', { tableId: 't1' }))
    })

    it('runs only the cases that are ticked', async () => {
        inputRead.mockResolvedValue(testTable)
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        // Every case starts ticked; the box in the header clears them, then one is ticked back.
        await userEvent.click(await screen.findByTestId('pick-all-cases'))
        await userEvent.click(screen.getByTestId('pick-case-2'))
        await userEvent.click(screen.getByTestId('run-start'))

        await waitFor(() => expect(tests).toHaveBeenCalledWith('real-p1', { tableId: 't1', testRanges: '2' }))
    })

    it('leaves an unticked case out of every page of a long table', async () => {
        inputRead.mockResolvedValue(testTable)
        // The table is longer than its page: the ids of the cases the page does not show are read once a case is
        // left out, before the run is asked for, so the results window opens at the click.
        casesRead.mockResolvedValue({
            total: 4,
            content: [{ id: '1', parameters: [] }, { id: '2', parameters: [] }],
        })
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        await screen.findByTestId('pick-case-2')
        casesRead.mockResolvedValueOnce({
            total: 4,
            content: ['1', '2', '3', '4'].map(id => ({ id, parameters: [] })),
        })
        await userEvent.click(screen.getByTestId('pick-case-2'))
        await waitFor(() => expect(casesRead).toHaveBeenLastCalledWith('real-p1', 't1', { page: 0, size: 4 }))
        const reads = casesRead.mock.calls.length
        await userEvent.click(screen.getByTestId('run-start'))

        // The cases kept one after another are named by their ends, so a long table is asked for in few words.
        await waitFor(() => expect(tests).toHaveBeenCalledWith('real-p1', { tableId: 't1', testRanges: '1,3 - 4' }))
        expect(casesRead).toHaveBeenCalledTimes(reads)
    })

    it('reads every case again for the scope the run is asked for', async () => {
        inputRead.mockResolvedValue(testTable)
        // The module holds three cases of the table, the whole project five; a page shows two of them.
        casesRead.mockImplementation((_project: string, _table: string, options: { fromModule?: string, size: number }) => {
            const total = options.fromModule ? 3 : 5
            const ids = Array.from({ length: total }, (_, index) => String(index + 1))
            return Promise.resolve({
                total,
                content: ids.slice(0, options.size === total ? total : 2).map(id => ({ id, parameters: [] })),
            })
        })
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        await userEvent.click(await screen.findByTestId('launch-module-only'))
        await userEvent.click(await screen.findByTestId('pick-case-2'))
        await userEvent.click(screen.getByTestId('launch-module-only'))
        await waitFor(() => expect(casesRead).toHaveBeenLastCalledWith('real-p1', 't1', { page: 0, size: 5 }))
        await userEvent.click(screen.getByTestId('run-start'))

        await waitFor(() => expect(tests).toHaveBeenCalledWith('real-p1', { tableId: 't1', testRanges: '1,3 - 5' }))
    })

    it('starts the cases of the module from their first page', async () => {
        inputRead.mockResolvedValue(testTable)
        // The project holds 60 cases of the table, the module 20: they fit on one page.
        casesRead.mockImplementation((_project: string, _table: string, options: { fromModule?: string, page: number }) => {
            const total = options.fromModule ? 20 : 60
            return Promise.resolve({ total, content: [{ id: String(options.page * 25 + 1), parameters: [] }] })
        })
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        await screen.findByTestId('test-cases')
        await userEvent.click(within(await screen.findByTitle('2')).getByRole('button'))
        await waitFor(() => expect(casesRead).toHaveBeenLastCalledWith('real-p1', 't1', { page: 1, size: 25 }))

        await userEvent.click(screen.getByTestId('launch-module-only'))

        await waitFor(() => expect(casesRead).toHaveBeenLastCalledWith(
            'real-p1', 't1', { fromModule: 'Main', page: 0, size: 25 }
        ))
        expect(casesRead).not.toHaveBeenCalledWith('real-p1', 't1', { fromModule: 'Main', page: 1, size: 25 })
    })

    it('starts the run once however often it is asked for while the rest of the cases are read', async () => {
        inputRead.mockResolvedValue(testTable)
        casesRead.mockResolvedValue({ total: 3, content: [{ id: '1', parameters: [] }, { id: '2', parameters: [] }] })
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        await screen.findByTestId('pick-case-2')
        let releaseRest!: (page: unknown) => void
        casesRead.mockImplementationOnce(() => new Promise(resolve => {
            releaseRest = resolve
        }))
        await userEvent.click(screen.getByTestId('pick-case-2'))
        await userEvent.click(screen.getByTestId('run-start'))
        // The buttons are held under a spinner while the read is on its way; a click that reaches one anyway
        // starts nothing more.
        expect(screen.getByTestId('launch-actions')).toHaveAttribute('aria-busy', 'true')
        fireEvent.click(screen.getByTestId('run-start'))
        await act(async () => {
            releaseRest({ total: 3, content: ['1', '2', '3'].map(id => ({ id, parameters: [] })) })
        })

        await waitFor(() => expect(tests).toHaveBeenCalledWith('real-p1', { tableId: 't1', testRanges: '1,3' }))
        expect(tests).toHaveBeenCalledTimes(1)
    })

    it('says why the rest of the cases could not be read, and runs nothing', async () => {
        inputRead.mockResolvedValue(testTable)
        casesRead.mockResolvedValue({ total: 3, content: [{ id: '1', parameters: [] }, { id: '2', parameters: [] }] })
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        await screen.findByTestId('pick-case-2')
        // The read ahead fails, and so does the read the click asks for again.
        casesRead.mockRejectedValue(new Error('The project is being compiled'))
        await userEvent.click(screen.getByTestId('pick-case-2'))
        await userEvent.click(screen.getByTestId('run-start'))

        expect(await screen.findByTestId('launch-error')).toHaveTextContent('The project is being compiled')
        expect(tests).not.toHaveBeenCalled()
    })

    it('runs the cases a range of ids names, in place of the ticked ones', async () => {
        inputRead.mockResolvedValue(testTable)
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        await userEvent.click(await screen.findByTestId('pick-case-2'))
        await userEvent.click(screen.getByTestId('launch-use-range'))
        // The list steps aside for the range, and its total says what the range can reach.
        expect(screen.queryByTestId('test-cases')).toBeNull()
        expect(screen.getByText('testCases.total')).toBeInTheDocument()
        await userEvent.type(screen.getByTestId('launch-range'), ' 1-2, 4 ')
        await userEvent.click(screen.getByTestId('run-start'))

        await waitFor(() => expect(tests).toHaveBeenCalledWith('real-p1', { tableId: 't1', testRanges: '1-2, 4' }))
    })

    it('asks for a range before running by one, and takes every case again once the range is put away', async () => {
        inputRead.mockResolvedValue(testTable)
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        await screen.findByTestId('test-cases')
        await userEvent.click(screen.getByTestId('launch-use-range'))
        await userEvent.click(screen.getByTestId('run-start'))
        expect(await screen.findByTestId('launch-error')).toHaveTextContent('testCases.rangeRequired')
        expect(tests).not.toHaveBeenCalled()

        // Putting the range away brings the list back, with every case still ticked, so every case runs.
        await userEvent.click(screen.getByTestId('launch-use-range'))
        expect(screen.queryByTestId('launch-range')).toBeNull()
        expect(screen.getByTestId('pick-all-cases')).toBeChecked()
        await userEvent.click(screen.getByTestId('run-start'))

        await waitFor(() => expect(tests).toHaveBeenCalledWith('real-p1', { tableId: 't1' }))
    })

    it('offers a test table the options of its results and saves them as a workbook', async () => {
        inputRead.mockResolvedValue(testTable)
        render(<RunLaunchHost />)

        await open({ kind: 'Test' })
        await screen.findByTestId('test-cases')

        // A test table has nothing to lay out in a workbook of a run; it has results to show.
        expect(screen.queryByTestId('run-resultInJson')).toBeNull()
        expect(screen.getByTestId('tests-failures-only')).toBeInTheDocument()

        await userEvent.click(screen.getByTestId('tests-compound-result'))
        await userEvent.click(screen.getByTestId('run-into-file'))

        // The panel asks for the workbook with the options it was left with, the count of failures among them.
        await waitFor(() => expect(testsWorkbook).toHaveBeenCalledWith('real-p1', {
            failuresOnly: false,
            failures: 5,
            compoundResult: true,
        }))
        expect(save).toHaveBeenCalledWith(expect.any(Blob), 'test-results.xlsx', 'application/xlsx')
        expect(currentExecution()).toEqual(expect.objectContaining({ kind: 'tests', projectId: 'real-p1' }))
    })

    it('writes the run into a workbook laid out as the Run menu it replaced laid it out', async () => {
        inputRead.mockResolvedValue(ruleTable)
        render(<RunLaunchHost />)

        await open()
        await userEvent.click(await screen.findByTestId('run-into-file'))

        // Touched by nobody, the panel asks for what the old Run menu asked for: empty parameters written
        // out, and the parameters laid flat. It says both rather than leaving them to the endpoint, whose
        // own answer to being asked for neither is the sheet of the download it replaced.
        await waitFor(() => expect(workbook).toHaveBeenCalledWith('real-p1', {
            skipEmptyParameters: false,
            flattenParameters: true,
            resultInJson: false,
        }))
        expect(save).toHaveBeenCalledWith(expect.any(Blob), 'run-result.xlsx', 'application/xlsx')
        expect(screen.queryByTestId('run-result-modal')).toBeNull()
        expect(currentExecution()).toEqual(expect.objectContaining({ kind: 'run', projectId: 'real-p1' }))
    })

    it('writes it the other way round when the options are ticked over', async () => {
        inputRead.mockResolvedValue(ruleTable)
        render(<RunLaunchHost />)

        await open()
        await userEvent.click(await screen.findByTestId('run-skipEmptyParameters'))
        await userEvent.click(screen.getByTestId('run-flattenParameters'))
        await userEvent.click(screen.getByTestId('run-into-file'))

        await waitFor(() => expect(workbook).toHaveBeenCalledWith('real-p1', {
            skipEmptyParameters: true,
            flattenParameters: false,
            resultInJson: false,
        }))
    })

    it('writes the returned value into a JSON file when it is asked for', async () => {
        inputRead.mockResolvedValue(ruleTable)
        render(<RunLaunchHost />)

        await open()
        await userEvent.click(await screen.findByTestId('run-resultInJson'))
        await userEvent.click(screen.getByTestId('run-into-file'))

        await waitFor(() => expect(save).toHaveBeenCalledWith(
            JSON.stringify({ premium: 100 }, null, 2), 'response.json', 'application/json'
        ))
        expect(workbook).not.toHaveBeenCalled()
    })

    it('writes a number of the returned value with every digit into the JSON file', async () => {
        result.mockResolvedValue({ tableName: 'Premium', result: { premium: new ExactNumber('2.000000000000000005') } })
        inputRead.mockResolvedValue(ruleTable)
        render(<RunLaunchHost />)

        await open()
        await userEvent.click(await screen.findByTestId('run-resultInJson'))
        await userEvent.click(screen.getByTestId('run-into-file'))

        await waitFor(() => expect(save).toHaveBeenCalledWith(
            '{\n  "premium": 2.000000000000000005\n}', 'response.json', 'application/json'
        ))
    })

    it('says why a run that failed saved no file', async () => {
        progress.current = { status: 'ERROR', error: 'Division by zero', subscribed: true }
        inputRead.mockResolvedValue(ruleTable)
        render(<RunLaunchHost />)

        await open()
        await userEvent.click(await screen.findByTestId('run-into-file'))

        expect(await screen.findByTestId('launch-error')).toHaveTextContent('Division by zero')
        // Nothing was produced, so nothing is asked for.
        expect(workbook).not.toHaveBeenCalled()
        expect(save).not.toHaveBeenCalled()
    })

    it('still asks a table that takes nothing, since the panel carries more than its parameters', async () => {
        const { parameters: _parameters, ...bare } = ruleTable
        inputRead.mockResolvedValue(bare)
        render(<RunLaunchHost />)

        await open()

        // The Editor opened this panel whatever the table took: the settings and the run into a file are here.
        expect(await screen.findByTestId('run-start')).toBeInTheDocument()
        expect(screen.getByTestId('run-into-file')).toBeInTheDocument()
        // There is nothing to fill in, so neither way of filling it in is offered.
        expect(screen.queryByText('input.form')).toBeNull()
        expect(screen.queryByText('input.json')).toBeNull()
        expect(run).not.toHaveBeenCalled()

        await userEvent.click(screen.getByTestId('run-start'))

        await waitFor(() => expect(run).toHaveBeenCalledTimes(1))
        // A table that declares nothing is run with an empty set of parameters, which is what it takes.
        expect(JSON.parse(run.mock.calls[0]?.[2] as string)).toEqual({ params: {} })
    })

    it('asks for the runtime context of a table that takes no parameters', async () => {
        const { parameters: _parameters, ...bare } = ruleTable
        inputRead.mockResolvedValue({
            ...bare,
            runtimeContext: { name: 'runtimeContext', description: 'IRulesRuntimeContext', lazy: false },
        })
        render(<RunLaunchHost />)

        await open()

        // The rules read the context even when the table itself takes nothing, so the panel opens for it.
        expect(await screen.findByTestId('run-start')).toBeInTheDocument()
        expect(run).not.toHaveBeenCalled()
    })

    it('runs within the current module while the project is loading', async () => {
        inputRead.mockResolvedValue(ruleTable)
        render(<RunLaunchHost />)

        await open({ moduleOnlyLocked: true })
        const moduleOnly = await screen.findByTestId('launch-module-only')
        expect(moduleOnly).toBeChecked()
        await userEvent.click(screen.getByTestId('run-start'))

        await waitFor(() => expect(run).toHaveBeenCalledWith('real-p1', 't1', expect.any(String), { fromModule: 'Main' }))
    })
    it('reads the result once, however often the panel is nudged while the read is on its way', async () => {
        // The connection drops and comes back while the workbook is being read. Another read could find the
        // result as well, and the file would be saved twice.
        progress.current = { status: 'STARTED', error: null, subscribed: true }
        inputRead.mockResolvedValue(ruleTable)
        workbookProbe.mockImplementation(() => new Promise<Blob>(resolve => {
            setTimeout(() => resolve(new Blob(['x'])), 20)
        }))
        const { rerender } = render(<RunLaunchHost />)
        await open()

        await userEvent.click(await screen.findByTestId('run-into-file'))
        expect(workbookProbe).toHaveBeenCalledTimes(1)
        progress.current = { status: 'COMPLETED', error: null, subscribed: false }
        rerender(<RunLaunchHost />)
        progress.current = { status: 'COMPLETED', error: null, subscribed: true }
        rerender(<RunLaunchHost />)

        await waitFor(() => expect(save).toHaveBeenCalledTimes(1))
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 40))
        })
        expect(workbookProbe).toHaveBeenCalledTimes(1)
        expect(workbook).not.toHaveBeenCalled()
        expect(save).toHaveBeenCalledTimes(1)
    })

    it('asks for the run result again when the run said nothing for a while', async () => {
        // The end of the run can be lost on the way, and nothing else would make the panel ask again.
        progress.current = { status: 'STARTED', error: null, subscribed: true }
        inputRead.mockResolvedValue(ruleTable)
        workbookProbe.mockRejectedValue(new ResultNotReadyError())
        const { rerender } = render(<RunLaunchHost />)
        await open()
        await userEvent.click(await screen.findByTestId('run-into-file'))
        await waitFor(() => expect(workbookProbe).toHaveBeenCalledTimes(1))

        workbookProbe.mockResolvedValue(new Blob(['x']))
        quiet.spells = 1
        rerender(<RunLaunchHost />)

        await waitFor(() => expect(save).toHaveBeenCalledTimes(1))
        expect(workbookProbe).toHaveBeenCalledTimes(2)
    })

    it('asks for the run result when the panel stops hearing it, and waits while it is not there', async () => {
        // The run has not said it has ended and the connection carrying that message is gone. The panel asks
        // for the result; told that the run is still going on, it keeps waiting rather than reporting.
        progress.current = { status: 'STARTED', error: null, subscribed: true }
        inputRead.mockResolvedValue(ruleTable)
        workbookProbe.mockRejectedValue(new ResultNotReadyError())
        render(<RunLaunchHost />)
        await open()
        await screen.findByTestId('run-into-file')
        progress.current = { status: 'STARTED', error: null, subscribed: false }

        await userEvent.click(screen.getByTestId('run-into-file'))

        await waitFor(() => expect(workbookProbe).toHaveBeenCalled())
        expect(workbook).not.toHaveBeenCalled()
        expect(save).not.toHaveBeenCalled()
        expect(screen.queryByTestId('launch-error')).toBeNull()
    })

    it('offers no second run while one is being saved', async () => {
        progress.current = { status: 'STARTED', error: null, subscribed: true }
        inputRead.mockResolvedValue(ruleTable)
        workbookProbe.mockRejectedValue(new ResultNotReadyError())
        render(<RunLaunchHost />)
        await open()
        await userEvent.click(await screen.findByTestId('run-into-file'))
        await waitFor(() => expect(workbookProbe).toHaveBeenCalled())

        expect(screen.getByTestId('run-start')).toBeDisabled()
    })
})
