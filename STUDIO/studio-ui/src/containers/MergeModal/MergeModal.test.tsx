import React from 'react'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { notification } from 'antd'
import { MergeModal } from 'containers/MergeModal/MergeModal'
import * as services from 'services'
import { MergeModalDetail } from 'containers/MergeModal/types'
import { openConflictCompareWindow } from '../projects/compare'
import { notifyLoadFailure } from 'services/apiCall'
import type { MockedFunction, Mock } from 'vitest'

// --- Mocks ---

// One request mock behind both the services index and services/apiCall, which the conflicts read goes through
const { apiCall } = vi.hoisted(() => ({ apiCall: vi.fn() }))

vi.mock('services', () => {
    class MockNotFoundError extends Error {
        status = 404
        constructor(message = 'Not Found') {
            super(message)
            this.name = 'NotFoundError'
        }
    }
    return {
        apiCall,
        NotFoundError: MockNotFoundError,
    }
})

// Replace AntD's Modal with an `open`-gated wrapper so child removal tracks `open`
// synchronously. The real Modal's leave animation never ends in jsdom (no
// transitionend/animationend, no motionDeadline), so rc-dialog's MemoChildren freezes
// the prior step's DOM after close, and `destroyOnHidden` never unmounts it. That makes
// "child is gone after onCancel" depend on commit ordering and flake under load.
// `notification` is stubbed because the real static API renders a portal outside the
// test tree and leaks across tests. Typography stays real (used inside the title).
vi.mock('antd', async () => {
    const actual = await vi.importActual<typeof import('antd')>('antd')
    const MockModal = ({
        open,
        title,
        children,
        footer,
        closable,
        keyboard,
        onCancel,
    }: {
        open?: boolean
        title?: React.ReactNode
        children?: React.ReactNode
        footer?: React.ReactNode
        closable?: boolean
        keyboard?: boolean
        onCancel?: () => void
    }) =>
        open ? (
            <div data-closable={String(closable !== false && keyboard !== false)} role="dialog">
                {closable !== false && <button aria-label="Close" onClick={onCancel} type="button" />}
                {title && <div data-testid="modal-title">{title}</div>}
                {children}
                {footer && <div data-testid="modal-footer">{footer}</div>}
            </div>
        ) : null
    const { withStaticApp } = await import('testing/staticAntdApp')
    return withStaticApp({
        ...actual,
        Modal: MockModal,
        notification: {
            success: vi.fn(),
            error: vi.fn(),
            warning: vi.fn(),
            info: vi.fn(),
        },
    })
})

// A failed discard is told by the request layer; the options are the ones of a request a dialog reports itself.
vi.mock('services/apiCall', async () => ({
    ...await vi.importActual<typeof import('services/apiCall')>('services/apiCall'),
    default: apiCall,
    notifyLoadFailure: vi.fn(),
}))

vi.mock('store', () => ({
    useUserStore: () => ({ userProfile: { username: 'testuser' } }),
    // The API wrapper reads the app store on import; the dialog never triggers its error flags here.
    useAppStore: { getState: () => ({}) },
}))

vi.mock('react-i18next', () => {
    const t = (key: string, params?: Record<string, string>) => {
        if (params?.['projectName']) return `${key}:${params['projectName']}`
        return key
    }
    const i18n = { language: 'en' }
    return {
        useTranslation: () => ({ t, i18n }),
    }
})

// Capture props passed to child components
const mergeBranchesStepProps = vi.fn()
const conflictResolutionStepProps = vi.fn()

vi.mock('containers/MergeModal/MergeBranchesStep', () => ({
    MergeBranchesStep: (props: any) => {
        mergeBranchesStepProps(props)
        return <div data-testid="merge-branches-step" />
    },
}))

vi.mock('containers/MergeModal/ConflictResolutionStep', () => ({
    ConflictResolutionStep: (props: any) => {
        conflictResolutionStepProps(props)
        return <div data-testid="conflict-resolution-step" />
    },
}))

const mergeSummaryStepProps = vi.fn()

vi.mock('containers/MergeModal/MergeSummaryStep', () => ({
    MergeSummaryStep: (props: any) => {
        mergeSummaryStepProps(props)
        return <div data-testid="merge-summary-step" />
    },
}))

const summary = {
    sourceBranch: 'feature',
    targetBranch: 'main',
    before: 'b1',
    after: 'a1',
    projects: [],
    hiddenProjects: 0,
}

vi.mock('containers/users/UserProfileCompletionModal', () => ({
    UserProfileCompletionModal: (props: any) => (
        <div
            data-testid="commit-info-modal"
            data-username={props.profile?.username}
            data-visible={props.open}
        />
    ),
}))

vi.mock('../projects/compare', () => ({
    openConflictCompareWindow: vi.fn(),
}))

const mockApiCall = services.apiCall as MockedFunction<typeof services.apiCall>
const MockNotFoundError = (services as any).NotFoundError
const mockOpenConflictCompare = vi.mocked(openConflictCompareWindow)

// --- Helpers ---

const createDetail = (overrides?: Partial<MergeModalDetail>): MergeModalDetail => ({
    projectId: 'proj-1',
    projectName: 'MyProject',
    currentBranch: 'main',
    branches: [
        { name: 'main', protected: false },
        { name: 'feature', protected: false },
    ],
    onSuccess: vi.fn(),
    ...overrides,
})

const dispatchOpenModal = async (detail: MergeModalDetail | null) => {
    await act(async () => {
        window.dispatchEvent(new CustomEvent('openMergeModal', { detail }))
    })
}

const getLatestProps = (spy: Mock) =>
    spy.mock.calls[spy.mock.calls.length - 1]![0]

// --- Tests ---

describe('MergeModal', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        // Default: no existing conflicts (404)
        mockApiCall.mockRejectedValue(new MockNotFoundError())
    })

    it('does not render modal content when no event dispatched', () => {
        render(<MergeModal />)
        expect(screen.queryByTestId('merge-branches-step')).not.toBeInTheDocument()
    })

    it('opens modal and shows MergeBranchesStep when event dispatched', async () => {
        render(<MergeModal />)
        await dispatchOpenModal(createDetail())

        await waitFor(() => {
            expect(screen.getByTestId('merge-branches-step')).toBeInTheDocument()
        })
    })

    it('passes correct props to MergeBranchesStep', async () => {
        const detail = createDetail()
        render(<MergeModal />)
        await dispatchOpenModal(detail)

        await waitFor(() => {
            expect(mergeBranchesStepProps).toHaveBeenCalled()
        })

        const props = getLatestProps(mergeBranchesStepProps)
        expect(props.projectId).toBe('proj-1')
        expect(props.currentBranch).toBe('main')
        expect(props.branches).toEqual(detail.branches)
    })

    it('displays branch title with project name', async () => {
        render(<MergeModal />)
        await dispatchOpenModal(createDetail())

        await waitFor(() => {
            expect(screen.getByText('merge:title:MyProject')).toBeInTheDocument()
        })
    })

    it('stays open while the merge runs, and is closable again once it has ended', async () => {
        render(<MergeModal />)
        await dispatchOpenModal(createDetail())
        await waitFor(() => expect(mergeBranchesStepProps).toHaveBeenCalled())
        expect(screen.getByRole('dialog')).toHaveAttribute('data-closable', 'true')

        await act(async () => {
            getLatestProps(mergeBranchesStepProps).onMergingChange(true)
        })
        expect(screen.getByRole('dialog')).toHaveAttribute('data-closable', 'false')

        await act(async () => {
            getLatestProps(mergeBranchesStepProps).onMergingChange(false)
        })
        expect(screen.getByRole('dialog')).toHaveAttribute('data-closable', 'true')
    })

    it('closes modal when event with null detail dispatched', async () => {
        render(<MergeModal />)
        await dispatchOpenModal(createDetail())

        await waitFor(() => {
            expect(screen.getByTestId('merge-branches-step')).toBeInTheDocument()
        })

        await dispatchOpenModal(null)

        await waitFor(() => {
            expect(screen.queryByTestId('merge-branches-step')).not.toBeInTheDocument()
        })
    })

    it('checks for existing conflicts when modal opens, asking optionally so no merge is no error (EPBDS-17409)', async () => {
        // No merge in progress: the server answers with no content
        mockApiCall.mockResolvedValue(true)

        render(<MergeModal />)
        await dispatchOpenModal(createDetail())

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/projects/proj-1/merge/conflicts?optional=true',
                { method: 'GET' },
                { throwError: true, suppressErrorPages: true }
            )
        })
    })

    it('shows ConflictResolutionStep when existing conflicts found', async () => {
        mockApiCall.mockResolvedValue({
            conflictGroups: [
                { projectName: 'MyProject', projectPath: 'test', files: ['Main.xlsx'] },
            ],
        })

        render(<MergeModal />)
        await dispatchOpenModal(createDetail())

        await waitFor(() => {
            expect(screen.getByTestId('conflict-resolution-step')).toBeInTheDocument()
        })
        expect(screen.queryByTestId('merge-branches-step')).not.toBeInTheDocument()
    })

    it('shows conflicts title when in conflict step', async () => {
        mockApiCall.mockResolvedValue({
            conflictGroups: [{ projectName: 'P', projectPath: 'p', files: ['f'] }],
        })

        render(<MergeModal />)
        await dispatchOpenModal(createDetail())

        await waitFor(() => {
            expect(screen.getByText('merge:conflicts.title')).toBeInTheDocument()
        })
    })

    it('stays on branches step when no existing conflicts (404)', async () => {
        mockApiCall.mockRejectedValue(new MockNotFoundError())

        render(<MergeModal />)
        await dispatchOpenModal(createDetail())

        await waitFor(() => {
            expect(screen.getByTestId('merge-branches-step')).toBeInTheDocument()
        })
        expect(screen.queryByTestId('conflict-resolution-step')).not.toBeInTheDocument()
    })

    it('ignores the conflicts of a project the dialog was opened for before', async () => {
        let answerFirst: (value: unknown) => void = () => {}
        mockApiCall.mockReturnValueOnce(new Promise(resolve => {
            answerFirst = resolve
        }))
        render(<MergeModal />)
        await dispatchOpenModal(createDetail())
        await dispatchOpenModal(null)
        mockApiCall.mockRejectedValueOnce(new MockNotFoundError())
        await dispatchOpenModal(createDetail({ projectId: 'proj-2', projectName: 'Other' }))
        await waitFor(() => expect(screen.getByTestId('merge-branches-step')).toBeInTheDocument())

        await act(async () => {
            answerFirst({ conflictGroups: [{ projectName: 'MyProject', projectPath: 'p', files: ['f'] }] })
        })

        expect(screen.getByTestId('merge-branches-step')).toBeInTheDocument()
        expect(screen.queryByTestId('conflict-resolution-step')).not.toBeInTheDocument()
    })

    it('stays on branches step when conflict check returns empty groups', async () => {
        mockApiCall.mockResolvedValue({ conflictGroups: [] })

        render(<MergeModal />)
        await dispatchOpenModal(createDetail())

        await waitFor(() => {
            expect(screen.getByTestId('merge-branches-step')).toBeInTheDocument()
        })
    })

    it('stays on branches step when conflict check returns non-404 error', async () => {
        mockApiCall.mockRejectedValue(new Error('Server error'))

        render(<MergeModal />)
        await dispatchOpenModal(createDetail())

        await waitFor(() => {
            expect(screen.getByTestId('merge-branches-step')).toBeInTheDocument()
        })
    })

    describe('onMergeConflicts callback', () => {
        it('switches to conflict resolution step', async () => {
            render(<MergeModal />)
            await dispatchOpenModal(createDetail())

            await waitFor(() => {
                expect(mergeBranchesStepProps).toHaveBeenCalled()
            })

            const { onMergeConflicts } = getLatestProps(mergeBranchesStepProps)
            act(() => {
                onMergeConflicts({
                    status: 'conflicts',
                    conflictGroups: [{ projectName: 'P', projectPath: 'p', files: ['a.xlsx'] }],
                })
            })

            await waitFor(() => {
                expect(screen.getByTestId('conflict-resolution-step')).toBeInTheDocument()
            })
        })
    })

    describe('onMergeSuccess callback', () => {
        it('closes modal and calls onSuccess from detail', async () => {
            const detail = createDetail()
            render(<MergeModal />)
            await dispatchOpenModal(detail)

            await waitFor(() => {
                expect(mergeBranchesStepProps).toHaveBeenCalled()
            })

            const { onMergeSuccess } = getLatestProps(mergeBranchesStepProps)
            act(() => {
                onMergeSuccess()
            })

            await waitFor(() => {
                expect(detail.onSuccess).toHaveBeenCalled()
            })
            // The server told nothing of what the merge changed, so the dialog confirms the merge as it closes.
            expect(notification.success).toHaveBeenCalledWith(
                expect.objectContaining({ title: 'merge:notifications.merge_success' })
            )
        })

        it('sums up what the merge changed, and closes from the summary', async () => {
            const detail = createDetail()
            render(<MergeModal />)
            await dispatchOpenModal(detail)
            await waitFor(() => expect(mergeBranchesStepProps).toHaveBeenCalled())

            const { onMergeSuccess } = getLatestProps(mergeBranchesStepProps)
            act(() => {
                onMergeSuccess(summary)
            })

            await waitFor(() => expect(screen.getByTestId('merge-summary-step')).toBeInTheDocument())
            expect(screen.getByTestId('modal-title')).toHaveTextContent('merge:summary.title')
            expect(notification.success).not.toHaveBeenCalled()
            expect(getLatestProps(mergeSummaryStepProps)).toEqual(expect.objectContaining({ summary, resolved: false }))
            // The screens behind the dialog read the merged project while the summary is shown.
            expect(detail.onSuccess).toHaveBeenCalled()

            act(() => {
                getLatestProps(mergeSummaryStepProps).onClose()
            })
            await waitFor(() => expect(screen.queryByTestId('merge-summary-step')).not.toBeInTheDocument())
        })
    })

    describe('handleCheckCommitInfo', () => {
        it('calls callback directly when user has displayName and email', async () => {
            mockApiCall
                .mockRejectedValueOnce(new MockNotFoundError()) // conflict check
                .mockResolvedValueOnce({
                    firstName: 'Test',
                    lastName: 'User',
                    displayName: 'Test User',
                    email: 'test@example.com',
                }) // user info

            render(<MergeModal />)
            await dispatchOpenModal(createDetail())

            await waitFor(() => {
                expect(mergeBranchesStepProps).toHaveBeenCalled()
            })

            const { onCheckCommitInfo } = getLatestProps(mergeBranchesStepProps)
            const callback = vi.fn()
            await act(async () => {
                await onCheckCommitInfo(callback)
            })

            expect(callback).toHaveBeenCalled()
        })

        it('shows CommitInfoModal when user has no displayName', async () => {
            mockApiCall
                .mockRejectedValueOnce(new MockNotFoundError()) // conflict check
                .mockResolvedValueOnce({
                    firstName: 'Test',
                    lastName: 'User',
                    displayName: '',
                    email: 'test@example.com',
                }) // user info

            render(<MergeModal />)
            await dispatchOpenModal(createDetail())

            await waitFor(() => {
                expect(mergeBranchesStepProps).toHaveBeenCalled()
            })

            const { onCheckCommitInfo } = getLatestProps(mergeBranchesStepProps)
            const callback = vi.fn()
            await act(async () => {
                await onCheckCommitInfo(callback)
            })

            expect(callback).not.toHaveBeenCalled()
            expect(screen.getByTestId('commit-info-modal')).toHaveAttribute('data-visible', 'true')
        })

        it('shows CommitInfoModal when user info fetch fails', async () => {
            mockApiCall
                .mockRejectedValueOnce(new MockNotFoundError()) // conflict check
                .mockRejectedValueOnce(new Error('User not found')) // user info

            render(<MergeModal />)
            await dispatchOpenModal(createDetail())

            await waitFor(() => {
                expect(mergeBranchesStepProps).toHaveBeenCalled()
            })

            const { onCheckCommitInfo } = getLatestProps(mergeBranchesStepProps)
            const callback = vi.fn()
            await act(async () => {
                await onCheckCommitInfo(callback)
            })

            expect(callback).not.toHaveBeenCalled()
            expect(screen.getByTestId('commit-info-modal')).toHaveAttribute('data-visible', 'true')
        })

        it('calls callback directly when no username in profile', async () => {
            const storeModule = await import('store')
            const useUserStoreSpy = vi
                .spyOn(storeModule, 'useUserStore')
                .mockReturnValue({ userProfile: { username: null } })
            let unmount: (() => void) | undefined
            try {
                mockApiCall.mockRejectedValue(new MockNotFoundError())
                ;({ unmount } = render(<MergeModal />))
                await dispatchOpenModal(createDetail())

                await waitFor(() => {
                    expect(mergeBranchesStepProps).toHaveBeenCalled()
                })

                const { onCheckCommitInfo } = getLatestProps(mergeBranchesStepProps)
                const callback = vi.fn()
                await act(async () => {
                    await onCheckCommitInfo(callback)
                })

                expect(callback).toHaveBeenCalled()
            } finally {
                if (unmount) {
                    unmount()
                }
                useUserStoreSpy.mockRestore()
            }
        })
    })

    describe('CommitInfoModal integration', () => {
        it('passes username to CommitInfoModal', async () => {
            mockApiCall
                .mockRejectedValueOnce(new MockNotFoundError()) // conflict check
                .mockResolvedValueOnce({
                    firstName: 'Test',
                    lastName: 'User',
                    displayName: '',
                    email: 'test@example.com',
                }) // user info
            render(<MergeModal />)
            await dispatchOpenModal(createDetail())

            await waitFor(() => {
                expect(mergeBranchesStepProps).toHaveBeenCalled()
            })
            const { onCheckCommitInfo } = getLatestProps(mergeBranchesStepProps)
            await act(async () => {
                await onCheckCommitInfo(vi.fn())
            })

            expect(screen.getByTestId('commit-info-modal')).toHaveAttribute('data-username', 'testuser')
        })
    })

    describe('conflict resolution callbacks', () => {
        const openWithConflicts = async (detail = createDetail()) => {
            mockApiCall.mockResolvedValue({
                conflictGroups: [{ projectName: 'P', projectPath: 'p', files: ['f'] }],
            })
            render(<MergeModal />)
            await dispatchOpenModal(detail)

            await waitFor(() => {
                expect(conflictResolutionStepProps).toHaveBeenCalled()
            })
            return detail
        }

        it('onCancel discards the merge and closes modal', async () => {
            const detail = await openWithConflicts()

            const { onCancel } = getLatestProps(conflictResolutionStepProps)
            act(() => {
                onCancel()
            })

            await waitFor(() => {
                expect(screen.queryByTestId('conflict-resolution-step')).not.toBeInTheDocument()
            })
            expect(mockApiCall).toHaveBeenCalledWith(`/projects/${detail.projectId}/merge/conflicts`,
                { method: 'DELETE' }, { throwError: true, suppressErrorPages: true })
        })

        it('discards the merge when the conflicts are closed by the close button', async () => {
            const detail = await openWithConflicts()

            fireEvent.click(screen.getByRole('button', { name: 'Close' }))

            await waitFor(() => {
                expect(screen.queryByTestId('conflict-resolution-step')).not.toBeInTheDocument()
            })
            expect(mockApiCall).toHaveBeenCalledWith(`/projects/${detail.projectId}/merge/conflicts`,
                { method: 'DELETE' }, { throwError: true, suppressErrorPages: true })
        })

        it('keeps the dialog open while the resolution is saved', async () => {
            await openWithConflicts()

            const { onSavingChange } = getLatestProps(conflictResolutionStepProps)
            act(() => {
                onSavingChange(true)
            })
            expect(screen.queryByRole('button', { name: 'Close' })).not.toBeInTheDocument()

            act(() => {
                onSavingChange(false)
            })
            expect(screen.getByRole('button', { name: 'Close' })).toBeInTheDocument()
        })

        it('closes when the merge is gone already', async () => {
            await openWithConflicts()
            mockApiCall.mockRejectedValue(new services.NotFoundError())

            const { onCancel } = getLatestProps(conflictResolutionStepProps)
            act(() => {
                onCancel()
            })

            await waitFor(() => {
                expect(screen.queryByTestId('conflict-resolution-step')).not.toBeInTheDocument()
            })
            expect(notifyLoadFailure).not.toHaveBeenCalled()
        })

        it('stays open and tells why when the merge cannot be discarded', async () => {
            await openWithConflicts()
            const failure = new Error('The repository is locked')
            mockApiCall.mockRejectedValue(failure)

            const { onCancel } = getLatestProps(conflictResolutionStepProps)
            act(() => {
                onCancel()
            })

            await waitFor(() => {
                expect(notifyLoadFailure).toHaveBeenCalledWith('merge:notifications.merge_cancel_failed', failure)
            })
            expect(screen.getByTestId('conflict-resolution-step')).toBeInTheDocument()
        })

        it('onResolveSuccess closes modal and calls onSuccess', async () => {
            const detail = await openWithConflicts()

            const { onResolveSuccess } = getLatestProps(conflictResolutionStepProps)
            act(() => {
                onResolveSuccess()
            })

            await waitFor(() => {
                expect(detail.onSuccess).toHaveBeenCalled()
            })
            // The conflicts of a save have no summary, so the dialog confirms the resolution as it closes.
            expect(notification.success).toHaveBeenCalledWith(
                expect.objectContaining({ title: 'merge:notifications.resolve_success' })
            )
            await waitFor(() => {
                expect(screen.queryByTestId('conflict-resolution-step')).not.toBeInTheDocument()
            })
        })

        it('sums up the merge the resolution completed', async () => {
            const detail = await openWithConflicts()

            const { onResolveSuccess } = getLatestProps(conflictResolutionStepProps)
            act(() => {
                onResolveSuccess(summary)
            })

            await waitFor(() => expect(screen.getByTestId('merge-summary-step')).toBeInTheDocument())
            expect(screen.queryByTestId('conflict-resolution-step')).not.toBeInTheDocument()
            expect(notification.success).not.toHaveBeenCalled()
            expect(getLatestProps(mergeSummaryStepProps)).toEqual(expect.objectContaining({ summary, resolved: true }))
            expect(detail.onSuccess).toHaveBeenCalled()
        })

        it('compares a conflicted file in the comparison window', async () => {
            await openWithConflicts()

            const { onCompare } = getLatestProps(conflictResolutionStepProps)
            act(() => {
                onCompare('Main.xlsx')
            })

            // The same window wherever the merge was started from; it reads both versions itself.
            expect(mockOpenConflictCompare).toHaveBeenCalledWith('proj-1', 'Main.xlsx')
        })
    })

    describe('modal reset on reopen', () => {
        it('resets to branches step when reopened without initialStep', async () => {
            // First open: go to conflicts
            mockApiCall.mockResolvedValueOnce({
                conflictGroups: [{ projectName: 'P', projectPath: 'p', files: ['f'] }],
            })

            render(<MergeModal />)
            await dispatchOpenModal(createDetail())

            await waitFor(() => {
                expect(screen.getByTestId('conflict-resolution-step')).toBeInTheDocument()
            })

            // Close, then reopen without conflicts; the step must reset to branches.
            await dispatchOpenModal(null)

            mockApiCall.mockRejectedValueOnce(new MockNotFoundError())
            await dispatchOpenModal(createDetail())

            await waitFor(() => {
                expect(screen.getByTestId('merge-branches-step')).toBeInTheDocument()
            })
            expect(screen.queryByTestId('conflict-resolution-step')).not.toBeInTheDocument()
        })
    })

    describe('initialStep support (save merge conflicts)', () => {
        it('opens directly in conflicts step when initialStep is conflicts', async () => {
            mockApiCall.mockResolvedValue({
                conflictGroups: [{ projectName: 'P', projectPath: 'p', files: ['f.xlsx'] }],
            })

            render(<MergeModal />)
            await dispatchOpenModal(createDetail({ initialStep: 'conflicts' }))

            await waitFor(() => {
                expect(screen.getByTestId('conflict-resolution-step')).toBeInTheDocument()
            })
            expect(screen.queryByTestId('merge-branches-step')).not.toBeInTheDocument()
        })

        it('shows conflicts title when opened with initialStep conflicts', async () => {
            mockApiCall.mockResolvedValue({
                conflictGroups: [{ projectName: 'P', projectPath: 'p', files: ['f.xlsx'] }],
            })

            render(<MergeModal />)
            await dispatchOpenModal(createDetail({ initialStep: 'conflicts' }))

            await waitFor(() => {
                expect(screen.getByText('merge:conflicts.title')).toBeInTheDocument()
            })
        })

        it('defaults to branches step when initialStep is not provided', async () => {
            mockApiCall.mockRejectedValue(new MockNotFoundError())

            render(<MergeModal />)
            await dispatchOpenModal(createDetail())

            await waitFor(() => {
                expect(screen.getByTestId('merge-branches-step')).toBeInTheDocument()
            })
            expect(screen.queryByTestId('conflict-resolution-step')).not.toBeInTheDocument()
        })

        it('passes conflict groups to ConflictResolutionStep when opened with initialStep', async () => {
            const conflictGroups = [
                { projectName: 'MyProject', projectPath: 'test', files: ['Bank Rating.xlsx'] },
            ]
            mockApiCall.mockResolvedValue({ conflictGroups })

            render(<MergeModal />)
            await dispatchOpenModal(createDetail({ initialStep: 'conflicts' }))

            await waitFor(() => {
                expect(conflictResolutionStepProps).toHaveBeenCalled()
            })

            const props = getLatestProps(conflictResolutionStepProps)
            expect(props.projectId).toBe('proj-1')
            expect(props.conflictGroups).toEqual(conflictGroups)
        })

        it('opens with empty branches array for save conflicts', async () => {
            mockApiCall.mockResolvedValue({
                conflictGroups: [{ projectName: 'P', projectPath: 'p', files: ['f.xlsx'] }],
            })

            render(<MergeModal />)
            await dispatchOpenModal(createDetail({ initialStep: 'conflicts', branches: [] }))

            await waitFor(() => {
                expect(screen.getByTestId('conflict-resolution-step')).toBeInTheDocument()
            })
        })
    })
})
