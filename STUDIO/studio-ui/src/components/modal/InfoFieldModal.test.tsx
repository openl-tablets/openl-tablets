import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { InfoFieldModal } from './InfoFieldModal'

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en', resolvedLanguage: 'en' } }) }
})

describe('InfoFieldModal', () => {
    it('shows the text in a dialog closed by a button in the UI language', async () => {
        const { container } = render(<InfoFieldModal text="What the field means" />)

        await userEvent.click(container.querySelector('.anticon-info-circle')!)

        expect(await screen.findByText('What the field means')).toBeInTheDocument()
        expect(screen.getByRole('button', { name: 'common:btn.ok' })).toBeInTheDocument()
    })

    it.each(['{Enter}', ' '])('opens the dialog from the keyboard, on "%s"', async key => {
        render(<InfoFieldModal text="What the field means" />)

        await userEvent.tab()
        expect(screen.getByRole('button', { name: 'common:details' })).toHaveFocus()
        await userEvent.keyboard(key)

        expect(await screen.findByText('What the field means')).toBeInTheDocument()
    })
})
