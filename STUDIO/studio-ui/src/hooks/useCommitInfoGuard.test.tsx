import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useCommitInfoGuard } from './useCommitInfoGuard'

const { apiCallMock, fetchUserProfileMock, userProfileMock } = vi.hoisted(() => ({
    apiCallMock: vi.fn(),
    fetchUserProfileMock: vi.fn(),
    userProfileMock: {
        current: {
            username: 'jane',
            firstName: '',
            lastName: '',
            displayName: '',
            email: '',
        },
    },
}))

vi.mock('../services', () => ({
    apiCall: (...args: unknown[]) => apiCallMock(...args),
}))

vi.mock('store', () => ({
    // The request layer reads the application store as it loads.
    useAppStore: { getState: () => ({}) },
    useUserStore: () => ({
        userProfile: userProfileMock.current,
        fetchUserProfile: fetchUserProfileMock,
    }),
}))

vi.mock('../containers/users/UserProfileCompletionModal', () => ({
    UserProfileCompletionModal: ({
        onCancel,
        onSave,
        open,
    }: {
        onCancel: () => void
        onSave: () => void | Promise<void>
        open: boolean
    }) => open ? (
        <div data-testid="commit-info-modal">
            <button data-testid="commit-info-cancel" onClick={onCancel} type="button">Cancel</button>
            {/* Mirror the real modal: await onSave and swallow its rejection so the modal can show the error. */}
            <button data-testid="commit-info-save" onClick={() => { void Promise.resolve(onSave()).catch(() => {}) }} type="button">Save</button>
        </div>
    ) : null,
}))

type Run = (action: () => void | Promise<void>) => Promise<void>

const Harness = ({ onRun }: { onRun: (run: Run) => void }) => {
    const { runWithCommitInfo, commitInfoModal } = useCommitInfoGuard()
    onRun(runWithCommitInfo)
    return <>{commitInfoModal}</>
}

describe('useCommitInfoGuard', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        userProfileMock.current = {
            username: 'jane',
            firstName: '',
            lastName: '',
            displayName: '',
            email: '',
        }
        apiCallMock.mockResolvedValue({ firstName: '', lastName: '', displayName: '', email: '' })
    })

    it('runs the action immediately when commit info is already filled', async () => {
        userProfileMock.current = {
            username: 'jane',
            firstName: 'Jane',
            lastName: 'Doe',
            displayName: 'Jane Doe',
            email: 'jane@example.com',
        }
        const action = vi.fn()
        let run!: Run

        render(<Harness onRun={value => { run = value }} />)

        await act(async () => {
            await run(action)
        })

        expect(action).toHaveBeenCalledTimes(1)
        expect(screen.queryByTestId('commit-info-modal')).toBeNull()
    })

    it('opens the modal and resumes the pending action after save', async () => {
        const action = vi.fn()
        let run!: Run

        render(<Harness onRun={value => { run = value }} />)

        await act(async () => {
            await run(action)
        })

        expect(screen.getByTestId('commit-info-modal')).toBeTruthy()
        expect(action).not.toHaveBeenCalled()

        await userEvent.click(screen.getByTestId('commit-info-save'))

        await waitFor(() => expect(action).toHaveBeenCalledTimes(1))
        expect(fetchUserProfileMock).toHaveBeenCalled()
        expect(screen.queryByTestId('commit-info-modal')).toBeNull()
    })

    it('runs the action when the server knows a profile completed since', async () => {
        apiCallMock.mockResolvedValue({ displayName: 'Jane Doe', email: 'jane@example.com' })
        const action = vi.fn()
        let run!: Run

        render(<Harness onRun={value => { run = value }} />)

        await act(async () => {
            await run(action)
        })

        expect(action).toHaveBeenCalledTimes(1)
        // The server answers only the own profile to a user whose profile is not complete
        expect(apiCallMock).toHaveBeenCalledExactlyOnceWith('/users/profile', { method: 'GET' }, expect.anything())
        expect(screen.queryByTestId('commit-info-modal')).toBeNull()
    })

    it('keeps the modal open and retains the action when the resumed action fails', async () => {
        const action = vi.fn()
            .mockRejectedValueOnce(new Error('repository failure'))
            .mockResolvedValueOnce(undefined)
        let run!: Run

        render(<Harness onRun={value => { run = value }} />)

        await act(async () => {
            await run(action)
        })

        // First attempt fails: the modal must stay open so the failure is visible.
        await userEvent.click(screen.getByTestId('commit-info-save'))
        await waitFor(() => expect(action).toHaveBeenCalledTimes(1))
        expect(fetchUserProfileMock).toHaveBeenCalled()
        expect(screen.getByTestId('commit-info-modal')).toBeTruthy()

        // Retry succeeds: the pending action was retained, and the modal closes.
        await userEvent.click(screen.getByTestId('commit-info-save'))
        await waitFor(() => expect(screen.queryByTestId('commit-info-modal')).toBeNull())
        expect(action).toHaveBeenCalledTimes(2)
    })

    it('drops the pending action when the modal is cancelled', async () => {
        const action = vi.fn()
        let run!: Run

        render(<Harness onRun={value => { run = value }} />)

        await act(async () => {
            await run(action)
        })

        await userEvent.click(screen.getByTestId('commit-info-cancel'))

        expect(action).not.toHaveBeenCalled()
        expect(screen.queryByTestId('commit-info-modal')).toBeNull()
    })

    it('refuses a second action while the first runs', async () => {
        userProfileMock.current = {
            username: 'jane',
            firstName: 'Jane',
            lastName: 'Doe',
            displayName: 'Jane Doe',
            email: 'jane@example.com',
        }
        let finish!: () => void
        const action = vi.fn(() => new Promise<void>(resolve => { finish = resolve }))
        let run!: Run

        render(<Harness onRun={value => { run = value }} />)

        let first!: Promise<void>
        act(() => {
            first = run(action)
        })
        await act(async () => {
            await run(action)
        })
        await act(async () => {
            finish()
            await first
        })

        expect(action).toHaveBeenCalledTimes(1)
    })
})
