import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useProjectDialogs } from './useProjectDialogs'
import { getDesignRepositories } from '../../services/repositories'
import { notifyLoadFailure } from '../../services/apiCall'
import type { Project } from '../../types/projects'

vi.mock('../../services/repositories', () => ({ getDesignRepositories: vi.fn() }))

vi.mock('../../services/apiCall', () => ({ LOCAL_LOAD_API_OPTIONS: {}, notifyLoadFailure: vi.fn() }))

vi.mock('i18next', () => ({ default: { t: (key: string) => key } }))

vi.mock('./SaveProjectModal', () => ({ SaveProjectModal: () => null }))

vi.mock('./branchDialogs', () => ({ openMergeDialog: vi.fn() }))

vi.mock('./CopyProjectModal', () => ({
    CopyProjectModal: ({ open, repositories, onClose }: { open: boolean, repositories: { id: string }[], onClose: () => void }) =>
        open
            ? (
                <div data-testid="copy-dialog">
                    <span data-testid="copy-targets">{repositories.map(repository => repository.id).join(',')}</span>
                    <button data-testid="copy-close" onClick={onClose} type="button" />
                </div>
            )
            : null,
}))

const project = { id: 'p1', name: 'Rating', repository: 'design' } as Project

const Screen = () => {
    const { actions, dialogs } = useProjectDialogs(project, { onChanged: () => undefined })
    return (
        <>
            <button data-testid="copy" onClick={actions.copy} type="button" />
            {dialogs}
        </>
    )
}

describe('useProjectDialogs', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('tells a failed read of the repositories to copy into, and reads them again at the next opening', async () => {
        const failure = new Error('Repositories are unavailable')
        vi.mocked(getDesignRepositories)
            .mockRejectedValueOnce(failure)
            .mockResolvedValueOnce([{ id: 'design', name: 'Design', aclId: 'd', type: 'repo-git', capabilities: { canCreateProject: true } }])
        render(<Screen />)

        await userEvent.click(screen.getByTestId('copy'))
        await act(async () => undefined)

        expect(notifyLoadFailure).toHaveBeenCalledWith('repository:browser.copy_dialog.repositories_failed', failure)
        expect(screen.getByTestId('copy-targets')).toHaveTextContent('')

        await userEvent.click(screen.getByTestId('copy-close'))
        await userEvent.click(screen.getByTestId('copy'))

        expect(await screen.findByText('design')).toBeInTheDocument()
        expect(getDesignRepositories).toHaveBeenCalledTimes(2)
    })
})
