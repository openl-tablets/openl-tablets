import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { formatLocalDateTime } from '../../utils/dateFormat'
import { CellValueEditor } from './CellValueEditor'

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en' } }) }
})

/**
 * @author Yury Molchan
 */
describe('CellValueEditor', () => {
    /** Draws the editor of the given kind holding the given value, and hands back what it reports a change to. */
    const editor = (kind: 'boolean' | 'text' | 'date', value = 'true') => {
        const onChange = vi.fn()
        const { container } = render(
            <CellValueEditor
                asked={undefined}
                className="field"
                kind={kind}
                onCancel={vi.fn()}
                onChange={onChange}
                onCommit={vi.fn()}
                value={value}
            />
        )
        return { container, onChange }
    }

    it('gives the class of a field to a field to write in', () => {
        const { container } = editor('text')

        expect(container.querySelector('.field')).toBe(screen.getByTestId('table-cell-input'))
    })

    it.each(['', '.1', '.12', '.123'])('opens a date cell with its time and fraction "%s" (EPBDS-17567)', fraction => {
        const value = `2026-12-28T10:31:29${fraction}`
        const { onChange } = editor('date', value)

        expect(screen.getByRole('textbox')).toHaveValue(formatLocalDateTime(value))
        expect(onChange).not.toHaveBeenCalled()
    })

    it('lets a number cell of a module with constants take the name of one (EPBDS-13456)', () => {
        const onChange = vi.fn()
        render(
            <CellValueEditor
                asked={{ editor: 'numeric', constants: ['Const16', 'Const20'], intOnly: true }}
                kind="numeric"
                onCancel={vi.fn()}
                onChange={onChange}
                onCommit={vi.fn()}
                value=""
            />
        )

        const field = screen.getByTestId('table-cell-input')
        fireEvent.change(field, { target: { value: 'Const16' } })

        expect(onChange).toHaveBeenCalledWith('Const16')
        expect(field).toHaveAttribute('list', screen.getByTestId('table-cell-constants').id)
        expect([...screen.getByTestId('table-cell-constants').querySelectorAll('option')].map(o => o.value))
            .toEqual(['Const16', 'Const20'])
    })

    it('keeps a number cell without constants to numbers', () => {
        render(
            <CellValueEditor
                asked={{ editor: 'numeric', intOnly: true }}
                kind="numeric"
                onCancel={vi.fn()}
                onChange={vi.fn()}
                onCommit={vi.fn()}
                value="5"
            />
        )

        expect(screen.getByRole('spinbutton')).toBe(screen.getByTestId('table-cell-input'))
        expect(screen.queryByTestId('table-cell-constants')).toBeNull()
    })

    it('gives a yes-or-no cell its checkbox alone, with no field around it (EPBDS-17251)', () => {
        const { container } = editor('boolean')

        expect(screen.getByTestId('table-cell-input')).toBeChecked()
        expect(container.querySelector('.field')).toBeNull()
    })

    it('shows an empty yes-or-no cell partly ticked, as neither yes nor no (EPBDS-2254)', () => {
        editor('boolean', '')

        expect(screen.getByTestId('table-cell-input')).toBePartiallyChecked()
    })

    it.each([
        ['', 'true'],
        ['true', 'false'],
        ['false', ''],
        ['no', ''],
    ])('brings a yes-or-no cell holding "%s" round to "%s" on a click (EPBDS-2254)', (held, written) => {
        const { onChange } = editor('boolean', held)

        fireEvent.click(screen.getByTestId('table-cell-input'))

        expect(onChange).toHaveBeenCalledExactlyOnceWith(written)
    })

    it.each(['Backspace', 'Delete'])('empties a yes-or-no cell on %s (EPBDS-2254)', key => {
        const { onChange } = editor('boolean')

        expect(fireEvent.keyDown(screen.getByTestId('table-cell-input'), { key })).toBe(false)
        expect(onChange).toHaveBeenCalledExactlyOnceWith('')
    })

    it('wraps a long formula over the lines of its field, and keeps it on Enter (EPBDS-17432)', () => {
        const onCommit = vi.fn()
        render(
            <CellValueEditor
                asked={undefined}
                kind="formula"
                onCancel={vi.fn()}
                onChange={vi.fn()}
                onCommit={onCommit}
                value='= region == "North" ? $Base * 0.1 : (age < 25 ? $Base * 0.05 : 0.0)'
            />
        )

        const field = screen.getByTestId('table-cell-input')
        expect(field.tagName).toBe('TEXTAREA')
        // Enter keeps the formula rather than writing a line break into it.
        expect(fireEvent.keyDown(field, { key: 'Enter' })).toBe(false)
        expect(onCommit).toHaveBeenCalledOnce()
    })
})
