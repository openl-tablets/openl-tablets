import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { App } from 'antd'
import { describe, expect, it, vi } from 'vitest'
import { withMarkdownTables } from 'testing/markdownTables'
import type { Project } from '../../types/projects'
import { ModuleActionBar } from './ModuleActionBar'

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en' } }) }
})

const navigate = vi.fn()
vi.mock('react-router', async importOriginal => ({
    ...(await importOriginal<typeof import('react-router')>()),
    useNavigate: () => navigate,
}))

vi.mock('../projects/RevisionsPanel', () => ({
    RevisionsPanel: ({ projectId }: { projectId: string }) => <div data-testid="revisions-panel">{projectId}</div>,
}))

vi.mock('../projects/LocalChangesView', () => ({
    LocalChangesView: ({ onRestored }: { onRestored?: () => void }) => (
        <div data-testid="local-changes-view">
            <button data-testid="local-changes-restored" onClick={() => onRestored?.()} type="button" />
        </div>
    ),
}))

vi.mock('../execution/TestsResults', () => ({ TestsResults: () => <div data-testid="tests-result" /> }))

vi.mock('../projects/SaveProjectModal', () => ({
    SaveProjectModal: ({ open }: { open: boolean }) => open ? <div data-testid="save-project-modal" /> : null,
}))

vi.mock('../projects/CopyProjectModal', () => ({
    CopyProjectModal: ({ open }: { open: boolean }) => open ? <div data-testid="copy-project-modal" /> : null,
}))

const openMergeDialog = vi.fn()
vi.mock('../projects/branchDialogs', () => ({ openMergeDialog: (...args: unknown[]) => openMergeDialog(...args) }))

vi.mock('../../services/repositories', () => ({ getDesignRepositories: () => Promise.resolve([]) }))

const formatProject = vi.fn()
vi.mock('../../services/tables', () => ({
    formatProject: (...args: unknown[]) => formatProject(...args),
}))

const project = (capabilities: Project['capabilities']): Project => ({
    id: 'p1',
    name: 'Rating',
    revision: 'abc123',
    capabilities,
} as Project)

const bar = async (capabilities: Project['capabilities'] = { canViewHistory: true }) => {
    render(<ModuleActionBar moduleName="Claims" project={project(capabilities)} />)
    await act(async () => {
        await Promise.resolve()
    })
}

describe('ModuleActionBar', () => {
    it('offers the project\'s tests through the launch panel, module-only until the project is compiled', async () => {
        const opened = vi.fn()
        window.addEventListener('openTestsLaunch', opened)
        render(<ModuleActionBar moduleName="Claims" project={project({})} testCount={3} />)
        await act(async () => {
            await Promise.resolve()
        })

        await userEvent.click(screen.getByTestId('module-test'))

        window.removeEventListener('openTestsLaunch', opened)
        const { detail } = opened.mock.calls[0]?.[0] as CustomEvent
        // Without a table the panel runs every test of the project; the module is only what it can be narrowed to.
        expect(detail).toMatchObject({ projectId: 'p1', moduleName: 'Claims', moduleOnlyLocked: true })
        expect(detail).not.toHaveProperty('tableId')
    })

    it('offers the project\'s own actions by the rules the project screen offers them', async () => {
        await bar({ canSave: true, canMerge: true, canDeploy: true, canCopy: true })

        expect(screen.getByTestId('module-save')).toBeInTheDocument()
        expect(screen.getByTestId('module-sync')).toBeInTheDocument()
        expect(screen.getByTestId('module-deploy')).toBeInTheDocument()
        expect(screen.getByTestId('module-copy')).toBeInTheDocument()

        await userEvent.click(screen.getByTestId('module-save'))
        expect(await screen.findByTestId('save-project-modal')).toBeInTheDocument()
    })

    it('collapses the buttons the row has no room for into More, and runs them from there', async () => {
        // A row of 400 px, every button 100 px wide: two stand in it beside the menu, which holds the rest.
        const widths = vi.spyOn(HTMLElement.prototype, 'offsetWidth', 'get').mockReturnValue(100)
        const room = vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockReturnValue(400)
        try {
            await bar({ canSave: true, canMerge: true, canDeploy: true, canCopy: true })

            expect(screen.getByTestId('module-save')).toBeInTheDocument()
            expect(screen.getByTestId('module-test')).toBeInTheDocument()
            expect(screen.queryByTestId('module-sync')).toBeNull()
            expect(screen.queryByTestId('module-copy')).toBeNull()

            // The menu at the end of the row holds the same buttons.
            await userEvent.click(screen.getByTestId('module-actions-more'))
            expect(await screen.findByTestId('module-deploy')).toBeInTheDocument()
            expect(screen.getByTestId('module-sync')).toBeInTheDocument()
            expect(screen.getByTestId('module-actions-overflow')).toContainElement(screen.getByTestId('module-copy'))
            await userEvent.click(screen.getByTestId('module-copy'))
            expect(await screen.findByTestId('copy-project-modal')).toBeInTheDocument()
        } finally {
            widths.mockRestore()
            room.mockRestore()
        }
    })

    it('lines the buttons up as Test, Copy, Sync, Deploy, Export and Update, Save leading while there is something to save', async () => {
        render(
            <ModuleActionBar
                moduleName="Claims"
                modulePath="rules/Claims.xlsx"
                testCount={2}
                project={project({
                    canSave: true,
                    canMerge: true,
                    canDeploy: true,
                    canCopy: true,
                    canWrite: true,
                    canExport: true,
                    canViewHistory: true,
                })}
            />
        )
        await act(async () => {
            await Promise.resolve()
        })

        const order = [...screen.getByTestId('module-actions').children]
            .map(button => button.getAttribute('data-testid') ?? button.querySelector('[data-testid]')?.getAttribute('data-testid'))
            .filter(id => id?.startsWith('module-') && !id.startsWith('module-actions'))
        expect(order.slice(0, 7)).toEqual([
            'module-save',
            'module-test',
            'module-copy',
            'module-sync',
            'module-deploy',
            'module-export',
            'module-update',
        ])
        expect(order.slice(7, 8)).toEqual(['module-createTable'])
    })

    it('withholds what the project does not allow', async () => {
        await bar({ canViewHistory: true })

        // Saving, syncing, deploying, copying and replacing the workbook are the project's to allow.
        expect(screen.queryByTestId('module-save')).toBeNull()
        expect(screen.queryByTestId('module-sync')).toBeNull()
        expect(screen.queryByTestId('module-deploy')).toBeNull()
        expect(screen.queryByTestId('module-copy')).toBeNull()
        expect(screen.queryByTestId('module-update')).toBeNull()
    })

    it('lets the screen ask its question before the project is saved, and saves only once it says so', async () => {
        let saveNow: (() => void) | undefined
        const beforeSave = vi.fn((save: () => void) => {
            saveNow = save
        })
        render(<ModuleActionBar beforeSave={beforeSave} moduleName="Claims" project={project({ canSave: true })} />)
        await act(async () => {
            await Promise.resolve()
        })

        await userEvent.click(screen.getByTestId('module-save'))

        expect(beforeSave).toHaveBeenCalled()
        expect(screen.queryByTestId('save-project-modal')).toBeNull()
        await act(async () => saveNow?.())
        expect(await screen.findByTestId('save-project-modal')).toBeInTheDocument()
    })

    it('copies the project from the editor, through the project\'s own dialog', async () => {
        await bar({ canCopy: true })

        await userEvent.click(screen.getByTestId('module-copy'))

        expect(await screen.findByTestId('copy-project-modal')).toBeInTheDocument()
    })

    it('syncs the project from the editor, through the dialog that reads its branches', async () => {
        await bar({ canMerge: true })

        await userEvent.click(screen.getByTestId('module-sync'))

        expect(openMergeDialog).toHaveBeenCalledWith(expect.objectContaining({ id: 'p1' }), expect.any(Function))
    })

    it('replaces the module workbook where the project may be written to', async () => {
        const opened = vi.fn()
        window.addEventListener('openUpdateModuleModal', opened)
        render(
            <ModuleActionBar
                moduleName="Claims"
                modulePath="rules/Claims.xlsx"
                project={project({ canWrite: true })}
            />
        )
        await act(async () => {
            await Promise.resolve()
        })

        await userEvent.click(screen.getByTestId('module-update'))

        window.removeEventListener('openUpdateModuleModal', opened)
        expect((opened.mock.calls[0]?.[0] as CustomEvent).detail)
            .toMatchObject({ projectId: 'p1', modulePath: 'rules/Claims.xlsx' })
    })

    it('offers Verify only while the module is waiting to be compiled', async () => {
        const onVerify = vi.fn()
        render(<ModuleActionBar verifyNeeded moduleName="Claims" onVerify={onVerify} project={project({})} />)
        await act(async () => {
            await Promise.resolve()
        })

        await userEvent.click(screen.getByTestId('module-verify'))

        expect(onVerify).toHaveBeenCalled()
    })

    it('carries no Verify where compilation follows every edit on its own', async () => {
        render(<ModuleActionBar moduleName="Claims" project={project({})} />)
        await act(async () => {
            await Promise.resolve()
        })

        expect(screen.queryByTestId('module-verify')).not.toBeInTheDocument()
    })

    it('writes a new table into the module, through the dialog that builds it', async () => {
        const opened = vi.fn()
        window.addEventListener('openCreateTableModal', opened)
        const onTableCreated = vi.fn()
        render(
            <ModuleActionBar
                moduleName="Claims"
                onTableCreated={onTableCreated}
                project={{ ...project({ canWrite: true }), branch: 'main' }}
            />
        )
        await act(async () => {
            await Promise.resolve()
        })

        await userEvent.click(screen.getByTestId('module-createTable'))

        window.removeEventListener('openCreateTableModal', opened)
        const { detail } = opened.mock.calls[0]?.[0] as CustomEvent
        // The module being read is where the table lands, unless the dialog is told otherwise.
        expect(detail).toMatchObject({ projectId: 'p1', branch: 'main', currentModuleName: 'Claims' })
        detail.onSuccess({ id: 'new-1' }, 'Claims')
        expect(onTableCreated).toHaveBeenCalledWith({ id: 'new-1' }, 'Claims')
    })

    it('shows a read-only project the new table, disabled, and keeps no local changes', async () => {
        // The server tells it, as of a project downloaded from the Maven repository; the id is not looked at
        const readOnly = { ...project({ canDeploy: true }), readOnly: true }
        render(<ModuleActionBar moduleName="Claims" modulePath="rules/Claims.xlsx" project={readOnly} />)
        await act(async () => {
            await Promise.resolve()
        })

        expect(screen.getByTestId('module-createTable')).toBeDisabled()
        expect(await screen.findByTestId('module-dependencies')).toBeInTheDocument()
        expect(screen.queryByTestId('module-localChanges')).toBeNull()
    })

    it('offers on a screen of the whole project what acts on the project alone', async () => {
        render(
            <ModuleActionBar
                moduleName="Claims"
                modulePath="rules/Claims.xlsx"
                ofModule={false}
                project={project({ canWrite: true })}
            />
        )
        await act(async () => {
            await Promise.resolve()
        })

        expect(screen.getByTestId('module-test')).toBeInTheDocument()
        expect(screen.queryByTestId('module-update')).toBeNull()
        expect(screen.queryByTestId('module-export')).toBeNull()
        expect(screen.queryByTestId('module-createTable')).toBeNull()
    })

    it('offers no new table for a folder of Markdown files while the experimental feature is off', async () => {
        render(
            <ModuleActionBar
                moduleName="Greetings"
                modulePath="rules/Greetings"
                project={project({ canWrite: true })}
            />
        )
        await act(async () => {
            await Promise.resolve()
        })

        // Tables are created in Excel modules only
        expect(screen.queryByTestId('module-createTable')).toBeNull()
        expect(screen.getByTestId('module-test')).toBeInTheDocument()
    })

    it('offers a new table but no new workbook for a folder of Markdown files', async () => {
        render(withMarkdownTables(
            <ModuleActionBar
                moduleName="Greetings"
                modulePath="rules/Greetings"
                project={project({ canWrite: true })}
            />
        ))
        await act(async () => {
            await Promise.resolve()
        })

        // The table is written as a file of its own
        expect(screen.getByTestId('module-createTable')).toBeEnabled()
        expect(screen.queryByTestId('module-update')).toBeNull()
        // A folder of files is downloaded with the project, not on its own.
        expect(screen.getByTestId('module-export')).toBeDisabled()
        // A Markdown file keeps no versions of its own to restore
        expect(await screen.findByTestId('module-dependencies')).toBeInTheDocument()
        expect(screen.queryByTestId('module-localChanges')).toBeNull()
    })

    it('downloads a Markdown module written as a single file', async () => {
        render(
            <ModuleActionBar
                moduleName="Greetings"
                modulePath="rules/Greetings.md"
                project={project({ canWrite: true })}
            />
        )
        await act(async () => {
            await Promise.resolve()
        })

        expect(screen.queryByTestId('module-createTable')).toBeNull()
        expect(screen.getByTestId('module-export')).toBeEnabled()
    })

    it('offers no new table to a reader who may not write to the project', async () => {
        await bar()

        expect(screen.queryByTestId('module-createTable')).toBeNull()
    })

    it('reads the project history in a window rather than on the project screen', async () => {
        await bar()

        await userEvent.click(await screen.findByTestId('module-revisions'))

        expect(await screen.findByTestId('revisions-panel')).toHaveTextContent('p1')
        // Leaving the editor for the project screen would take the reader away from the module they are reading.
        expect(navigate).not.toHaveBeenCalled()
    })

    it('reads the module again once a version has been restored from the local changes', async () => {
        const onRevisionOpened = vi.fn()
        render(
            <ModuleActionBar
                moduleName="Claims"
                onRevisionOpened={onRevisionOpened}
                project={project({ canViewHistory: true })}
            />
        )
        await act(async () => {
            await Promise.resolve()
        })
        await userEvent.click(await screen.findByTestId('module-localChanges'))

        await userEvent.click(await screen.findByTestId('local-changes-restored'))

        // The workbook is another version now, so the module is read from it again — which is what the
        // editor was missing: only a reload of the page used to show the restored version.
        expect(onRevisionOpened).toHaveBeenCalledTimes(1)
    })

    it('compares two Excel files of the reader\'s own, not two revisions of the project', async () => {
        const opened = vi.spyOn(window, 'open').mockReturnValue(null)
        try {
            await bar()

            await userEvent.click(await screen.findByTestId('module-compare'))

            // The window opens on the file picker: no project is named, so no revision of one is offered.
            expect(opened).toHaveBeenCalledTimes(1)
            expect(opened.mock.calls[0]?.[0]).toBe('/compare')
        } finally {
            opened.mockRestore()
        }
    })

    it('reformats the Excel files of the project once the reader confirms, and reads the project back', async () => {
        formatProject.mockResolvedValue({ formatted: ['t1'], skipped: [] })
        const changed = vi.fn()
        render(
            <App>
                <ModuleActionBar
                    moduleName="Claims"
                    onProjectChanged={changed}
                    project={project({ canWrite: true })}
                />
            </App>
        )

        await userEvent.click(await screen.findByTestId('module-reformat'))
        await userEvent.click(await screen.findByTestId('reformat-ok'))

        await waitFor(() => expect(changed).toHaveBeenCalledTimes(1))
        expect(formatProject).toHaveBeenCalledWith('p1')
    })

    it('tells what reformatting does before the reader chooses it', async () => {
        await bar({ canWrite: true })

        await userEvent.hover(await screen.findByTestId('module-reformat'))

        expect(await screen.findByText('browser.module.reformat_tooltip')).toBeInTheDocument()
    })

    it('offers Reformat Excel files only to a reader who may write the project', async () => {
        await bar({ canViewHistory: true })


        expect(await screen.findByTestId('module-compare')).toBeInTheDocument()
        expect(screen.queryByTestId('module-reformat')).toBeNull()
    })

    it('stands every action disabled on a project nobody has opened, the comparison of files too', async () => {
        render(<ModuleActionBar disabled moduleName="Claims" project={project({ canViewHistory: true })} />)

        for (const key of ['revisions', 'dependencies', 'compare']) {
            expect(await screen.findByTestId(`module-${key}`)).toBeDisabled()
        }
    })

    it('stands the menu disabled on a project nobody has opened', async () => {
        // A row of 300 px, every button 100 px wide: the menu holds what does not fit.
        const widths = vi.spyOn(HTMLElement.prototype, 'offsetWidth', 'get').mockReturnValue(100)
        const room = vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockReturnValue(300)
        try {
            render(<ModuleActionBar disabled moduleName="Claims" project={project({ canViewHistory: true })} />)

            expect(await screen.findByTestId('module-actions-more')).toBeDisabled()
        } finally {
            widths.mockRestore()
            room.mockRestore()
        }
    })

    it('shows every action as a button of the row while the row has room for them', async () => {
        await bar({ canViewHistory: true, canWrite: true })

        for (const key of ['revisions', 'localChanges', 'dependencies', 'compare', 'reformat']) {
            expect(screen.getByTestId(`module-${key}`)).toBeInTheDocument()
        }
        expect(screen.queryByTestId('module-actions-more')).toBeNull()
    })

    it('offers no history to a reader who may not read it', async () => {
        await bar({ canViewHistory: false })


        expect(await screen.findByTestId('module-localChanges')).toBeInTheDocument()
        expect(screen.queryByTestId('module-revisions')).toBeNull()
    })
})
