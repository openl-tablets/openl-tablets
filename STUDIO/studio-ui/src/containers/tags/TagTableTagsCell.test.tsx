import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'

import { TagTableTagsCell, type Tag } from './TagTableTagsCell'

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

const tag = (id: number, name: string): Tag => ({ id, name, tagTypeId: 7 })

const actions = () => ({ createTag: vi.fn(), updateTag: vi.fn(), deleteTag: vi.fn() })

describe('TagTableTagsCell', () => {
    it('renames the tag that was double-clicked even if the list changes meanwhile', async () => {
        const props = actions()
        const { rerender } = render(
            <TagTableTagsCell {...props} tags={[tag(1, 'A'), tag(2, 'B'), tag(3, 'C')]} tagTypeId={7} />)
        fireEvent.doubleClick(screen.getByText('B'))
        const field = await screen.findByRole('textbox')
        await userEvent.clear(field)
        await userEvent.type(field, 'B2')

        // Another value is deleted while the field is open.
        rerender(<TagTableTagsCell {...props} tags={[tag(2, 'B'), tag(3, 'C')]} tagTypeId={7} />)
        await userEvent.type(screen.getByRole('textbox'), '{Enter}')

        expect(props.updateTag).toHaveBeenCalledExactlyOnceWith(tag(2, 'B2'))
    })

    it('sends nothing when the value is left as it was, or blank', async () => {
        const props = actions()
        render(<TagTableTagsCell {...props} tags={[tag(1, 'A')]} tagTypeId={7} />)

        fireEvent.doubleClick(screen.getByText('A'))
        await userEvent.type(await screen.findByRole('textbox'), '{Enter}')
        fireEvent.doubleClick(screen.getByText('A'))
        const field = await screen.findByRole('textbox')
        await userEvent.clear(field)
        await userEvent.type(field, '  {Enter}')

        expect(props.updateTag).not.toHaveBeenCalled()
        expect(screen.getByText('A')).toBeInTheDocument()
    })
})
