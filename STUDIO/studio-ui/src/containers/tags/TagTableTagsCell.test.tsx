import { fireEvent, render, screen, within } from '@testing-library/react'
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

    it('adds the value typed on Enter or on leaving the field, and nothing left blank', async () => {
        const props = actions()
        render(<TagTableTagsCell {...props} tags={[]} tagTypeId={7} />)

        await userEvent.click(screen.getByText('tags:add_tag'))
        await userEvent.type(screen.getByRole('textbox'), 'Auto{Enter}')
        await userEvent.click(screen.getByText('tags:add_tag'))
        await userEvent.type(screen.getByRole('textbox'), 'Home')
        await userEvent.tab()
        await userEvent.click(screen.getByText('tags:add_tag'))
        await userEvent.type(screen.getByRole('textbox'), '{Enter}')

        expect(props.createTag.mock.calls).toEqual([['Auto', 7], ['Home', 7]])
        expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
    })

    it('closes a field on Escape and sends nothing: no value is added, a renamed one stays', async () => {
        const props = actions()
        render(<TagTableTagsCell {...props} tags={[tag(1, 'A')]} tagTypeId={7} />)

        await userEvent.click(screen.getByText('tags:add_tag'))
        await userEvent.type(screen.getByRole('textbox'), 'Auto{Escape}')
        expect(screen.queryByRole('textbox')).not.toBeInTheDocument()

        fireEvent.doubleClick(screen.getByText('A'))
        await userEvent.type(await screen.findByRole('textbox'), '2{Escape}')
        expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
        expect(screen.getByText('A')).toBeInTheDocument()

        expect(props.createTag).not.toHaveBeenCalled()
        expect(props.updateTag).not.toHaveBeenCalled()

        // A field opened again starts empty, and what is typed in it is sent as before.
        await userEvent.click(screen.getByText('tags:add_tag'))
        await userEvent.type(screen.getByRole('textbox'), 'Home{Enter}')
        expect(props.createTag).toHaveBeenCalledExactlyOnceWith('Home', 7)
    })

    it('adds and renames a value from the keyboard', async () => {
        const props = actions()
        render(<TagTableTagsCell {...props} tags={[tag(1, 'A')]} tagTypeId={7} />)

        screen.getByRole('button', { name: /tags:add_tag/ }).focus()
        await userEvent.keyboard('{Enter}')
        await userEvent.type(screen.getByRole('textbox'), 'Auto{Enter}')
        screen.getByRole('button', { name: 'A' }).focus()
        await userEvent.keyboard('{Enter}')
        const field = await screen.findByRole('textbox')
        await userEvent.clear(field)
        await userEvent.type(field, 'B{Enter}')

        expect(props.createTag).toHaveBeenCalledExactlyOnceWith('Auto', 7)
        expect(props.updateTag).toHaveBeenCalledExactlyOnceWith(tag(1, 'B'))
    })

    it('sends a value without the spaces typed around it, which the server refuses in a name', async () => {
        const props = actions()
        render(<TagTableTagsCell {...props} tags={[tag(1, 'A')]} tagTypeId={7} />)

        await userEvent.click(screen.getByText('tags:add_tag'))
        await userEvent.type(screen.getByRole('textbox'), ' Auto {Enter}')
        fireEvent.doubleClick(screen.getByText('A'))
        const field = await screen.findByRole('textbox')
        await userEvent.clear(field)
        await userEvent.type(field, 'Home {Enter}')
        fireEvent.doubleClick(screen.getByText('A'))
        await userEvent.type(await screen.findByRole('textbox'), ' {Enter}')

        expect(props.createTag).toHaveBeenCalledExactlyOnceWith('Auto', 7)
        expect(props.updateTag).toHaveBeenCalledExactlyOnceWith(tag(1, 'Home'))
    })

    it('deletes the tag whose close control is pressed', async () => {
        const props = actions()
        render(<TagTableTagsCell {...props} tags={[tag(1, 'A'), tag(2, 'B')]} tagTypeId={7} />)

        // The close control is named by the locale of Ant Design.
        await userEvent.click(within(screen.getByText('B').parentElement!).getByRole('button', { name: /close/i }))

        expect(props.deleteTag).toHaveBeenCalledExactlyOnceWith(tag(2, 'B'))
    })
})
