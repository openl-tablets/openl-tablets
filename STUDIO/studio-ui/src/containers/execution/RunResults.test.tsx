import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { getRunResult, getRunResultWorkbook, readRunResult, stopExecution } from 'services/execution'
import { ResultNotReadyError } from 'services/taskResult'
import { saveFile } from 'utils/download'
import { RunResults } from 'containers/execution/RunResults'
import { useQuietSpells } from 'containers/execution/useExecutionProgress'

vi.mock('services/execution', () => ({
    getRunResult: vi.fn(),
    readRunResult: vi.fn(),
    getRunResultWorkbook: vi.fn(),
    stopExecution: vi.fn(),
    XLSX_MEDIA_TYPE: 'application/xlsx',
}))

vi.mock('utils/download', () => ({ saveFile: vi.fn() }))

// What the run reported, and how many spells it has said nothing for: a test that needs either sets it.
const run = vi.hoisted(() => ({ status: null as string | null, quietSpells: 0, subscribed: true }))

vi.mock('containers/execution/useExecutionProgress', () => ({
    useExecutionProgress: () => ({ status: run.status, error: null, arrived: 0, subscribed: run.subscribed }),
    isFinished: (status: string | null) => status === 'COMPLETED',
    useQuietSpells: vi.fn(() => run.quietSpells),
}))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

// The one read the window makes while the run has not said it ended.
const readResult = getRunResult as ReturnType<typeof vi.fn>
// The read that waits out the moment the result of a run that said it ended needs to be published.
const readEndedResult = readRunResult as ReturnType<typeof vi.fn>
const readWorkbook = getRunResultWorkbook as ReturnType<typeof vi.fn>
const save = saveFile as ReturnType<typeof vi.fn>
const stop = stopExecution as ReturnType<typeof vi.fn>

const value = { tableName: 'DetermineVehiclePremium', executionTimeMs: 12.4 }

const show = async (result: Record<string, unknown>) => {
    readResult.mockResolvedValue(result)
    render(<RunResults fileOptions={{ skipEmptyParameters: true }} onClose={vi.fn()} projectId="p1" tableId="t1" />)
    await screen.findByTestId('run-save')
}

describe('RunResults', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        run.status = null
        run.quietSpells = 0
        run.subscribed = true
        readWorkbook.mockResolvedValue(new Blob(['x']))
    })

    it('waits for the run while it is still on its way', async () => {
        readResult.mockReturnValue(new Promise(() => undefined))
        render(<RunResults fileOptions={{}} onClose={vi.fn()} projectId="p1" tableId="t1" />)

        expect(await screen.findByText('run.running')).toBeInTheDocument()
    })

    it('reads an existing result after refresh even before the socket connects', async () => {
        run.subscribed = false
        await show(value)
        expect(readResult).toHaveBeenCalledWith('p1', { spreadsheet: true })
    })

    it('reads the result once while the run goes on, and again when the run said nothing for a while', async () => {
        // A run still going on answers one read, and the window waits for the run to say more rather than
        // asking over and over.
        readResult.mockRejectedValue(new ResultNotReadyError())
        const window = () => <RunResults fileOptions={{}} onClose={vi.fn()} projectId="p1" tableId="t1" />
        const { rerender } = render(window())
        expect(await screen.findByText('run.running')).toBeInTheDocument()
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 20))
        })
        expect(readResult).toHaveBeenCalledTimes(1)

        // A run that ended just as the window started listening reports its end to nobody.
        readResult.mockResolvedValue({ ...value, result: 1200 })
        run.quietSpells = 1
        rerender(window())

        expect(await screen.findByTestId('run-result-table')).toBeInTheDocument()
        expect(readResult).toHaveBeenCalledTimes(2)
        expect(readEndedResult).not.toHaveBeenCalled()
    })

    it('waits out the result of a run that said it ended', async () => {
        run.status = 'COMPLETED'
        readEndedResult.mockResolvedValue({ ...value, result: 1200 })
        render(<RunResults fileOptions={{}} onClose={vi.fn()} projectId="p1" tableId="t1" />)

        expect(await screen.findByTestId('run-result-table')).toBeInTheDocument()
        expect(readEndedResult).toHaveBeenCalledWith('p1', { spreadsheet: true })
        expect(readResult).not.toHaveBeenCalled()
    })

    it('shows the input the table ran with and the value it returned, a column each', async () => {
        await show({
            ...value,
            result: 1200,
            parameters: [{ name: 'vehicle', description: 'Vehicle', lazy: false, value: 'Toyota' }],
            contextParameters: [{ name: 'runtimeContext', lazy: false, value: { caRegion: 'QC', locale: 'fr_CA' } }],
        })

        const table = screen.getByTestId('run-result-table')
        // The runtime context comes first, named the way the input form names it.
        const headers = [...table.querySelectorAll('th')].map(header => header.textContent)
        expect(headers).toEqual(['input.runtimeContext', 'Vehicle', 'run.result'])
        expect(table).toHaveTextContent('{2 fields}')
        expect(table).toHaveTextContent('"Toyota"')
        expect(table).toHaveTextContent('1200')
    })

    it('shows the error of a failed run in the Result column, as the result of the run', async () => {
        await show({
            ...value,
            parameters: [{ name: 'name', description: 'String', lazy: false, value: 'UNKNOWN' }],
            errors: [{ id: 1, summary: 'The name UNKNOWN is not supported', severity: 'ERROR' }],
        })

        const table = screen.getByTestId('run-result-table')
        const cells = [...table.querySelectorAll('td')]
        expect(cells.at(-1)).toHaveTextContent('The name UNKNOWN is not supported')
        // The error is the result of the run, not a banner above it, and no missing value is shown beside it.
        expect(screen.getAllByTestId('execution-error')).toHaveLength(1)
        expect(table).not.toHaveTextContent('undefined')
    })

    it('shows a null result and a null input as null, not as undefined', async () => {
        // The API leaves a null value out of the result.
        await show({ ...value, parameters: [{ name: 'name', description: 'String', lazy: false }] })

        const table = screen.getByTestId('run-result-table')
        expect([...table.querySelectorAll('td')].map(cell => cell.textContent)).toEqual(['null', 'null'])
    })

    it('shows a spreadsheet result as the table it was calculated by', async () => {
        await show({
            ...value,
            result: { Value_Premium: 1200 },
            resultSpreadsheet: {
                columns: ['Description', 'Value'],
                rows: ['Premium'],
                cells: [['Total premium', 1200]],
            },
        })

        const grid = screen.getByTestId('spreadsheet-run-result')
        expect(grid).toHaveTextContent('run.step')
        expect(grid).toHaveTextContent('Description')
        expect(grid).toHaveTextContent('Premium')
        expect(grid).toHaveTextContent('"Total premium"')
        expect(grid).toHaveTextContent('1200')
    })

    it('leaves an empty cell of a spreadsheet blank and shows null for a formula that returned nothing', async () => {
        await show({
            ...value,
            result: {},
            resultSpreadsheet: {
                columns: ['Description', 'Value'],
                rows: ['Premium', 'Surcharge'],
                cells: [[null, 1200], ['Extra charge', null]],
                emptyCells: [{ row: 0, column: 0 }],
            },
        })

        const cells = [...screen.getByTestId('spreadsheet-run-result').querySelectorAll('td')]
        expect(cells.map(cell => cell.textContent))
            .toEqual(['Premium', '', '1200', 'Surcharge', '"Extra charge"', 'null'])
    })

    it('shows a fractional input and result as the short decimal its binary value stands for', async () => {
        await show({
            ...value,
            result: 20.759999999999998,
            parameters: [{ name: 'rate', description: 'Rate', lazy: false, value: 0.30000000000000004 }],
        })

        const table = screen.getByTestId('run-result-table')
        expect([...table.querySelectorAll('td')].map(cell => cell.textContent)).toEqual(['0.3', '20.76'])
    })

    it('shows a fractional field of a returned object as a short decimal too', async () => {
        await show({ ...value, result: { premium: 20.759999999999998, rate: 0.08333999999999997 } })

        const line = screen.getByText('{2 fields}').closest('.ant-tree-treenode')
        await userEvent.click(line!.querySelector('.ant-tree-switcher')!)

        expect(await screen.findByText('20.76')).toBeInTheDocument()
        expect(screen.getByText('0.08334')).toBeInTheDocument()
        expect(screen.getByTestId('run-result-table')).not.toHaveTextContent('20.759999999999998')
        expect(screen.getByTestId('run-result-table')).not.toHaveTextContent('0.08333999999999997')
    })

    it('leaves a spreadsheet result as the run computed it', async () => {
        await show({
            ...value,
            result: { Value_Premium: 20.759999999999998 },
            resultSpreadsheet: { columns: ['Value'], rows: ['Premium'], cells: [[20.759999999999998]] },
        })

        expect(screen.getByTestId('spreadsheet-run-result')).toHaveTextContent('20.759999999999998')
    })

    it('saves the result as the workbook, laid out the way the run asked for', async () => {
        await show({ ...value, result: 1 })

        await userEvent.click(screen.getByTestId('run-save'))

        await waitFor(() => expect(readWorkbook).toHaveBeenCalledWith('p1', { skipEmptyParameters: true }))
        expect(save).toHaveBeenCalledWith(expect.any(Blob), 'run-result.xlsx', 'application/xlsx')
    })

    it('says why the result could not be read', async () => {
        readResult.mockRejectedValue(new Error('No run execution task found'))
        render(<RunResults fileOptions={{}} onClose={vi.fn()} projectId="p1" tableId="t1" />)

        expect(await screen.findByText('No run execution task found')).toBeInTheDocument()
        expect(screen.getByText('run.failed')).toBeInTheDocument()
    })

    it('stops polling when the saved run result is gone', async () => {
        readResult.mockRejectedValue({ status: 404 })
        render(<RunResults fileOptions={{}} onClose={vi.fn()} projectId="p1" tableId="t1" />)

        expect(await screen.findByText('noResults')).toBeInTheDocument()
        expect(useQuietSpells).toHaveBeenLastCalledWith(expect.anything(), false)
        expect(readResult).toHaveBeenCalledTimes(1)
    })

    it('stops the run the reader asks to stop, and says it was stopped', async () => {
        readResult.mockReturnValue(new Promise(() => undefined))
        stop.mockResolvedValue(undefined)
        render(<RunResults fileOptions={{}} onClose={vi.fn()} projectId="p1" tableId="t1" />)

        await userEvent.click(await screen.findByTestId('execution-stop'))

        expect(stop).toHaveBeenCalledWith('p1', 'run')
        expect(await screen.findByTestId('run-stopped')).toHaveTextContent('run.stopped')
        expect(screen.queryByTestId('execution-stop')).not.toBeInTheDocument()
    })

    it('says why the run could not be stopped', async () => {
        readResult.mockReturnValue(new Promise(() => undefined))
        stop.mockRejectedValue(new Error('The server is not available'))
        render(<RunResults fileOptions={{}} onClose={vi.fn()} projectId="p1" tableId="t1" />)

        await userEvent.click(await screen.findByTestId('execution-stop'))

        expect(await screen.findByTestId('execution-stop-failed')).toHaveTextContent('The server is not available')
    })

    it('says the project changed when the server dropped the result for it', async () => {
        readResult.mockRejectedValue(Object.assign(new Error('The project has changed'), { status: 410 }))
        render(<RunResults fileOptions={{}} onClose={vi.fn()} projectId="p1" tableId="t1" />)

        expect(await screen.findByTestId('run-outdated')).toHaveTextContent('The project has changed')
        expect(useQuietSpells).toHaveBeenLastCalledWith(expect.anything(), false)
    })
})
