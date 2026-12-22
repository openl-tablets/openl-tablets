import type { ReactNode, Ref } from 'react'
import type { ModuleTable } from 'types/tables'
import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useSettingsStore } from '../store'
import { DEFAULT_USER_SETTINGS } from '../store/settingsStore'
import { ModuleWorkspace } from './ModuleWorkspace'
import { getMessageStacktrace, getModuleTables, getRawTable, listModules, stopEditingTable } from '../services/modules'
import { getProject, getProjects, setProjectStatus } from '../services/repositories'
import { ApiHttpError, NotFoundError, notifyLoadFailure } from '../services/apiCall'
import { NOT_FORMATTING_ON_SAVE, renderInTheme, tokenFor } from '../testing/theme'
import { moduleNotFound, projectNotFound, tableNotFound } from '../testing/errors'
import { SystemContext } from '../contexts/SystemContext'
import { App as AntApp, ConfigProvider } from 'antd'
import { forgetWorkspaceReads, keptTableWindow } from '../services/keptReads'

const { navigateMock, routeParams, searchParams, setSearchParamsMock, workspace } = vi.hoisted(() => ({
    navigateMock: vi.fn(),
    routeParams: { projectId: 'p1', moduleName: 'Bank Rating' },
    // The address a link to one table carries: the module, and the table to draw on it.
    searchParams: new URLSearchParams('table=t-1'),
    setSearchParamsMock: vi.fn(),
    // What the workspace holds of the project: closed until the reader answers the question to open it, and
    // what the compilation of its module came to.
    workspace: {
        opened: false,
        state: 'ok',
        branch: 'master',
        verifyNeeded: false,
        changedOnDisk: false,
        gone: false,
        compilationsEnded: 0,
    },
}))

// What the details panel is handed to write the cells before the properties, and what the editor answers it with.
const detailsPanel = vi.hoisted(() => ({ beforeSave: undefined as (() => Promise<unknown>) | undefined }))
const editorHandle = vi.hoisted(() => ({ current: null as { write: () => Promise<unknown> } | null }))
// What the search hands over as the table it found, and the editor as the table a cell names.
const handed = vi.hoisted(() => ({
    found: undefined as ModuleTable | undefined,
    usage: {},
}))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en' } }) }
})

vi.mock('react-router', () => ({
    useNavigate: () => navigateMock,
    useParams: () => routeParams,
    useSearchParams: () => [searchParams, setSearchParamsMock],
    Link: ({ children, to }: { children?: unknown, to?: string }) => <a href={to}>{children as never}</a>,
}))

// The change ping the editor follows, captured from it.
const liveChanges = vi.hoisted(() => ({ onChange: undefined as ((files: string[]) => void) | undefined }))
vi.mock('../hooks/useLiveProjectChanges', () => ({
    useLiveProjectChanges: (_projectId: string | undefined, onChange: (files: string[]) => void) => {
        liveChanges.onChange = onChange
    },
}))

vi.mock('../hooks', async () => ({
    ...(await vi.importActual<typeof import('../hooks/useLoadGeneration')>('../hooks/useLoadGeneration')),
    ...(await vi.importActual<typeof import('../hooks/useReleaseOnClose')>('../hooks/useReleaseOnClose')),
}))

vi.mock('../services/apiCall', async importOriginal => ({
    ...await importOriginal<typeof import('../services/apiCall')>(),
    notifyLoadFailure: vi.fn(),
}))

vi.mock('../services/repositories', () => ({
    getProject: vi.fn(),
    getProjects: vi.fn(),
    setProjectStatus: vi.fn(),
}))


vi.mock('../services/modules', async importOriginal => {
    const { cellScopeOf, isModuleNotFound, isTableNotFound } = await importOriginal<typeof import('../services/modules')>()
    return {
        cellScopeOf,
        isModuleNotFound,
        isTableNotFound,
        cancelModuleCompilation: vi.fn(),
        getMessageStacktrace: vi.fn(),
        getModuleTables: vi.fn(),
        getRawTable: vi.fn(),
        listModules: vi.fn(),
        stopEditingTable: vi.fn(),
        TABLE_PAGE_ROWS: 2000,
    }
})

// The compilation is followed on the status channel, which this screen is not the place to test: the module is
// compiled exactly when the project is open.
vi.mock('./modules/useModuleCompilation', () => ({
    useModuleCompilation: ({ projectId }: { projectId: string }) => ({
        // Nothing is compiled of a project that has not been read yet: the screen does not know its id.
        ready: workspace.opened && projectId !== '',
        compiled: workspace.opened ? 1 : 0,
        total: 1,
        failure: null,
        gone: workspace.gone,
        tests: 0,
        state: workspace.opened ? workspace.state : 'idle',
        status: null,
        verifyNeeded: workspace.verifyNeeded,
        changedOnDisk: workspace.changedOnDisk,
        compilationsEnded: workspace.compilationsEnded,
    }),
}))

// The question asked before a closed project is opened is answered here; the dialog has its own tests.
vi.mock('./projects/openProjectDialog', () => ({
    openProjectDialog: (_project: unknown, onConfirm: (options: { openDependencies: boolean }) => void) =>
        onConfirm({ openDependencies: false }),
    closeProjectDialog: vi.fn(),
}))

// The tree itself is tested elsewhere; here it only has to ask for the utility tables, as its checkbox does,
// to search the cells, as Enter in the search of the header does, and to choose how far, as its control does.
vi.mock('./modules/ModuleTablesTree', () => ({
    ModuleTablesTree: ({
        showOther,
        onShowOther,
        reloading,
        onSearchCells,
        cellScope,
        onCellScope,
        filterResets,
        onSelectTable,
    }: {
        showOther?: boolean
        onShowOther?: (shown: boolean) => void
        reloading?: boolean
        onSearchCells?: (text: string) => void
        cellScope?: string
        onCellScope?: (scope: 'project' | 'all') => void
        filterResets?: number
        onSelectTable?: (table: ModuleTable) => void
    }) => (
        <>
            <button
                data-reloading={String(reloading)}
                data-testid="tables-tree"
                onClick={() => onShowOther?.(!showOther)}
                type="button"
            >
                {String(showOther)}
            </button>
            <button data-testid="tables-search" onClick={() => onSearchCells?.('premium')} type="button" />
            <button data-scope={cellScope} data-testid="tables-scope-all" onClick={() => onCellScope?.('all')} type="button" />
            <button data-testid="tables-scope-project" onClick={() => onCellScope?.('project')} type="button" />
            <span data-resets={filterResets} data-testid="tables-filter" />
            <button data-testid="tables-pick" onClick={() => onSelectTable?.(bankRating)} type="button" />
        </>
    ),
}))
vi.mock('./modules/ModuleActionBar', () => ({ ModuleActionBar: () => null }))
vi.mock('./modules/TableDetailsPanel', () => ({
    TableDetailsPanel: ({ beforeSave, canWrite }: { beforeSave?: () => Promise<unknown>, canWrite?: boolean }) => {
        detailsPanel.beforeSave = beforeSave
        return <div data-can-write={String(canWrite)} data-testid="table-details" />
    },
}))
// The problems are listed elsewhere; here a message only asks for the trace behind it, or for the cell it names, and
// the list says which messages it was handed.
vi.mock('./modules/TableProblems', () => ({
    TableProblems: ({ messages, onStacktrace, onEditCell }: {
        messages?: { summary: string }[]
        onStacktrace?: (message: { id: string }) => unknown
        onEditCell?: (address: string) => void
    }) => (
        <>
            <span data-testid="table-problems">{(messages ?? []).map(message => message.summary).join('|')}</span>
            <button data-testid="table-stacktrace" onClick={() => onStacktrace?.({ id: 'm-1' })} type="button" />
            <button data-testid="table-problem-cell" onClick={() => onEditCell?.('A3')} type="button" />
        </>
    ),
}))
// The results are tested elsewhere; here they say what they searched for, hand over the note they found, and close.
vi.mock('./modules/ModuleSearchResults', () => ({
    ModuleSearchResults: ({ text, scope, onOpen, onClose }: {
        text: string
        scope: string
        onOpen?: (found: ModuleTable) => void
        onClose?: () => void
    }) => (
        <div data-scope={scope} data-testid="search-results" data-text={text}>
            <button data-testid="search-found" onClick={() => onOpen?.(handed.found ?? notes)} type="button" />
            <button data-testid="search-close" onClick={() => onClose?.()} type="button" />
        </div>
    ),
}))
// The band shows what it is handed, so a test can read what the screen decided; its Edit is what starts editing.
vi.mock('./modules/TableToolbar', () => ({
    TableToolbar: ({ runState, projectCompiled, readOnly, onEdit, onWritten, onRemoved }: {
        runState?: string
        projectCompiled?: boolean
        readOnly?: boolean
        onEdit?: () => void
        onWritten?: (written: { id: string, kind: string }, module: string) => void
        onRemoved?: () => void
    }) => (
        <div data-compiled={String(projectCompiled)} data-read-only={String(readOnly)} data-testid="table-toolbar">
            {runState}
            <button data-testid="table-edit" onClick={() => onEdit?.()} type="button" />
            <button data-testid="table-written" onClick={() => onWritten?.({ id: 't-5', kind: 'Rules' }, 'Pricing')} type="button" />
            <button data-testid="table-removed" onClick={() => onRemoved?.()} type="button" />
        </div>
    ),
}))
vi.mock('./projects/CompileProblemsPanel', () => ({ CompileProblemsPanel: () => null }))
// The switcher itself is tested elsewhere; here it only has to say that a branch was switched.
vi.mock('./projects/BranchSwitcher', () => ({
    BranchSwitcher: ({ onSwitched }: { onSwitched?: () => void }) => (
        <button data-testid="branch-switched" onClick={() => onSwitched?.()} type="button" />
    ),
}))
// The table itself is drawn and edited elsewhere; this screen is asked only what it hands over.
vi.mock('./modules/TableEditor', async () => {
    const { useImperativeHandle } = await import('react')
    return {
        TableEditor: ({
            ref,
            testId,
            rows,
            hiddenRows,
            editing,
            canWrite,
            roles,
            onEditingChange,
            onOpenUsage,
            onSaved,
            children,
            canvasClassName,
            openAt,
            pickAt,
            onPickedAt,
        }: {
            ref?: Ref<unknown>
            canvasClassName?: string
            openAt?: string | null
            pickAt?: string | null
            onPickedAt?: () => void
            canWrite?: boolean
            testId?: string
            rows?: unknown[]
            hiddenRows?: number
            editing?: boolean
            roles?: { regions: unknown[] }
            onEditingChange?: (editing: boolean) => void
            onOpenUsage?: (usage: typeof handed.usage) => void
            onSaved?: (written: string) => void
            children?: ReactNode
        }) => {
            // What the screen asks the editor to write before the properties of the table are written.
            useImperativeHandle(ref, () => editorHandle.current)
            return (
                <div
                    className={canvasClassName}
                    data-can-write={String(canWrite)}
                    data-editing={String(editing)}
                    data-open-at={openAt ?? ''}
                    data-pick-at={pickAt ?? ''}
                    data-roles={roles?.regions.length ?? 0}
                    data-testid={testId}
                >
                    {`rows:${rows?.length ?? 0} hidden:${hiddenRows ?? 0}`}
                    <button data-testid="table-edit-stop" onClick={() => onEditingChange?.(false)} type="button" />
                    <button data-testid="table-open-usage" onClick={() => onOpenUsage?.(handed.usage)} type="button" />
                    <button data-testid="table-saved" onClick={() => onSaved?.('t-3')} type="button" />
                    <button data-testid="table-picked-at" onClick={() => onPickedAt?.()} type="button" />
                    {children}
                </div>
            )
        },
    }
})

// The rules table the module is read with, and the note OpenL does not recognize, listed only when asked for.
const bankRating = { id: 't-1', name: 'BankRating', kind: 'Rules', tableType: 'SimpleRules' } as ModuleTable
const notes = { id: 't-9', name: 'Notes', kind: 'Other', tableType: 'Other' } as ModuleTable

/** The module's tables as the server answers: the note among them only when the free-form tables are asked for. */
const tablesRead = (_projectId: string, _module: string, options?: { includeOther?: boolean }) =>
    Promise.resolve(options?.includeOther ? [bankRating, notes] : [bankRating])

const project = (status: string) => ({
    id: 'p1',
    name: 'Example 1 - Bank Rating',
    status,
    repository: 'design',
    branch: workspace.branch,
    repositoryInfo: { name: 'Design', features: { branches: true } },
})

/** A message of the linter about a field of the table. */
const UNUSED_CODE = {
    id: 7,
    summary: "Field 'code' of datatype 'Bank' is not used in the current project.",
    severity: 'INFO' as const,
    stacktrace: false,
}

describe('ModuleWorkspace', () => {
    beforeEach(() => {
        // What one test read must not answer the next one.
        forgetWorkspaceReads()
        localStorage.clear()
        // Counted per test: nothing here resets the mocks between them.
        vi.mocked(stopEditingTable).mockClear()
        detailsPanel.beforeSave = undefined
        editorHandle.current = null
        handed.found = undefined
        handed.usage = {}
        useSettingsStore.setState({ settings: DEFAULT_USER_SETTINGS })
        routeParams.projectId = 'p1'
        routeParams.moduleName = 'Bank Rating'
        // A project of the workspace, not one downloaded from the Maven repository by its coordinates
        Object.assign(routeParams, { groupId: undefined })
        workspace.opened = false
        workspace.state = 'ok'
        workspace.branch = 'master'
        workspace.verifyNeeded = false
        workspace.changedOnDisk = false
        workspace.gone = false
        workspace.compilationsEnded = 0
        routeParams.projectId = 'p1'
        searchParams.set('table', 't-1')
        searchParams.delete('errorCell')
        searchParams.delete('cell')
        searchParams.delete('find')
        searchParams.delete('scope')
        vi.mocked(getProject).mockImplementation(() =>
            Promise.resolve(project(workspace.opened ? 'OPENED' : 'CLOSED') as never))
        vi.mocked(setProjectStatus).mockImplementation(() => {
            workspace.opened = true
            return Promise.resolve(undefined as never)
        })
        vi.mocked(listModules).mockResolvedValue([{ name: 'Bank Rating', path: 'rules/Bank Rating.xlsx' }])
        vi.mocked(getProjects).mockResolvedValue({
            content: [{ id: 'p1', name: 'Bank Rating' }, { id: 'p2', name: 'Car Rating' }],
            pageNumber: 0,
            pageSize: 2,
            numberOfElements: 2,
            total: 2,
        } as never)
        vi.mocked(getModuleTables).mockImplementation(tablesRead)
        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-1',
            name: 'BankRating',
            source: [[{ cell: 'A1', value: 'Bank' }]],
        })
    })

    it('writes the cells before the properties, and answers the table that write leaves', async () => {
        workspace.opened = true
        const write = vi.fn().mockResolvedValue({ tableId: 't-2', changed: true })
        editorHandle.current = { write }
        render(<ModuleWorkspace />)
        await screen.findByTestId('module-table')
        await screen.findByTestId('table-details')

        // Writing the cells may move the table, so the properties go to the table as it stands afterwards.
        await expect(detailsPanel.beforeSave?.()).resolves.toEqual({ tableId: 't-2', changed: true })
        expect(write).toHaveBeenCalled()
    })

    it('reads the messages of the table again once the compilation a refresh asked for ends', async () => {
        workspace.opened = true
        workspace.state = 'warnings'
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-1', expect.anything()))
        await userEvent.click(screen.getByTestId('module-refresh'))
        await waitFor(() => expect(getRawTable).toHaveBeenCalledTimes(2))
        // The project compiles again; the messages of the linter are told once it has
        workspace.state = 'compiling'
        rerender(<ModuleWorkspace />)
        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-1',
            name: 'BankRating',
            source: [[{ cell: 'A1', value: 'Bank' }]],
            messages: [{
                id: 7,
                summary: "Field 'code' of datatype 'Bank' is not used in the current project.",
                severity: 'INFO',
                stacktrace: false,
            }],
        })
        workspace.state = 'warnings'
        rerender(<ModuleWorkspace />)

        await waitFor(() => expect(screen.getByTestId('table-problems'))
            .toHaveTextContent("Field 'code' of datatype 'Bank' is not used in the current project."))
        expect(getRawTable).toHaveBeenLastCalledWith('p1', 't-1', { module: 'Bank Rating', maxRows: 1, styles: false })
    })

    it('reads the messages of the table again once the compilation running when the module opened ends', async () => {
        workspace.opened = true
        // The module is built, the rest of the project is not: the messages of the linter are not told yet
        workspace.state = 'compiling'
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1'))
        expect(screen.getByTestId('table-problems')).not.toHaveTextContent('is not used')

        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-1',
            name: 'BankRating',
            source: [[{ cell: 'A1', value: 'Bank' }]],
            messages: [{
                id: 7,
                summary: "Field 'code' of datatype 'Bank' is not used in the current project.",
                severity: 'INFO',
                stacktrace: false,
            }],
        })
        workspace.state = 'warnings'
        rerender(<ModuleWorkspace />)

        await waitFor(() => expect(screen.getByTestId('table-problems'))
            .toHaveTextContent("Field 'code' of datatype 'Bank' is not used in the current project."))
        expect(getRawTable).toHaveBeenLastCalledWith('p1', 't-1', { module: 'Bank Rating', maxRows: 1, styles: false })
        // The table opened next time from what was read of it shows them too
        expect(keptTableWindow('p1', 't-1', 'Bank Rating')?.messages).toEqual([expect.objectContaining({ id: 7 })])
    })

    it('reads the messages again of a table read during the build whose answer arrives after the build ended',
        async () => {
            workspace.opened = true
            workspace.state = 'compiling'
            let releaseTable!: (read: unknown) => void
            vi.mocked(getRawTable)
                .mockImplementationOnce(() => new Promise(resolve => {
                    releaseTable = resolve
                }) as never)
                .mockResolvedValue({ id: 't-1', name: 'BankRating', source: [], messages: [UNUSED_CODE] })
            const { rerender } = render(<ModuleWorkspace />)
            await waitFor(() => expect(getRawTable).toHaveBeenCalledTimes(1))

            // The build ends while the table is on its way: the messages read then find no table to go to
            workspace.state = 'warnings'
            rerender(<ModuleWorkspace />)
            await waitFor(() => expect(getRawTable).toHaveBeenCalledTimes(2))
            await act(async () => {
                releaseTable({ id: 't-1', name: 'BankRating', source: [[{ cell: 'A1', value: 'Bank' }]] })
            })

            // The table answered with the messages of the compilation before, so they are asked again
            await waitFor(() => expect(screen.getByTestId('table-problems')).toHaveTextContent(UNUSED_CODE.summary))
            expect(getRawTable).toHaveBeenLastCalledWith('p1', 't-1', { module: 'Bank Rating', maxRows: 1, styles: false })
        })

    it('keeps the messages of the later read of a table when two answer in the reverse order', async () => {
        workspace.opened = true
        workspace.state = 'compiling'
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1'))
        const answers: ((read: unknown) => void)[] = []
        vi.mocked(getRawTable).mockImplementation(() => new Promise(resolve => {
            answers.push(resolve)
        }) as never)
        // Two compilations end one after the other: the messages are asked for twice
        for (const state of ['warnings', 'compiling', 'warnings'] as const) {
            workspace.state = state
            rerender(<ModuleWorkspace />)
        }
        await waitFor(() => expect(answers).toHaveLength(2))

        const stale = { ...UNUSED_CODE, id: 8, summary: "Field 'rate' of datatype 'Bank' is not used in the current project." }
        await act(async () => {
            answers[1]?.({ id: 't-1', name: 'BankRating', source: [], messages: [UNUSED_CODE] })
        })
        await act(async () => {
            answers[0]?.({ id: 't-1', name: 'BankRating', source: [], messages: [stale] })
        })

        expect(screen.getByTestId('table-problems')).toHaveTextContent(UNUSED_CODE.summary)
        expect(screen.getByTestId('table-problems')).not.toHaveTextContent(stale.summary)
    })

    it('drops the messages asked for on the branch the reader switched from', async () => {
        workspace.opened = true
        workspace.state = 'compiling'
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1'))
        let releaseMessages!: (read: unknown) => void
        vi.mocked(getRawTable).mockImplementationOnce(() => new Promise(resolve => {
            releaseMessages = resolve
        }) as never)
        workspace.state = 'warnings'
        rerender(<ModuleWorkspace />)
        await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-1', expect.objectContaining({ styles: false })))

        // Another branch holds a table of the same id: what the branch left behind tells of it is no news of this one
        workspace.branch = 'feature'
        await userEvent.click(screen.getByTestId('branch-switched'))
        await act(async () => {
            releaseMessages({ id: 't-1', name: 'BankRating', source: [], messages: [UNUSED_CODE] })
        })

        expect(screen.getByTestId('table-problems')).not.toHaveTextContent(UNUSED_CODE.summary)
    })

    it('lays the table on the plain ground of the theme, not on the grey of a page', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)

        expect(await screen.findByTestId('module-table'))
            .toHaveStyle({ backgroundColor: tokenFor('standard', false).colorBgBase })
    })

    it('goes to the project, saying why, when the project no longer has the module', async () => {
        workspace.opened = true
        // A sync with another branch took the module away while it was open.
        vi.mocked(getModuleTables).mockRejectedValue(moduleNotFound())
        render(<AntApp><ModuleWorkspace /></AntApp>)

        await waitFor(() => expect(navigateMock).toHaveBeenCalledWith('/projects/p1', { replace: true }))
        expect(await screen.findByText('browser.module.gone')).toBeInTheDocument()
        // No dead end: the screen does not settle on the failure.
        expect(screen.queryByTestId('module-workspace-error')).toBeNull()
    })

    it('reads a project downloaded from the Maven repository by the coordinates of its address', async () => {
        workspace.opened = true
        Object.assign(routeParams, { projectId: undefined, groupId: 'com.example', artifactId: 'domain', version: '1.0.0' })
        vi.mocked(getModuleTables).mockRejectedValue(moduleNotFound())
        render(<AntApp><ModuleWorkspace /></AntApp>)

        // Its page is under its coordinates too
        await waitFor(() => expect(navigateMock).toHaveBeenCalledWith('/maven/com.example/domain/1.0.0', { replace: true }))
        expect(getProject).toHaveBeenCalledWith('maven:com.example:domain:1.0.0', expect.anything(), expect.anything())
    })

    it('says what failed, and stays, when the read of the tables finds the project rather than the module gone',
        async () => {
            workspace.opened = true
            // The descriptor of the project could not be resolved: the module may well be there.
            vi.mocked(getModuleTables).mockRejectedValue(projectNotFound())
            render(<AntApp><ModuleWorkspace /></AntApp>)

            expect(await screen.findByTestId('module-workspace-error')).toHaveTextContent(projectNotFound().message)
            expect(navigateMock).not.toHaveBeenCalledWith('/projects/p1', { replace: true })
            expect(screen.queryByText('browser.module.gone')).toBeNull()
        })

    it('stays on the module open now when the read of the module left behind finds that one gone', async () => {
        workspace.opened = true
        let refuse!: (error: Error) => void
        vi.mocked(getModuleTables).mockImplementationOnce(() => new Promise((_resolve, reject) => { refuse = reject }))
        const { rerender } = render(<AntApp><ModuleWorkspace /></AntApp>)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', expect.anything()))

        routeParams.moduleName = 'Car Rating'
        rerender(<AntApp><ModuleWorkspace /></AntApp>)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Car Rating', expect.anything()))
        await act(async () => refuse(moduleNotFound()))

        expect(navigateMock).not.toHaveBeenCalledWith('/projects/p1', { replace: true })
        expect(screen.queryByText('browser.module.gone')).toBeNull()
    })

    it('goes to the project when the compilation finds the module gone', async () => {
        workspace.opened = true
        // Compiling the module finds it gone, and so does the read of its tables.
        workspace.gone = true
        vi.mocked(getModuleTables).mockRejectedValue(moduleNotFound())
        render(<AntApp><ModuleWorkspace /></AntApp>)

        await waitFor(() => expect(navigateMock).toHaveBeenCalledWith('/projects/p1', { replace: true }))
        expect(await screen.findByText('browser.module.gone')).toBeInTheDocument()
        // Both found it out: each went to the project.
        await waitFor(() => expect(navigateMock).toHaveBeenCalledTimes(2))
        // Told once, however many reads found it out.
        await waitFor(() => expect(screen.getAllByText('browser.module.gone')).toHaveLength(1))
    })

    it('answers the table on screen, with nothing written, when no editor holds cells of it', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await screen.findByTestId('module-table')
        await screen.findByTestId('table-details')

        await expect(detailsPanel.beforeSave?.()).resolves.toEqual({ tableId: 't-1', changed: false })
    })

    it('calls the properties off when no table is on screen', async () => {
        workspace.opened = true
        searchParams.delete('table')
        vi.mocked(getModuleTables).mockResolvedValue([])
        render(<ModuleWorkspace />)
        await screen.findByTestId('table-details')

        await expect(detailsPanel.beforeSave?.()).resolves.toBeNull()
    })

    it('puts the table down when the results of a search take its place, and opens it again not editing', async () => {
        workspace.opened = true
        const { rerender } = render(<ModuleWorkspace />)
        await screen.findByTestId('module-table')
        await userEvent.click(screen.getByTestId('table-edit'))
        expect(stopEditingTable).not.toHaveBeenCalled()

        searchParams.set('find', 'premium')
        rerender(<ModuleWorkspace />)

        expect(await screen.findByTestId('search-results')).toBeInTheDocument()
        await waitFor(() => expect(stopEditingTable).toHaveBeenCalledWith('p1', 't-1'))

        searchParams.delete('find')
        rerender(<ModuleWorkspace />)
        expect(await screen.findByTestId('module-table')).toHaveAttribute('data-editing', 'false')
    })

    it('says the table is put down when the reader stops editing, and not before', async () => {
        // Taking a table up to write it holds the project; this screen is what says the reader has put it down.
        // What that releases is the server's to decide — it keeps the project held while changes wait to be saved.
        workspace.opened = true
        render(<ModuleWorkspace />)
        await screen.findByTestId('module-table')

        await userEvent.click(screen.getByTestId('table-edit'))
        expect(screen.getByTestId('module-table')).toHaveAttribute('data-editing', 'true')
        expect(stopEditingTable).not.toHaveBeenCalled()

        await userEvent.click(screen.getByTestId('table-edit-stop'))

        expect(stopEditingTable).toHaveBeenCalledWith('p1', 't-1')
    })

    it('says the table is put down when the reader leaves the module while still editing', async () => {
        workspace.opened = true
        const { unmount } = render(<ModuleWorkspace />)
        await screen.findByTestId('module-table')
        await userEvent.click(screen.getByTestId('table-edit'))

        unmount()

        expect(stopEditingTable).toHaveBeenCalledWith('p1', 't-1')
    })

    it('hands the table over whole with the count of header rows to keep out of sight', async () => {
        workspace.opened = true
        useSettingsStore.setState({ settings: { ...DEFAULT_USER_SETTINGS, showHeader: false } })
        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-1',
            name: 'BankRating',
            source: [[{ cell: 'A1', value: 'Rules' }], [{ cell: 'A2', value: 'C1' }], [{ cell: 'A3', value: '1' }]],
            headerHeight: 2,
        })

        render(<ModuleWorkspace />)

        // "Show Header" puts the header rows away, it does not renumber the rest: cut them off here and every
        // edit the reader makes below them is written two rows higher than they made it.
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:3 hidden:2'))
    })

    it('keeps every row in sight when the reader asked to see the header', async () => {
        workspace.opened = true
        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-1',
            name: 'BankRating',
            source: [[{ cell: 'A1', value: 'Rules' }], [{ cell: 'A2', value: '1' }]],
            headerHeight: 1,
        })

        render(<ModuleWorkspace />)

        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:2 hidden:0'))
    })

    describe('the roles of the cells of the table', () => {
        /** Shows Excel Formatting on, as the switch of My Settings does. */
        const ExcelFormattingSwitch = () => (
            <button
                data-testid="excel-formatting"
                onClick={() => useSettingsStore.getState().setSetting('excelFormatting', true)}
                type="button"
            />
        )

        beforeEach(() => {
            workspace.opened = true
            vi.mocked(getRawTable).mockClear().mockResolvedValue({
                id: 't-1',
                name: 'BankRating',
                pos: 'A1:A1',
                source: [[{ cell: 'A1', value: 'Bank' }]],
                regions: [{ role: 'signature', top: 0, left: 0, bottom: 0, right: 0 }],
            } as never)
        })

        it('hands the editor the roles the table is read with', async () => {
            render(<ModuleWorkspace />)

            await waitFor(() => expect(screen.getByTestId('module-table')).toHaveAttribute('data-roles', '1'))
        })

        it('reads nothing again when the reader shows the formatting of the workbook', async () => {
            renderInTheme(
                <SystemContext.Provider value={NOT_FORMATTING_ON_SAVE}>
                    <ModuleWorkspace />
                    <ExcelFormattingSwitch />
                </SystemContext.Provider>
            )
            await waitFor(() => expect(screen.getByTestId('module-table')).toHaveAttribute('data-roles', '1'))

            await userEvent.click(screen.getByTestId('excel-formatting'))

            // Both looks are drawn from the one read.
            expect(getRawTable).toHaveBeenCalledTimes(1)
            expect(screen.getByTestId('module-table')).toHaveAttribute('data-roles', '1')
        })
    })

    it('says nothing about a module that compiled, and marks one that raised something', async () => {
        workspace.opened = true
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalled())

        // A module the compiler had nothing to say about wears no mark, as the project screens wear none.
        expect(screen.queryByTestId('module-compile-state')).toBeNull()

        workspace.state = 'errors'
        rerender(<ModuleWorkspace />)

        // What it raised is a coloured dot and its tooltip — no word of it is spelled out beside the name.
        const mark = await screen.findByTestId('module-compile-state')
        expect(mark).toBeInTheDocument()
        expect(mark.textContent).toBe('')
    })

    it('opens the project screen when another project is picked, as the Editor did', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalled())

        await userEvent.click(screen.getByTestId('crumb-project-trigger'))
        await userEvent.click(await screen.findByText('Car Rating'))

        // Which of its modules to read is the reader's to say, and the project screen is where they are listed.
        expect(navigateMock).toHaveBeenCalledWith('/projects/p2')
    })

    it('opens a table written from the toolbar in the module it landed in', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)

        await userEvent.click(await screen.findByTestId('table-written'))

        expect(navigateMock).toHaveBeenCalledWith('/projects/p1/modules/Pricing?table=t-5')
    })

    it('draws the table again under the id its write left it with', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)

        await userEvent.click(await screen.findByTestId('table-saved'))

        expect(navigateMock).toHaveBeenCalledWith('/projects/p1/modules/Bank%20Rating?table=t-3', { replace: true })
    })

    describe('a table its save moved under a new id', () => {
        const pricing = { id: 't-first', name: 'Pricing', kind: 'Rules', tableType: 'SimpleRules' } as ModuleTable
        const moved = { ...bankRating, id: 't-3' }
        const tablesReadCount = () => vi.mocked(getModuleTables).mock.calls.length

        const saveMovingTable = async () => {
            workspace.opened = true
            const view = render(<ModuleWorkspace />)
            await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-1', expect.anything()))
            vi.mocked(getModuleTables).mockResolvedValue([pricing, moved])
            const readBefore = tablesReadCount()
            navigateMock.mockClear()

            await userEvent.click(await screen.findByTestId('table-saved'))
            // The save is a write, which drops every read kept of the workspace before it.
            forgetWorkspaceReads()
            await waitFor(() => expect(tablesReadCount()).toBeGreaterThan(readBefore))
            await act(async () => { await new Promise(resolve => setTimeout(resolve, 100)) })
            return view
        }

        it('stays on it while the address still names the id it had when the module is read again', async () => {
            const { rerender } = await saveMovingTable()

            expect(navigateMock.mock.calls).toEqual([['/projects/p1/modules/Bank%20Rating?table=t-3', { replace: true }]])

            searchParams.set('table', 't-3')
            rerender(<ModuleWorkspace />)
            await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-3', expect.anything()))
            expect(navigateMock).toHaveBeenCalledTimes(1)
        })

        it('says the module has no table a link names with the id it had, once the reader opened another one', async () => {
            const { rerender } = await saveMovingTable()
            searchParams.set('table', 't-first')
            rerender(<ModuleWorkspace />)
            await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-first', expect.anything()))
            vi.mocked(getRawTable).mockRejectedValue(tableNotFound())

            searchParams.set('table', 't-1')
            rerender(<ModuleWorkspace />)

            await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', { includeOther: true }))
            expect(await screen.findByTestId('module-table-missing')).toBeInTheDocument()
        })

        it('leaves it for the first table of its module once a later read of the module no longer holds it', async () => {
            const { rerender } = await saveMovingTable()
            searchParams.set('table', 't-3')
            rerender(<ModuleWorkspace />)
            await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-3', expect.anything()))
            vi.mocked(getModuleTables).mockResolvedValue([pricing])
            navigateMock.mockClear()

            await userEvent.click(screen.getByTestId('module-refresh'))

            await waitFor(() => expect(navigateMock).toHaveBeenCalledWith(
                '/projects/p1/modules/Bank%20Rating?table=t-first', { replace: true }))
        })

        it('goes to the first table of its module when the module read again holds it under neither id', async () => {
            workspace.opened = true
            render(<ModuleWorkspace />)
            await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-1', expect.anything()))
            vi.mocked(getModuleTables).mockResolvedValue([pricing])
            navigateMock.mockClear()

            await userEvent.click(await screen.findByTestId('table-saved'))

            await waitFor(() => expect(navigateMock).toHaveBeenCalledWith(
                '/projects/p1/modules/Bank%20Rating?table=t-first', { replace: true }))
        })
    })

    it('leaves a removed table for the first table of its module', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)

        await userEvent.click(await screen.findByTestId('table-removed'))

        expect(navigateMock).toHaveBeenCalledWith('/projects/p1/modules/Bank%20Rating', { replace: true })
    })

    it.each([
        ['this project', { tableId: 't-7', module: 'Pricing' }, '/projects/p1/modules/Pricing?table=t-7'],
        ['a project it depends on', { tableId: 't-8', module: 'Rates', projectId: 'p2' }, '/projects/p2/modules/Rates?table=t-8'],
        [
            'a project it depends on, named as this one',
            { tableId: 't-8', module: 'Bank Rating', projectId: 'p2' },
            '/projects/p2/modules/Bank%20Rating?table=t-8',
        ],
        [
            'this project, at the cell holding a key of a record',
            { tableId: 't-7', module: 'Pricing', cell: 'B7' },
            '/projects/p1/modules/Pricing?table=t-7&cell=B7',
        ],
    ])('opens a table a cell names in another module of %s, on that module', async (_, usage, route) => {
        workspace.opened = true
        handed.usage = usage
        render(<ModuleWorkspace />)

        await userEvent.click(await screen.findByTestId('table-open-usage'))

        expect(navigateMock).toHaveBeenCalledWith(route)
    })

    it.each([
        ['this project, which writes it', { messageKey: 'greeting' }, '/projects/p1/localization?key=greeting'],
        ['the project it depends on that gives it', { messageKey: 'greeting', projectId: 'p2' }, '/projects/p2/localization?key=greeting'],
    ])('opens the key of a message a cell names in %s', async (_, usage, route) => {
        workspace.opened = true
        handed.usage = usage
        render(<ModuleWorkspace />)

        await userEvent.click(await screen.findByTestId('table-open-usage'))

        expect(navigateMock).toHaveBeenCalledWith(route)
    })

    /** The address the last change of the parameters of the address leads to, from the given one. */
    const addressAfter = (from: string) => {
        const update = setSearchParamsMock.mock.lastCall?.[0] as (params: URLSearchParams) => URLSearchParams
        return update(new URLSearchParams(from)).toString()
    }

    it('drops the cell a message marked when another table is opened', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await screen.findByTestId('table-toolbar')

        await userEvent.click(screen.getByTestId('tables-pick'))

        expect(addressAfter('table=t-9&errorCell=C6')).toBe('table=t-1')
    })

    it('opens a table of this module at the cell a key of a record leads to', async () => {
        workspace.opened = true
        handed.usage = { tableId: 't-2', module: 'Bank Rating', cell: 'B7' }
        render(<ModuleWorkspace />)

        await userEvent.click(await screen.findByTestId('table-open-usage'))

        expect(addressAfter('table=t-1&errorCell=C6')).toBe('table=t-2&cell=B7')
    })

    it('hands the table the cell a link led to, and forgets it once it is picked', async () => {
        workspace.opened = true
        searchParams.set('cell', 'B7')
        render(<ModuleWorkspace />)

        expect(await screen.findByTestId('module-table')).toHaveAttribute('data-pick-at', 'B7')
        await userEvent.click(screen.getByTestId('table-picked-at'))

        // Picked once: a refresh of the page leaves the reader free to pick another cell.
        expect(addressAfter('table=t-1&cell=B7')).toBe('table=t-1')
        expect(setSearchParamsMock.mock.lastCall?.[1]).toEqual({ replace: true })
    })

    it('searches every cell of the project on Enter, in the address so Back returns to the table', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await screen.findByTestId('table-toolbar')

        await userEvent.click(screen.getByTestId('tables-search'))

        expect(addressAfter('table=t-1')).toBe('table=t-1&find=premium')
    })

    it.each([
        ['the project', 'table=t-1', 'table=t-1&find=premium'],
        ['the projects it depends on, on Enter again', 'table=t-1&find=premium', 'table=t-1&find=premium&scope=all'],
        ['the projects it depends on of an old address naming the project', 'find=premium&scope=project', 'find=premium&scope=all'],
        ['no further than that', 'find=premium&scope=all', 'find=premium&scope=all'],
        ['the project again, for another text', 'find=bonus&scope=all', 'find=premium'],
    ])('searches the cells of %s', async (_, from, to) => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await screen.findByTestId('table-toolbar')

        await userEvent.click(screen.getByTestId('tables-search'))

        expect(addressAfter(from)).toBe(to)
    })

    it('searches the projects it depends on at once when the control of the search says so', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await screen.findByTestId('table-toolbar')
        setSearchParamsMock.mockClear()

        await userEvent.click(screen.getByTestId('tables-scope-all'))
        expect(screen.getByTestId('tables-scope-all')).toHaveAttribute('data-scope', 'all')
        // Nothing is on screen to search again.
        expect(setSearchParamsMock).not.toHaveBeenCalled()

        await userEvent.click(screen.getByTestId('tables-search'))
        expect(addressAfter('table=t-1')).toBe('table=t-1&find=premium&scope=all')

        await userEvent.click(screen.getByTestId('tables-scope-project'))
        await userEvent.click(screen.getByTestId('tables-search'))
        expect(addressAfter('table=t-1')).toBe('table=t-1&find=premium')
    })

    it('searches the text on screen again as far as the control of the search says, and shows how far it went', async () => {
        workspace.opened = true
        searchParams.set('find', 'premium')
        searchParams.set('scope', 'all')
        render(<ModuleWorkspace />)
        expect(await screen.findByTestId('tables-scope-all')).toHaveAttribute('data-scope', 'all')
        searchParams.delete('scope')

        await userEvent.click(screen.getByTestId('tables-scope-project'))

        expect(addressAfter('find=premium&scope=all')).toBe('find=premium')
    })

    it('hands the results the scope the address names', async () => {
        workspace.opened = true
        searchParams.set('find', 'premium')
        searchParams.set('scope', 'all')
        render(<ModuleWorkspace />)

        expect(await screen.findByTestId('search-results')).toHaveAttribute('data-scope', 'all')
        searchParams.delete('scope')
    })

    it.each([
        ['another module of this project', { module: 'Pricing' }, '/projects/p1/modules/Pricing?table=t-6'],
        ['another project', { module: 'Rates', projectId: 'p2' }, '/projects/p2/modules/Rates?table=t-6'],
    ])('opens a table a wider search found in %s, on that module', async (_, where, route) => {
        workspace.opened = true
        searchParams.set('find', 'premium')
        handed.found = { ...bankRating, id: 't-6', ...where }
        render(<ModuleWorkspace />)

        await userEvent.click(await screen.findByTestId('search-found'))

        expect(navigateMock).toHaveBeenCalledWith(route)
    })

    it('clears the filter of the tree when a link in a table is followed', async () => {
        workspace.opened = true
        handed.usage = { tableId: 't-2', module: 'Bank Rating' }
        render(<ModuleWorkspace />)
        expect(await screen.findByTestId('tables-filter')).toHaveAttribute('data-resets', '0')

        await userEvent.click(await screen.findByTestId('table-open-usage'))

        expect(screen.getByTestId('tables-filter')).toHaveAttribute('data-resets', '1')
    })

    it('shows what the search of the address found in place of the table and its properties', async () => {
        workspace.opened = true
        searchParams.set('find', 'premium')
        render(<ModuleWorkspace />)

        expect(await screen.findByTestId('search-results')).toHaveAttribute('data-text', 'premium')
        expect(screen.queryByTestId('table-toolbar')).toBeNull()
        expect(screen.queryByTestId('table-details')).toBeNull()
    })

    it('opens a table found in place of the results, and puts them away on Close', async () => {
        workspace.opened = true
        searchParams.set('find', 'premium')
        handed.found = { ...bankRating, id: 't-6' }
        render(<ModuleWorkspace />)

        await userEvent.click(await screen.findByTestId('search-found'))
        expect(addressAfter('table=t-1&find=premium&scope=project')).toBe('table=t-6')

        await userEvent.click(screen.getByTestId('search-close'))
        expect(addressAfter('table=t-1&find=premium&scope=all')).toBe('table=t-1')
        expect(navigateMock).not.toHaveBeenCalled()
    })

    describe('the filter of the tree', () => {
        /** Shows the results of a search, then follows the address to where the step led. */
        const searchedThen = async (step: () => Promise<void>) => {
            workspace.opened = true
            searchParams.set('find', 'premium')
            const { rerender } = render(<ModuleWorkspace />)
            expect(await screen.findByTestId('tables-filter')).toHaveAttribute('data-resets', '0')

            await step()
            searchParams.delete('find')
            searchParams.delete('scope')
            rerender(<ModuleWorkspace />)
            return screen.getByTestId('tables-filter')
        }

        it('is cleared once a table is opened from the results', async () => {
            const filter = await searchedThen(() => userEvent.click(screen.getByTestId('search-found')))

            await waitFor(() => expect(filter).toHaveAttribute('data-resets', '1'))
        })

        it('is cleared once the results are closed, or left by Back', async () => {
            const filter = await searchedThen(() => userEvent.click(screen.getByTestId('search-close')))

            await waitFor(() => expect(filter).toHaveAttribute('data-resets', '1'))
        })

        it('is cleared with the reach of the search, which goes back to the project', async () => {
            searchParams.set('scope', 'all')
            const filter = await searchedThen(() => userEvent.click(screen.getByTestId('search-close')))

            await waitFor(() => expect(filter).toHaveAttribute('data-resets', '1'))
            expect(screen.getByTestId('tables-scope-all')).toHaveAttribute('data-scope', 'project')
        })

        it('is cleared with the reach of the search when a link in a table is followed', async () => {
            workspace.opened = true
            handed.usage = { tableId: 't-2', module: 'Bank Rating' }
            render(<ModuleWorkspace />)
            await userEvent.click(await screen.findByTestId('tables-scope-all'))
            expect(screen.getByTestId('tables-scope-all')).toHaveAttribute('data-scope', 'all')

            await userEvent.click(await screen.findByTestId('table-open-usage'))

            expect(screen.getByTestId('tables-scope-all')).toHaveAttribute('data-scope', 'project')
        })

        it('stays when the table is picked in the tree it filters', async () => {
            const filter = await searchedThen(() => userEvent.click(screen.getByTestId('tables-pick')))

            expect(filter).toHaveAttribute('data-resets', '0')
        })

        it('stays with the reach of the results when the table is picked in the tree it filters', async () => {
            searchParams.set('scope', 'all')
            const filter = await searchedThen(() => userEvent.click(screen.getByTestId('tables-pick')))

            expect(filter).toHaveAttribute('data-resets', '0')
            expect(screen.getByTestId('tables-scope-all')).toHaveAttribute('data-scope', 'all')
        })

        it('stays while no search was made', async () => {
            workspace.opened = true
            const { rerender } = render(<ModuleWorkspace />)
            await screen.findByTestId('tables-filter')

            await userEvent.click(screen.getByTestId('tables-pick'))
            rerender(<ModuleWorkspace />)

            expect(screen.getByTestId('tables-filter')).toHaveAttribute('data-resets', '0')
        })
    })

    it('opens no table under the results of a search a link carries without one', async () => {
        workspace.opened = true
        searchParams.delete('table')
        searchParams.set('find', 'premium')
        render(<ModuleWorkspace />)

        await screen.findByTestId('search-results')
        await waitFor(() => expect(getModuleTables).toHaveBeenCalled())
        expect(navigateMock).not.toHaveBeenCalled()
    })

    it('reads the trace behind a message through the module the table was read through', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)

        await userEvent.click(await screen.findByTestId('table-stacktrace'))

        expect(getMessageStacktrace).toHaveBeenCalledWith('p1', 'm-1', 'Bank Rating')
    })

    it('opens another module of the project from the name in the header', async () => {
        workspace.opened = true
        vi.mocked(listModules).mockResolvedValue([
            { name: 'Bank Rating' },
            { name: 'Pricing' },
        ] as never)
        render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalled())

        await userEvent.click(screen.getByTestId('module-switcher-trigger'))
        await userEvent.click(await screen.findByText('Pricing'))

        expect(navigateMock).toHaveBeenCalledWith('/projects/p1/modules/Pricing')
    })

    it('reads the tables of the module of the project the address names', async () => {
        workspace.opened = true
        // Each project answers with its own id.
        vi.mocked(getProject).mockImplementation(projectId => Promise.resolve({ ...project('OPENED'), id: projectId } as never))
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', { includeOther: false }))

        // Another project whose module carries the same name: its tables are none of the first one's.
        routeParams.projectId = 'p2'
        rerender(<ModuleWorkspace />)

        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p2', 'Bank Rating', { includeOther: false }))
    })

    it('reads the module again with the utility tables once they are asked for, and remembers the choice', async () => {
        workspace.opened = true
        // The first list answers at once; the one with the utility tables takes as long as the server takes.
        const { promise: withOther, resolve: answerWithOther } = Promise.withResolvers<ModuleTable[]>()
        vi.mocked(getModuleTables).mockImplementation((projectId, module, options) =>
            options?.includeOther ? withOther : tablesRead(projectId, module, options))
        render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', { includeOther: false }))
        expect(screen.getByTestId('tables-tree')).toHaveAttribute('data-reloading', 'false')

        await userEvent.click(screen.getByTestId('tables-tree'))

        // The server lists the free-form tables only on request, so asking is a read of the module, not a filter.
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', { includeOther: true }))
        expect(getModuleTables).toHaveBeenCalledTimes(2)
        // Until it answers, the list that was on screen stays, and the rail is told the next one is on its way.
        expect(screen.getByTestId('table-toolbar')).toBeInTheDocument()
        expect(screen.getByTestId('tables-tree')).toHaveAttribute('data-reloading', 'true')

        await act(async () => {
            answerWithOther([bankRating, notes])
            await withOther
        })

        expect(screen.getByTestId('tables-tree')).toHaveAttribute('data-reloading', 'false')
        // Kept by this browser, as the tree's view is: the next module opens with them listed.
        expect(localStorage.getItem('openl.module.otherTables')).toBe('true')
    })

    it('keeps the list on screen and puts the choice back when the utility tables cannot be read', async () => {
        workspace.opened = true
        vi.mocked(getModuleTables).mockImplementation((projectId, module, options) =>
            options?.includeOther ? Promise.reject(new Error('Gone away')) : tablesRead(projectId, module, options))
        render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledTimes(1))

        await userEvent.click(screen.getByTestId('tables-tree'))

        await waitFor(() => expect(notifyLoadFailure).toHaveBeenCalled())
        // The list read before is still there, the rail says it is that list, and nothing waits any more.
        expect(screen.queryByTestId('module-workspace-error')).toBeNull()
        expect(screen.getByTestId('tables-tree')).toHaveTextContent('false')
        expect(screen.getByTestId('tables-tree')).toHaveAttribute('data-reloading', 'false')
        expect(localStorage.getItem('openl.module.otherTables')).toBeNull()
        expect(getModuleTables).toHaveBeenCalledTimes(2)
    })

    it('looks for the table a link named among the utility tables before giving up on the address', async () => {
        workspace.opened = true
        // A link to a free-form table, opened while the tree leaves them out.
        searchParams.set('table', 't-9')
        render(<ModuleWorkspace />)

        // The list read without them does not hold the table, so they are asked for rather than the address
        // being replaced with the first table of the list.
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', { includeOther: true }))
        await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-9', expect.anything()))
        expect(navigateMock).not.toHaveBeenCalled()
        // The tree shows them for this visit, the opened one among them — not for every visit to come.
        expect(screen.getByTestId('tables-tree')).toHaveTextContent('true')
        expect(localStorage.getItem('openl.module.otherTables')).toBeNull()
    })

    it('says the module has no table a link names that the whole list does not hold, the utility tables included', async () => {
        workspace.opened = true
        vi.mocked(getRawTable).mockRejectedValue(tableNotFound())
        searchParams.set('table', 't-gone')
        render(<ModuleWorkspace />)

        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', { includeOther: true }))
        // Only once the whole list has answered is the table asked for itself, and given up on when the module
        // does not hold it either. No other one opens in its place.
        await waitFor(() => expect(screen.getByTestId('module-table-missing')).toBeInTheDocument())
        expect(getRawTable).toHaveBeenCalledTimes(1)
        expect(getRawTable).toHaveBeenCalledWith('p1', 't-gone', expect.anything())
        // Nor is anything said about a table that is not there.
        expect(screen.queryByTestId('table-details')).toBeNull()
        expect(navigateMock).not.toHaveBeenCalled()
        expect(getModuleTables).toHaveBeenCalledTimes(2)
    })

    it('hands the band of the table whether the project, as the server tells it, can only be read', async () => {
        workspace.opened = true
        const { unmount } = render(<ModuleWorkspace />)
        expect(await screen.findByTestId('table-toolbar')).toHaveAttribute('data-read-only', 'false')
        expect(screen.queryByTestId('maven-read-only')).toBeNull()
        unmount()

        // Another visit, when the server tells otherwise: the read the first one kept is gone with the change.
        forgetWorkspaceReads()
        vi.mocked(getProject).mockResolvedValue({ ...project('OPENED'), readOnly: true } as never)
        render(<ModuleWorkspace />)

        expect(await screen.findByTestId('table-toolbar')).toHaveAttribute('data-read-only', 'true')
        // The header marks the project read-only beside the name of the module
        expect(within(screen.getByTestId('module-header')).getByTestId('maven-read-only')).toBeInTheDocument()
    })

    it('writes a table of a Markdown file as one of a workbook', async () => {
        workspace.opened = true
        vi.mocked(getProject).mockResolvedValue({ ...project('OPENED'), capabilities: { canWrite: true } } as never)
        vi.mocked(getModuleTables).mockResolvedValue([{ ...bankRating, file: 'Bank Rating/rules/Bank Rating.xlsx' }])
        const { unmount } = render(<ModuleWorkspace />)
        expect(await screen.findByTestId('module-table')).toHaveAttribute('data-can-write', 'true')
        unmount()

        // The file keeps no formatting, but the cells of its table are written all the same.
        vi.mocked(getModuleTables).mockResolvedValue([{ ...bankRating, file: 'Bank Rating/rules/Rates.md' }])
        render(<ModuleWorkspace />)

        expect(await screen.findByTestId('module-table')).toHaveAttribute('data-can-write', 'true')
    })

    it('shows read-only a table the module holds without listing it: the one choosing a rule version', async () => {
        workspace.opened = true
        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-dispatch',
            name: 'validateGapOverlap_Hello',
            source: [[{ cell: 'A1', value: 'Rules' }]],
        })
        searchParams.set('table', 't-dispatch')
        render(<ModuleWorkspace />)

        // The whole list does not name it, so it is asked for itself, and the module answers with it.
        expect(await screen.findByTestId('module-table')).toHaveAttribute('data-can-write', 'false')
        expect(getRawTable).toHaveBeenCalledWith('p1', 't-dispatch', expect.anything())
        expect(screen.queryByTestId('module-table-missing')).toBeNull()
        // Nothing but the compiler writes it: no band of actions, and its properties are only read.
        expect(screen.queryByTestId('table-toolbar')).toBeNull()
        expect(await screen.findByTestId('table-details')).toHaveAttribute('data-can-write', 'false')
        expect(navigateMock).not.toHaveBeenCalled()
    })

    it.each([
        ['the server failed', new ApiHttpError(500, 'The module could not be read.')],
        ['the project was not resolved', projectNotFound()],
    ])('tells why a table the list does not name could not be read when %s, rather than calling it missing',
        async (_case, refusal) => {
            workspace.opened = true
            vi.mocked(getRawTable).mockRejectedValue(refusal)
            searchParams.set('table', 't-dispatch')
            render(<ModuleWorkspace />)

            // The table may well be there, so the reader is told what went wrong.
            expect(await screen.findByText(refusal.message)).toBeInTheDocument()
            expect(screen.getByText('browser.module.table_load_failed')).toBeInTheDocument()
            expect(screen.queryByTestId('module-table-missing')).toBeNull()
        })

    it('shows a table the address names once the module holds it after all', async () => {
        workspace.opened = true
        const fresh = { id: 't-new', name: 'Fresh', kind: 'Rules', tableType: 'SimpleRules' } as ModuleTable
        vi.mocked(getRawTable).mockRejectedValueOnce(tableNotFound())
        searchParams.set('table', 't-new')
        render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table-missing')).toBeInTheDocument())

        // The table is written meanwhile, and the module is read again.
        vi.mocked(getRawTable).mockClear()
        vi.mocked(getModuleTables).mockResolvedValue([bankRating, fresh])
        await userEvent.click(screen.getByTestId('module-refresh'))

        await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-new', expect.anything()))
        expect(screen.queryByTestId('module-table-missing')).toBeNull()
        expect(screen.getByTestId('table-details')).toBeInTheDocument()
    })

    it('notifies that the files changed on disk and reads them again only when the reader refreshes', async () => {
        workspace.opened = true
        // Without motion a closed notification is gone at once: jsdom never ends an animation.
        const app = () => (
            <ConfigProvider theme={{ token: { motion: false } }}>
                <AntApp><ModuleWorkspace /></AntApp>
            </ConfigProvider>
        )
        const { rerender } = render(app())
        await screen.findByTestId('module-table')
        expect(screen.queryByTestId('module-changed-on-disk')).toBeNull()
        vi.mocked(getModuleTables).mockClear()

        // The status channel says another program wrote the files.
        workspace.changedOnDisk = true
        rerender(app())
        const warning = await screen.findByTestId('module-changed-on-disk')
        expect(within(warning).getByText('browser.module.changed_on_disk')).toBeInTheDocument()
        // Told, not done: the tables the reader looks at stay as they were read.
        await act(async () => { await new Promise(resolve => setTimeout(resolve, 50)) })
        expect(getModuleTables).not.toHaveBeenCalled()

        await userEvent.click(within(warning).getByRole('button', { name: /browser.module.refresh/ }))

        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', expect.anything()))

        // Compiled again from the files as they are: the notification goes away.
        workspace.changedOnDisk = false
        rerender(app())
        await waitFor(() => expect(screen.queryByText('browser.module.changed_on_disk')).toBeNull())
    })

    it('reads the tables again once the compilation a refresh asked for ends, with the errors it found', async () => {
        workspace.opened = true
        const { rerender } = render(<ModuleWorkspace />)
        await screen.findByTestId('module-table')
        vi.mocked(getModuleTables).mockClear()

        await userEvent.click(screen.getByTestId('module-refresh'))
        // Read at once: the status at hand still names the module as compiled before the refresh
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledTimes(1))

        // The compilation the refresh asked for begins, and ends with what the files hold now.
        workspace.state = 'compiling'
        rerender(<ModuleWorkspace />)
        workspace.state = 'errors'
        rerender(<ModuleWorkspace />)

        await waitFor(() => expect(getModuleTables).toHaveBeenCalledTimes(2))
        // Once: another status of the same compilation reads nothing more.
        workspace.state = 'ok'
        rerender(<ModuleWorkspace />)
        await act(async () => { await new Promise(resolve => setTimeout(resolve, 50)) })
        expect(getModuleTables).toHaveBeenCalledTimes(2)
    })

    it('moves off a table it showed when the branch switched to does not carry it', async () => {
        workspace.opened = true
        const pricing = { id: 't-5', name: 'Pricing', kind: 'Rules', tableType: 'SimpleRules' } as ModuleTable
        vi.mocked(getModuleTables).mockImplementation(() =>
            Promise.resolve(workspace.branch === 'master' ? [bankRating, pricing] : [bankRating]))
        searchParams.set('table', 't-5')
        render(<ModuleWorkspace />)
        await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-5', expect.anything()))

        workspace.branch = 'feature'
        await userEvent.click(screen.getByTestId('branch-switched'))

        // The table was there before the switch: the module opens on its first table rather than saying so.
        await waitFor(() => expect(navigateMock).toHaveBeenCalledWith(
            '/projects/p1/modules/Bank%20Rating?table=t-1', { replace: true }))
        expect(screen.queryByTestId('module-table-missing')).toBeNull()
    })

    it('looks for a table the reader moves on to among the utility tables before saying there is none', async () => {
        workspace.opened = true
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-1', expect.anything()))

        // Within the module the reader follows a way into a free-form table while the tree leaves them out.
        searchParams.set('table', 't-9')
        rerender(<ModuleWorkspace />)

        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', { includeOther: true }))
        await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-9', expect.anything()))
        expect(screen.queryByTestId('module-table-missing')).toBeNull()
    })

    it('asks for the utility tables once for a table a link names when they cannot be read, and again on Refresh', async () => {
        workspace.opened = true
        vi.mocked(getModuleTables).mockImplementation((projectId, module, options) =>
            options?.includeOther ? Promise.reject(new Error('Gone away')) : tablesRead(projectId, module, options))
        searchParams.set('table', 't-gone')
        render(<ModuleWorkspace />)

        // Nothing can be said of the table while the utility tables cannot be read: no verdict of absence.
        await waitFor(() => expect(screen.getByTestId('module-table-unread')).toBeInTheDocument())
        expect(screen.queryByTestId('module-table-missing')).toBeNull()
        const askedForOther = () => vi.mocked(getModuleTables).mock.calls.filter(([, , options]) => options?.includeOther)
        // The failure is reported once, and the free-form tables are not asked for over and over.
        await act(async () => { await new Promise(resolve => setTimeout(resolve, 100)) })
        expect(askedForOther()).toHaveLength(1)
        expect(notifyLoadFailure).toHaveBeenCalledTimes(1)

        // Refresh is the reader asking again.
        await userEvent.click(screen.getByTestId('module-refresh'))
        await waitFor(() => expect(askedForOther()).toHaveLength(2))
        await act(async () => { await new Promise(resolve => setTimeout(resolve, 100)) })
        expect(askedForOther()).toHaveLength(2)
    })

    it('looks among the utility tables again for a table it found none of once the branch is switched', async () => {
        workspace.opened = true
        // Only the other branch holds the table, and there as a free-form one.
        vi.mocked(getModuleTables).mockImplementation((_projectId, _module, options) =>
            Promise.resolve(workspace.branch === 'feature' && options?.includeOther ? [bankRating, notes] : [bankRating]))
        vi.mocked(getRawTable).mockImplementation(() => workspace.branch === 'feature'
            ? Promise.resolve({ id: 't-9', name: 'Notes', source: [] } as never)
            : Promise.reject(tableNotFound()))
        searchParams.set('table', 't-9')
        render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table-missing')).toBeInTheDocument())

        // The reader puts the utility tables away, then switches the branch.
        await userEvent.click(screen.getByTestId('tables-tree'))
        await waitFor(() => expect(screen.getByTestId('tables-tree')).toHaveTextContent('false'))
        expect(screen.getByTestId('module-table-missing')).toBeInTheDocument()
        workspace.branch = 'feature'
        await userEvent.click(screen.getByTestId('branch-switched'))

        await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-9', expect.anything()))
        expect(screen.queryByTestId('module-table-missing')).toBeNull()
    })

    it('moves off a utility table the reader took out of the list, rather than listing them again', async () => {
        workspace.opened = true
        searchParams.set('table', 't-9')
        localStorage.setItem('openl.module.otherTables', 'true')
        render(<ModuleWorkspace />)
        await waitFor(() => expect(getRawTable).toHaveBeenCalledWith('p1', 't-9', expect.anything()))

        // The reader asks for the free-form tables no more, while reading one of them.
        await userEvent.click(screen.getByTestId('tables-tree'))

        // The one on screen is gone from the list by the reader's own choice: the first table is opened instead,
        // and the choice stands — it is not the link's table being looked for again.
        await waitFor(() => expect(navigateMock).toHaveBeenCalledWith(
            '/projects/p1/modules/Bank%20Rating?table=t-1', { replace: true }))
        expect(getModuleTables).toHaveBeenCalledTimes(2)
        expect(screen.getByTestId('tables-tree')).toHaveTextContent('false')
        expect(localStorage.getItem('openl.module.otherTables')).toBeNull()
    })

    it('asks for the utility tables before opening one the search found, so the module is read once more, not twice', async () => {
        workspace.opened = true
        searchParams.set('find', 'notes')
        render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledTimes(1))

        await userEvent.click(await screen.findByTestId('search-found'))

        // The search says what kind the table is, so the list it belongs in is asked for straight away.
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', { includeOther: true }))
        expect(getModuleTables).toHaveBeenCalledTimes(2)
        expect(setSearchParamsMock).toHaveBeenCalled()
        expect(navigateMock).not.toHaveBeenCalled()
    })

    it('reads the project and its modules again when the server tells of a change made elsewhere', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledTimes(1))
        expect(getProject).toHaveBeenCalledTimes(1)
        expect(listModules).toHaveBeenCalledTimes(1)

        await act(async () => {
            liveChanges.onChange?.([])
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        expect(getProject).toHaveBeenCalledTimes(2)
        expect(listModules).toHaveBeenCalledTimes(2)
    })

    it('reads the module again on the branch that was switched to', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledTimes(1))

        // The modules a project holds are the branch's, so they are read once the project says which branch
        // it stands on — not once before it and again after.
        expect(listModules).toHaveBeenCalledTimes(1)

        workspace.branch = 'release'
        await userEvent.click(screen.getByTestId('branch-switched'))

        // Another branch is another copy of the project: the tables read on the one left behind are none of
        // its, and the module it holds is read afresh.
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledTimes(2))
    })

    it('drops the rows of a table the reader left rather than drawing them under the next one', async () => {
        workspace.opened = true
        vi.mocked(getModuleTables).mockResolvedValue([
            { id: 't-1', name: 'BankRating', kind: 'Rules', tableType: 'SimpleRules' },
            { id: 't-2', name: 'Limit', kind: 'Rules', tableType: 'SimpleRules' },
        ] as never)
        // The first window of the first table, then a window still on its way when the reader moves on.
        let releaseMore!: (read: unknown) => void
        vi.mocked(getRawTable)
            .mockResolvedValueOnce({
                id: 't-1',
                name: 'BankRating',
                source: [[{ cell: 'A1', value: '1' }]],
                totalRows: 3,
            })
            .mockImplementationOnce(() => new Promise(resolve => {
                releaseMore = resolve
            }) as never)
            .mockResolvedValue({ id: 't-2', name: 'Limit', source: [[{ cell: 'A1', value: '2' }]] })
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1'))

        await userEvent.click(screen.getByTestId('module-table-more'))
        searchParams.set('table', 't-2')
        rerender(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1'))

        await act(async () => {
            releaseMore({ id: 't-1', name: 'BankRating', source: [[{ cell: 'A2', value: '1b' }]] })
        })

        // Still the one row of the table on screen: the other table's rows were not added to it.
        expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1')
    })

    it('reads the rows down to a cell a message names below them, and opens the cell once they are there', async () => {
        workspace.opened = true
        // A reader who may write the table, so a message offers to open the cell it names.
        vi.mocked(getProject).mockImplementation(() =>
            Promise.resolve({ ...project('OPENED'), capabilities: { canWrite: true } } as never))
        // The first window holds the first row; the cell the message names is on the third.
        let releaseMore!: (read: unknown) => void
        vi.mocked(getRawTable)
            .mockResolvedValueOnce({
                id: 't-1',
                name: 'BankRating',
                pos: 'A1:A3',
                source: [[{ cell: 'A1', value: '1' }]],
                totalRows: 3,
            })
            .mockImplementationOnce(() => new Promise(resolve => {
                releaseMore = resolve
            }) as never)
        render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1'))

        await userEvent.click(screen.getByTestId('table-problem-cell'))

        // The two rows down to the cell are read, and the cell is not asked for before they are there.
        await waitFor(() => expect(getRawTable).toHaveBeenLastCalledWith('p1', 't-1',
            expect.objectContaining({ startRow: 1, maxRows: 2 })))
        expect(screen.getByTestId('module-table')).toHaveAttribute('data-open-at', '')
        await act(async () => {
            releaseMore({ id: 't-1', name: 'BankRating', source: [[{ cell: 'A2', value: '2' }], [{ cell: 'A3', value: '3' }]] })
        })

        expect(screen.getByTestId('module-table')).toHaveTextContent('rows:3')
        expect(screen.getByTestId('module-table')).toHaveAttribute('data-open-at', 'A3')
    })

    it('asks once for the rows down to a cell a message names when the read fails', async () => {
        workspace.opened = true
        vi.mocked(getProject).mockImplementation(() =>
            Promise.resolve({ ...project('OPENED'), capabilities: { canWrite: true } } as never))
        vi.mocked(getRawTable)
            .mockResolvedValueOnce({
                id: 't-1',
                name: 'BankRating',
                pos: 'A1:A3',
                source: [[{ cell: 'A1', value: '1' }]],
                totalRows: 3,
            })
            .mockRejectedValue(new Error('The server is down.'))
        render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1'))

        await userEvent.click(screen.getByTestId('table-problem-cell'))

        expect(await screen.findByText('browser.module.table_load_failed')).toBeInTheDocument()
        // The failed read is not asked for again: the table read and the one read of the rows below.
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 50))
        })
        expect(getRawTable).toHaveBeenCalledTimes(2)
    })

    it('reads the table a message leads to before the rows down to the cell it names', async () => {
        workspace.opened = true
        vi.mocked(getModuleTables).mockResolvedValue([
            { id: 't-1', name: 'BankRating', kind: 'Rules', tableType: 'SimpleRules' },
            { id: 't-2', name: 'Limit', kind: 'Rules', tableType: 'SimpleRules' },
        ] as never)
        vi.mocked(getRawTable)
            .mockResolvedValueOnce({
                id: 't-1',
                name: 'BankRating',
                pos: 'A1:A3',
                source: [[{ cell: 'A1', value: '1' }]],
                totalRows: 3,
            })
            .mockResolvedValueOnce({
                id: 't-2',
                name: 'Limit',
                pos: 'A1:A3',
                totalRows: 3,
                source: [[{ cell: 'A1', value: '1' }], [{ cell: 'A2', value: '2' }], [{ cell: 'A3', value: '3' }]],
            })
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1'))

        // A message on the third row of another table: the table left behind holds one row read.
        searchParams.set('table', 't-2')
        searchParams.set('errorCell', 'A3')
        rerender(<ModuleWorkspace />)

        // The table the message leads to is drawn, and no rows of the one left were read on.
        await waitFor(() => expect(screen.getByTestId('module-table')).toHaveTextContent('rows:3'))
        expect(getRawTable).toHaveBeenCalledTimes(2)
        expect(getRawTable).not.toHaveBeenCalledWith('p1', expect.anything(), expect.objectContaining({ startRow: 1 }))
    })

    it('asks again how far a table may run once the rest of the project is built', async () => {
        workspace.opened = true
        // Read while only the module was built: a run had to stay inside it.
        workspace.state = 'compiling'
        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-1',
            name: 'BankRating',
            source: [[{ cell: 'A1', value: 'Bank' }]],
            runState: 'can-run-module',
        } as never)
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveTextContent('can-run-module'))

        // The rest of the project is built: the state is asked again, for the run state alone, and the band
        // offers the whole project.
        vi.mocked(getRawTable).mockResolvedValue({ id: 't-1', name: 'BankRating', source: [], runState: 'can-run' } as never)
        workspace.state = 'ok'
        rerender(<ModuleWorkspace />)

        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveTextContent('can-run'))
        expect(getRawTable).toHaveBeenCalledWith('p1', 't-1', { module: 'Bank Rating', maxRows: 1, runState: true })
        // The rows drawn stay as they were: only the run state was asked for, and the messages in a read of their own.
        expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1')
    })

    it('asks again how far a table may run after a refresh builds the module again', async () => {
        workspace.opened = true
        workspace.state = 'ok'
        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-1',
            name: 'BankRating',
            source: [[{ cell: 'A1', value: 'Bank' }]],
            runState: 'can-run',
        } as never)
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'true'))

        // A refresh builds the module again, and the rest of the project after it: the table read once the
        // module is back has to keep a run inside it, and the project is no longer as built as it was - even
        // before the status channel says so.
        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-1',
            name: 'BankRating',
            source: [[{ cell: 'A1', value: 'Bank' }]],
            runState: 'can-run-module',
        } as never)
        await userEvent.click(screen.getByTestId('module-refresh'))
        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveTextContent('can-run-module'))
        expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'false')
        workspace.state = 'compiling'
        rerender(<ModuleWorkspace />)
        expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'false')

        // The build ends: the state is asked again, and the band offers the whole project once more.
        vi.mocked(getRawTable).mockResolvedValue({ id: 't-1', name: 'BankRating', source: [], runState: 'can-run' } as never)
        workspace.state = 'ok'
        rerender(<ModuleWorkspace />)

        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveTextContent('can-run'))
        expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'true')
        // The messages of the table are asked again at the same time, in a read of their own
        expect(getRawTable).toHaveBeenCalledWith('p1', 't-1', { module: 'Bank Rating', maxRows: 1, runState: true })
    })

    it('takes the project as compiled again after a refresh whose compilation never read as running', async () => {
        workspace.opened = true
        workspace.state = 'ok'
        vi.mocked(getRawTable).mockResolvedValue({ id: 't-1', name: 'BankRating', source: [], runState: 'can-run' } as never)
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'true'))

        await userEvent.click(screen.getByTestId('module-refresh'))
        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'false'))

        // On a busy page the status that the compilation started and the one that it ended arrive as one: the state
        // reads as compiled throughout, and only the count of compilations ended moves.
        workspace.compilationsEnded += 1
        rerender(<ModuleWorkspace />)

        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'true'))
    })

    it('asks again about a table read during the build whose answer arrives after the build ended', async () => {
        workspace.opened = true
        workspace.state = 'compiling'
        let releaseTable!: (read: unknown) => void
        vi.mocked(getRawTable)
            .mockImplementationOnce(() => new Promise(resolve => {
                releaseTable = resolve
            }) as never)
            .mockResolvedValue({ id: 't-1', name: 'BankRating', source: [], runState: 'can-run' } as never)
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(getRawTable).toHaveBeenCalledTimes(1))

        // The build ends while the read is still on its way, so what it answers is already out of date.
        workspace.state = 'ok'
        rerender(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'true'))
        await act(async () => {
            releaseTable({
                id: 't-1',
                name: 'BankRating',
                source: [[{ cell: 'A1', value: 'Bank' }]],
                runState: 'can-run-module',
            })
        })

        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveTextContent('can-run'))
        // The table, its messages once the build ended, then its messages and its run state again once the table
        // arrived: it was read during the build
        expect(getRawTable).toHaveBeenCalledTimes(4)
        expect(getRawTable).toHaveBeenLastCalledWith('p1', 't-1', { module: 'Bank Rating', maxRows: 1, runState: true })
        expect(screen.getByTestId('module-table')).toHaveTextContent('rows:1')
    })

    it('keeps the project compiled when another compiled module of it is opened', async () => {
        workspace.opened = true
        workspace.state = 'ok'
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'true'))

        // The other module is compiled already, so no compilation is asked for and no status will arrive: the
        // project is as built as it was, and a run may still reach all of it.
        routeParams.moduleName = 'Car Rating'
        rerender(<ModuleWorkspace />)

        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Car Rating', { includeOther: false }))
        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveAttribute('data-compiled', 'true'))
    })

    it('does not ask again about a table that could run against the whole project from the start', async () => {
        workspace.opened = true
        workspace.state = 'ok'
        vi.mocked(getRawTable).mockResolvedValue({
            id: 't-1',
            name: 'BankRating',
            source: [[{ cell: 'A1', value: 'Bank' }]],
            runState: 'can-run',
        } as never)
        render(<ModuleWorkspace />)

        await waitFor(() => expect(screen.getByTestId('table-toolbar')).toHaveTextContent('can-run'))
        expect(getRawTable).toHaveBeenCalledTimes(1)
    })

    it('reads no table of a project nobody opened, and draws the one the link names once it is opened', async () => {
        render(<ModuleWorkspace />)

        await waitFor(() => expect(screen.getByTestId('module-project-closed')).toBeInTheDocument())
        // The workspace holds no copy of a closed project, so there is nothing to read and nothing to report.
        expect(getRawTable).not.toHaveBeenCalled()

        await userEvent.click(screen.getByRole('button', { name: 'browser.open' }))

        expect(setProjectStatus).toHaveBeenCalledWith('p1', 'OPENED', { openDependencies: false })
        // The table the address names is drawn as soon as the module answers with it — without a page refresh.
        await waitFor(() => expect(screen.getByTestId('module-table')).toBeInTheDocument())
        expect(getRawTable).toHaveBeenCalledWith('p1', 't-1', expect.objectContaining({ module: 'Bank Rating' }))
        expect(screen.queryByTestId('module-workspace-error')).toBeNull()
    })

    it('says a link leads to no project when the project is not there, instead of failing to load the module', async () => {
        routeParams.projectId = 'nonexistent'
        vi.mocked(getProject).mockRejectedValue(new NotFoundError())
        render(<ModuleWorkspace />)

        await waitFor(() => expect(screen.getByTestId('project-workspace-missing')).toBeInTheDocument())
        expect(screen.queryByTestId('module-workspace-error')).toBeNull()
    })

    it('names the project, then its branch, then the module in the trail, as a project holds them', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('crumb-project')).toBeInTheDocument())

        const follows = (first: HTMLElement, second: HTMLElement) =>
            Boolean(first.compareDocumentPosition(second) & Node.DOCUMENT_POSITION_FOLLOWING)
        const branch = screen.getByTestId('branch-switched')
        expect(follows(screen.getByTestId('crumb-project'), branch)).toBe(true)
        expect(follows(branch, screen.getByTestId('module-switcher-trigger'))).toBe(true)
    })

    it('leads from the trail to the projects, naming no repository', async () => {
        workspace.opened = true
        render(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('crumb-project')).toBeInTheDocument())

        expect(screen.getByRole('link', { name: 'home.title' })).toHaveAttribute('href', '/projects')
        expect(screen.queryByRole('link', { name: 'Design' })).toBeNull()
        expect(screen.getByTestId('module-header')).not.toHaveTextContent('Design')
    })

    it('shows nothing of the project it left while the next project is read, nor reads the module for it', async () => {
        workspace.opened = true
        const { rerender } = render(<ModuleWorkspace />)
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p1', 'Bank Rating', { includeOther: false }))
        expect(screen.getByTestId('crumb-project')).toHaveTextContent('Example 1 - Bank Rating')

        // The reader moves on to a module of another project; its read is still on its way.
        const { promise: nextRead, resolve: answerNext } = Promise.withResolvers<never>()
        vi.mocked(getProject).mockReturnValueOnce(nextRead)
        routeParams.projectId = 'p2'
        rerender(<ModuleWorkspace />)

        expect(screen.getByTestId('module-workspace-loading')).toBeInTheDocument()
        expect(screen.queryByTestId('crumb-project')).toBeNull()
        expect(listModules).not.toHaveBeenCalledWith('p2')
        expect(getModuleTables).not.toHaveBeenCalledWith('p2', expect.anything(), expect.anything())

        await act(async () => answerNext({ ...project('OPENED'), id: 'p2', name: 'Car Rating' } as never))
        expect(screen.getByTestId('crumb-project')).toHaveTextContent('Car Rating')
        await waitFor(() => expect(getModuleTables).toHaveBeenCalledWith('p2', 'Bank Rating', { includeOther: false }))
    })

    it('keeps the project of the address on screen when a read for the address it left answers late', async () => {
        const { promise: firstRead, resolve: answerFirst } = Promise.withResolvers<never>()
        vi.mocked(getProject)
            .mockReturnValueOnce(firstRead)
            .mockResolvedValueOnce({ ...project('OPENED'), id: 'p2', name: 'Car Rating' } as never)
        const { rerender } = render(<ModuleWorkspace />)

        // The reader moves on to a module of another project before the first project answers.
        routeParams.projectId = 'p2'
        rerender(<ModuleWorkspace />)
        await waitFor(() => expect(screen.getByTestId('crumb-project')).toHaveTextContent('Car Rating'))

        await act(async () => answerFirst(project('OPENED') as never))
        expect(screen.getByTestId('crumb-project')).toHaveTextContent('Car Rating')
    })
})
