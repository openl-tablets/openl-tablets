import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ProjectsHome } from './ProjectsHome'
import { HeaderActionsSlot } from '../components/HeaderActions'
import { getDesignRepositories, getProject, getProjectBranches, getProjects, getTagTypes, setProjectStatus, switchProjectBranch } from '../services/repositories'
import { errorHandler } from '../utils/errorHandling'
import type { Project, ProjectsPage } from '../types/projects'
import type { ProjectRail } from './projects/projectRail'
import { ProjectStatus } from '../constants/project'
import { getProjectIndex, invalidateProjectIndex } from '../services/projectIndex'
import { notification } from 'antd'
import { openDeleteBranchDialog, openMergeDialog } from './projects/branchDialogs'
import { openCompareWindow } from './projects/compare'
import { loadProjectFilters, saveProjectFilters } from './projects/filterStorage'
import { hasSearchScope, searchFor, searchScope } from '../testing/search'
import { getMavenProjects } from '../services/mavenDependencies'
import { forgetWorkspaceReads, readDesignRepositories } from '../services/keptReads'
import { WORKSPACE_CHANGED_EVENT } from '../services/apiCall'

const { address, copyModalMock, navigateMock, treeMock, liveHandlers, shown } = vi.hoisted(() => ({
    copyModalMock: vi.fn(),
    // The project the address names, if any, and what the screen hands the page of the project it shows.
    shown: {
        projectId: undefined as string | undefined,
        // The coordinates of a project of the Maven repository the address names, if any.
        maven: undefined as { groupId: string, artifactId: string, version: string } | undefined,
        rail: null as ProjectRail | null,
    },
    // Whether the address changes a render after it is set, as the router changes it, rather than with it; and how
    // the reader came to it: the first page is loaded, a link is followed, the screen replaces its own parameters.
    address: { deferred: false, navigationType: 'POP' },
    navigateMock: vi.fn(),
    treeMock: vi.fn(),
    // The pings, the focus revalidation and the status stream captured from the screen, to fire by hand.
    liveHandlers: {
        workspaceChange: undefined as (() => void) | undefined,
        focus: undefined as (() => void) | undefined,
        statusUpdate: undefined as ((update: unknown) => void) | undefined,
        // Whether the screen is currently telling the hook to hold the pings back.
        holdWhile: false,
    },
}))

vi.mock('../hooks', async () => ({
    ...(await vi.importActual<typeof import('../hooks/useLoadGeneration')>('../hooks/useLoadGeneration')),
    useWorkspaceChanges: (onChange: () => void, options?: { holdWhile?: boolean }) => {
        liveHandlers.workspaceChange = onChange
        liveHandlers.holdWhile = options?.holdWhile ?? false
    },
    useWindowFocus: (onFocus: () => void) => {
        liveHandlers.focus = onFocus
    },
}))

vi.mock('../services/projectStatus', async importOriginal => ({
    ...(await importOriginal<typeof import('../services/projectStatus')>()),
    subscribeWorkspaceProjectStatuses: (onUpdate: (update: unknown) => void) => {
        liveHandlers.statusUpdate = onUpdate
        return { unsubscribe: vi.fn() }
    },
}))

vi.mock('react-router', async () => {
    const { useState } = await import('react')
    return {
        Outlet: ({ context }: { context: ProjectRail }) => {
            shown.rail = context
            return <div data-testid="project-outlet" />
        },
        NavigationType: { Pop: 'POP', Push: 'PUSH', Replace: 'REPLACE' },
        useMatch: (pattern: string) => {
            if (pattern.startsWith('/maven/')) {
                return shown.maven ? { params: shown.maven } : null
            }
            return shown.projectId ? { params: { projectId: shown.projectId } } : null
        },
        useNavigate: () => navigateMock,
        useNavigationType: () => address.navigationType,
        // URL params modeled as plain state: functional updates work, and a replace is told apart from a link.
        useSearchParams: () => {
            const [params, setParams] = useState(new URLSearchParams())
            const set = (
                next: URLSearchParams | ((prev: URLSearchParams) => URLSearchParams),
                options?: { replace?: boolean }
            ) => {
                address.navigationType = options?.replace ? 'REPLACE' : 'PUSH'
                const apply = () => setParams(prev => (typeof next === 'function' ? next(prev) : next))
                if (address.deferred) {
                    setTimeout(apply, 0)
                } else {
                    apply()
                }
            }
            return [params, set] as const
        },
    }
})

// The code of the screens of a project is loaded ahead in the application; here it is not.
vi.mock('../routes/projectScreens', () => ({ preloadProjectScreensWhenIdle: vi.fn() }))
vi.mock('../services/mavenDependencies', async importOriginal => ({
    ...(await importOriginal<typeof import('../services/mavenDependencies')>()),
    getMavenProjects: vi.fn(async () => []),
}))

vi.mock('./projects/filterStorage', () => ({
    // The screen under test starts from a clean slate; restoring is covered by the storage's own tests.
    loadProjectFilters: vi.fn(() => new URLSearchParams()),
    saveProjectFilters: vi.fn(),
}))

vi.mock('../services/repositories', () => ({
    getDesignRepositories: vi.fn(),
    getProjects: vi.fn(),
    getProject: vi.fn(),
    getProjectBranches: vi.fn(),
    getTagTypes: vi.fn(() => Promise.resolve([])),
    switchProjectBranch: vi.fn(),
    isProjectModifiedConflict: vi.fn(() => false),
    downloadProject: vi.fn(),
    setProjectStatus: vi.fn(),
}))

vi.mock('./projects/NewProjectModal', () => ({
    NewProjectModal: ({ open, repositories, onCreated }: {
        open: boolean
        repositories?: { id: string }[]
        onCreated?: (id: string) => void
    }) => (open ? (
        <div data-testid="new-project-modal">
            {repositories?.map(repo => repo.id).join(',')}
            <button
                aria-label="created"
                data-testid="new-project-fire-created"
                onClick={() => onCreated?.('created-id')}
                type="button"
            />
        </div>
    ) : null),
}))

vi.mock('./projects/CopyProjectModal', () => ({
    CopyProjectModal: (props: { open: boolean, repositories?: { id: string }[] }) => {
        copyModalMock(props)
        return props.open
            ? <div data-testid="copy-project-modal">{props.repositories?.map(repo => repo.id).join(',')}</div>
            : null
    },
}))

vi.mock('./projects/ExportProjectModal', () => ({
    ExportProjectModal: ({ open }: { open: boolean }) => (open ? <div data-testid="export-modal" /> : null),
}))

vi.mock('./projects/OpenRevisionModal', () => ({
    OpenRevisionModal: ({ open }: { open: boolean }) => (open ? <div data-testid="open-revision-modal" /> : null),
}))

vi.mock('./projects/SaveProjectModal', () => ({
    SaveProjectModal: ({ open, onSaved }: { open: boolean, onSaved?: () => void }) => (open ? (
        <div data-testid="save-project-modal">
            <button data-testid="save-modal-saved" onClick={() => onSaved?.()} type="button" />
        </div>
    ) : null),
}))

vi.mock('./projects/branchDialogs', () => ({
    openDeleteBranchDialog: vi.fn().mockResolvedValue(undefined),
    openMergeDialog: vi.fn().mockResolvedValue(undefined),
}))

vi.mock('./projects/compare', () => ({ openCompareWindow: vi.fn() }))

// The tree has its own tests; here it only shows what the screen hands it.
vi.mock('./projects/ProjectsTree', () => ({
    ProjectsTree: (props: Record<string, unknown>) => {
        treeMock(props)
        return <div data-testid="tree-stub" />
    },
}))

// The compile dot fetches project status; stub it out so the list test stays offline.
vi.mock('./projects/CompileIndicator', () => ({
    RowCompileDot: () => null,
    CompileDot: () => null,
}))

vi.mock('react-i18next', () => ({
    useTranslation: () => ({ i18n: { language: 'en', resolvedLanguage: 'en' }, t: (key: string) => key }),
}))

vi.mock('antd-style', () => ({
    createStyles: () => () => ({
        styles: new Proxy({}, { get: () => '' }),
        cx: (...args: unknown[]) => args.filter(Boolean).join(' '),
    }),
    useTheme: () => new Proxy({}, { get: () => '#000' }),
}))

interface Option { value: string, label?: unknown }
interface MenuItem { key: string, label?: unknown, type?: string }

vi.mock('antd', async () => {
    const { forwardRef } = await import('react')
    const drop = <T extends Record<string, unknown>>(props: T) => props

    const Button = ({ children, onClick, icon, ...rest }: Record<string, unknown>) => {
        const { danger, loading, type, size, shape, ghost, block, ...dom } = rest
        drop({ danger, loading, type, size, shape, ghost, block })
        return <button onClick={onClick as never} {...dom}>{icon as never}{children as never}</button>
    }

    const Input = Object.assign(
        forwardRef<HTMLInputElement, Record<string, unknown>>(({ value, onChange, placeholder, allowClear, className, prefix, suffix, ...rest }, ref) => {
            drop({ allowClear, className, prefix, suffix })
            return <input ref={ref} onChange={onChange as never} placeholder={placeholder as never} value={(value as string) ?? ''} {...rest} />
        }),
        {
            TextArea: ({ onChange, ...rest }: Record<string, unknown>) => <textarea onChange={onChange as never} {...rest} />,
            Search: ({ onChange, ...rest }: Record<string, unknown>) => <input onChange={onChange as never} {...rest} />,
        }
    )

    const Select = ({ options, onChange, value, placeholder, allowClear, className, prefix, ...rest }: Record<string, unknown>) => {
        drop({ allowClear, className, prefix })
        return (
            <select
                onChange={event => (onChange as (v: string | undefined) => void)?.(event.target.value || undefined)}
                value={(value as string) ?? ''}
                {...rest}
            >
                <option value="">{placeholder as never}</option>
                {(options as Option[])?.map(option => (
                    <option key={option.value} value={option.value}>{option.label as never}</option>
                ))}
            </select>
        )
    }

    const Segmented = ({ options, onChange, value, block, size, className, ...rest }: Record<string, unknown>) => {
        drop({ value, block, size, className })
        return (
            <div {...rest}>
                {(options as Option[])?.map(option => (
                    <button key={option.value} onClick={() => (onChange as (v: string) => void)?.(option.value)} type="button">
                        {String(option.value)}
                    </button>
                ))}
            </div>
        )
    }

    const Dropdown = ({ children, menu, onOpenChange }: {
        children?: unknown
        menu?: { items?: MenuItem[], onClick?: (info: { key: string }) => void }
        onOpenChange?: (open: boolean) => void
    }) => (
        <div>
            {/* Opening is what makes a dropdown fetch what it offers, so a click on the trigger says so. */}
            <span onClick={() => onOpenChange?.(true)} role="presentation">{children as never}</span>
            {menu?.items?.filter(item => item.type !== 'divider').map(item => (
                <button
                    key={item.key}
                    onClick={() => menu.onClick?.({ key: item.key, domEvent: { stopPropagation: vi.fn() } } as never)}
                    type="button"
                >
                    {item.label as never}
                </button>
            ))}
        </div>
    )

    const Checkbox = ({ children, checked, indeterminate, onChange, ...rest }: Record<string, unknown>) => (
        <label {...rest}>
            <input
                // A check box shows a dash by a property of its own, which no attribute sets.
                ref={input => {
                    if (input) {
                        input.indeterminate = indeterminate === true
                    }
                }}
                checked={checked as boolean}
                onChange={event => (onChange as (e: { target: { checked: boolean } }) => void)?.({ target: { checked: event.target.checked } })}
                type="checkbox"
            />
            {children as never}
        </label>
    )

    const Empty = ({ description, image, children, ...rest }: Record<string, unknown>) => {
        drop({ image })
        return <div {...rest}>{description as never}{children as never}</div>
    }
    Empty.PRESENTED_IMAGE_SIMPLE = 'simple'

    const Tag = ({ children, icon, ...rest }: Record<string, unknown>) =>
        <span data-testid={rest['data-testid'] as string}>{icon as never}{children as never}</span>
    const Tooltip = ({ children }: { children?: unknown }) => <>{children as never}</>
    const Skeleton = () => <div>skeleton</div>
    const Spin = () => <div>spin</div>
    const Alert = ({ action, title, description, showIcon, type, closable, ...rest }: Record<string, unknown>) => {
        drop({ showIcon, type })
        const onClose = (closable as { onClose?: () => void } | undefined)?.onClose
        return (
            <div {...rest}>
                {title as never}{description as never}{action as never}
                {closable ? <button aria-label="close" onClick={onClose} type="button" /> : null}
            </div>
        )
    }

    const Typography = ({ children }: { children?: unknown }) => <span>{children as never}</span>
    Typography.Text = ({ children, ...rest }: Record<string, unknown>) => {
        const { ellipsis, className, ...dom } = rest
        drop({ ellipsis, className })
        return <span {...dom}>{children as never}</span>
    }
    Typography.Title = ({ children }: { children?: unknown }) => <h3>{children as never}</h3>

    const Modal = Object.assign(({ open, children, title, onOk, onCancel, okText, okButtonProps, cancelButtonProps }: Record<string, unknown>) => (open
        ? (
            <div role="dialog">
                {title as never}
                {children as never}
                <button
                    data-testid={(okButtonProps as { 'data-testid'?: string } | undefined)?.['data-testid']}
                    onClick={onOk as never}
                    type="button"
                >
                    {(okText as string | undefined) ?? 'ok'}
                </button>
                <button
                    data-testid={(cancelButtonProps as { 'data-testid'?: string } | undefined)?.['data-testid']}
                    onClick={onCancel as never}
                    type="button"
                >
                    cancel
                </button>
            </div>
        )
        : null), { confirm: vi.fn() })
    const notification = { error: vi.fn(), info: vi.fn(), success: vi.fn() }
    const { PaginationStub: Pagination } = await import('testing/paginationStub')

    const { withStaticApp } = await import('testing/staticAntdApp')

    // The theme a part lays over the controls inside it is nothing to a test that draws no styles.
    const ConfigProvider = ({ children }: { children?: unknown }) => children as never

    return withStaticApp({
        Button,
        Input,
        Select,
        Segmented,
        Dropdown,
        Checkbox,
        ConfigProvider,
        Empty,
        Tag,
        Tooltip,
        Skeleton,
        Spin,
        Alert,
        Typography,
        Modal,
        notification,
        Pagination
    })
})

const repositories = [
    { id: 'design', name: 'Design', aclId: 'a', capabilities: { canCreateProject: true } },
    { id: 'ro', name: 'ReadOnly', aclId: 'b', capabilities: {} },
]

const projects = [
    {
        id: 'p1',
        name: 'Alpha',
        repository: 'design',
        repositoryInfo: { name: 'Design', type: 'repo-git', features: { branches: true, searchable: true, mappedFolders: false } },
        status: ProjectStatus.Closed,
        branch: 'main',
        inDefaultBranch: true,
        modifiedBy: 'jane',
        modifiedAt: '2026-01-01T00:00:00Z',
        comment: '',
        revision: '1',
        path: 'rules/Alpha',
        tags: { Category: 'Payroll' },
    },
    {
        id: 'p2',
        name: 'Beta',
        repository: 'ro',
        repositoryInfo: { name: 'ReadOnly', type: 'repo-jdbc', features: { branches: false, searchable: false, mappedFolders: false } },
        status: ProjectStatus.Closed,
        branch: 'main',
        modifiedBy: 'john',
        modifiedAt: '2026-06-01T00:00:00Z',
        comment: '',
        path: 'rules/Beta',
        revision: '2',
    },
] satisfies Project[]

const rowOrder = () => screen.getAllByTestId(/^project-row-/).map(el => el.getAttribute('data-testid'))

async function renderHome() {
    // The top bar is drawn by the layout; its slot is enough for the actions the screen puts there.
    const view = render(<><HeaderActionsSlot /><ProjectsHome /></>)
    // The screen restores the saved filters before it asks for anything, so wait for the answer itself
    // rather than for a fixed delay — on a busy machine the fetch lands after it.
    await waitFor(() => expect(screen.queryByText('skeleton')).toBeNull())
    return view
}

async function flushSearch() {
    await act(async () => {
        await new Promise(resolve => setTimeout(resolve, 350))
    })
}

/** A page as the server answers it: each repository told once, apart from the projects stored in it. */
function projectsPage(content: Project[], total = content.length): ProjectsPage {
    return {
        content: content.map(({ repositoryInfo: _repositoryInfo, ...project }) => project),
        numberOfElements: content.length,
        pageNumber: 0,
        pageSize: 20,
        total,
        repositories: Object.fromEntries(content.flatMap(({ repository, repositoryInfo }) =>
            (repositoryInfo ? [[repository, repositoryInfo]] : []))),
    }
}

/**
 * The screen reads the whole workspace once and filters, sorts and pages it in the browser, so the
 * server answers one request with everything.
 */
function mockProjectSearch(source: Project[] = projects) {
    vi.mocked(getProjects).mockImplementation(async () =>
        projectsPage([...source].sort((left, right) => left.name.localeCompare(right.name))))
}

describe('ProjectsHome', () => {
    beforeEach(() => {
        // What one test read must not answer the next one.
        forgetWorkspaceReads()
        vi.clearAllMocks()
        shown.projectId = undefined
        shown.maven = undefined
        vi.mocked(getMavenProjects).mockResolvedValue([])
        address.navigationType = 'POP'
        // The snapshot of the workspace is shared by the screens, so each test starts without one.
        invalidateProjectIndex()
        vi.mocked(getDesignRepositories).mockResolvedValue(repositories)
        mockProjectSearch()
    })

    it('lists every project as one flat row with its repository as a facet', async () => {
        await renderHome()

        expect(screen.getByTestId('project-row-p1')).toBeTruthy()
        expect(screen.getByTestId('project-row-p2')).toBeTruthy()
        // Repositories are a filter facet, shown in the rail rather than as a list-row column.
        expect(screen.getAllByText('Design').length).toBeGreaterThanOrEqual(1)
        expect(screen.getAllByText('ReadOnly').length).toBeGreaterThanOrEqual(1)
        // The tag value shows up as a tag facet in the rail, not in the row.
        expect(screen.getByTestId('filter-tag-Category:Payroll')).toBeTruthy()
        expect(within(screen.getByTestId('project-row-p1')).queryByText('Payroll')).toBeNull()
        expect(screen.queryByText('Design/rules/Alpha')).toBeNull()
    })

    it('keeps the compile health strip live from the one workspace status stream', async () => {
        await renderHome()
        expect(screen.getByTestId('projects-compile-summary').textContent).not.toContain('browser.compile.errors')

        // A compile finished with errors somewhere in the workspace — no per-row subscription involved.
        await act(async () => {
            liveHandlers.statusUpdate?.({ projectId: 'p1', compileState: 'errors' })
        })

        expect(screen.getByTestId('projects-compile-summary').textContent).toContain('browser.compile.errors')
    })

    it('sums the list up in the bar under it, with no page title above', async () => {
        await renderHome()

        const footer = screen.getByTestId('projects-footer')
        expect(within(footer).getByTestId('projects-count')).toHaveTextContent('home.summary_total')
        expect(within(footer).getByTestId('projects-compile-summary')).toBeTruthy()
        // Two projects fit one page, so the bar carries the summary alone.
        expect(within(footer).queryByTestId('projects-pagination')).toBeNull()
        expect(screen.queryByRole('heading', { level: 1 })).toBeNull()
    })

    it('pages a long list from the bar that sums it up', async () => {
        const many: Project[] = Array.from({ length: 30 }, (_, index) => ({
            ...projects[0]!,
            id: `p${index}`,
            name: `Project ${String(index).padStart(2, '0')}`,
        }))
        vi.mocked(getProjects).mockResolvedValue(projectsPage(many))
        await renderHome()

        const footer = screen.getByTestId('projects-footer')
        expect(within(footer).getByTestId('projects-count')).toHaveTextContent('home.summary_total')
        expect(within(footer).getByTestId('projects-pagination')).toHaveTextContent('1/2')
    })

    it('re-reads the list when the backend pings that the workspace changed', async () => {
        await renderHome()
        expect(getProjects).toHaveBeenCalledTimes(1)
        // The workspace moved on elsewhere — another session created a project.
        mockProjectSearch([...projects, {
            ...projects[1]!,
            id: 'p3',
            name: 'Gamma',
            repository: 'design',
        }] as Project[])

        await act(async () => {
            liveHandlers.workspaceChange?.()
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        // The fresh answer swaps in behind the scenes, without a skeleton — and the user is told.
        expect(await screen.findByTestId('project-row-p3')).toBeTruthy()
        expect(getProjects).toHaveBeenCalledTimes(2)
        expect(notification.info).toHaveBeenCalledWith({ title: 'home.live_synced' })
    })

    it('stays quiet when a ping merely echoes what the list already shows', async () => {
        await renderHome()

        // The ping echoes the user's own action: the re-read returns the same list.
        await act(async () => {
            liveHandlers.workspaceChange?.()
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        expect(getProjects).toHaveBeenCalledTimes(2)
        expect(notification.info).not.toHaveBeenCalled()
    })

    it('reads the projects of the Maven repository again only when the projects read are others', async () => {
        await renderHome()
        await waitFor(() => expect(getMavenProjects).toHaveBeenCalledTimes(1))

        // The same projects again: opening none of them could have named new dependencies.
        await act(async () => {
            liveHandlers.workspaceChange?.()
            await new Promise(resolve => setTimeout(resolve, 0))
        })
        expect(getMavenProjects).toHaveBeenCalledTimes(1)

        mockProjectSearch([...projects, { ...projects[1]!, id: 'p3', name: 'Gamma' }] as Project[])
        await act(async () => {
            liveHandlers.workspaceChange?.()
            await new Promise(resolve => setTimeout(resolve, 0))
        })
        await waitFor(() => expect(getMavenProjects).toHaveBeenCalledTimes(2))
    })

    it('reads the tag types again with the projects, so an order changed meanwhile reaches the list', async () => {
        await renderHome()
        expect(getTagTypes).toHaveBeenCalledTimes(1)

        await act(async () => {
            liveHandlers.workspaceChange?.()
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        expect(getTagTypes).toHaveBeenCalledTimes(2)
    })

    it('shows the tag types as they are after a change that overtook a read of them', async () => {
        let answerFirst: (types: never) => void = () => undefined
        vi.mocked(getTagTypes)
            .mockImplementationOnce(() => new Promise(resolve => { answerFirst = resolve }))
            .mockResolvedValueOnce([{ name: 'Zone' }, { name: 'Category' }] as never)
        vi.mocked(getProjects).mockResolvedValue(projectsPage([{ ...projects[0]!, tags: { Category: 'Payroll', Zone: 'North' } }]))
        await renderHome()
        // The layout drops the reads on the ping, and the screen reads again: both wait for the read on its way.
        await act(async () => {
            forgetWorkspaceReads()
            liveHandlers.workspaceChange?.()
            await new Promise(resolve => setTimeout(resolve, 0))
        })
        const order = () => screen.getAllByTestId(/^filter-group-tag:/).map(group => group.getAttribute('data-testid'))

        // The read that the change overtook reads once more, and its answer puts Zone first.
        await act(async () => {
            answerFirst([] as never)
            await new Promise(resolve => setTimeout(resolve, 0))
        })
        expect(order()).toEqual(['filter-group-tag:Zone', 'filter-group-tag:Category'])
        expect(getTagTypes).toHaveBeenCalledTimes(2)
    })

    it('records a failed read of the tag types and keeps the names read before', async () => {
        const logged = vi.spyOn(errorHandler, 'logError').mockImplementation(() => undefined)
        vi.mocked(getTagTypes).mockRejectedValueOnce(new Error('down'))

        await renderHome()

        expect(logged).toHaveBeenCalledWith(
            expect.objectContaining({ message: 'down' }),
            expect.objectContaining({ message: expect.stringContaining('tag types') })
        )
        logged.mockRestore()
    })

    it('paints a snapshot left by an earlier visit without reading it again, until a change drops it', async () => {
        // An earlier visit left a snapshot holding only Alpha, and nothing changed since as far as this tab knows.
        mockProjectSearch(projects.slice(0, 1))
        await getProjectIndex()
        await readDesignRepositories()
        vi.mocked(getProjects).mockClear()
        vi.mocked(getDesignRepositories).mockClear()
        mockProjectSearch()

        const { unmount } = render(<><HeaderActionsSlot /><ProjectsHome /></>)

        // The list is on screen in the first frame, with no skeleton before it.
        expect(screen.queryByTestId('projects-home-loading')).toBeNull()
        expect(rowOrder()).toEqual(['project-row-p1'])
        await act(async () => {})
        // Coming back costs no read of the projects, nor of the repositories.
        expect(getProjects).not.toHaveBeenCalled()
        expect(getDesignRepositories).not.toHaveBeenCalled()
        unmount()

        // A change, here or told by the server, drops what was kept: the next visit reads the workspace as it is.
        window.dispatchEvent(new Event(WORKSPACE_CHANGED_EVENT))
        await renderHome()

        await waitFor(() => expect(screen.getByTestId('project-row-p2')).toBeTruthy())
        expect(getProjects).toHaveBeenCalledTimes(1)
        expect(getDesignRepositories).toHaveBeenCalledTimes(1)
    })

    it('reads a snapshot left by an earlier visit again behind it while it shows a compilation under way', async () => {
        // The snapshot was read while Alpha compiled: the end of that compilation pings nobody.
        vi.mocked(getProjects).mockResolvedValueOnce(
            projectsPage([{ ...projects[0]!, compileStatus: { compileState: 'compiling' } }], 1))
        await getProjectIndex()
        await readDesignRepositories()
        vi.mocked(getProjects).mockClear()

        render(<><HeaderActionsSlot /><ProjectsHome /></>)

        // The list is on screen at once, and read again behind it.
        expect(screen.queryByTestId('projects-home-loading')).toBeNull()
        expect(rowOrder()).toEqual(['project-row-p1'])
        await waitFor(() => expect(screen.getByTestId('project-row-p2')).toBeTruthy())
        expect(getProjects).toHaveBeenCalledTimes(1)
    })

    it('keeps initial load failures local to the Projects page', async () => {
        await renderHome()

        expect(getDesignRepositories).toHaveBeenCalledWith({ throwError: true, suppressErrorPages: true })
        expect(getProjects).toHaveBeenCalledWith(expect.any(Object), { throwError: true, suppressErrorPages: true })
    })

    it('sorts alphabetically by default, by the Modified at header on demand, newest first', async () => {
        await renderHome()

        expect(rowOrder()).toEqual(['project-row-p1', 'project-row-p2'])

        await userEvent.click(screen.getByTestId('projects-sort-updated'))

        await screen.findByTestId('project-row-p2')
        expect(rowOrder()).toEqual(['project-row-p2', 'project-row-p1'])

        // A second click on the same header flips the direction.
        await userEvent.click(screen.getByTestId('projects-sort-updated'))
        expect(rowOrder()).toEqual(['project-row-p1', 'project-row-p2'])
    })

    it('sorts by a second header within the order the first one gave', async () => {
        // Gamma and Alpha share an author, Alpha changed last.
        mockProjectSearch([...projects, { ...projects[0]!, id: 'p3', name: 'Gamma', modifiedAt: '2025-01-01T00:00:00Z' }])
        await renderHome()
        expect(rowOrder()).toEqual(['project-row-p1', 'project-row-p2', 'project-row-p3'])

        await userEvent.click(screen.getByTestId('projects-sort-updated'))
        await userEvent.click(screen.getByTestId('projects-sort-author'))

        // jane's projects stay newest first, ahead of john's.
        expect(rowOrder()).toEqual(['project-row-p1', 'project-row-p3', 'project-row-p2'])
        expect(screen.getByTestId('projects-sort-author')).toHaveAttribute('aria-sort', 'ascending')

        // Sorted oldest first instead, the projects of jane change places.
        await userEvent.click(screen.getByTestId('projects-sort-updated'))
        await userEvent.click(screen.getByTestId('projects-sort-updated'))
        await userEvent.click(screen.getByTestId('projects-sort-author'))
        expect(rowOrder()).toEqual(['project-row-p3', 'project-row-p1', 'project-row-p2'])
    })

    it('lists the projects a column ranks alike by name again once the list is read anew', async () => {
        await renderHome()
        await userEvent.click(screen.getByTestId('projects-sort-author'))
        // The workspace moved on elsewhere, and the server sends the projects of jane out of the order of their names.
        vi.mocked(getProjects).mockImplementation(async () => projectsPage([
            { ...projects[0]!, id: 'p3', name: 'Gamma' },
            projects[0]!,
            projects[1]!,
        ], 3))

        await act(async () => {
            liveHandlers.workspaceChange?.()
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        await waitFor(() => expect(rowOrder()).toEqual(['project-row-p1', 'project-row-p3', 'project-row-p2']))
    })

    it('puts New Project in the top bar', async () => {
        await renderHome()

        expect(within(screen.getByTestId('header-actions')).getByTestId('projects-new')).toBeTruthy()
    })

    it('navigates to the project workspace when a row is clicked', async () => {
        await renderHome()

        await userEvent.click(screen.getByTestId('project-row-p1'))

        expect(navigateMock).toHaveBeenCalledWith('/projects/p1')
    })

    it('filters rows by the search text', async () => {
        await renderHome()

        searchFor('alp')
        await flushSearch()

        expect(screen.getByTestId('project-row-p1')).toBeTruthy()
        expect(screen.queryByTestId('project-row-p2')).toBeNull()
    })

    it('hands the search of the list to the header', async () => {
        await renderHome()

        expect(searchScope('projects')).toMatchObject({
            label: 'common:search.scopes.projects',
            placeholder: 'home.search_placeholder',
            value: '',
        })
    })

    it('filters rows by repository from the rail', async () => {
        await renderHome()

        await userEvent.click(screen.getByTestId('filter-repo-ro'))
        await screen.findByTestId('project-row-p2')

        expect(screen.queryByTestId('project-row-p1')).toBeNull()
        expect(screen.getByTestId('project-row-p2')).toBeTruthy()
    })

    it('picks and drops every repository at once from the head of the group', async () => {
        await renderHome()
        // The check box of a value, inside the row the test id names.
        const box = (testId: string) => within(screen.getByTestId(testId)).getByRole('checkbox')
        await userEvent.click(screen.getByTestId('filter-repo-ro'))
        await waitFor(() => expect(screen.queryByTestId('project-row-p1')).toBeNull())
        expect(box('filter-all-repository')).toBePartiallyChecked()

        await userEvent.click(screen.getByTestId('filter-all-repository'))
        await screen.findByTestId('project-row-p1')

        expect(box('filter-repo-design')).toBeChecked()
        expect(box('filter-repo-ro')).toBeChecked()
        expect(rowOrder()).toEqual(['project-row-p1', 'project-row-p2'])
        expect(screen.getByTestId('projects-filter-clear')).toBeTruthy()

        await userEvent.click(screen.getByTestId('filter-all-repository'))

        await waitFor(() => expect(screen.queryByTestId('projects-filter-clear')).toBeNull())
        expect(box('filter-repo-design')).not.toBeChecked()
        expect(box('filter-repo-ro')).not.toBeChecked()
    })

    it('offers only the statuses some project is actually in', async () => {
        // Both fixture projects are CLOSED: the other states are noise and are not offered.
        await renderHome()

        expect(screen.getByTestId('filter-status-CLOSED')).toBeTruthy()
        expect(screen.queryByTestId('filter-status-OPENED')).toBeNull()
        expect(screen.queryByTestId('filter-status-LOCAL')).toBeNull()
        expect(screen.queryByTestId('filter-status-EDITING')).toBeNull()
    })

    it('keeps a ticked status visible even when the search leaves it with no matches', async () => {
        await renderHome()

        await userEvent.click(screen.getByTestId('filter-status-CLOSED'))
        searchFor('nothing-matches-this')
        await flushSearch()

        // Zero matches everywhere, but the ticked state must stay so it can be unticked.
        expect(screen.getByTestId('filter-status-CLOSED')).toBeTruthy()
    })

    it('filters rows by status from the rail', async () => {
        const mixed: Project[] = [{ ...projects[0]! }, { ...projects[1]!, status: ProjectStatus.Opened }]
        mockProjectSearch(mixed)
        await renderHome()

        await userEvent.click(screen.getByTestId('filter-status-OPENED'))
        await screen.findByTestId('project-row-p2')

        expect(screen.queryByTestId('project-row-p1')).toBeNull()
        expect(screen.getByTestId('project-row-p2')).toBeTruthy()
    })

    it('reads the workspace once and filters it without asking the server again', async () => {
        await renderHome()

        expect(getProjects).toHaveBeenCalledTimes(1)
        // The counts of the rail are counted in the browser, not asked for.
        expect(screen.getByTestId('filter-tag-Category:Payroll')).toBeTruthy()

        await userEvent.click(screen.getByTestId('filter-repo-ro'))
        await waitFor(() => expect(screen.queryByTestId('project-row-p1')).toBeNull())

        searchFor('p')
        await flushSearch()

        // Filtering and searching are answered from the snapshot: no second read.
        expect(getProjects).toHaveBeenCalledTimes(1)
        // The counts still stand for the search scope, with the picked facets ignored.
        expect(screen.getByTestId('filter-tag-Category:Payroll')).toBeTruthy()
    })

    it('gives every tag type a group of its own, which folds on its own', async () => {
        await renderHome()

        const tagGroup = within(screen.getByTestId('filter-group-tag:Category'))
        expect(tagGroup.getByText('Category')).toBeTruthy()
        expect(tagGroup.getByTestId('filter-tag-Category:Payroll')).toBeTruthy()

        await userEvent.click(screen.getByTestId('filter-toggle-tag:Category'))

        expect(screen.getByTestId('filter-toggle-tag:Category').getAttribute('aria-expanded')).toBe('false')
        expect(screen.queryByTestId('filter-tag-Category:Payroll')).toBeNull()
    })

    it('reads the repositories first, then branches, the tags and the states last', async () => {
        await renderHome()

        const groups = [...document.querySelectorAll('[data-testid^="filter-group-"]')]
            .map(group => group.getAttribute('data-testid'))

        expect(groups).toEqual(['filter-group-repository', 'filter-group-branch', 'filter-group-tag:Category', 'filter-group-status'])
    })

    it('marks the default and protected branches in the branch facet', async () => {
        mockProjectSearch([{ ...projects[0]!, branch: 'main', branchDefault: true, branchProtected: true }])
        await renderHome()

        expect(screen.getByTestId('filter-branch-label-main-default')).toBeTruthy()
        expect(screen.getByTestId('filter-branch-label-main-protected')).toBeTruthy()
    })

    it('puts a filter away and brings it back, while the rail is being arranged', async () => {
        await renderHome()

        // Off that mode the rail carries no controls of its own — only the filters themselves.
        expect(screen.queryByTestId('filter-hide-status')).toBeNull()
        expect(screen.queryByTestId('filter-drag-status')).toBeNull()

        await userEvent.click(screen.getByTestId('projects-filter-arrange'))
        await userEvent.click(screen.getByTestId('filter-hide-status'))

        expect(screen.queryByTestId('filter-group-status')).toBeNull()

        await userEvent.click(screen.getByTestId('filter-show-status'))

        expect(screen.getByTestId('filter-group-status')).toBeTruthy()
    })

    it('keeps what was put away out of sight once the arranging is done', async () => {
        await renderHome()

        await userEvent.click(screen.getByTestId('projects-filter-arrange'))
        await userEvent.click(screen.getByTestId('filter-hide-status'))

        expect(screen.getByTestId('filter-hidden')).toBeTruthy()

        await userEvent.click(screen.getByTestId('projects-filter-arrange-done'))

        expect(screen.queryByTestId('filter-hidden')).toBeNull()
        expect(screen.queryByTestId('filter-group-status')).toBeNull()
    })

    it('offers a Local facet and matches local-only projects with it', async () => {
        const withLocal = [
            ...projects,
            {
                id: 'loc1',
                name: 'Draft',
                repository: 'local',
                status: ProjectStatus.Local,
                branch: '',
                modifiedBy: 'jane',
                modifiedAt: '',
                comment: '',
                revision: '',
            },
        ] satisfies Project[]
        mockProjectSearch(withLocal)
        await renderHome()

        expect(screen.getByTestId('project-row-loc1')).toBeTruthy()
        await userEvent.click(screen.getByTestId('filter-repo-__local__'))
        await screen.findByTestId('project-row-loc1')

        expect(screen.getByTestId('project-row-loc1')).toBeTruthy()
        expect(screen.queryByTestId('project-row-p1')).toBeNull()
    })

    it('keeps to the default branches until a branch is picked', async () => {
        mockProjectSearch([
            ...projects,
            // Lives only in a feature branch.
            {
                ...projects[0]!,
                id: 'p3',
                name: 'Gamma',
                branch: 'feature/rates',
                inDefaultBranch: false,
                defaultBranch: 'main',
            },
            // The default branch holds it; the user switched it to the feature branch.
            { ...projects[0]!, id: 'p4', name: 'Delta', branch: 'feature/rates' },
            // Open in the workspace, though it lives only in an old branch main had it in.
            {
                ...projects[0]!,
                id: 'p5',
                name: 'Epsilon',
                branch: 'old',
                inDefaultBranch: false,
                defaultBranch: 'main',
                removedFromDefaultBranch: true,
                status: ProjectStatus.Opened,
            },
        ])
        await renderHome()

        expect(rowOrder()).toEqual(['project-row-p1', 'project-row-p2', 'project-row-p4', 'project-row-p5'])
        // A project main does not hold tells why next to its branch; one main holds tells nothing.
        expect(screen.getByTestId('row-origin-p5-removed')).toBeInTheDocument()
        expect(screen.queryByTestId('row-origin-p4-removed')).toBeNull()
        expect(screen.queryByTestId('row-origin-p4-new')).toBeNull()
        // The counts follow the default view, while the branches stay pickable with every project counted.
        expect(screen.getByTestId('filter-repo-design').parentElement).toHaveTextContent(/3$/)
        expect(screen.getByTestId('filter-branch-feature/rates').parentElement).toHaveTextContent(/2$/)

        await userEvent.click(screen.getByTestId('filter-branch-feature/rates'))

        await waitFor(() => expect(rowOrder()).toEqual(['project-row-p4', 'project-row-p3']))
        expect(screen.getByTestId('row-origin-p3-new')).toBeInTheDocument()
    })

    it('clears the picks from the Filters view, keeping the search', async () => {
        await renderHome()
        expect(screen.queryByTestId('projects-filter-clear')).toBeNull()

        searchFor('a')
        await flushSearch()
        await userEvent.click(screen.getByTestId('filter-repo-ro'))
        await waitFor(() => expect(screen.queryByTestId('project-row-p1')).toBeNull())

        await userEvent.click(screen.getByTestId('projects-filter-clear'))

        await screen.findByTestId('project-row-p1')
        expect(screen.getByTestId('project-row-p2')).toBeTruthy()
        expect(searchScope('projects').value).toBe('a')
        expect(screen.queryByTestId('projects-filter-clear')).toBeNull()
    })

    it('saves the picks before it opens a project, so the tree beside the project follows them', async () => {
        await renderHome()
        vi.mocked(saveProjectFilters).mockClear()
        // What the storage held when the project page was drawn.
        let stored: string | null | undefined
        navigateMock.mockImplementationOnce(() => {
            stored = vi.mocked(saveProjectFilters).mock.lastCall?.[0].get('repo')
        })

        // The project is opened before the save that waits for the typing to settle could run.
        await userEvent.click(screen.getByTestId('filter-repo-ro'))
        await userEvent.click(screen.getByTestId('project-row-p2'))

        expect(navigateMock).toHaveBeenCalledWith('/projects/p2')
        expect(stored).toBe('ro')
    })

    it('narrows the tree beside the list by the text the list is searched by', async () => {
        await renderHome()

        try {
            await userEvent.click(screen.getByText('tree'))
            expect((treeMock.mock.lastCall![0] as { search: string }).search).toBe('')

            searchFor('alp')
            await flushSearch()

            expect((treeMock.mock.lastCall![0] as { search: string }).search).toBe('alp')
        } finally {
            localStorage.removeItem('openl.projects.rail')
        }
    })

    it('hands the tree beside the list the picks of the Filters view, and clears them from it', async () => {
        await renderHome()
        await userEvent.click(screen.getByTestId('filter-repo-ro'))

        try {
            await userEvent.click(screen.getByText('tree'))

            const props = treeMock.mock.lastCall![0] as { filters: { repositories: Set<string> }, projects: Project[], onClearFilters: () => void }
            expect([...props.filters.repositories]).toEqual(['ro'])
            // The whole snapshot: the tree selects from it what the filters pick, as the list does.
            expect(props.projects).toHaveLength(projects.length)

            await act(async () => props.onClearFilters())

            const cleared = treeMock.mock.lastCall![0] as { filters: { repositories: Set<string> } }
            expect(cleared.filters.repositories.size).toBe(0)
        } finally {
            localStorage.removeItem('openl.projects.rail')
        }
    })

    it('filters the list by a group picked in the tree, leaving the tree as it was until the Filters view picks', async () => {
        await renderHome()
        await userEvent.click(screen.getByTestId('filter-repo-ro'))

        try {
            await userEvent.click(screen.getByText('tree'))
            const before = treeMock.mock.lastCall![0] as {
                onOpenGroup: (filters: { repositories: string[], branches: string[], tags: string[] }) => void
            }

            await act(async () => before.onOpenGroup({ repositories: ['rw'], branches: [], tags: [] }))

            const grouped = treeMock.mock.lastCall![0] as {
                filters: { repositories: Set<string> }
                narrowBy: { repositories: Set<string> }
                onOpenGroup: (filters: { repositories: string[], branches: string[], tags: string[] }) => void
            }
            expect([...grouped.filters.repositories]).toEqual(['rw'])
            expect([...grouped.narrowBy.repositories]).toEqual(['ro'])

            // A second group still leaves the tree with the picks it had before the first — in every render on the way,
            // or the tree would narrow for one render and draw its rows anew.
            address.deferred = true
            const rendersBefore = treeMock.mock.calls.length
            // The pick renders first, the address the router changes after it.
            await act(async () => grouped.onOpenGroup({ repositories: ['ro', 'rw'], branches: [], tags: [] }))
            await act(async () => { await new Promise(resolve => setTimeout(resolve, 0)) })
            address.deferred = false
            const narrowings = treeMock.mock.calls.slice(rendersBefore)
                .map(([props]) => [...(props as { narrowBy: { repositories: Set<string> } }).narrowBy.repositories].join())
            expect(new Set(narrowings)).toEqual(new Set(['ro']))

            // A pick of the Filters view narrows the tree again.
            await userEvent.click(screen.getByText('filters'))
            await userEvent.click(screen.getByTestId('filter-repo-ro'))
            await userEvent.click(screen.getByText('tree'))
            const picked = treeMock.mock.lastCall![0] as { filters: { repositories: Set<string> }, narrowBy: { repositories: Set<string> } }
            expect([...picked.narrowBy.repositories]).toEqual([...picked.filters.repositories])
        } finally {
            address.deferred = false
            localStorage.removeItem('openl.projects.rail')
        }
    })

    describe('with a project shown in place of the list', () => {
        it('shows the project beside the rail, with no list, actions or search of the list', async () => {
            shown.projectId = 'p1'
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                await renderHome()

                expect(screen.getByTestId('project-outlet')).toBeInTheDocument()
                expect(screen.getByTestId('projects-rail')).toBeInTheDocument()
                expect(screen.queryByTestId('projects-count')).toBeNull()
                expect(screen.queryByTestId('projects-new')).toBeNull()
                expect(hasSearchScope('projects')).toBe(false)
                // The tree marks the project the address names, and offers a search of its own.
                const props = treeMock.mock.lastCall![0] as { currentProjectId?: string, search?: string }
                expect(props.currentProjectId).toBe('p1')
                expect(props.search).toBeUndefined()
            } finally {
                localStorage.removeItem('openl.projects.rail')
            }
        })

        it('lists a project of the Maven repository opened by its address, though nothing depends on it', async () => {
            shown.maven = { groupId: 'com.example', artifactId: 'offer', version: '24.8.1' }
            vi.mocked(getProject).mockResolvedValue({ name: 'Offer' } as Project)
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                await renderHome()

                await waitFor(() => {
                    const props = treeMock.mock.lastCall![0] as { projects: Project[] | null }
                    expect(props.projects?.find(project => project.repository === 'maven'))
                        .toMatchObject({ id: 'maven:com.example:offer:24.8.1', name: 'Offer' })
                })
                // Named by the Projects API, which compiles nothing for it.
                expect(getProject).toHaveBeenCalledWith('maven:com.example:offer:24.8.1', { fields: 'name' }, expect.anything())
            } finally {
                localStorage.removeItem('openl.projects.rail')
            }
        })

        it('reads no Maven project the list holds already', async () => {
            shown.maven = { groupId: 'com.example', artifactId: 'domain', version: '1.0.0' }
            vi.mocked(getMavenProjects).mockResolvedValue([{ ...shown.maven, name: 'Domain' }])
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                await renderHome()

                await waitFor(() => {
                    const props = treeMock.mock.lastCall![0] as { projects: Project[] | null }
                    expect(props.projects?.filter(project => project.repository === 'maven')).toHaveLength(1)
                })
                expect(getProject).not.toHaveBeenCalled()
            } finally {
                localStorage.removeItem('openl.projects.rail')
            }
        })

        it('lists no Maven project that cannot be read, which its page tells about', async () => {
            shown.maven = { groupId: 'com.example', artifactId: 'none', version: '1.0.0' }
            vi.mocked(getProject).mockRejectedValue(new Error('not an OpenL project'))
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                await renderHome()

                await waitFor(() => expect(getProject).toHaveBeenCalledTimes(1))
                const props = treeMock.mock.lastCall![0] as { projects: Project[] | null }
                expect(props.projects?.some(project => project.repository === 'maven')).toBe(false)
                expect(screen.getByTestId('project-outlet')).toBeInTheDocument()
            } finally {
                localStorage.removeItem('openl.projects.rail')
            }
        })

        it('hands the tree what the page of the project reports', async () => {
            shown.projectId = 'p1'
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                await renderHome()
                const { report, reloaded } = shown.rail!
                const tokenBefore = (treeMock.mock.lastCall![0] as { reloadToken: number }).reloadToken

                await act(async () => report({ address: 'p1', currentProjectId: 'p1', currentFolders: ['drafts'] }))
                expect(getProjects).toHaveBeenCalledTimes(1)
                await act(async () => reloaded())
                // An action of the page changed the project the list holds, which reads the projects again quietly.
                await waitFor(() => expect(getProjects).toHaveBeenCalledTimes(2))
                expect(screen.queryByText('skeleton')).toBeNull()

                // The folders the page added, and its read again, which has the tree read the files again too.
                const props = treeMock.mock.lastCall![0] as { currentFolders?: string[], reloadToken: number }
                expect(props.currentFolders).toEqual(['drafts'])
                expect(props.reloadToken).toBe(tokenBefore + 1)

                // A report about the project the reader came from is stale: the tree marks the one the address names.
                const changes = new Map([['rules.xml', 'modified' as const]])
                await act(async () => report({ address: 'p0', currentProjectId: 'p0', currentFileChanges: changes }))
                const stale = treeMock.mock.lastCall![0] as { currentProjectId?: string, currentFileChanges?: unknown }
                expect(stale.currentProjectId).toBe('p1')
                expect(stale.currentFileChanges).toBeUndefined()
            } finally {
                localStorage.removeItem('openl.projects.rail')
            }
        })

        it('reads the projects again once the page of a project deleted it', async () => {
            shown.projectId = 'p1'
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                await renderHome()
                expect(getProjects).toHaveBeenCalledTimes(1)
                const tokenBefore = (treeMock.mock.lastCall![0] as { reloadToken: number }).reloadToken

                await act(async () => shown.rail!.deleted())

                await waitFor(() => expect(getProjects).toHaveBeenCalledTimes(2))
                expect(screen.queryByText('skeleton')).toBeNull()
                // The project is gone: the tree has no files of it to read again.
                expect((treeMock.mock.lastCall![0] as { reloadToken: number }).reloadToken).toBe(tokenBefore)
            } finally {
                localStorage.removeItem('openl.projects.rail')
            }
        })

        it('follows the filters the list was left with, and leads back to the list with a group picked', async () => {
            shown.projectId = 'p1'
            vi.mocked(loadProjectFilters).mockReturnValue(new URLSearchParams('q=rates&repo=ro'))
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                await renderHome()
                const props = treeMock.mock.lastCall![0] as {
                    filters: { repositories: Set<string> }
                    onOpenGroup: (filters: { repositories: string[], branches: string[], tags: string[] }) => void
                }
                expect([...props.filters.repositories]).toEqual(['ro'])

                await act(async () => props.onOpenGroup({ repositories: ['rw'], branches: [], tags: [] }))

                expect(saveProjectFilters).toHaveBeenCalledWith(new URLSearchParams('q=rates&repo=rw'))
                expect(navigateMock).toHaveBeenCalledWith('/projects?q=rates&repo=rw')
            } finally {
                localStorage.removeItem('openl.projects.rail')
                vi.mocked(loadProjectFilters).mockImplementation(() => new URLSearchParams())
            }
        })

        it('comes back to the list it was left with by a link that names none of its parameters', async () => {
            shown.projectId = 'p1'
            vi.mocked(loadProjectFilters).mockReturnValue(new URLSearchParams('repo=ro'))
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                const view = await renderHome()

                // The crumb of the project, as the tab of the header, leads to the list with no parameters.
                shown.projectId = undefined
                address.navigationType = 'PUSH'
                view.rerender(<><HeaderActionsSlot /><ProjectsHome /></>)
                await screen.findByTestId('project-row-p2')

                expect(screen.queryByTestId('project-row-p1')).toBeNull()
                const props = treeMock.mock.lastCall![0] as {
                    filters: { repositories: Set<string> }
                    onClearFilters: () => void
                }
                expect([...props.filters.repositories]).toEqual(['ro'])
                await flushSearch()
                expect(vi.mocked(saveProjectFilters).mock.lastCall![0].toString()).toBe('repo=ro')

                // The list the reader empties stays empty: it is no visit of the list.
                await act(async () => props.onClearFilters())
                await screen.findByTestId('project-row-p1')
                await flushSearch()
                expect(vi.mocked(saveProjectFilters).mock.lastCall![0].toString()).toBe('')
            } finally {
                localStorage.removeItem('openl.projects.rail')
                vi.mocked(loadProjectFilters).mockImplementation(() => new URLSearchParams())
            }
        })

        it('tells nothing of the list it hides, and leaves the files of the project to its page', async () => {
            shown.projectId = 'p1'
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                await renderHome()
                const tokenBefore = (treeMock.mock.lastCall![0] as { reloadToken: number }).reloadToken
                // The workspace moved on elsewhere — another session created a project.
                mockProjectSearch([...projects, { ...projects[1]!, id: 'p3', name: 'Gamma', repository: 'design' }] as Project[])

                await act(async () => {
                    liveHandlers.workspaceChange?.()
                    await new Promise(resolve => setTimeout(resolve, 0))
                })

                await waitFor(() => {
                    const props = treeMock.mock.lastCall![0] as { projects: Project[] }
                    expect(props.projects.map(project => project.id)).toContain('p3')
                })
                expect(notification.info).not.toHaveBeenCalled()
                expect((treeMock.mock.lastCall![0] as { reloadToken: number }).reloadToken).toBe(tokenBefore)
            } finally {
                localStorage.removeItem('openl.projects.rail')
            }
        })

        it('has the rail tell that the projects could not be read', async () => {
            shown.projectId = 'p1'
            vi.mocked(getProjects).mockRejectedValue(new Error('boom'))
            localStorage.setItem('openl.projects.rail', 'tree')
            try {
                await renderHome()

                expect(screen.queryByTestId('projects-home-error')).toBeNull()
                await waitFor(() => expect((treeMock.mock.lastCall![0] as { error?: string | null }).error).toBe('boom'))
            } finally {
                localStorage.removeItem('openl.projects.rail')
            }
        })
    })

    it('offers a reset button that clears all filters when they hide every project', async () => {
        await renderHome()

        searchFor('nothing-matches-this')
        await flushSearch()
        expect(screen.getByTestId('projects-no-match')).toBeTruthy()

        await userEvent.click(screen.getByTestId('projects-clear-filters'))
        await screen.findByTestId('project-row-p1')

        expect(screen.getByTestId('project-row-p1')).toBeTruthy()
        expect(screen.getByTestId('project-row-p2')).toBeTruthy()
    })

    it('shows the plain empty state, not a reset button, when the workspace has no projects at all', async () => {
        vi.mocked(getProjects).mockResolvedValue(projectsPage([]))
        await renderHome()

        // A lingering filter cannot reveal anything when there is nothing to reveal.
        searchFor('anything')
        await flushSearch()

        expect(screen.getByTestId('projects-empty')).toBeTruthy()
        expect(screen.queryByTestId('projects-clear-filters')).toBeNull()
    })

    it('opens the create wizard with the creatable repositories', async () => {
        await renderHome()

        await userEvent.click(screen.getByTestId('projects-new'))

        expect(screen.getByTestId('new-project-modal').textContent).toBe('design')
    })

    it('opens the created project page after a successful create', async () => {
        // The create answers the id of the new project, so a same-named project of another branch is never opened.
        mockProjectSearch([
            { ...projects[0]!, id: 'other-branch-id', name: 'Created', repository: 'design', branch: 'main' },
        ])
        await renderHome()

        await userEvent.click(screen.getByTestId('projects-new'))
        await userEvent.click(screen.getByTestId('new-project-fire-created'))

        await waitFor(() => expect(navigateMock).toHaveBeenCalledWith('/projects/created-id'))
    })

    it('re-reads the projects after a create, so the tree beside the new project lists it', async () => {
        await renderHome()
        expect(getProjects).toHaveBeenCalledTimes(1)
        mockProjectSearch([...projects, {
            ...projects[1]!,
            id: 'created-id',
            name: 'Created',
            repository: 'design',
        }] as Project[])

        try {
            await userEvent.click(screen.getByText('tree'))
            await userEvent.click(screen.getByTestId('projects-new'))
            await userEvent.click(screen.getByTestId('new-project-fire-created'))

            await waitFor(() => expect(getProjects).toHaveBeenCalledTimes(2))
            expect(navigateMock).toHaveBeenCalledWith('/projects/created-id')
            await waitFor(() => expect((treeMock.mock.lastCall![0] as { projects: Project[] }).projects
                .map(project => project.id)).toContain('created-id'))
        } finally {
            localStorage.removeItem('openl.projects.rail')
        }
    })

    it('opens the copy dialog with only creatable repositories', async () => {
        mockProjectSearch([{ ...projects[0]!, capabilities: { canCopy: true } }])
        await renderHome()

        await userEvent.click(screen.getByTestId('project-action-copy-p1'))

        expect(screen.getByTestId('copy-project-modal').textContent).toBe('design')
    })

    it('hides the New project button when no repository allows creating', async () => {
        vi.mocked(getDesignRepositories).mockResolvedValue([repositories[1]] as never)
        await renderHome()

        expect(screen.queryByTestId('projects-new')).toBeNull()
    })

    it('shows the empty state when there are no projects at all', async () => {
        vi.mocked(getProjects).mockResolvedValue(projectsPage([]))
        await renderHome()

        expect(screen.getByTestId('projects-empty')).toBeTruthy()
    })

    it('distinguishes an empty branch index that is still being built', async () => {
        vi.mocked(getProjects).mockResolvedValue({
            ...projectsPage([]),
            projectIndexHealth: {
                design: { state: 'indexing', failedBranches: [] },
            },
        })
        await renderHome()

        expect(screen.getByTestId('projects-indexing')).toHaveTextContent('home.indexing')
        expect(screen.queryByTestId('projects-empty')).toBeNull()
    })

    it('notes in the summary line that a repository is still indexing, and names them on demand', async () => {
        vi.mocked(getProjects).mockResolvedValue({
            ...projectsPage(projects, projects.length),
            projectIndexHealth: {
                design: { state: 'indexing', failedBranches: [] },
            },
        })
        await renderHome()

        // The note stays in the summary line; the names only appear when the user asks for them.
        expect(screen.getByTestId('projects-indexing-toggle')).toHaveTextContent('home.indexing_repositories')
        expect(screen.queryByTestId('projects-indexing-banner')).toBeNull()

        await userEvent.click(screen.getByTestId('projects-indexing-toggle'))
        expect(screen.getByTestId('projects-indexing-banner')).toHaveTextContent('home.indexing_banner')

        await userEvent.click(screen.getByTestId('projects-indexing-toggle'))
        expect(screen.queryByTestId('projects-indexing-banner')).toBeNull()
    })

    it('still reports that filters matched nothing while a repository is indexing', async () => {
        vi.mocked(getProjects).mockResolvedValue({
            ...projectsPage(projects, projects.length),
            projectIndexHealth: {
                design: { state: 'indexing', failedBranches: [] },
            },
        })
        await renderHome()

        searchFor('nothing-matches-this')

        // The indexing state must not stand in for "your filter hid everything", or the screen reads as a hang.
        expect(await screen.findByTestId('projects-no-match')).toBeTruthy()
        expect(screen.getByTestId('projects-clear-filters')).toBeTruthy()
        expect(screen.queryByTestId('projects-indexing')).toBeNull()
    })

    it('shows no indexing note once every repository is ready', async () => {
        vi.mocked(getProjects).mockResolvedValue({
            ...projectsPage(projects, projects.length),
            projectIndexHealth: {
                design: { state: 'ready', failedBranches: [] },
            },
        })
        await renderHome()

        expect(screen.queryByTestId('projects-indexing-toggle')).toBeNull()
        expect(screen.queryByTestId('projects-indexing-banner')).toBeNull()
    })

    it('shows an error state when loading fails', async () => {
        vi.mocked(getProjects).mockRejectedValue(new Error('boom'))
        await renderHome()

        expect(screen.getByTestId('projects-home-error')).toBeTruthy()
    })

    it('retries loading from the error state', async () => {
        vi.mocked(getProjects).mockRejectedValueOnce(new Error('boom'))
        await renderHome()

        expect(screen.getByTestId('projects-home-error')).toBeTruthy()

        await userEvent.click(screen.getByTestId('projects-home-retry'))

        await screen.findByTestId('project-row-p1')
        expect(screen.queryByTestId('projects-home-error')).toBeNull()
        expect(getProjects).toHaveBeenCalledTimes(2)
    })
})

/** Row actions run against one project, so each test lists exactly the one it drives. */
describe('ProjectsHome row actions', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        // The snapshot of the workspace is shared by the screens, so each test starts without one.
        invalidateProjectIndex()
        vi.mocked(getDesignRepositories).mockResolvedValue(repositories)
    })

    const single = (capabilities: NonNullable<Project['capabilities']>, over: Partial<Project> = {}) =>
        [{ ...projects[0]!, capabilities, ...over }] as Project[]

    it('opens a project and reloads the list', async () => {
        mockProjectSearch(single({ canOpen: true }))
        vi.mocked(setProjectStatus).mockResolvedValue(undefined)
        await renderHome()

        await userEvent.click(screen.getByTestId('project-action-open-p1'))

        await waitFor(() => expect(setProjectStatus).toHaveBeenCalledWith('p1', 'OPENED', { openDependencies: true, switchDependencies: true }))
    })

    it('hides the loading overlay when a ping echoes the action the user is still waiting for', async () => {
        mockProjectSearch(single({ canOpen: true }))
        vi.mocked(setProjectStatus).mockResolvedValue(undefined)
        await renderHome()

        // The re-read the action starts is held, so the backend's echo of that same action lands while
        // the user is still waiting behind the overlay.
        let answer: (() => void) | undefined
        const held = new Promise<void>(resolve => { answer = resolve })
        vi.mocked(getProjects).mockImplementationOnce(async () => {
            await held
            return projectsPage(single({ canOpen: true }), 1)
        })

        await userEvent.click(screen.getByTestId('project-action-open-p1'))
        await waitFor(() => expect(screen.getByTestId('projects-loading-overlay')).toBeTruthy())

        await act(async () => {
            liveHandlers.workspaceChange?.()
            answer?.()
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        await waitFor(() => expect(screen.queryByTestId('projects-loading-overlay')).toBeNull())
    })

    it('says a status change failed instead of failing silently', async () => {
        mockProjectSearch(single({ canOpen: true }))
        vi.mocked(setProjectStatus).mockRejectedValue(new Error('boom'))
        await renderHome()

        await userEvent.click(screen.getByTestId('project-action-open-p1'))

        await waitFor(() => expect(notification.error).toHaveBeenCalled())
    })

    it('asks before closing a project with unsaved changes and closes discarding them', async () => {
        mockProjectSearch(single({ canClose: true }, { status: ProjectStatus.Editing }))
        vi.mocked(setProjectStatus).mockResolvedValue(undefined)
        await renderHome()

        await userEvent.click(screen.getByTestId('project-action-close-p1'))
        // Nothing is sent until the user accepts losing the changes.
        expect(setProjectStatus).not.toHaveBeenCalled()

        await userEvent.click(screen.getByTestId('discard-close-confirm'))

        await waitFor(() => expect(setProjectStatus).toHaveBeenCalledWith('p1', 'CLOSED', { discardChanges: true }))
    })

    it('hands branch deletion to the shared branch dialog', async () => {
        mockProjectSearch(single({ canDeleteBranch: true }))
        await renderHome()

        await userEvent.click(screen.getByTestId('project-action-deleteBranch-p1'))

        await waitFor(() => expect(openDeleteBranchDialog).toHaveBeenCalled())
    })

    it('does not refresh the list behind a branch dialog the user is still filling in', async () => {
        mockProjectSearch(single({ canDeleteBranch: true }))
        await renderHome()
        const readsBefore = vi.mocked(getProjects).mock.calls.length

        await userEvent.click(screen.getByTestId('project-action-deleteBranch-p1'))
        await waitFor(() => expect(openDeleteBranchDialog).toHaveBeenCalled())

        // Opening the dialog changed nothing yet: refreshing now would only flash the overlay behind it.
        // The dialog reloads the list itself once the branch is actually deleted.
        expect(getProjects).toHaveBeenCalledTimes(readsBefore)
    })

    it('gates a row while a branch switch and the reload behind it run', async () => {
        mockProjectSearch(single({ canOpen: true }))
        vi.mocked(getProjectBranches).mockResolvedValue([{ name: 'main', base: true }, { name: 'dev' }])
        const switched = Promise.withResolvers<void>()
        vi.mocked(switchProjectBranch).mockReturnValue(switched.promise)
        await renderHome()

        await userEvent.click(screen.getByTestId('row-branch-p1-trigger'))
        await screen.findByText('dev')
        await userEvent.click(screen.getByText('dev'))

        // The switch and its reload are the project's business for as long as they run — a second action
        // on the same row would land on state the switch is about to replace.
        await waitFor(() => expect(screen.getByTestId('project-action-open-p1')).toBeDisabled())

        await act(async () => {
            switched.resolve()
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        await waitFor(() => expect(screen.getByTestId('project-action-open-p1')).not.toBeDisabled())
    })

    it('keeps the row busy while the read a finished dialog left behind is running', async () => {
        mockProjectSearch(single({ canSave: true }))
        await renderHome()
        await userEvent.click(screen.getByText('browser.save'))

        const reloaded = Promise.withResolvers<void>()
        vi.mocked(getProjects).mockImplementationOnce(async () => {
            await reloaded.promise
            return projectsPage(single({ canSave: true }), 1)
        })
        await userEvent.click(screen.getByTestId('save-modal-saved'))

        // The dialog's own spinner is gone with the dialog; until the list shows the save, the row must
        // not offer a second operation, and the ping echoing the save must wait for this very read.
        await waitFor(() => expect(screen.getByTestId('row-branch-p1-trigger')).toBeDisabled())
        expect(liveHandlers.holdWhile).toBe(true)

        await act(async () => {
            reloaded.resolve()
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        await waitFor(() => expect(screen.getByTestId('row-branch-p1-trigger')).not.toBeDisabled())
    })

    it('blocks the branch switch of a row that is busy with an action', async () => {
        mockProjectSearch(single({ canOpen: true }))
        const opened = Promise.withResolvers<void>()
        vi.mocked(setProjectStatus).mockReturnValue(opened.promise)
        await renderHome()

        await userEvent.click(screen.getByTestId('project-action-open-p1'))

        // The server serialises the two behind the project lock anyway; a switch started now would land
        // on state the open is about to replace.
        await waitFor(() => expect(screen.getByTestId('row-branch-p1-trigger')).toBeDisabled())

        await act(async () => {
            opened.resolve()
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        await waitFor(() => expect(screen.getByTestId('row-branch-p1-trigger')).not.toBeDisabled())
    })

    it('hands branch sync to the shared merge dialog', async () => {
        mockProjectSearch(single({ canMerge: true }))
        await renderHome()

        await userEvent.click(screen.getByText('browser.sync'))

        await waitFor(() => expect(openMergeDialog).toHaveBeenCalled())
    })

    it('opens the comparison window for a comparable project', async () => {
        mockProjectSearch(single({ canCompare: true }))
        await renderHome()

        await userEvent.click(screen.getByText('browser.compare'))

        expect(openCompareWindow).toHaveBeenCalled()
    })

    it('opens the export, revision and save dialogs from the row menu', async () => {
        mockProjectSearch(single({ canExport: true, canViewHistory: true, canSave: true }))
        await renderHome()

        await userEvent.click(screen.getByText('browser.export'))
        expect(screen.getByTestId('export-modal')).toBeInTheDocument()

        await userEvent.click(screen.getByText('browser.open_revision'))
        expect(screen.getByTestId('open-revision-modal')).toBeInTheDocument()

        await userEvent.click(screen.getByText('browser.save'))
        expect(screen.getByTestId('save-project-modal')).toBeInTheDocument()
    })

    it('raises the global deploy and delete dialogs through window events', async () => {
        mockProjectSearch(single({ canDeploy: true, canDelete: true }))
        const deploy = vi.fn()
        const remove = vi.fn()
        window.addEventListener('openDeployModal', deploy)
        window.addEventListener('openDeleteProjectModal', remove)
        try {
            await renderHome()

            await userEvent.click(screen.getByText('browser.deploy'))
            expect(deploy).toHaveBeenCalled()

            await userEvent.click(screen.getByText('browser.delete'))
            expect(remove).toHaveBeenCalled()
            // The delete dialog reports back through the event, and the list reloads.
            const detail = (remove.mock.calls[0]![0] as CustomEvent<{ onSuccess: () => void }>).detail
            const before = vi.mocked(getProjects).mock.calls.length
            await act(async () => {
                detail.onSuccess()
                await new Promise(resolve => setTimeout(resolve, 0))
            })
            expect(vi.mocked(getProjects).mock.calls.length).toBeGreaterThan(before)
        } finally {
            window.removeEventListener('openDeployModal', deploy)
            window.removeEventListener('openDeleteProjectModal', remove)
        }
    })
})
