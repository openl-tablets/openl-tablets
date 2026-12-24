import type { ReactNode } from 'react'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { CellColourPicker } from './CellColourPicker'

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en' } }) }
})

// The popover of Ant Design keeps a closed palette in the document, hidden by a class: this one draws it only while
// open.
vi.mock('antd', async () => {
    const antd = await vi.importActual<typeof import('antd')>('antd')
    interface PopoverProps {
        open: boolean
        content: ReactNode
        children: ReactNode
        onOpenChange: (open: boolean) => void
    }
    const Popover = ({ open, content, children, onOpenChange }: PopoverProps) => (
        <div>
            <span data-testid="trigger" onClick={() => onOpenChange(!open)}>{children}</span>
            {open && content}
        </div>
    )
    return { ...antd, Popover }
})

const picker = (disabled: boolean, onPreview: (colour: unknown) => void) => (
    <CellColourPicker
        className="picker"
        disabled={disabled}
        icon={<span />}
        onPick={vi.fn()}
        onPreview={onPreview}
        testId="picker"
        title="Fill"
    />
)

describe('CellColourPicker', () => {
    it('keeps the palette closed once the button was disabled while it was open', async () => {
        const onPreview = vi.fn()
        const { rerender } = render(picker(false, onPreview))
        await userEvent.click(screen.getByTestId('picker'))
        expect(screen.getByTestId('table-edit-palette')).toBeInTheDocument()

        // No cell is picked any more: the colour shown on it is taken back off.
        rerender(picker(true, onPreview))
        expect(onPreview).toHaveBeenLastCalledWith(null)
        expect(screen.queryByTestId('table-edit-palette')).not.toBeInTheDocument()

        // Picking a cell again does not bring the palette back by itself.
        rerender(picker(false, onPreview))
        expect(screen.queryByTestId('table-edit-palette')).not.toBeInTheDocument()
        expect(onPreview).toHaveBeenCalledTimes(1)
    })
})
