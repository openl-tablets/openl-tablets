import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { TreeDataNode } from 'antd'
import { RepoFolderPicker, attachChildren } from './RepoFolderPicker'
import { listRepoFolders } from '../../services/repositories'
import { EmptyError } from '../../services/apiCall'

vi.mock('../../services/repositories', () => ({ listRepoFolders: vi.fn() }))

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (key: string) => key }) }))

vi.mock('./folderPicker.styles', () => {
    // A stable styles object: a fresh one per render would change the load callbacks and loop the effect.
    const styles = new Proxy({}, { get: () => '' })
    const cx = (...args: unknown[]) => args.filter(Boolean).join(' ')
    return { useStyles: () => ({ styles, cx }) }
})

vi.mock('./sharedStyles', () => ({
    // A fresh styles object per render, as the hook hands out.
    useSharedStyles: () => ({ styles: new Proxy({}, { get: () => '' }) }),
}))

interface Node { key: string, title: string, children?: Node[] }

vi.mock('antd', () => {
    // A stable notification object: a fresh one per render would change the load callbacks and loop the effect.
    const notification = { error: vi.fn() }
    return {
        App: { useApp: () => ({ notification }) },
        Spin: () => <div data-testid="spin" />,
        Empty: Object.assign(({ description }: { description: string }) => <div>{description}</div>, { PRESENTED_IMAGE_SIMPLE: 0 }),
        Modal: ({ open, children, onOk, onCancel, okButtonProps }: Record<string, unknown>) => (open as boolean) ? (
            <div data-testid="modal">
                {children as never}
                <button data-testid="modal-ok" disabled={(okButtonProps as { disabled?: boolean })?.disabled} onClick={onOk as never}>ok</button>
                <button data-testid="modal-cancel" onClick={onCancel as never}>cancel</button>
            </div>
        ) : null,
        Tree: ({ treeData, loadData, onSelect }: Record<string, unknown>) => {
            const render_ = (nodes: Node[]): React.ReactNode => nodes.map(node => (
                <div key={node.key}>
                    <button data-testid={`pick-${node.key}`} onClick={() => (onSelect as (k: unknown[]) => void)([node.key])}>
                        {node.title}
                    </button>
                    <button data-testid={`expand-${node.key}`} onClick={() => (loadData as (n: Node) => void)(node)}>expand</button>
                    {node.children && render_(node.children)}
                </div>
            ))
            return <div>{render_((treeData as Node[]) ?? [])}</div>
        },
    }
})

const folder = (path: string) => ({ path, type: 'folder' as const })

describe('RepoFolderPicker', () => {
    beforeEach(() => vi.clearAllMocks())

    it('lists the repository root folders when the dialog opens', async () => {
        vi.mocked(listRepoFolders).mockResolvedValue([folder('rules'), folder('team')])
        render(<RepoFolderPicker open onClose={vi.fn()} onSelect={vi.fn()} repositoryId="design" />)

        await waitFor(() => expect(listRepoFolders).toHaveBeenCalledWith('design'))
        expect(await screen.findByTestId('pick-rules')).toBeTruthy()
        expect(screen.getByTestId('pick-team')).toBeTruthy()
        // The folders shown, the root is not read again.
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 0))
        })
        expect(listRepoFolders).toHaveBeenCalledTimes(1)
    })

    it('reports the selected folder path only after confirming, then closes', async () => {
        vi.mocked(listRepoFolders).mockResolvedValue([folder('rules')])
        const onSelect = vi.fn()
        const onClose = vi.fn()
        render(<RepoFolderPicker open onClose={onClose} onSelect={onSelect} repositoryId="design" />)

        await userEvent.click(await screen.findByTestId('pick-rules'))
        // Selecting a node alone must not report a path — the user confirms with OK.
        expect(onSelect).not.toHaveBeenCalled()
        await userEvent.click(screen.getByTestId('modal-ok'))

        expect(onSelect).toHaveBeenCalledWith('rules')
        expect(onClose).toHaveBeenCalled()
    })

    it('loads a folder\'s children lazily on expand', async () => {
        vi.mocked(listRepoFolders)
            .mockResolvedValueOnce([folder('rules')])
            .mockResolvedValueOnce([folder('rules/sub')])
        render(<RepoFolderPicker open onClose={vi.fn()} onSelect={vi.fn()} repositoryId="design" />)

        await userEvent.click(await screen.findByTestId('expand-rules'))

        await waitFor(() => expect(listRepoFolders).toHaveBeenCalledWith('design', 'rules'))
        expect(await screen.findByTestId('pick-rules/sub')).toBeTruthy()
    })

    it('lists the folders of the repository it is moved to, whichever read answers last', async () => {
        let answerFirst!: (folders: ReturnType<typeof folder>[]) => void
        vi.mocked(listRepoFolders)
            .mockReturnValueOnce(new Promise(resolve => { answerFirst = resolve }))
            .mockResolvedValueOnce([folder('other')])
        const { rerender } = render(<RepoFolderPicker open onClose={vi.fn()} onSelect={vi.fn()} repositoryId="design" />)

        rerender(<RepoFolderPicker open onClose={vi.fn()} onSelect={vi.fn()} repositoryId="second" />)
        expect(await screen.findByTestId('pick-other')).toBeTruthy()
        await act(async () => {
            answerFirst([folder('rules')])
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        expect(screen.getByTestId('pick-other')).toBeTruthy()
        expect(screen.queryByTestId('pick-rules')).toBeNull()
    })

    it('reports a folder list it cannot read', async () => {
        const { App } = await import('antd')
        const { notification } = App.useApp()
        vi.mocked(listRepoFolders).mockRejectedValue(new Error('offline'))
        render(<RepoFolderPicker open onClose={vi.fn()} onSelect={vi.fn()} repositoryId="design" />)

        await waitFor(() => expect(notification.error).toHaveBeenCalledWith({ title: 'offline' }))
    })

    it('leaves an expired session to the sign-in prompt instead of a blank toast', async () => {
        const { App } = await import('antd')
        const { notification } = App.useApp()
        vi.mocked(listRepoFolders)
            .mockResolvedValueOnce([folder('rules')])
            .mockRejectedValueOnce(new EmptyError())
            .mockRejectedValueOnce(new EmptyError())
        const { rerender } = render(<RepoFolderPicker open onClose={vi.fn()} onSelect={vi.fn()} repositoryId="design" />)

        await userEvent.click(await screen.findByTestId('expand-rules'))
        await waitFor(() => expect(listRepoFolders).toHaveBeenCalledTimes(2))
        rerender(<RepoFolderPicker open onClose={vi.fn()} onSelect={vi.fn()} repositoryId="second" />)
        await waitFor(() => expect(screen.queryByTestId('pick-rules')).toBeNull())

        expect(listRepoFolders).toHaveBeenCalledTimes(3)
        expect(notification.error).not.toHaveBeenCalled()
    })

    it('strips a leading slash from the confirmed path', async () => {
        vi.mocked(listRepoFolders).mockResolvedValue([folder('/rules')])
        const onSelect = vi.fn()
        render(<RepoFolderPicker open onClose={vi.fn()} onSelect={onSelect} repositoryId="design" />)

        await userEvent.click(await screen.findByTestId('pick-/rules'))
        await userEvent.click(screen.getByTestId('modal-ok'))

        expect(onSelect).toHaveBeenCalledWith('rules')
    })
})

describe('attachChildren', () => {
    it('attaches children to a nested node by key', () => {
        const tree: TreeDataNode[] = [{ key: 'a', title: 'a', children: [{ key: 'a/b', title: 'b' }] }]
        const next = attachChildren(tree, 'a/b', [{ key: 'a/b/c', title: 'c' }])

        expect(next[0]!.children![0]!.children).toEqual([{ key: 'a/b/c', title: 'c' }])
        // The original tree is not mutated.
        expect(tree[0]!.children![0]!.children).toBeUndefined()
    })
})
