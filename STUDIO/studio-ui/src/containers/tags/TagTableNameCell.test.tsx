import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'

import { TagTableNameCell } from './TagTableNameCell'

describe('TagTableNameCell', () => {

    it('opens the field from the keyboard, so a tag is renamed without a mouse', async () => {
        render(<TagTableNameCell name="Rating" onChange={vi.fn().mockResolvedValue(true)} />)

        await userEvent.tab()
        await userEvent.keyboard('{Enter}')

        expect(await screen.findByRole('textbox')).toHaveValue('Rating')
    })

    it('opens the field with the space bar too, and leaves it closed on any other key', async () => {
        render(<TagTableNameCell name="Rating" onChange={vi.fn().mockResolvedValue(true)} />)

        await userEvent.tab()
        await userEvent.keyboard('a')
        expect(screen.queryByRole('textbox')).toBeNull()

        await userEvent.keyboard(' ')
        expect(await screen.findByRole('textbox')).toHaveValue('Rating')
    })

    it('reports the new name once the field is left', async () => {
        const onChange = vi.fn().mockResolvedValue(true)
        render(<TagTableNameCell name="Rating" onChange={onChange} />)

        await userEvent.click(screen.getByText('Rating'))
        const field = await screen.findByRole('textbox')
        await userEvent.clear(field)
        await userEvent.type(field, 'Coverage')
        await userEvent.tab()

        await waitFor(() => expect(onChange).toHaveBeenCalledWith('Coverage'))
    })

    it('reports a new name without the spaces around it, and nothing for the old name with spaces', async () => {
        const onChange = vi.fn().mockResolvedValue(true)
        render(<TagTableNameCell name="Rating" onChange={onChange} />)

        await userEvent.click(screen.getByText('Rating'))
        await userEvent.type(await screen.findByRole('textbox'), ' {Enter}')
        await userEvent.click(screen.getByText('Rating'))
        const field = await screen.findByRole('textbox')
        await userEvent.clear(field)
        await userEvent.type(field, ' Coverage {Enter}')

        await waitFor(() => expect(onChange).toHaveBeenCalledExactlyOnceWith('Coverage'))
    })

    it('sends nothing when the name is left as it was, or blank', async () => {
        const onChange = vi.fn().mockResolvedValue(true)
        render(<TagTableNameCell name="Rating" onChange={onChange} />)

        await userEvent.click(screen.getByText('Rating'))
        await userEvent.type(await screen.findByRole('textbox'), '{Enter}')
        await userEvent.click(screen.getByText('Rating'))
        const field = await screen.findByRole('textbox')
        await userEvent.clear(field)
        await userEvent.type(field, '  {Enter}')

        expect(onChange).not.toHaveBeenCalled()
        expect(screen.getByText('Rating')).toBeInTheDocument()
    })

    it('closes the field on Escape with the name as it was, and sends nothing', async () => {
        const onChange = vi.fn().mockResolvedValue(true)
        render(<TagTableNameCell name="Rating" onChange={onChange} />)

        await userEvent.click(screen.getByText('Rating'))
        const field = await screen.findByRole('textbox')
        await userEvent.clear(field)
        await userEvent.type(field, 'Coverage{Escape}')
        // Some browsers tell a field taken off the page that it lost the focus.
        fireEvent.blur(field)

        expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
        expect(screen.getByText('Rating')).toBeInTheDocument()
        expect(onChange).not.toHaveBeenCalled()

        // The next edit is sent as before.
        await userEvent.click(screen.getByText('Rating'))
        await userEvent.type(await screen.findByRole('textbox'), '2{Enter}')
        await waitFor(() => expect(onChange).toHaveBeenCalledExactlyOnceWith('Rating2'))
    })

    it('shows the name the tag type was given elsewhere', () => {
        const { rerender } = render(<TagTableNameCell name="Rating" onChange={vi.fn()} />)

        rerender(<TagTableNameCell name="Coverage" onChange={vi.fn()} />)

        expect(screen.getByText('Coverage')).toBeInTheDocument()
    })
})
