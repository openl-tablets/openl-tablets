import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { onTestFinished } from 'vitest'
import { AppStyles } from 'App.styles'
import { RawTableGrid } from 'components/RawTableGrid'
import { roleColoursOf } from 'components/RawTableGrid.styles'
import { rolesOf } from 'components/tableRoles'
import { contrastRatio, opaque } from 'styles/colorMath'
import { markInksOf } from './textMarks'
import { paperToken } from 'styles/paper'
import { THEME_ORDER, variantOf } from 'styles/themes'
import { layOut } from 'testing/layOut'
import { afterBreaks } from 'testing/pathBreaks'
import { hex, paletteFor, renderInTheme, tokenFor } from 'testing/theme'
import type { RawTableCell, RawTableCellBorder } from 'types/tables'
import { highlight } from 'utils/codeHighlight'
import { DEFAULT_USER_SETTINGS, useSettingsStore } from 'store/settingsStore'

/** A colour as a style writes it back once the browser has read it. */
const written = (colour: string): string => {
    const probe = document.createElement('i')
    probe.style.color = colour
    return probe.style.color
}

const rows: RawTableCell[][] = [
    [
        { cell: 'A1', value: 'Datatype Person', colspan: 2 },
        { covered: true },
    ],
    [
        { cell: 'A2', value: 'String', style: { background: '#ffff00', bold: true } },
        { cell: 'B2', value: 'name' },
    ],
]

const computed: RawTableCell[][] = [[{ cell: 'A1', value: 3, formula: '=1+2' }, { cell: 'B1', value: 'plain' }]]

describe('RawTableGrid', () => {
    it('draws the cells with their merges, leaving the covered ones out', () => {
        render(<RawTableGrid rows={rows} testId="grid" />)

        const cells = screen.getByTestId('grid').querySelectorAll('td')
        expect(cells).toHaveLength(3)
        expect(cells[0]).toHaveAttribute('colspan', '2')
        expect(cells[0]).toHaveAttribute('data-cell', 'A1')
        expect(cells[0]).toHaveTextContent('Datatype Person')
        expect(cells[1]).toHaveTextContent('String')
    })

    // A row whose cells all run on into the next one would otherwise fold away, and a1 would read as covering
    // one rule while a2 covered two.
    it('stands every row at least one line tall, a row of cells merged into the next one included', () => {
        const staggered: RawTableCell[][] = [
            [{ cell: 'A1', value: 'a1', rowspan: 2 }, { cell: 'B1', value: 'false' }, { cell: 'C1', value: 'AAA' }],
            [{ covered: true }, { cell: 'B2', value: 'true', rowspan: 3 }, { cell: 'C2', value: 'BBB', rowspan: 3 }],
            [{ cell: 'A3', value: 'a2', rowspan: 2 }, { covered: true }, { covered: true }],
            [{ covered: true }, { covered: true }, { covered: true }],
            [{ cell: 'A5', value: 'a3' }, { cell: 'B5', value: 'false' }, { cell: 'C5', value: 'CCC' }],
        ]
        render(<RawTableGrid rows={staggered} testId="grid" />)

        const heights = [...screen.getByTestId('grid').querySelectorAll('tr')].map(line => getComputedStyle(line).height)
        expect(heights).toHaveLength(5)
        // The second row has no cell of its own height, the fourth no cell at all: both are given the same line
        // as the others.
        expect(new Set(heights).size).toBe(1)
        expect(Number.parseFloat(heights[0]!)).toBeGreaterThan(0)
    })

    it('numbers the lines of data down the side of a table written the usual way round', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'A1', value: 'Test greeting greetingTest' }, { covered: true }],
            [{ cell: 'A2', value: 'name' }, { cell: 'B2', value: '_res_' }],
            [{ cell: 'A3', value: 'John' }, { cell: 'B3', value: 'Hi, John' }],
            [{ cell: 'A4', value: 'Mary' }, { cell: 'B4', value: 'Hello, Mary' }],
        ]

        render(<RawTableGrid layout={{ firstDataLine: 2 }} rows={table} testId="grid" />)

        // The two lines of headings carry no number; the cases below them are counted from one.
        expect(screen.getAllByTestId('table-line-number').map(cell => cell.textContent)).toEqual(['1', '2'])
    })

    it('numbers the lines of data across the top of a table written the other way round', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'A1', value: 'Test greeting greetingTest' }, { covered: true }, { covered: true }],
            [{ cell: 'A2', value: 'name' }, { cell: 'B2', value: 'John' }, { cell: 'C2', value: 'Mary' }],
            [{ cell: 'A3', value: '_res_' }, { cell: 'B3', value: 'Hi' }, { cell: 'C3', value: 'Hello' }],
        ]

        render(<RawTableGrid layout={{ firstDataLine: 1, transposed: true }} rows={table} testId="grid" />)

        expect(screen.getAllByTestId('table-line-number').map(cell => cell.textContent)).toEqual(['1', '2'])
    })

    it('numbers a case once beside all the rows it takes', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'A1', value: 'Test count countTest' }, { covered: true }],
            [{ cell: 'A2', value: 'pol.name' }, { cell: 'B2', value: 'pol.vehicles.name' }],
            [{ cell: 'A3', value: 'P1', rowspan: 2 }, { cell: 'B3', value: 'A' }],
            [{ covered: true }, { cell: 'B4', value: 'B' }],
            [{ cell: 'A5', value: 'P2' }, { cell: 'B5', value: 'C' }],
        ]

        render(<RawTableGrid layout={{ firstDataLine: 2, caseLines: [2, 1] }} rows={table} testId="grid" />)

        const numbers = screen.getAllByTestId('table-line-number')
        expect(numbers.map(cell => cell.textContent)).toEqual(['1', '2'])
        expect(numbers.map(number => number.closest('td')?.rowSpan)).toEqual([2, 1])
    })

    it('numbers a case once above all the columns it takes', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'A1', value: 'Test count countTest' }, { covered: true }, { covered: true }, { covered: true }],
            [
                { cell: 'A2', value: 'pol.name' },
                { cell: 'B2', value: 'P1', colspan: 2 },
                { covered: true },
                { cell: 'D2', value: 'P2' }
            ],
            [
                { cell: 'A3', value: 'pol.vehicles.name' },
                { cell: 'B3', value: 'A' },
                { cell: 'C3', value: 'B' },
                { cell: 'D3', value: 'C' }
            ],
        ]

        render(<RawTableGrid
            layout={{ firstDataLine: 1, transposed: true, caseLines: [2, 1] }}
            rows={table}
            testId="grid"
        />)

        const numbers = screen.getAllByTestId('table-line-number')
        expect(numbers.map(cell => cell.textContent)).toEqual(['1', '2'])
        expect(numbers.map(number => number.closest('td')?.colSpan)).toEqual([2, 1])
    })

    it('numbers every line when the lines of the cases no longer fit the table', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'A1', value: 'Test greeting greetingTest' }, { covered: true }],
            [{ cell: 'A2', value: 'name' }, { cell: 'B2', value: '_res_' }],
            [{ cell: 'A3', value: 'John' }, { cell: 'B3', value: 'Hi, John' }],
            [{ cell: 'A4', value: 'Mary' }, { cell: 'B4', value: 'Hello, Mary' }],
            // A line added in the editor, which the compiled cases know nothing about.
            [{ cell: 'A5', value: 'Ann' }, { cell: 'B5', value: 'Hi, Ann' }],
        ]

        render(<RawTableGrid layout={{ firstDataLine: 2, caseLines: [2] }} rows={table} testId="grid" />)

        expect(screen.getAllByTestId('table-line-number').map(cell => cell.textContent)).toEqual(['1', '2', '3'])
    })

    it('heads the table with the letters of its columns and the numbers of its rows on the sheet', async () => {
        const onPick = vi.fn()
        const table: RawTableCell[][] = [
            [{ cell: 'B9', value: 'Country' }, { cell: 'C9', value: 'Rate' }],
            [{ cell: 'B10', value: 'US' }, { cell: 'C10', value: 1.5 }],
        ]

        render(<RawTableGrid
            headings={{ from: 'B9', picks: { rows: new Set([1]), columns: new Set([1]) }, onPick }}
            rows={table}
            testId="grid"
        />)

        const headings = [...screen.getByTestId('grid').querySelectorAll('td[data-heading]')]
        expect(headings.map(cell => cell.textContent)).toEqual(['B', 'C', '9', '10'])
        // A heading the screen lets no one pick tells nothing when clicked.
        await userEvent.click(screen.getByText('B'))
        await userEvent.click(screen.getByText('9'))
        expect(onPick).not.toHaveBeenCalled()

        await userEvent.click(screen.getByText('C'))
        await userEvent.click(screen.getByText('10'))
        expect(onPick.mock.calls.map(([line, heading]) => [line, heading.textContent]))
            .toEqual([[{ column: 1 }, 'C'], [{ row: 1 }, '10']])
    })

    it('numbers nothing on a table that says nothing about its lines', () => {
        render(<RawTableGrid rows={rows} testId="grid" />)

        expect(screen.queryByTestId('table-line-number')).not.toBeInTheDocument()
    })

    it('draws a number at the precision Excel keeps, without the binary noise of the double behind it', () => {
        const table: RawTableCell[][] = [[
            { cell: 'A1', value: 1.1500000000000001 },
            { cell: 'B1', value: 1.4500000000000002 },
            { cell: 'C1', value: -1.1500000000000001 },
            { cell: 'D1', value: 0.1 + 0.2 },
            { cell: 'E1', value: 434.99999999999994 },
            { cell: 'F1', value: 1e-7 },
            { cell: 'G1', value: 1234567890123456 },
            { cell: 'H1', value: '1.1500000000000001' },
        ]]

        render(<RawTableGrid rows={table} testId="grid" />)

        const cells = Array.from(screen.getByTestId('grid').querySelectorAll('td'), cell => cell.textContent)
        expect(cells).toEqual(['1.15', '1.45', '-1.15', '0.3', '435', '1e-7', '1234567890123456', '1.1500000000000001'])
    })

    it('draws a cell the compiler types as a date in the formats of the reader, its time only when it holds one', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'B2', value: 'Data Policy policies' }, { covered: true }],
            [{ cell: 'B3', value: 'start' }, { cell: 'C3', value: 'note' }],
            [{ cell: 'B4', value: '2026-10-30T08:02:09.24' }, { cell: 'C4', value: '2026-10-30' }],
            // a date at midnight is read as a day alone
            [{ cell: 'B5', value: '2026-10-30' }, { cell: 'C5', value: '2026-10-30T08:02' }],
        ]
        const roles = rolesOf({
            pos: 'B2:C5',
            regions: [
                { role: 'signature', top: 0, left: 0, bottom: 0, right: 1 },
                { role: 'code', top: 1, left: 0, bottom: 1, right: 1 },
                { role: 'output', type: 'date', top: 2, left: 0, bottom: 3, right: 0 },
                { role: 'output', type: 'string', top: 2, left: 1, bottom: 3, right: 1 },
            ],
        })
        useSettingsStore.setState({ settings: { ...DEFAULT_USER_SETTINGS, dateFormat: 'YYYY-MM-DD', timeFormat: 'HH:mm:ss' } })
        try {
            render(<RawTableGrid roles={roles} rows={table} testId="grid" />)

            const text = (address: string) => screen.getByTestId('grid').querySelector(`[data-cell="${address}"]`)
                ?.textContent
            // the date holds no time zone, so it is never shifted
            expect(text('B4')).toBe('2026-10-30 08:02:09')
            expect(text('B5')).toBe('2026-10-30')
            // a text that only looks like a date is written as it is stored
            expect(text('C4')).toBe('2026-10-30')
            expect(text('C5')).toBe('2026-10-30T08:02')
        } finally {
            act(() => useSettingsStore.setState({ settings: DEFAULT_USER_SETTINGS }))
        }
    })

    it('draws each date of an array in the formats of the reader, its time only when it holds one', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'B2', value: 'Data Policy policies' }],
            [{ cell: 'B3', value: 'dates' }],
            [{ cell: 'B4', value: ['2025-01-15T00:00:00.000', '2025-02-20T08:30:00.000'] as never }],
            [{ cell: 'B5', value: ['2025-03-10T00:00:00.000'] as never }],
        ]
        const roles = rolesOf({
            pos: 'B2:B5',
            regions: [
                { role: 'signature', top: 0, left: 0, bottom: 0, right: 0 },
                { role: 'code', top: 1, left: 0, bottom: 1, right: 0 },
                { role: 'output', type: 'date', top: 2, left: 0, bottom: 3, right: 0 },
            ],
        })
        useSettingsStore.setState({ settings: { ...DEFAULT_USER_SETTINGS, dateFormat: 'DD.MM.YYYY', timeFormat: 'HH:mm' } })
        try {
            render(<RawTableGrid roles={roles} rows={table} testId="grid" />)

            const text = (address: string) => screen.getByTestId('grid').querySelector(`[data-cell="${address}"]`)
                ?.textContent
            expect(text('B4')).toBe('15.01.2025,20.02.2025 08:30')
            expect(text('B5')).toBe('10.03.2025')
        } finally {
            act(() => useSettingsStore.setState({ settings: DEFAULT_USER_SETTINGS }))
        }
    })

    it('keeps the mark of the cell a table returns on a date it writes in the formats of the reader', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'B2', value: 'Rules Date due()', colspan: 1 }],
            [{ cell: 'B3', value: '2026-10-30', metaInfo: { returnCell: true, usages: [{ start: 0, end: 4, description: 'Rules due', kind: 'rule' }] } }],
        ]
        const roles = rolesOf({
            pos: 'B2:B3',
            regions: [
                { role: 'signature', top: 0, left: 0, bottom: 0, right: 0 },
                { role: 'output', type: 'date', top: 1, left: 0, bottom: 1, right: 0 },
            ],
        })
        useSettingsStore.setState({ settings: { ...DEFAULT_USER_SETTINGS, dateFormat: 'DD.MM.YYYY', timeFormat: 'h:mm:ss A' } })
        try {
            render(<RawTableGrid roles={roles} rows={table} testId="grid" />)

            const cell = screen.getByTestId('grid').querySelector('[data-cell="B3"]')!
            expect(cell).toHaveTextContent('30.10.2026')
            expect(within(cell as HTMLElement).getByTestId('cell-return')).toBeInTheDocument()
            // the link was measured over the stored text, which is not the one shown
            expect(within(cell as HTMLElement).queryByTestId('cell-usage-0')).toBeNull()
        } finally {
            act(() => useSettingsStore.setState({ settings: DEFAULT_USER_SETTINGS }))
        }
    })

    it('draws a cell as it is stored when nothing says it holds a date', () => {
        useSettingsStore.setState({ settings: { ...DEFAULT_USER_SETTINGS, dateFormat: 'DD.MM.YYYY', timeFormat: 'h:mm:ss A' } })
        try {
            render(<RawTableGrid rows={[[{ cell: 'A1', value: '2026-10-30T08:02:09.24' }]]} testId="grid" />)

            expect(screen.getByTestId('grid').querySelector('td')?.textContent).toBe('2026-10-30T08:02:09.24')
        } finally {
            act(() => useSettingsStore.setState({ settings: DEFAULT_USER_SETTINGS }))
        }
    })

    it('paints the cell the way the workbook has it', () => {
        render(<RawTableGrid rows={rows} testId="grid" />)

        const styled = screen.getByTestId('grid').querySelectorAll('td')[1] as HTMLElement
        expect(styled.style.background).toContain('rgb(255, 255, 0)')
        expect(styled.style.fontWeight).toBe('bold')
    })

    it('lines a cell up from top to bottom as the workbook does, its middle named as CSS names it', () => {
        const table: RawTableCell[][] = [[
            { cell: 'A1', value: 'middle', rowspan: 2, style: { valign: 'center' } },
            { cell: 'B1', value: 'top', style: { valign: 'top' } },
        ], [
            { covered: true },
            { cell: 'B2', value: 'bottom', style: { bold: true } },
        ]]

        render(<RawTableGrid rows={table} testId="grid" />)

        const cells = screen.getByTestId('grid').querySelectorAll('td')
        expect(cells[0]).toHaveStyle({ verticalAlign: 'middle' })
        expect(cells[1]).toHaveStyle({ verticalAlign: 'top' })
        // A cell aligned to the bottom, Excel's default, names no alignment and keeps the one of the grid.
        expect((cells[2] as HTMLElement).style.verticalAlign).toBe('')
    })

    it('indents a cell by an em a step, from the side it is aligned to', () => {
        const table: RawTableCell[][] = [[
            { cell: 'A1', value: 'C2', style: { indent: 4 } },
            { cell: 'B1', value: 'total', style: { indent: 2, align: 'right' } },
            { cell: 'C1', value: 'plain' },
        ]]

        render(<RawTableGrid rows={table} testId="grid" />)

        const [left, right, plain] = Array.from(screen.getByTestId('grid').querySelectorAll('td'))
        expect(left!.style.getPropertyValue('--cell-indent-left')).toBe('4em')
        expect(right!.style.getPropertyValue('--cell-indent-right')).toBe('2em')
        expect(right!.style.getPropertyValue('--cell-indent-left')).toBe('')
        expect(plain!.getAttribute('style')).toBeNull()
    })

    describe('in a dark theme', () => {
        const drawDark = (table: RawTableCell[][]) => renderInTheme(
            <RawTableGrid layout={{ firstDataLine: 1 }} rows={table} testId="grid" />,
            { theme: 'dracula', mode: 'dark' }
        )

        it('writes the cells in black on white, as Excel does, so a cell its author filled stays readable', () => {
            const filled: RawTableCell = { cell: 'B1', value: 'filled', style: { background: '#00ffff' } }
            drawDark([[{ cell: 'A1', value: 'plain' }, filled]])

            const paper = paperToken()
            expect(screen.getByTestId('grid'))
                .toHaveStyle({ backgroundColor: paper.colorBgContainer, color: paper.colorText })
            // A cyan cell keeps its fill and is written in the ink of the paper, not in the light text of the theme.
            expect(screen.getByText('filled')).toHaveStyle({ backgroundColor: '#00ffff', color: paper.colorText })
        })

        it('keeps a font colour the workbook gave a cell', () => {
            drawDark([[{ cell: 'A1', value: 'red', style: { color: '#ff0000' } }]])

            expect(screen.getByText('red')).toHaveStyle({ color: '#ff0000' })
        })

        it('numbers the lines in the margin of the screen, which follows the theme', () => {
            drawDark([[{ cell: 'A1', value: 'head' }], [{ cell: 'A2', value: 'case' }]])

            const margin = screen.getByTestId('table-line-number').closest('td')
            expect(margin).not.toHaveStyle({ backgroundColor: paperToken().colorBgContainer })
            // The plain ground of the theme, not the grey of a page.
            expect(margin).toHaveStyle({ backgroundColor: tokenFor('dracula', true).colorBgBase })
        })
    })

    it('draws the borders the workbook has, and the grid line on every other side', () => {
        const table: RawTableCell[][] = [[{
            cell: 'A1',
            value: 'x',
            style: {
                color: '#ffffff',
                border: { bottom: { style: 'solid', width: 2, color: '#ff0000' }, top: { style: 'dashed', width: 1 } },
            },
        }]]

        render(<RawTableGrid rows={table} testId="grid" />)

        const cell = screen.getByTestId('grid').querySelector('td') as HTMLElement
        expect(cell.style.borderBottom).toBe('2px solid rgb(255, 0, 0)')
        // A side without a colour of its own is drawn in the ink of the paper, as Excel draws it, and not in the
        // white the text of the cell has.
        expect(cell.style.borderTop).toBe(`1px dashed ${written(paperToken().colorText)}`)
        expect(cell.style.borderLeft).toBe('')
    })

    it('draws a line the lower cell names under the upper cell, the wider of two lines winning', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'A1', value: 'step' }, { cell: 'B1', value: 'thin', style: { border: { bottom: { width: 1 } } } }],
            [
                { cell: 'A2', value: 'heading', style: { border: { top: { style: 'solid', width: 2 } } } },
                { cell: 'B2', value: 'wide', style: { border: { top: { style: 'solid', width: 2 } } } },
            ],
        ]

        render(<RawTableGrid rows={table} testId="grid" />)

        const cellAt = (address: string) =>
            screen.getByTestId('grid').querySelector(`[data-cell="${address}"]`) as HTMLElement
        expect(cellAt('A1').style.borderBottom).toBe(`2px solid ${written(paperToken().colorText)}`)
        expect(cellAt('A2').style.borderTop).toBe('')
        expect(cellAt('B1').style.borderBottom).toBe(`2px solid ${written(paperToken().colorText)}`)
        expect(cellAt('B2').style.borderTop).toBe('')
    })

    it('draws the line of the grid two cells share once, by the upper or the left one', () => {
        const line: RawTableCellBorder = { right: { style: 'solid', width: 1 } }
        const table: RawTableCell[][] = [
            [{ cell: 'A1', value: 'R1', style: { border: line } }, { cell: 'B1', value: 'Young', rowspan: 2 }],
            [{ cell: 'A2', value: 'R2', style: { border: line } }, { covered: true }],
            [{ cell: 'A3', value: 'R3' }, { cell: 'B3', value: 'Senior' }],
        ]

        render(<RawTableGrid rows={table} testId="grid" />)

        const cellAt = (address: string) => screen.getByTestId('grid').querySelector(`[data-cell="${address}"]`)
        // Along the edge of the table a cell draws the line of the grid on that side as well.
        expect(cellAt('A1')).toHaveStyle({ borderTopStyle: 'solid', borderLeftStyle: 'solid' })
        expect(cellAt('A3')).toHaveStyle({ borderLeftStyle: 'solid', borderBottomStyle: 'solid' })
        // The merged cell is laid out before R2, so a line of the grid on its left would be drawn over the line
        // R2 has on its right.
        expect(cellAt('B1')).toHaveStyle({ borderTopStyle: 'solid', borderRightStyle: 'solid' })
        expect(cellAt('B1')).not.toHaveStyle({ borderLeftStyle: 'solid' })
        expect(cellAt('B3')).toHaveStyle({ borderRightStyle: 'solid', borderBottomStyle: 'solid' })
        expect(cellAt('B3')).not.toHaveStyle({ borderTopStyle: 'solid' })
        expect(cellAt('B3')).not.toHaveStyle({ borderLeftStyle: 'solid' })
    })

    it('frames the table in a solid line along every edge it ends at, a merged cell included', () => {
        const table: RawTableCell[][] = [
            [{ cell: 'A1', value: 'R1' }, { cell: 'B1', value: 'Young', rowspan: 2 }, { cell: 'C1', value: 'x' }],
            [{ cell: 'A2', value: 'R2' }, { covered: true }, { cell: 'C2', value: 'y' }],
        ]

        render(<RawTableGrid rows={table} testId="grid" />)

        const cellAt = (address: string) => screen.getByTestId('grid').querySelector(`[data-cell="${address}"]`)
        expect(cellAt('A1')).toHaveAttribute('data-edge', 'top left')
        expect(cellAt('B1')).toHaveAttribute('data-edge', 'top bottom')
        expect(cellAt('C1')).toHaveAttribute('data-edge', 'top right')
        expect(cellAt('A2')).toHaveAttribute('data-edge', 'left bottom')
        expect(cellAt('C2')).toHaveAttribute('data-edge', 'bottom right')
        const frame = paperToken().colorBorder
        expect(cellAt('C2')).toHaveStyle({ borderRight: `1px solid ${frame}`, borderBottom: `1px solid ${frame}` })
        expect(cellAt('A1')).toHaveStyle({ borderTop: `1px solid ${frame}`, borderLeft: `1px solid ${frame}` })
        // Inside the table a cell draws the fainter line of the grid.
        expect(cellAt('A1')).toHaveStyle({ borderRight: `1px solid ${paperToken().colorBorderSecondary}` })
    })

    it('draws a line naming no colour in the ink of the paper, whatever colour the text has', () => {
        const line: RawTableCellBorder = { bottom: { style: 'solid', width: 1 } }
        const table: RawTableCell[][] = [[
            { cell: 'A1', value: 'filled', style: { background: '#ddebf7', border: line } },
            { cell: 'B1', value: 'red', style: { color: '#ff0000', border: line } },
        ]]

        render(<RawTableGrid rows={table} testId="grid" />)

        const [filled, red] = Array.from(screen.getByTestId('grid').querySelectorAll('td')) as HTMLElement[]
        // The line lies on the paper of the workbook, fill or not, as the text of the table does.
        expect(filled?.style.borderBottom).toBe(`1px solid ${written(paperToken().colorText)}`)
        expect(red?.style.borderBottom).toBe(`1px solid ${written(paperToken().colorText)}`)
    })

    it('draws the pieces of a text in the weights and the colours the workbook gives them', () => {
        const table: RawTableCell[][] = [[{
            cell: 'A1',
            value: 'Datatype Person',
            runs: [
                { text: 'Datatype', style: { color: '#808080' } },
                { text: ' ' },
                { text: 'Person', style: { bold: true, strikeout: true } },
            ],
        }]]

        render(<RawTableGrid rows={table} testId="grid" />)

        const cell = screen.getByTestId('grid').querySelector('td') as HTMLElement
        expect(cell).toHaveTextContent('Datatype Person')
        const pieces = cell.querySelectorAll('span')
        expect(pieces).toHaveLength(3)
        expect((pieces[0] as HTMLElement).style.color).toBe('rgb(128, 128, 128)')
        // A run with a font of its own names every attribute of it: what it leaves out is at its default.
        expect((pieces[0] as HTMLElement).style.fontWeight).toBe('normal')
        expect(pieces[2]).toHaveStyle({ color: paperToken().colorText })
        expect((pieces[1] as HTMLElement).style.fontWeight).toBe('')
        expect((pieces[2] as HTMLElement).style.fontWeight).toBe('bold')
        expect((pieces[2] as HTMLElement).style.textDecoration).toBe('line-through')
        // The text is written in the font of the application, whatever font the workbook names.
        expect((pieces[2] as HTMLElement).style.fontFamily).toBe('')
        expect((pieces[2] as HTMLElement).style.fontSize).toBe('')
    })

    describe('in the Studio look', () => {
        // A rule of one condition: its header, the titles of what it takes and gives, and a line of each.
        const rule: RawTableCell[][] = [
            [
                { cell: 'B2', value: 'Rules Double Rate(Integer age)', colspan: 2, style: { background: '#ff0000' } },
                { covered: true }
            ],
            [{ cell: 'B3', value: 'Age' }, { cell: 'C3', value: 'Rate' }],
            [{ cell: 'B4', value: '18', style: { indent: 2 } }, { cell: 'C4', value: 0.5, type: 'number' }],
            [{ cell: 'B5', value: '65' }, { cell: 'C5', value: 0.25 }],
        ]
        const roles = rolesOf({
            pos: 'B2:C5',
            regions: [
                { role: 'signature', top: 0, left: 0, bottom: 0, right: 1 },
                { role: 'inputTitle', top: 1, left: 0, bottom: 1, right: 0 },
                { role: 'outputTitle', top: 1, left: 1, bottom: 1, right: 1 },
                { role: 'value', type: 'string', top: 2, left: 0, bottom: 3, right: 0 },
                { role: 'output', type: 'string', top: 2, left: 1, bottom: 3, right: 1 },
            ],
            groups: { rows: [3], columns: [] },
            signature: [
                { part: 'keyword', to: 5 },
                { part: 'type', to: 12 },
                { part: 'name', to: 17 },
                { part: 'punctuation', to: 18 },
                { part: 'parameterType', to: 25 },
                { part: 'parameterName', to: 29 },
                { part: 'punctuation', to: 30 },
            ],
        })
        const dark = tokenFor('standard', true)
        const colours = roleColoursOf(dark)
        const cellAt = (address: string) =>
            screen.getByTestId('grid').querySelector(`td[data-cell="${address}"]`) as HTMLElement
        const drawIn = (excelFormatting = false) => renderInTheme(
            <RawTableGrid roles={roles} rows={rule} testId="grid" />,
            { theme: 'standard', mode: 'dark', excelFormatting }
        )

        it('draws each cell by its role, in the colours of the theme, whatever the workbook formats it with', () => {
            drawIn()

            expect(screen.getByTestId('grid')).toHaveStyle({ backgroundColor: dark.colorBgContainer })
            expect(cellAt('B2')).toHaveAttribute('data-role', 'signature')
            expect(cellAt('B2').style.background).toBe('')
            expect(cellAt('B3')).toHaveStyle({ backgroundColor: colours.inputTitleFill })
            expect(cellAt('C3')).toHaveStyle({ backgroundColor: colours.outputTitleFill })
            expect(cellAt('C4')).toHaveStyle({ backgroundColor: colours.outputFill })
            expect(cellAt('B4')).toHaveAttribute('data-role', 'value')
        })

        it('draws a cell the table returns among others bold on the fill of its role, with no line', () => {
            // A SpreadsheetResult marking the last step: its value is returned, the one above is not.
            const marked = rolesOf({
                pos: 'B2:C5',
                regions: [
                    { role: 'signature', top: 0, left: 0, bottom: 0, right: 1 },
                    { role: 'inputTitle', top: 1, left: 0, bottom: 1, right: 0 },
                    { role: 'outputTitle', top: 1, left: 1, bottom: 1, right: 1 },
                    { role: 'value', type: 'string', top: 2, left: 0, bottom: 2, right: 0 },
                    { role: 'output', type: 'number', top: 2, left: 1, bottom: 2, right: 1 },
                    { role: 'key', top: 3, left: 0, bottom: 3, right: 0 },
                    { role: 'output', type: 'number', top: 3, left: 1, bottom: 3, right: 1, returned: true },
                ],
            })
            renderInTheme(<RawTableGrid roles={marked} rows={rule} testId="grid" />, { theme: 'standard', mode: 'dark' })

            expect(cellAt('C5')).toHaveAttribute('data-role', 'output')
            expect(cellAt('C5')).toHaveStyle({ backgroundColor: colours.outputFill, fontWeight: '600' })
            expect(cellAt('C4')).not.toHaveStyle({ fontWeight: '600' })
            expect(cellAt('C4').style.borderBottom).toBe('')
        })

        it('draws a cell of a local value italic in the secondary colour on the fill of its role', () => {
            // A Spreadsheet marking its first step ~: its name and its value are local, the step under it is not.
            const local = rolesOf({
                pos: 'B2:C5',
                regions: [
                    { role: 'signature', top: 0, left: 0, bottom: 0, right: 1 },
                    { role: 'inputTitle', top: 1, left: 0, bottom: 1, right: 0 },
                    { role: 'outputTitle', top: 1, left: 1, bottom: 1, right: 1 },
                    { role: 'value', type: 'string', top: 2, left: 0, bottom: 2, right: 0, local: true },
                    { role: 'output', type: 'number', top: 2, left: 1, bottom: 2, right: 1, local: true },
                    { role: 'value', type: 'string', top: 3, left: 0, bottom: 3, right: 0 },
                    { role: 'output', type: 'number', top: 3, left: 1, bottom: 3, right: 1 },
                ],
            })
            renderInTheme(<RawTableGrid roles={local} rows={rule} testId="grid" />, { theme: 'standard', mode: 'dark' })

            expect(cellAt('B4')).toHaveAttribute('data-role', 'value')
            expect(cellAt('B4')).toHaveStyle({ fontStyle: 'italic', color: colours.faint })
            expect(cellAt('C4')).toHaveAttribute('data-role', 'output')
            expect(cellAt('C4')).toHaveStyle({
                backgroundColor: colours.outputFill,
                fontStyle: 'italic',
                color: colours.faint
            })
            expect(cellAt('C4')).not.toHaveStyle({ fontWeight: '600' })
            expect(cellAt('C5')).not.toHaveStyle({ fontStyle: 'italic' })
            expect(cellAt('C5')).not.toHaveStyle({ color: colours.faint })
        })

        it('draws the marks of a text in the colours of the theme, and every other font of it plain', () => {
            const marked: RawTableCell[][] = rule.map((row, index) => (index !== 3 ? row : [
                { cell: 'B5', value: 'sixty five', runs: [
                    { text: 'sixty', style: { bold: true, color: '#FFC000' } },
                    { text: ' five', style: { italic: true, color: '#123456' } },
                ]},
                { cell: 'C5', value: 0.25 },
            ]))
            renderInTheme(<RawTableGrid roles={roles} rows={marked} testId="grid" />, { theme: 'standard', mode: 'dark' })

            expect(within(cellAt('B5')).getByText('sixty')).toHaveStyle({ color: dark.colorWarningText })
            expect(within(cellAt('B5')).getByText('sixty', { exact: false }).tagName).toBe('SPAN')
            expect(cellAt('B5').querySelector('[style*="italic"]')).toBeNull()
        })

        it('keeps the indent of the workbook, which carries the structure of a table', () => {
            drawIn()

            expect(cellAt('B4').style.getPropertyValue('--cell-indent-left')).toBe('2em')
        })

        it('keeps a cell indented from the right on the right, beside its indent', () => {
            const indented: RawTableCell[][] = rule.map((row, index) => (index !== 3 ? row : [
                { cell: 'B5', value: 'Hello Bob', style: { indent: 4, align: 'right' } },
                { cell: 'C5', value: 0.25 },
            ]))
            renderInTheme(<RawTableGrid roles={roles} rows={indented} testId="grid" />, { theme: 'standard' })

            expect(cellAt('B5').style.textAlign).toBe('right')
            expect(cellAt('B5').style.getPropertyValue('--cell-indent-right')).toBe('4em')
            expect(cellAt('B5').style.getPropertyValue('--cell-indent-left')).toBe('')
        })

        it('lines a title up in the middle and a number on the right', () => {
            drawIn()

            expect(cellAt('B3').style.textAlign).toBe('center')
            // The cell names its own type, which wins over the type of its region.
            expect(cellAt('C4').style.textAlign).toBe('right')
            expect(cellAt('C5').style.textAlign).toBe('')
        })

        it('lines a heading up in the middle, and keeps an indented heading on the left of its indent', () => {
            const steps: RawTableCell[][] = [
                [{ cell: 'B2', value: 'Taxes', colspan: 2 }, { covered: true }],
                [{ cell: 'B3', value: 'SUB', style: { indent: 1 } }, { cell: 'C3', value: 'Decorate' }],
            ]
            const sections = rolesOf({
                pos: 'B2:C3',
                regions: [{ role: 'section', top: 0, left: 0, bottom: 1, right: 1 }],
                signature: [],
            })
            renderInTheme(<RawTableGrid roles={sections} rows={steps} testId="grid" />, { theme: 'standard' })

            expect(cellAt('B2').style.textAlign).toBe('center')
            expect(cellAt('C3').style.textAlign).toBe('center')
            expect(cellAt('B3').style.textAlign).toBe('')
        })

        it('writes the name of the table bold and its keyword, types and punctuation faint', () => {
            drawIn()

            const pieces = Array.from(cellAt('B2').querySelectorAll('span')) as HTMLElement[]
            expect(pieces.map(piece => piece.textContent))
                .toEqual(['Rules', ' Double', ' Rate', '(', 'Integer', ' age', ')'])
            expect(pieces[2]?.style.fontWeight).toBe('bold')
            expect(pieces[0]).toHaveStyle({ color: colours.faint })
            expect(pieces[4]).toHaveStyle({ color: colours.faint })
            expect(pieces[5]?.style.color).toBe('')
        })

        it('draws the lines of the parts of the table, and above the first line of a group', () => {
            drawIn()

            // The lines of the roles are drawn in the base text colour, so the parts of the table stand apart.
            expect(cellAt('B2').style.borderTop).toBe(`1px solid ${written(dark.colorTextBase)}`)
            // The line above the titles is drawn by the header, the cell above them.
            expect(cellAt('B2').style.borderBottom).toBe(`1px solid ${written(dark.colorTextBase)}`)
            expect(cellAt('B3').style.borderTop).toBe('')
            // The group of the last line is set apart by a dotted line, as the Excel style draws it, on the line
            // above it.
            expect(cellAt('B4').style.borderBottom).toBe(`1px dotted ${written(dark.colorTextBase)}`)
            // The last line closes the table.
            expect(cellAt('B5').style.borderBottom).toBe(`1px solid ${written(dark.colorTextBase)}`)
        })

        it('draws the formatting of the workbook with Excel Formatting on', () => {
            drawIn(true)

            expect(screen.getByTestId('grid')).toHaveStyle({ backgroundColor: paperToken().colorBgContainer })
            expect(cellAt('B2').style.background).toContain('rgb(255, 0, 0)')
            expect(cellAt('B2')).not.toHaveAttribute('data-role')
            expect(cellAt('B2').querySelectorAll('span')).toHaveLength(0)
        })

        it('draws a table read with no roles in the formatting of its workbook', () => {
            renderInTheme(<RawTableGrid rows={rule} testId="grid" />, { theme: 'standard', mode: 'dark' })

            expect(cellAt('B2').style.background).toContain('rgb(255, 0, 0)')
        })

        const VARIANTS = THEME_ORDER.flatMap(name => [false, true].map(isDarkMode => ({
            name,
            appearance: isDarkMode ? 'dark' : 'light',
            token: tokenFor(name, isDarkMode),
        })))

        it.each(VARIANTS)('keeps the text of every role readable in $name $appearance', ({ token }) => {
            const theme = roleColoursOf(token)
            const surface = token.colorBgContainer
            const contrastOn = (color: string, fill: string) => {
                const ground = opaque(fill, surface)
                return contrastRatio(opaque(color, ground), ground)
            }

            // The text of a role reads on its fill as the text of the application does on its surfaces.
            for (const fill of [surface, theme.inputTitleFill, theme.outputTitleFill, theme.outputFill]) {
                expect(contrastOn(theme.text, fill)).toBeGreaterThanOrEqual(4.5)
            }
            // A faint text reads as the secondary text of the application.
            expect(contrastOn(theme.faint, surface)).toBeGreaterThanOrEqual(3)
        })

        it.each(VARIANTS)('keeps every mark readable on every fill in $name $appearance', ({ token }) => {
            const theme = roleColoursOf(token)
            const surface = token.colorBgContainer
            const contrastOn = (color: string, fill: string) => {
                const ground = opaque(fill, surface)
                return contrastRatio(opaque(color, ground), ground)
            }
            const fills = [surface, theme.inputTitleFill, theme.outputTitleFill, theme.outputFill]
            const inks = markInksOf(token, fills.map(fill => opaque(fill, surface)))

            for (const ink of Object.values(inks)) {
                for (const fill of fills) {
                    expect(contrastOn(ink, fill)).toBeGreaterThanOrEqual(4.5)
                }
            }
            // Each mark keeps a colour of its own, apart from the text and from the other marks.
            expect(new Set([...Object.values(inks), opaque(token.colorText, surface)]).size).toBe(5)
        })
    })

    describe('code and values in the Studio look', () => {
        // A Spreadsheet step of a formula, a TBasic-free table: the values of each type and a formula.
        const steps: RawTableCell[][] = [
            [
                { cell: 'A1', value: 'Spreadsheet Double Plan()', colspan: 5 },
                { covered: true },
                { covered: true },
                { covered: true },
                { covered: true }
            ],
            [
                { cell: 'A2', value: 'Total' },
                { cell: 'B2', value: 1200, type: 'number' },
                { cell: 'C2', value: '2026-10-15', type: 'date' },
                { cell: 'D2', value: true, type: 'boolean' },
                { cell: 'E2', value: '= $Rate * 18', type: 'code' }
            ],
            [
                { cell: 'A3', value: 'C1' },
                { cell: 'B3', value: 'North' },
                { cell: 'C3', value: 'x', formula: '=1+2' },
                { cell: 'D3', value: 'y' },
                { cell: 'E3', value: 'z' }
            ],
        ]
        const rolesOfKind = (kind?: string) => rolesOf({
            ...(kind !== undefined && { kind }),
            pos: 'A1:E3',
            regions: [
                { role: 'signature', top: 0, left: 0, bottom: 0, right: 4 },
                { role: 'key', top: 1, left: 0, bottom: 1, right: 0 },
                { role: 'value', type: 'string', top: 1, left: 1, bottom: 1, right: 4 },
                { role: 'code', top: 2, left: 0, bottom: 2, right: 0 },
                { role: 'value', type: 'string', top: 2, left: 1, bottom: 2, right: 4 },
            ],
        })
        const { syntax } = variantOf('standard', false)
        const cellAt = (address: string) =>
            screen.getByTestId('grid').querySelector(`td[data-cell="${address}"]`) as HTMLElement
        /** The colour of the piece of the text of a cell that reads as given. */
        const colourOf = (address: string, text: string) => hex([...cellAt(address).querySelectorAll('span')]
            .find(piece => piece.textContent === text)?.style.color)
        /** The colour the code editor of the theme gives a keyword. */
        const highlightedKeyword = () =>
            hex(highlight('if', 'openl', 'standard', false)?.find(piece => piece.text === 'if')?.style?.color)
        /** The colours the custom properties of the page stand for, once `AppStyles` publishes them. */
        const palette = paletteFor('standard', false)
        const drawIn = (rows = steps, kind?: string, formulas = false) => renderInTheme(
            <>
                <AppStyles />
                <RawTableGrid formulas={formulas} roles={rolesOfKind(kind)} rows={rows} testId="grid" />
            </>,
            { theme: 'standard', mode: 'light' }
        )

        it('colours a value by its type, a date whole with its separators', () => {
            drawIn()

            expect(cellAt('B2')).toHaveStyle({ color: palette.syntaxNumber })
            expect(cellAt('C2')).toHaveStyle({ color: palette.syntaxNumber })
            expect(cellAt('C2').querySelectorAll('span')).toHaveLength(0)
            expect(cellAt('D2')).toHaveStyle({ color: palette.syntaxBoolean })
            expect(cellAt('B3')).toHaveStyle({ color: palette.syntaxString })
            // A name of a step holds no value of a type.
            expect(cellAt('A2')).not.toHaveStyle({ color: palette.syntaxString })
        })

        it('highlights the code a cell holds as the code editor of the theme does', async () => {
            drawIn()

            await waitFor(() => expect(colourOf('E2', '18')).toBe(syntax.number))
            expect(cellAt('E2')).toHaveTextContent('= $Rate * 18')
            // A declaration the compiler reads is code too.
            expect(cellAt('A3').querySelectorAll('span').length).toBeGreaterThan(0)
        })

        it('draws the types of the fields of a Datatype faint and highlighted, as the code is', async () => {
            const datatype: RawTableCell[][] = [
                [{ cell: 'A1', value: 'Datatype Vehicle' }, { covered: true }],
                [{ cell: 'A2', value: 'C1' }, { cell: 'B2', value: 'model' }],
                [{ cell: 'A3', value: 'String' }, { cell: 'B3', value: 'year' }],
            ]
            renderInTheme(<RawTableGrid
                rows={datatype}
                testId="grid"
                roles={rolesOf({
                    pos: 'A1:B3',
                    regions: [
                        { role: 'signature', top: 0, left: 0, bottom: 0, right: 1 },
                        { role: 'code', top: 1, left: 0, bottom: 1, right: 0 },
                        { role: 'fieldType', top: 2, left: 0, bottom: 2, right: 0 },
                        { role: 'output', top: 1, left: 1, bottom: 2, right: 1 }
                    ],
                })}
            />, { theme: 'standard', mode: 'light' })

            const colour = (address: string) => getComputedStyle(cellAt(address)).color
            expect(colour('A3')).toBe(colour('A2'))
            expect(colour('A3')).not.toBe(colour('B3'))
            await waitFor(() => expect(cellAt('A3').querySelectorAll('span').length).toBeGreaterThan(0))
        })

        it('highlights the operations of a TBasic table', async () => {
            const tbasic: RawTableCell[][] = [
                [{ cell: 'A1', value: 'TBasic Void Run()' }],
                [{ cell: 'A2', value: 'END IF', type: 'code' }],
            ]
            const keyword = highlightedKeyword()
            renderInTheme(<RawTableGrid
                rows={tbasic}
                testId="grid"
                roles={rolesOf({
                    kind: 'TBasic',
                    pos: 'A1:A2',
                    regions: [
                        { role: 'signature', top: 0, left: 0, bottom: 0, right: 0 },
                        { role: 'value', type: 'code', top: 1, left: 0, bottom: 1, right: 0 }
                    ],
                })}
            />, { theme: 'standard', mode: 'light' })

            await waitFor(() => expect(colourOf('A2', 'END')).toBe(keyword))
            expect(colourOf('A2', 'IF')).toBe(keyword)
        })

        it('draws the formula of a cell plain, as another text than its value', async () => {
            drawIn(steps, undefined, true)
            await waitFor(() => expect(colourOf('E2', '18')).toBe(syntax.number))

            expect(cellAt('C3')).toHaveTextContent('=1+2')
            expect(cellAt('C3').querySelectorAll('span')).toHaveLength(0)
        })

        it('draws code as written in the formatting of the workbook', () => {
            renderInTheme(
                <>
                    <AppStyles />
                    <RawTableGrid roles={rolesOfKind()} rows={steps} testId="grid" />
                </>,
                { theme: 'standard', mode: 'light', excelFormatting: true }
            )

            expect(cellAt('E2').querySelectorAll('span')).toHaveLength(0)
            expect(cellAt('B2')).not.toHaveStyle({ color: palette.syntaxNumber })
        })
    })

    it('leaves out the Excel background of a cell the screen paints itself', () => {
        render(
            <RawTableGrid
                decorate={cell => (cell.cell === 'A2' ? { className: 'marked', painted: true } : undefined)}
                rows={rows}
                testId="grid"
            />
        )

        const marked = screen.getByTestId('grid').querySelectorAll('td')[1] as HTMLElement
        expect(marked.className).toContain('marked')
        expect(marked.style.background).toBe('')
        // The rest of its Excel styling stays.
        expect(marked.style.fontWeight).toBe('bold')
    })

    it('shows the note a reader left on a cell, and marks the cell carrying it', async () => {
        const noted: RawTableCell[][] = [[
            { cell: 'A1', value: 'Premium', comment: 'Agreed with legal\non 3 May' },
            { cell: 'B1', value: 'plain' },
        ]]
        render(<RawTableGrid rows={noted} testId="grid" />)

        const cells = screen.getByTestId('grid').querySelectorAll('td')
        // The cell wearing the note is marked; the one beside it is not.
        expect(cells[0]?.className).not.toEqual(cells[1]?.className)

        await userEvent.hover(cells[0] as Element)

        expect(await screen.findByText(/Agreed with legal/)).toBeInTheDocument()
    })

    it('is a grid that takes the keys only where the keyboard moves around it', async () => {
        const onKeyDown = vi.fn()
        const { rerender } = render(<RawTableGrid rows={rows} testId="grid" />)
        expect(screen.getByRole('table')).toBe(screen.getByTestId('grid'))
        expect(screen.queryByRole('grid')).not.toBeInTheDocument()
        expect(screen.getByTestId('grid')).not.toHaveAttribute('tabindex')

        rerender(<RawTableGrid onKeyDown={onKeyDown} rows={rows} testId="grid" />)
        const grid = screen.getByRole('grid')
        expect(grid).toBe(screen.getByTestId('grid'))
        expect(grid).toHaveAttribute('tabindex', '-1')

        grid.focus()
        await userEvent.keyboard('{ArrowDown}')
        expect(onKeyDown).toHaveBeenCalledWith(expect.objectContaining({ key: 'ArrowDown' }))
    })

    it('draws an empty table without a row', () => {
        render(<RawTableGrid rows={[]} testId="grid" />)

        expect(screen.getByTestId('grid').querySelectorAll('td')).toHaveLength(0)
    })

    it('draws what a cell computed, and the formula behind it when the screen asks', () => {
        const { rerender } = render(<RawTableGrid rows={computed} testId="grid" />)
        expect(screen.getByTestId('grid').querySelectorAll('td')[0]).toHaveTextContent('3')

        rerender(<RawTableGrid formulas rows={computed} testId="grid" />)

        const cells = screen.getByTestId('grid').querySelectorAll('td')
        expect(cells[0]).toHaveTextContent('=1+2')
        // A cell written as a plain value has no formula to show, so it reads the same either way.
        expect(cells[1]).toHaveTextContent('plain')
    })

    // A path wider than its column broke at the last letter that fitted, leaving the end of a name alone on the next
    // line. See EPBDS-17283.
    it('wraps a field path before a dot between its parts, adding nothing to the text', () => {
        const paths: RawTableCell[][] = [[
            { cell: 'A1', value: '_res_.quoteCalculations[0].coverageDetail' },
            { cell: 'B1', value: 1105.25 },
        ]]

        render(<RawTableGrid rows={paths} testId="grid" />)

        const path = screen.getByText('_res_.quoteCalculations[0].coverageDetail')
        expect(afterBreaks(path)).toEqual(['.quoteCalculations[0]', '.coverageDetail'])
        expect(path).toHaveTextContent(/^_res_\.quoteCalculations\[0]\.coverageDetail$/)
        expect(screen.getByText('1105.25').querySelector('wbr')).toBeNull()
    })

    it('leaves the formula unmarked: what the compiler knows describes the value, not the formula', () => {
        const marked: RawTableCell[][] = [[{
            cell: 'A1',
            value: 'Premium',
            formula: '=B1&C1',
            metaInfo: { usages: [{ start: 0, end: 7, description: 'Rules Double Premium()', kind: 'rule' }] },
        }]]

        const { rerender } = render(<RawTableGrid rows={marked} testId="grid" />)
        expect(screen.getByTestId('cell-usage-0')).toHaveTextContent('Premium')

        rerender(<RawTableGrid formulas rows={marked} testId="grid" />)

        // The ranges are measured over the value, so on the formula they would mark whatever happened to be
        // at those positions — and lead somewhere else entirely.
        expect(screen.queryByTestId('cell-usage-0')).toBeNull()
        expect(screen.getByTestId('grid').querySelectorAll('td')[0]).toHaveTextContent('=B1&C1')
    })

    describe('a name of a rule, a datatype or a field', () => {
        const formula: RawTableCell[][] = [
            [{ cell: 'A1', value: 'Spreadsheet Double Plan(Driver driver)' }],
            [{
                cell: 'A2',
                value: '= Rate(driver.age)',
                type: 'code',
                metaInfo: {
                    usages: [
                        { start: 2, end: 6, description: 'Rules Double Rate(int age)', tableId: 't-1', module: 'M', kind: 'rule' },
                        { start: 7, end: 13, description: 'Driver driver', kind: 'datatype' },
                        { start: 14, end: 17, description: 'Field age', kind: 'field' },
                    ],
                },
            }],
        ]
        const roles = rolesOf({
            pos: 'A1:A2',
            regions: [
                { role: 'signature', top: 0, left: 0, bottom: 0, right: 0 },
                { role: 'value', type: 'string', top: 1, left: 0, bottom: 1, right: 0 },
            ],
        })
        const colours = () => [0, 1, 2].map(index => hex(getComputedStyle(screen.getByTestId(`cell-usage-${index}`)).color))

        it('is drawn in the hues the code editor of the theme gives a method called, a type and a member', () => {
            renderInTheme(<RawTableGrid onOpenUsage={vi.fn()} roles={roles} rows={formula} testId="grid" />,
                { theme: 'vscode', mode: 'dark' })

            expect(colours()).toEqual(['#dcdcaa', '#4ec9b0', '#9cdcfe'])
        })

        it('is drawn in the blue, the dark green and the dark grey of Excel in the formatting of the workbook', () => {
            renderInTheme(<RawTableGrid onOpenUsage={vi.fn()} roles={roles} rows={formula} testId="grid" />,
                { theme: 'vscode', mode: 'dark', excelFormatting: true })

            expect(colours()).toEqual(['#0070c0', '#006100', '#595959'])
        })
    })

    // A table of thousands of rows and two hundred columns hung the page for seconds while every cell was drawn.
    // See EPBDS-17096.
    describe('drawn as it scrolls', () => {
        /** How tall jsdom is told a row is, and how tall the element the table scrolls in. */
        const ROW = 20
        const VIEW = 200
        /** A hundred columns: the grid draws rows in blocks of about 2000 cells, so twenty rows a block. */
        const COLUMNS = 100

        /** A table of plain cells, each named by its row and its column. */
        const wide = (height: number): RawTableCell[][] => Array.from({ length: height }, (unused, row) =>
            Array.from({ length: COLUMNS }, (none, column) => ({ cell: `R${row}C${column}`, value: `${row}:${column}` })))

        /** How wide jsdom is told a column of the grid is, the margin included. */
        const COLUMN = 50

        /**
         * How wide a cell is drawn: wider the further right its column of the grid stands, and a fraction of a pixel
         * past a whole one, as a browser lays text out.
         */
        const drawnWidth = (cell: HTMLElement) => 40.25 + Number(cell.dataset['col'] ?? 0)

        beforeEach(() => {
            // A block is as tall as its rows.
            layOut(HTMLTableSectionElement.prototype, 'offsetHeight', function () {
                return this.querySelectorAll('tr').length * ROW
            })
            // A browser rounds the width of an element to the nearest whole pixel there.
            layOut(HTMLTableCellElement.prototype, 'offsetWidth', function () {
                return Math.round(drawnWidth(this))
            })
        })

        /**
         * The element the table scrolls in, as tall as the screen shows it. A browser tells it scrolled after the
         * scrolling, never while the table is drawn, so the test tells it when it has scrolled ({@code scrolled}).
         * A cell lies where its row and its column of the grid put it, under what is scrolled away, and is as wide as
         * {@code drawnWidth} says.
         */
        const scroller = (height = VIEW) => {
            const element = document.createElement('div')
            const at = { top: 0, left: 0, height }
            Object.defineProperty(element, 'clientHeight', { get: () => at.height })
            Object.defineProperty(element, 'clientWidth', { value: 800 })
            // As tall as the rows it scrolls, at most as tall as the grid takes a row not measured yet to be.
            Object.defineProperty(element, 'scrollHeight', { value: 300 * 40 })
            Object.defineProperty(element, 'scrollTop', { get: () => at.top, set: (value: number) => { at.top = value } })
            Object.defineProperty(element, 'scrollLeft', { get: () => at.left, set: (value: number) => { at.left = value } })
            element.scrollTo = (({ top: to }: ScrollToOptions) => {
                at.top = to ?? at.top
            }) as typeof element.scrollTo
            layOut(HTMLTableCellElement.prototype, 'getBoundingClientRect', function () {
                const row = Number(this.closest('tr')?.dataset['row'] ?? 0)
                const col = Number(this.dataset['col'] ?? 0)
                const top = row * ROW - at.top
                const left = col * COLUMN - at.left
                const width = drawnWidth(this)
                return () => ({ top, bottom: top + ROW, left, right: left + COLUMN, width }) as DOMRect
            })
            document.body.append(element)
            onTestFinished(() => element.remove())
            const scrolled = (to = at.top) => act(() => {
                at.top = to
                element.dispatchEvent(new Event('scroll'))
            })
            return { element, at, scrolled }
        }

        /** The rows drawn, by their place in the table. */
        const drawnRows = () => [...screen.getByTestId('grid').querySelectorAll<HTMLElement>('tr[data-row]')]
            .map(row => Number(row.dataset['row']))
        /** The widths the columns of the grid keep, the margin first. */
        const widths = () => [...screen.getByTestId('table-column-widths').children]
            .map(col => (col as HTMLElement).style.width)
        /** The block a row is drawn in. */
        const blockOf = (row: number) =>
            screen.getByTestId('grid').querySelector(`tr[data-row="${row}"]`)?.closest('tbody')

        it('draws the rows in sight and a few around them, not the rows far below', async () => {
            const { element } = scroller()
            render(<RawTableGrid rows={wide(300)} scroller={element} testId="grid" />, { container: element })

            await waitFor(() => expect(drawnRows()).toContain(0))
            const drawn = drawnRows()
            expect(drawn).not.toContain(299)
            expect(drawn.length).toBeLessThan(300)
            // The rows left out keep their room, so the table scrolls as far as it would drawn whole.
            const room = screen.getAllByTestId('table-rows-room')
                .map(body => Number.parseFloat(body.querySelector<HTMLElement>('td')?.style.height ?? '0'))
            expect(Math.max(...room)).toBeGreaterThan(0)
        })

        it('draws the rows scrolled to, and lets go of the ones scrolled past', async () => {
            const { element, scrolled } = scroller()
            render(<RawTableGrid rows={wide(300)} scroller={element} testId="grid" />, { container: element })
            await waitFor(() => expect(drawnRows()).toContain(0))

            // To the end: the rows not drawn yet are taken to be as tall as a row of one line in the theme.
            scrolled(300 * 40)

            await waitFor(() => expect(drawnRows()).toContain(299))
            expect(drawnRows()).not.toContain(0)
            // Assistive technology is told how many rows there are and where each drawn one stands among them.
            expect(screen.getByTestId('grid')).toHaveAttribute('aria-rowcount', '300')
            expect(screen.getByTestId('grid').querySelector('tr[data-row="299"]')).toHaveAttribute('aria-rowindex', '300')
        })

        it('draws a merged cell whole, never splitting it between two blocks of rows', async () => {
            const table = wide(60)
            // Rows 19 to 21 share the first cell, across the end of the first block of twenty rows.
            table[19]![0] = { cell: 'R19C0', value: 'merged', rowspan: 3 }
            table[20]![0] = { covered: true }
            table[21]![0] = { covered: true }
            const { element } = scroller()
            render(<RawTableGrid rows={table} scroller={element} testId="grid" />, { container: element })

            await waitFor(() => expect(drawnRows()).toContain(19))
            expect(blockOf(20)).toBe(blockOf(19))
            expect(blockOf(21)).toBe(blockOf(19))
        })

        it('draws a numbered case whole, its number beside every row it takes', async () => {
            // The second case takes rows 19 to 21, across the end of the first block of twenty rows.
            const caseLines = [19, 3, ...Array.from({ length: 38 }, () => 1)]
            const { element } = scroller()
            render(<RawTableGrid
                layout={{ firstDataLine: 0, caseLines }}
                rows={wide(60)}
                scroller={element}
                testId="grid"
            />, { container: element })

            await waitFor(() => expect(drawnRows()).toContain(19))
            expect(blockOf(21)).toBe(blockOf(19))
            const number = screen.getByTestId('grid')
                .querySelector('tr[data-row="19"] [data-testid=table-line-number]')?.closest('td')
            expect(number).toHaveTextContent('2')
            expect(number).toHaveAttribute('rowspan', '3')
            // The margin keeps its width as well, so a longer number further down does not move the columns.
            await waitFor(() => expect(widths()[0]).toBe('41px'))
        })

        it('scrolls the cell kept in sight into view, down and across, drawn or not', async () => {
            const { element, at } = scroller()
            const { rerender } = render(<RawTableGrid rows={wide(300)} scroller={element} testId="grid" />,
                { container: element })
            await waitFor(() => expect(drawnRows()).toContain(0))

            rerender(<RawTableGrid
                keepInSight={{ row: 250, column: 50 }}
                rows={wide(300)}
                scroller={element}
                testId="grid"
            />)

            // Its block is drawn at once, far below the rows in sight, and the table scrolls to the cell.
            await waitFor(() => expect(drawnRows()).toContain(250))
            await waitFor(() => expect(at.top).toBe(250 * ROW + ROW - VIEW))
            expect(at.left).toBe(50 * COLUMN + COLUMN - 800)
        })

        it('leaves a cell partly in sight where it is, so a double click opens the cell it began on', async () => {
            const { element, at } = scroller()
            const { rerender } = render(<RawTableGrid rows={wide(300)} scroller={element} testId="grid" />,
                { container: element })
            await waitFor(() => expect(drawnRows()).toContain(0))

            // The ninth row is cut off by the bottom of the sheet, the sixteenth column by its right edge.
            rerender(<RawTableGrid
                keepInSight={{ row: 9, column: 15 }}
                rows={wide(300)}
                scroller={element}
                testId="grid"
            />)

            await waitFor(() => expect(drawnRows()).toContain(9))
            expect(at.top).toBe(0)
            expect(at.left).toBe(0)
        })

        it('keeps the cell being written in drawn while the reader scrolls away, so nothing written there is lost', async () => {
            const { element, scrolled } = scroller()
            render(<RawTableGrid
                keepInSight={{ row: 5, column: 0 }}
                rows={wide(300)}
                scroller={element}
                testId="grid"
            />, { container: element })
            await waitFor(() => expect(drawnRows()).toContain(5))
            const open = screen.getByTestId('grid').querySelector('[data-cell="R5C0"]')

            scrolled(300 * 40)

            await waitFor(() => expect(drawnRows()).toContain(299))
            // The block is the same, not drawn anew, and the rows between keep their room.
            expect(screen.getByTestId('grid').querySelector('[data-cell="R5C0"]')).toBe(open)
            expect(drawnRows()).not.toContain(150)
            expect(screen.getAllByTestId('table-rows-room').length).toBeGreaterThan(2)
        })

        it('keeps the widest width each column was drawn at, so the columns stand still as the rows go by', async () => {
            const { element } = scroller()
            render(<RawTableGrid rows={wide(60)} scroller={element} testId="grid" />, { container: element })

            await waitFor(() => expect(widths()[3]).toBe('44px'))
            expect(widths()).toHaveLength(COLUMNS)
        })

        // A column held at the width of its cell rounded down wrapped a value of several aliases, which then opened as
        // text instead of as a list of values. See EPBDS-17140.
        it('widens a column to the whole pixel past its cell, so a cell a fraction of a pixel wider does not wrap',
            async () => {
                const { element } = scroller()
                render(<RawTableGrid rows={wide(1)} scroller={element} testId="grid" />, { container: element })

                // The cell of the fourth column of the grid is drawn 43.25 pixels wide.
                await waitFor(() => expect(widths()[3]).toBe('44px'))
            })

        it('starts the widths anew when the cells are written otherwise, as their formulas', async () => {
            const { element } = scroller()
            const { rerender } = render(<RawTableGrid rows={wide(60)} scroller={element} testId="grid" />,
                { container: element })
            await waitFor(() => expect(widths()[3]).toBe('44px'))
            const before = screen.getByTestId('table-column-widths')

            rerender(<RawTableGrid formulas rows={wide(60)} scroller={element} testId="grid" />)

            // Other widths, read from the cells as they are written now, not kept from the values before.
            expect(screen.getByTestId('table-column-widths')).not.toBe(before)
            await waitFor(() => expect(widths()[3]).toBe('44px'))
        })

        it('draws every row where the element it scrolls in has no layout to measure', () => {
            const { element } = scroller(0)
            render(<RawTableGrid rows={wide(300)} scroller={element} testId="grid" />, { container: element })

            expect(screen.getByTestId('grid').querySelectorAll('tr')).toHaveLength(300)
        })

        it('draws the rows as they scroll once the element it scrolls in is laid out', async () => {
            const resized: Array<() => void> = []
            const observer = globalThis.ResizeObserver
            globalThis.ResizeObserver = class {
                constructor(told: ResizeObserverCallback) {
                    resized.push(() => told([], this))
                }

                observe() {}

                unobserve() {}

                disconnect() {}
            }
            onTestFinished(() => {
                globalThis.ResizeObserver = observer
            })
            const { element, at } = scroller(0)
            render(<RawTableGrid rows={wide(300)} scroller={element} testId="grid" />, { container: element })
            expect(drawnRows()).toHaveLength(0)
            expect(screen.getByTestId('grid').querySelectorAll('tr')).toHaveLength(300)

            // The screen it sits on is laid out, and the element is told it has a height now.
            at.height = VIEW
            act(() => resized.forEach(tell => tell()))

            await waitFor(() => expect(drawnRows()).toContain(0))
            expect(drawnRows()).not.toContain(299)
        })
    })
})
