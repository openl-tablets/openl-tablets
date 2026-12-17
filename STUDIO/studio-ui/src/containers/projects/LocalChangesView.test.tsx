import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { notification } from 'antd'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { getLocalHistory, restoreLocalHistory } from '../../services/localHistory'
import { formatDateTime } from '../../utils/dateFormat'
import { LocalChangesView } from './LocalChangesView'

vi.mock('../../services/localHistory', () => ({
    getLocalHistory: vi.fn(),
    restoreLocalHistory: vi.fn(),
}))

const { translate } = vi.hoisted(() => ({
    translate: (key: string, values?: { count?: number; modifiedOn?: string }) => {
        if (values?.modifiedOn) {
            return `${key}:${values.modifiedOn}`
        }
        return values?.count === undefined ? key : `${key}:${values.count}`
    },
}))

vi.mock('react-i18next', () => ({
    useTranslation: () => ({ t: translate }),
}))

vi.mock('antd', async () => (await import('testing/staticAntdApp')).withStaticApp({
    Alert: ({ title }: { title: React.ReactNode }) => <div role="alert">{title}</div>,
    Button: ({ children, disabled, onClick, ...props }: {
        children: React.ReactNode
        disabled?: boolean
        onClick?: () => void
        type?: string
        'data-testid'?: string
    }) => (
        <button
            data-testid={props['data-testid']}
            disabled={disabled}
            onClick={onClick}
            type="button"
        >
            {children}
        </button>
    ),
    Checkbox: ({ checked, onChange, ...props }: {
        checked?: boolean
        onChange?: (event: { target: { checked: boolean } }) => void
        'aria-label'?: string
    }) => (
        <input
            aria-label={props['aria-label']}
            checked={checked}
            onChange={event => onChange?.({ target: { checked: event.target.checked } })}
            type="checkbox"
        />
    ),
    Empty: Object.assign(
        ({ description }: { description: React.ReactNode }) => <div>{description}</div>,
        { PRESENTED_IMAGE_SIMPLE: 'simple' }
    ),
    Modal: ({ children, onOk, open, title }: {
        children: React.ReactNode
        onOk: () => void
        open: boolean
        title: React.ReactNode
    }) => open ? (
        <div role="dialog">
            <h2>{title}</h2>
            {children}
            <button onClick={onOk}>confirm restore</button>
        </div>
    ) : null,
    notification: { error: vi.fn(), success: vi.fn() },
    Spin: ({ children }: { children: React.ReactNode }) => <>{children}</>,
    Typography: {
        Link: ({ children, onClick }: {
            children: React.ReactNode
            onClick?: React.MouseEventHandler<HTMLAnchorElement>
        }) => <a href="#restore" onClick={onClick}>{children}</a>,
    },
}))

const history = [
    { id: '200_current', modifiedOn: '2026-10-30T09:00:00Z', current: true },
    { id: '100', modifiedOn: '2026-10-29T18:20:19Z' },
    { id: 'Revision Version' },
]
// A version is shown at its moment, formatted as every other date of the screens is.
const yesterday = formatDateTime('2026-10-29T18:20:19Z')!

describe('LocalChangesView', () => {
    const open = vi.fn()

    beforeEach(() => {
        vi.clearAllMocks()
        vi.mocked(getLocalHistory).mockResolvedValue(history)
        vi.mocked(restoreLocalHistory).mockResolvedValue()
        vi.stubGlobal('open', open)
    })

    it('loads the selected module and compares the two most recently selected versions', async () => {
        render(<LocalChangesView moduleName="Pricing" onRestored={vi.fn()} projectId="p1" />)

        expect(await screen.findByText(yesterday)).toBeInTheDocument()
        // the revision the module was opened at has no moment of its own
        expect(screen.getByText('browser.local_history.opened_revision')).toBeInTheDocument()
        expect(screen.getByRole('heading', { level: 1, name: 'browser.local_history.title' }))
            .toBeInTheDocument()
        expect(screen.getByTestId('local-changes-count')).toHaveTextContent('browser.local_history.summary:2')
        expect(getLocalHistory).toHaveBeenCalledWith('p1', 'Pricing')
        const compare = screen.getByTestId('compare-local-history')
        expect(compare).toBeDisabled()

        await userEvent.click(screen.getByLabelText(`browser.local_history.select_version:${yesterday}`))
        expect(compare).toBeEnabled()
        await userEvent.click(compare)

        // The comparison window is told what to compare and starts it itself. It is the window every
        // comparison is shown in, because a session holds one comparison at a time.
        expect(open).toHaveBeenCalledWith(
            expect.stringContaining('/compare?projectId=p1&module=Pricing&first=100&second=200_current'),
            'compare_win',
            expect.stringContaining('width=1240')
        )
        // The window heads the two versions as the list names them, the current one marked so (EPBDS-17408).
        const address = new URL(open.mock.lastCall![0] as string, 'http://localhost')
        expect(address.searchParams.get('firstName')).toBe(yesterday)
        expect(address.searchParams.get('secondName'))
            .toBe(`browser.local_history.current_version:${formatDateTime('2026-10-30T09:00:00Z')!}`)
    })

    it('restores a version, refreshes history and tells the screen that opened it to read the module again', async () => {
        const onRestored = vi.fn()
        render(<LocalChangesView moduleName="Pricing" onRestored={onRestored} projectId="p1" />)
        await screen.findByText(yesterday)

        await userEvent.click(screen.getAllByRole('link', { name: 'browser.local_history.restore' })[0]!)
        expect(screen.getByRole('dialog')).toHaveTextContent(
            `browser.local_history.confirm_restore_message:${yesterday}`
        )
        await userEvent.click(screen.getByText('confirm restore'))

        await waitFor(() => expect(restoreLocalHistory).toHaveBeenCalledWith('p1', 'Pricing', '100'))
        await waitFor(() => expect(getLocalHistory).toHaveBeenCalledTimes(2))
        expect(notification.success).toHaveBeenCalledWith({
            title: 'browser.local_history.restore_succeeded',
        })
        expect(onRestored).toHaveBeenCalledOnce()
    })

    it('shows the empty state when the module has no local changes', async () => {
        vi.mocked(getLocalHistory).mockResolvedValue([])

        render(<LocalChangesView moduleName="Pricing" onRestored={vi.fn()} projectId="p1" />)

        expect(await screen.findByText('browser.local_history.empty')).toBeInTheDocument()
        expect(screen.queryByTestId('compare-local-history')).toBeNull()
    })

    it('says the history could not be read in place of the list', async () => {
        vi.mocked(getLocalHistory).mockRejectedValue(new Error('Module is gone'))

        render(<LocalChangesView moduleName="Pricing" onRestored={vi.fn()} projectId="p1" />)

        expect(await screen.findByRole('alert')).toHaveTextContent('browser.local_history.load_failed')
        expect(screen.queryByText('browser.local_history.empty')).toBeNull()
        expect(screen.queryByTestId('compare-local-history')).toBeNull()
    })

    it('tells why a version was not restored, and leaves the module as it is', async () => {
        vi.mocked(restoreLocalHistory).mockRejectedValue(new Error('Module is locked'))
        const onRestored = vi.fn()
        render(<LocalChangesView moduleName="Pricing" onRestored={onRestored} projectId="p1" />)
        await screen.findByText(yesterday)

        await userEvent.click(screen.getAllByRole('link', { name: 'browser.local_history.restore' })[0]!)
        await userEvent.click(screen.getByText('confirm restore'))

        await waitFor(() => expect(notification.error).toHaveBeenCalledWith({
            title: 'browser.local_history.restore_failed',
            description: 'Module is locked',
        }))
        expect(screen.queryByRole('dialog')).toBeNull()
        expect(onRestored).not.toHaveBeenCalled()
        expect(getLocalHistory).toHaveBeenCalledOnce()
    })
})
