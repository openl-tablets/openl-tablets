import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ComparePage } from './ComparePage'
import {
    dropComparison,
    getComparison,
    getComparisonTable,
    getConflictComparisonTable,
    getConflictFileText,
    getConflictFileVersions,
    startConflictComparison,
    startConflictVersionsComparison,
    startFileComparison,
    startLocalHistoryComparison,
    startProjectComparison,
} from 'services/compare'
import { getFileText } from 'services/files'
import { getRevisionChanges, type RevisionChanges } from 'services/repositories'
import { ResultNotReadyError } from 'services/taskResult'
import type { Comparison, ComparisonTable, ConflictComparisonTable } from 'types/compare'

/** What the service raises while the comparison is still being made: nothing to read yet. */
const stillRunning = () => new ResultNotReadyError()

vi.mock('services/compare', () => ({
    comparisonStatusTopic: (id: string) => `/user/topic/compare/${id}/status`,
    startConflictComparison: vi.fn(),
    startConflictVersionsComparison: vi.fn(),
    startFileComparison: vi.fn(),
    startLocalHistoryComparison: vi.fn(),
    startProjectComparison: vi.fn(),
    getComparison: vi.fn(),
    getComparisonTable: vi.fn(),
    getConflictComparisonTable: vi.fn(),
    getConflictFileVersions: vi.fn(),
    getConflictFileText: vi.fn(),
    dropComparison: vi.fn(),
}))

const unsubscribe = vi.fn()
const subscribe = vi.fn((_destination: string, _onBody: (body: string) => void) => ({ unsubscribe }))
vi.mock('services/stompTopic', () => ({
    subscribeTopic: (destination: string, onBody: (body: string) => void) => subscribe(destination, onBody),
}))

/** The revision the picker of a project hands the window. */
const PICKED = { branch: 'master', revision: 'rev-1' }

// A file that is not a workbook is drawn by a view of its own; the page is asked here only whether it
// opens on that view instead of on a comparison, and which two versions the view reads.
vi.mock('./TextVersionsView', () => ({
    TextVersionsView: ({ read, secondOnLeft }: any) => (
        <button
            data-second-on-left={String(!!secondOnLeft)}
            data-testid="text-versions"
            onClick={() => void read().catch(() => undefined)}
        >
            text
        </button>
    ),
}))

vi.mock('services/files', () => ({
    getFileText: vi.fn(async (_project: string, _path: string, version: string) => `content of ${version}`),
    fileExistsAt: vi.fn(async () => true),
}))

// The picker of a project reads branches, revisions and files of its own; the page is asked here only
// about what it does with the pair it is told about.
vi.mock('./RevisionPicker', () => ({
    RevisionPicker: ({ onChange, projectId }: any) => (
        <button data-testid="revision-picker" onClick={() => onChange(PICKED)}>{projectId}</button>
    ),
}))

// What the window was opened with; a window opened for two versions carries them in the address.
let searchParams = new URLSearchParams()
const setSearchParams = vi.fn()
vi.mock('react-router', () => ({
    useSearchParams: () => [searchParams, setSearchParams],
}))

// The files changed between the two revisions of the window, in the order the list shows them.
const CHANGED = [
    { path: 'rules/Main.xlsx', type: 'modified' },
    { path: 'notes.txt', type: 'added' },
    { path: 'rules/Old.xlsx', type: 'deleted' },
]

/** A revision as the history tells it, with a comment written on Windows. */
function revisionOf(revisionNo: string) {
    return {
        revisionNo,
        createdAt: '2026-10-30T10:00:00Z',
        fullComment: `Subject of ${revisionNo}\r\nBody`,
        author: { displayName: 'Ada Admin' },
        deleted: false,
        technicalRevision: false,
    }
}

vi.mock('services/repositories', () => ({
    getProject: vi.fn(async () => ({ name: 'Pricing' })),
    // The changes tell the two revisions as well.
    getRevisionChanges: vi.fn(async (_project: string, revision: string | undefined, base: string) => ({
        base: revisionOf(base),
        revision: revision ? revisionOf(revision) : null,
        common: null,
        files: CHANGED,
        conflicts: [],
    })),
}))

// The changed files are listed by a list of their own; the window is asked here only what it does with the file
// picked of them.
vi.mock('../projects/RevisionChanges', async importOriginal => ({
    ...await importOriginal<typeof import('../projects/RevisionChanges')>(),
    ChangedFilePages: ({ compare, files, selected, renderMarks }: any) => (
        <div data-selected={selected ?? ''} data-testid="revision-changes">
            {files.map((file: any) => (
                <button key={file.path} data-testid={`changed-${file.path}`} onClick={() => compare.open(file)}>
                    {file.path}
                    {renderMarks?.(file)}
                </button>
            ))}
        </div>
    ),
}))

// Whether the socket is up; the screen hears a comparison only over a connection that is.
let connected = true
vi.mock('hooks/useWebSocket', () => ({
    useWebSocket: () => connected,
}))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

// Ant Design's Tree and Upload need layout jsdom does not run; the test is about the comparison flow,
// so they stand in as the plain elements they are.
vi.mock('antd', async () => ({
    // The theme stays the real one: the tables of a comparison are drawn in the colours of its paper.
    theme: (await vi.importActual<typeof import('antd')>('antd')).theme,
    Alert: ({ title, description, showIcon, type, action, ...rest }: any) => (
        <div data-type={type} role="alert" {...rest}>{title}{description}{action}</div>
    ),
    Badge: ({ text, status }: any) => <span data-status={status}>{text}</span>,
    Button: ({ children, onClick, disabled, loading, icon, ...rest }: any) => (
        <button disabled={disabled || loading} onClick={onClick} {...rest}>{icon}{children}</button>
    ),
    Checkbox: ({ children, checked, onChange, ...rest }: any) => (
        <label>
            <input
                checked={checked}
                onChange={event => onChange?.({ target: { checked: event.target.checked } })}
                type="checkbox"
                {...rest}
            />
            {children}
        </label>
    ),
    Breadcrumb: ({ items }: any) => <nav>{items.map((item: any, index: number) => <span key={index}>{item.title}</span>)}</nav>,
    Card: ({ children, size, ...rest }: any) => <div {...rest}>{children}</div>,
    Empty: Object.assign(({ description }: any) => <div>{description}</div>, { PRESENTED_IMAGE_SIMPLE: 'simple' }),
    Flex: ({ children, vertical, align, justify, gap, wrap, ...rest }: any) => <div {...rest}>{children}</div>,
    Skeleton: () => <div data-testid="skeleton" />,
    Tag: ({ children, color, ...rest }: any) => <span {...rest}>{children}</span>,
    Tooltip: ({ children }: any) => children,
    Typography: {
        Link: ({ children, onClick }: any) => <a onClick={onClick}>{children}</a>,
        Text: ({ children, strong, type, ellipsis, ...rest }: any) => <span {...rest}>{children}</span>,
        Title: ({ children, level, ...rest }: any) => <h5 {...rest}>{children}</h5>,
    },
    Segmented: ({ options, value, onChange, size, ...rest }: any) => (
        <div {...rest}>
            {options.map((option: any) => (
                <button
                    key={option.value}
                    aria-pressed={option.value === value}
                    disabled={option.disabled}
                    onClick={() => onChange?.(option.value)}
                    type="button"
                >
                    {option.label}
                </button>
            ))}
        </div>
    ),
    Spin: ({ description }: any) => <div role="status">{description}</div>,
    Splitter: Object.assign(({ children }: any) => <div>{children}</div>, {
        Panel: ({ children }: any) => <div>{children}</div>,
    }),
    Tree: ({ treeData, onSelect }: any) => (
        <ul>
            {treeData.map((sheet: any) => (
                <li key={sheet.key}>
                    {sheet.title}
                    <ul>
                        {sheet.children.map((table: any) => (
                            <li key={table.key}>
                                <button onClick={() => onSelect([table.key])}>{table.title}</button>
                            </li>
                        ))}
                    </ul>
                </li>
            ))}
        </ul>
    ),
    Upload: Object.assign(() => null, {
        Dragger: ({ children, beforeUpload, ...rest }: any) => (
            <div>
                <input
                    multiple
                    data-testid={rest['data-testid']}
                    type="file"
                    onChange={event => {
                        const batch = Array.from(event.target.files ?? [])
                        batch.forEach(file => beforeUpload(file, batch))
                    }}
                />
                {children}
            </div>
        ),
    }),
}))

/** A conflicted file every version holds: the base, yours and theirs. */
const ALL_VERSIONS = { base: true, ours: true, theirs: true }

const COMPARISON: Comparison = {
    id: 'cmp-1',
    identical: false,
    sheets: [{
        id: '0',
        name: 'Rules',
        type: 'sheet',
        status: 'changed',
        children: [
            { id: '0-0', name: 'Datatype Person', type: 'table', status: 'changed' },
            { id: '0-1', name: 'Datatype Address', type: 'table', status: 'equal' },
        ],
    }],
}

/** A table of a conflict: your version changed the rate the base holds, their version inserted a row. */
const CONFLICT_TABLE: ConflictComparisonTable = {
    id: '0-0',
    name: 'Datatype Person',
    status: 'changed',
    yoursStatus: 'changed',
    theirsStatus: 'changed',
    base: { source: [[{ cell: 'A1', value: 'int' }]] },
    yours: { source: [[{ cell: 'A1', value: 'double' }]], changedCells: ['A1'] },
    theirs: { source: [[{ cell: 'A1', value: 'int' }], [{ cell: 'A2', value: 'name' }]] },
    rows: [
        { base: 0, yours: 0, theirs: 0, yoursStatus: 'changed', theirsStatus: 'equal' },
        { theirs: 1, yoursStatus: 'equal', theirsStatus: 'added' },
    ],
    columns: [{ base: 0, yours: 0, theirs: 0, yoursStatus: 'changed', theirsStatus: 'equal' }],
}

const TABLE: ComparisonTable = {
    id: '0-0',
    name: 'Datatype Person',
    status: 'changed',
    first: {
        source: [
            [{ cell: 'A1', value: 'int' }],
            [{ cell: 'A2', value: 'name' }],
            [{ cell: 'A3', value: 'age' }],
            [{ cell: 'A4', value: 'zip' }],
        ],
        changedCells: ['A1'],
    },
    second: {
        source: [
            [{ cell: 'A1', value: 'double' }],
            [{ cell: 'A2', value: 'name' }],
            [{ cell: 'A3', value: 'age' }],
            [{ cell: 'A4', value: 'zip' }],
        ],
        changedCells: ['A1'],
    },
    rows: [
        { first: 0, second: 0, status: 'changed' },
        { first: 1, second: 1, status: 'equal' },
        { first: 2, second: 2, status: 'equal' },
        { first: 3, second: 3, status: 'equal' },
    ],
    columns: [{ first: 0, second: 0, status: 'changed' }],
}

/** Pushes a status message onto the topic the screen is watching. */
const push = (body: string) => {
    const onBody = subscribe.mock.calls.at(-1)?.[1]
    act(() => onBody?.(body))
}

const pickFiles = () => {
    fireEvent.change(screen.getByTestId('compare-files'), {
        target: { files: [new File(['a'], 'first.xlsx'), new File(['b'], 'second.xlsx')] },
    })
}

/** Picks both files and starts the comparison, which moves the screen to its second step. */
const startComparison = async () => {
    pickFiles()
    await waitFor(() => expect(screen.getByTestId('compare-start')).not.toBeDisabled())
    await userEvent.click(screen.getByTestId('compare-start'))
    await waitFor(() => expect(startFileComparison).toHaveBeenCalled())
}

const openPage = () => render(<ComparePage />)

/** The panes of a side-by-side comparison, from left to right. */
const paneOrder = () => screen.getAllByTestId(/^compare-pane-(first|second)$/).map(pane => pane.dataset['testid'])

describe('ComparePage', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        connected = true
        searchParams = new URLSearchParams()
        vi.mocked(startFileComparison).mockResolvedValue('cmp-1')
        vi.mocked(getComparison).mockResolvedValue(COMPARISON)
        vi.mocked(getComparisonTable).mockResolvedValue(TABLE)
        vi.mocked(dropComparison).mockResolvedValue()
        vi.mocked(getConflictFileVersions).mockResolvedValue(ALL_VERSIONS)
        vi.mocked(startConflictVersionsComparison).mockResolvedValue('cmp-0')
        vi.mocked(getConflictComparisonTable).mockResolvedValue(CONFLICT_TABLE)
    })

    it('asks for the two files before it compares anything', async () => {
        openPage()

        expect(screen.getByTestId('compare-files')).toBeInTheDocument()
        expect(screen.getByTestId('compare-start')).toBeDisabled()
        expect(screen.getByTestId('compare-file-list')).toBeEmptyDOMElement()
        // The option that decides what the result lists is asked for here; the one that decides what a
        // table shows belongs to the result.
        expect(screen.getByTestId('compare-show-equal-elements')).toBeInTheDocument()
        expect(screen.queryByTestId('compare-show-equal-rows')).toBeNull()
    })

    it('compares the two picked files and shows what they hold', async () => {
        openPage()

        await startComparison()

        expect(subscribe).toHaveBeenCalledWith('/user/topic/compare/cmp-1/status', expect.any(Function))
        // The files are behind now; the comparison has the screen.
        expect(screen.queryByTestId('compare-files')).toBeNull()

        push('COMPLETED')
        await waitFor(() => expect(getComparison).toHaveBeenCalledWith('cmp-1'))
        expect(await screen.findByText('Rules')).toBeInTheDocument()
        expect(screen.getByTestId('compare-show-equal-rows')).toBeInTheDocument()
    })

    it('asks for the result again once it is listening, in case the comparison ended before', async () => {
        // The connection comes up after the comparison was started, so its COMPLETED is never heard;
        // the first ask, made while it was still running, was answered with nothing to read yet.
        connected = false
        vi.mocked(getComparison).mockRejectedValueOnce(stillRunning())
        const page = openPage()
        await startComparison()

        expect(subscribe).not.toHaveBeenCalled()
        expect(screen.queryByText('Rules')).toBeNull()

        connected = true
        await act(async () => {
            page.rerender(<ComparePage />)
        })

        expect(await screen.findByText('Rules')).toBeInTheDocument()
    })

    it('says that a comparison stopped before it found anything is over', async () => {
        // A comparison that was stopped is refused, unlike one still being made, which is only not
        // ready yet: there is nothing left to wait for.
        connected = false
        vi.mocked(getComparison).mockRejectedValue(new Error('The comparison was stopped'))

        openPage()
        await startComparison()

        expect(await screen.findByTestId('compare-error')).toBeInTheDocument()
        expect(getComparison).toHaveBeenCalledTimes(1)
    })

    it('asks for the result again while it cannot hear the topic at all', async () => {
        // The connection never opens, so COMPLETED is never heard and the first ask meets a comparison
        // that is still running.
        connected = false
        vi.mocked(getComparison).mockRejectedValueOnce(stillRunning())
        openPage()
        await startComparison()

        expect(screen.queryByText('Rules')).toBeNull()

        // Nothing will say when it ends, so the screen asks again on its own.
        expect(await screen.findByText('Rules', undefined, { timeout: 5000 })).toBeInTheDocument()
        expect(getComparison).toHaveBeenCalledTimes(2)
    })

    it('compares the two versions the window was opened for, with no files to pick', async () => {
        searchParams = new URLSearchParams({
            projectId: 'p1',
            module: 'Pricing',
            first: '100',
            second: '200_current',
        })
        vi.mocked(startLocalHistoryComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startLocalHistoryComparison)
            .toHaveBeenCalledWith('p1', 'Pricing', '100', '200_current'))
        expect(screen.queryByTestId('compare-files')).toBeNull()

        await screen.findByTestId('compare-tree')
        push('COMPLETED')

        expect(await screen.findByText('Rules')).toBeInTheDocument()
        // There are no files this window could go back to.
        expect(screen.queryByTestId('compare-back')).toBeNull()
    })

    it('heads two versions of a module with the names Local Changes gave them (EPBDS-17408)', async () => {
        searchParams = new URLSearchParams({
            projectId: 'p1',
            module: 'Pricing',
            first: 'Revision Version',
            second: '200_current',
            firstName: 'Revision Version',
            secondName: '30/10/2026 09:00:00 (Current)',
        })
        vi.mocked(startLocalHistoryComparison).mockResolvedValue('cmp-1')

        openPage()

        await screen.findByTestId('compare-tree')
        push('COMPLETED')
        expect(await screen.findByText('Revision Version → 30/10/2026 09:00:00 (Current)')).toBeInTheDocument()
        expect(screen.queryByText('file_first')).toBeNull()
    })

    it('compares a workbook before and after a merge, on the branch the merge changed', async () => {
        searchParams = new URLSearchParams({
            projectId: 'p1',
            file: 'rules/Main.xlsx',
            branch: 'main',
            before: 'b1',
            after: 'a1',
        })
        vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
            { path: 'rules/Main.xlsx', branch: 'main', revision: 'b1' },
            { path: 'rules/Main.xlsx', branch: 'main', revision: 'a1' }))
        // Neither files nor revisions are picked: the window knows what to compare.
        expect(screen.queryByTestId('revision-picker')).toBeNull()
        expect(screen.queryByTestId('compare-back')).toBeNull()

        await screen.findByTestId('compare-tree')
        push('COMPLETED')
        // The two sides are the revisions before and after, not a first and a second file.
        expect(await screen.findByText('earlier_revision → later_revision')).toBeInTheDocument()
        expect(screen.queryByText('file_first')).toBeNull()
    })

    it('reads a file that is not a workbook line by line, before and after a merge', async () => {
        searchParams = new URLSearchParams({
            projectId: 'p1',
            file: 'rules.xml',
            branch: 'main',
            before: 'b1',
            after: 'a1',
        })

        openPage()

        expect(screen.getByTestId('compare-conflict-head')).toHaveTextContent('rules.xml')
        fireEvent.click(screen.getByTestId('text-versions'))
        await waitFor(() => expect(getFileText).toHaveBeenCalledWith('p1', 'rules.xml', 'a1'))
        expect(getFileText).toHaveBeenCalledWith('p1', 'rules.xml', 'b1')
        // Nothing is compared as a workbook, and nothing is picked.
        expect(startProjectComparison).not.toHaveBeenCalled()
        expect(screen.queryByTestId('revision-picker')).toBeNull()
    })

    it('compares a workbook a revision added with an empty one, which nothing is read for', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', file: 'rules/New.xlsx', branch: 'main', after: 'a1', change: 'added' })
        vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
            { path: 'rules/New.xlsx', absent: true },
            { path: 'rules/New.xlsx', branch: 'main', revision: 'a1' }))
    })

    it('compares a workbook a revision deleted with an empty one after it', async () => {
        searchParams = new URLSearchParams({
            projectId: 'p1',
            file: 'rules/Old.xlsx',
            branch: 'main',
            before: 'b1',
            after: 'a1',
            change: 'deleted',
        })
        vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
            { path: 'rules/Old.xlsx', branch: 'main', revision: 'b1' },
            { path: 'rules/Old.xlsx', absent: true }))
    })

    it('reads a text file a revision added as empty before it, and one it deleted as empty after it', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', file: 'notes.txt', before: 'b1', after: 'a1', change: 'added' })
        vi.mocked(getFileText).mockResolvedValue('new text')

        openPage()

        fireEvent.click(screen.getByTestId('text-versions'))
        await waitFor(() => expect(getFileText).toHaveBeenCalledWith('p1', 'notes.txt', 'a1'))
        // The earlier revision does not hold the file, so it is not asked for.
        expect(getFileText).toHaveBeenCalledTimes(1)
    })

    it('opens two revisions of a project on the files changed between them, naming the project and the revisions',
        async () => {
            searchParams = new URLSearchParams({ projectId: 'p1', branch: 'main', base: 'b1234567', revision: 'a1234567' })

            openPage()

            expect(await screen.findByText('revisions_title')).toBeInTheDocument()
            expect(getRevisionChanges).toHaveBeenCalledWith('p1', 'a1234567', 'b1234567')
            expect(await screen.findByTestId('changed-rules/Main.xlsx')).toBeInTheDocument()
            // Each revision tells why it was made, who made it and when, besides its number.
            const base = screen.getByTestId('compare-revisions-base')
            expect(await within(base).findByText('Subject of b1234567')).toBeInTheDocument()
            expect(base).toHaveTextContent('earlier_revision')
            expect(base).toHaveTextContent('Ada Admin')
            expect(base).toHaveTextContent('b12345')
            expect(screen.getByTestId('compare-revisions-revision')).toHaveTextContent('Subject of a1234567')
            // The changes tell the revisions, so nothing else is read for them.
            expect(getRevisionChanges).toHaveBeenCalledTimes(1)
            // Nothing is compared until a file is picked, and there is no file to go back from.
            expect(startProjectComparison).not.toHaveBeenCalled()
            expect(screen.queryByTestId('compare-revisions-back')).toBeNull()
        })

    it('says when two revisions changed no file, and when their files could not be read', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', branch: 'main', base: 'b1', revision: 'a1' })
        vi.mocked(getRevisionChanges).mockResolvedValueOnce({ base: revisionOf('b1'), revision: revisionOf('a1'), common: null, files: [], conflicts: [] })
        const { unmount } = openPage()
        expect(await screen.findByText('repository:browser.history.no_changes_between')).toBeInTheDocument()
        unmount()

        vi.mocked(getRevisionChanges).mockRejectedValueOnce(new Error('boom'))
        openPage()
        expect(await screen.findByText('repository:browser.history.changes_between_error')).toBeInTheDocument()
    })

    it('compares a changed file in the same window, the address naming it', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', branch: 'main', base: 'b1', revision: 'a1' })

        openPage()
        fireEvent.click(await screen.findByTestId('changed-rules/Main.xlsx'))
        fireEvent.click(screen.getByTestId('changed-notes.txt'))

        const [modified] = setSearchParams.mock.calls[0]!
        expect(Object.fromEntries(modified)).toEqual({ projectId: 'p1', branch: 'main', base: 'b1', revision: 'a1', file: 'rules/Main.xlsx' })
        const [added] = setSearchParams.mock.calls[1]!
        expect(Object.fromEntries(added)).toMatchObject({ file: 'notes.txt', change: 'added' })
    })

    it('compares a file of two revisions as the earlier against the later one, with the way back to the files',
        async () => {
            searchParams = new URLSearchParams({
                projectId: 'p1',
                branch: 'main',
                base: 'b1',
                revision: 'a1',
                file: 'rules/Main.xlsx',
            })
            vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

            openPage()

            await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
                { path: 'rules/Main.xlsx', branch: 'main', revision: 'b1' },
                { path: 'rules/Main.xlsx', branch: 'main', revision: 'a1' }))
            // The head names the project, the folder and the file.
            // The head of the list behind it is a head of its own, so the head of the file is the only one.
            const head = screen.getByTestId('compare-revisions-head')
            expect(within(head).getByTestId('compare-revisions-back')).toBeInTheDocument()
            expect(within(head).getByTestId('compare-revisions-file')).toHaveTextContent('Main.xlsx')
            expect(head).toHaveTextContent('rules')
            // The list behind it marks the file, so going back shows where the reader was.
            expect(screen.getByTestId('revision-changes')).toHaveAttribute('data-selected', 'rules/Main.xlsx')
            // The window was opened on the file, so the list takes its place rather than being a page of its own.
            fireEvent.click(screen.getByTestId('compare-revisions-back'))
            const [back, options] = setSearchParams.mock.calls[0]!
            expect(Object.fromEntries(back)).toEqual({ projectId: 'p1', branch: 'main', base: 'b1', revision: 'a1' })
            expect(options).toEqual({ replace: true })
        })

    it('takes a file the list does not hold for a modified one, unless the address tells it was added or deleted',
        async () => {
            searchParams = new URLSearchParams({
                projectId: 'p1',
                branch: 'main',
                base: 'b1',
                revision: 'a1',
                file: 'other.txt',
                change: 'renamed',
            })

            openPage()

            const file = await screen.findByTestId('compare-revisions-file')
            expect(within(file).getByLabelText('repository:browser.files.change.modified')).toBeInTheDocument()
        })

    it('steps to the neighbours of a compared file in its place', async () => {
        searchParams = new URLSearchParams({
            projectId: 'p1',
            branch: 'main',
            base: 'b1',
            revision: 'a1',
            file: 'notes.txt',
            change: 'added',
        })

        openPage()

        expect(await screen.findByText('file_position')).toBeInTheDocument()
        fireEvent.click(screen.getByTestId('compare-revisions-next'))
        const [next, options] = setSearchParams.mock.calls[0]!
        expect(Object.fromEntries(next)).toMatchObject({ file: 'rules/Old.xlsx', change: 'deleted' })
        expect(options).toEqual({ replace: true })
        fireEvent.click(screen.getByTestId('compare-revisions-previous'))
        const [previous] = setSearchParams.mock.calls[1]!
        expect(Object.fromEntries(previous)).toEqual({ projectId: 'p1', branch: 'main', base: 'b1', revision: 'a1', file: 'rules/Main.xlsx' })
    })

    it('goes no further than the first changed file', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', branch: 'main', base: 'b1', revision: 'a1', file: 'rules/Main.xlsx' })

        openPage()

        expect(await screen.findByText('file_position')).toBeInTheDocument()
        expect(screen.getByTestId('compare-revisions-previous')).toBeDisabled()
        expect(screen.getByTestId('compare-revisions-next')).toBeEnabled()
    })

    it('compares a workbook at its saved revision with the working copy when no later revision is named', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', file: 'rules/Main.xlsx', branch: 'main', before: 'r7' })
        vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
            { path: 'rules/Main.xlsx', branch: 'main', revision: 'r7' },
            { path: 'rules/Main.xlsx' }))
        expect(screen.queryByTestId('revision-picker')).toBeNull()

        await screen.findByTestId('compare-tree')
        push('COMPLETED')
        // The saved revision stands against your changes, the ones the save commits.
        expect(await screen.findByText('saved_revision → your_changes')).toBeInTheDocument()
    })

    it('reads a file that is not a workbook at its saved revision and in the working copy', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', file: 'rules.xml', before: 'r7' })

        openPage()

        fireEvent.click(screen.getByTestId('text-versions'))
        await waitFor(() => expect(getFileText).toHaveBeenCalledWith('p1', 'rules.xml', 'r7'))
        expect(getFileText).toHaveBeenCalledWith('p1', 'rules.xml', undefined)
    })

    it('says why the comparison of two versions could not be started', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', first: '100', second: '200_current' })
        vi.mocked(startLocalHistoryComparison).mockRejectedValue(new Error('The version is not found'))

        openPage()

        expect(await screen.findByTestId('compare-error')).toHaveTextContent('The version is not found')
        expect(screen.queryByTestId('compare-files')).toBeNull()
    })

    it('picks the revision the working copy of the project is compared with, then lists the files changed', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1' })

        openPage()

        // The revision is picked of the project, and no file is uploaded or picked.
        expect(screen.getByTestId('revision-picker')).toHaveTextContent('p1')
        expect(screen.queryByTestId('compare-files')).toBeNull()
        expect(screen.queryByTestId('compare-show-equal-elements')).toBeNull()
        expect(screen.getByTestId('compare-start')).toBeDisabled()

        await userEvent.click(screen.getByTestId('revision-picker'))
        expect(screen.getByTestId('compare-start')).toBeEnabled()
        await userEvent.click(screen.getByTestId('compare-start'))

        // Nothing is compared yet: the window turns to the files changed since the revision, which the browser goes
        // back from to the pick.
        expect(startProjectComparison).not.toHaveBeenCalled()
        const [next, options] = setSearchParams.mock.calls[0]!
        expect(Object.fromEntries(next)).toEqual({ projectId: 'p1', base: 'rev-1', branch: 'master' })
        expect(options).toBeUndefined()
    })

    it('lists the files the working copy changed since a revision', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', branch: 'main', base: 'b1234567' })

        openPage()

        expect(await screen.findByTestId('changed-rules/Main.xlsx')).toBeInTheDocument()
        expect(getRevisionChanges).toHaveBeenCalledWith('p1', undefined, 'b1234567')
        expect(screen.getByTestId('compare-revisions-base')).toHaveTextContent('selected_revision')
        // The working copy stands where the later revision would.
        expect(screen.getByTestId('compare-revisions-workspace')).toHaveTextContent('user_workspace')
        expect(screen.queryByTestId('compare-revisions-revision')).toBeNull()
    })

    it('compares a file of a revision against the same file of the working copy', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', branch: 'main', base: 'b1', file: 'rules/Main.xlsx' })
        vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
            { path: 'rules/Main.xlsx', branch: 'main', revision: 'b1' },
            { path: 'rules/Main.xlsx' }))
        // The head names the working copy in place of the later revision.
        expect(await screen.findByTestId('compare-revisions')).toHaveTextContent('user_workspace')
        push('COMPLETED')
        expect(await screen.findByText('selected_revision → user_workspace')).toBeInTheDocument()
    })

    it('tells the revision a revision of another branch parted at, and compares each file through it', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', branch: 'feature', base: 't1' })
        vi.mocked(getRevisionChanges).mockResolvedValueOnce({
            base: revisionOf('t1'),
            revision: null,
            common: revisionOf('c1'),
            files: CHANGED as RevisionChanges['files'],
            conflicts: ['rules/Main.xlsx'],
        })

        openPage()

        expect(await screen.findByTestId('compare-revisions-common')).toHaveTextContent('common_revision_note')
        // Whether a merge of both sides stops at conflicts, and at which files.
        expect(screen.getByTestId('compare-revisions-merge')).toHaveTextContent('merge_conflicts')
        expect(within(screen.getByTestId('changed-rules/Main.xlsx')).getByTestId('file-conflict')).toBeInTheDocument()
        expect(within(screen.getByTestId('changed-notes.txt')).queryByTestId('file-conflict')).toBeNull()
        await userEvent.click(screen.getByTestId('changed-rules/Main.xlsx'))

        const [next] = setSearchParams.mock.calls.at(-1)!
        expect(Object.fromEntries(next)).toEqual({
            projectId: 'p1',
            branch: 'feature',
            base: 't1',
            file: 'rules/Main.xlsx',
            common: 'c1',
        })
    })

    it('tells when a merge of a revision of another branch stops at no conflict', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', branch: 'feature', base: 't1' })
        vi.mocked(getRevisionChanges).mockResolvedValueOnce({
            base: revisionOf('t1'),
            revision: null,
            common: revisionOf('c1'),
            files: CHANGED as RevisionChanges['files'],
            conflicts: [],
        })

        openPage()

        expect(await screen.findByTestId('compare-revisions-merge')).toHaveTextContent('merge_no_conflicts')
        expect(screen.queryByTestId('file-conflict')).toBeNull()
    })

    it('compares a workbook of the working copy with a revision of another branch as a pull request does', async () => {
        searchParams = new URLSearchParams({
            projectId: 'p1',
            branch: 'feature',
            base: 't1',
            common: 'c1',
            file: 'rules/Main.xlsx',
        })
        vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')
        vi.mocked(getRevisionChanges).mockResolvedValueOnce({
            base: revisionOf('t1'),
            revision: null,
            common: revisionOf('c1'),
            files: CHANGED as RevisionChanges['files'],
            conflicts: [],
        })

        openPage()

        // What the working copy changed since the revision both histories parted at, and no views to pick.
        await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
            { path: 'rules/Main.xlsx', branch: 'feature', revision: 'c1' },
            { path: 'rules/Main.xlsx' }))
        expect(screen.queryByTestId('compare-conflict-view')).toBeNull()
        // The head names the revision the file is compared from, the one both histories parted at.
        expect(await screen.findByTestId('compare-revisions')).toHaveTextContent('c1')
        push('COMPLETED')
        expect(await screen.findByText('common_revision → user_workspace')).toBeInTheDocument()
    })

    it('compares a workbook both branches changed, as Sync names them, as your version and theirs from the base',
        async () => {
        // Sync names the branches: the other one as the base, yours as the later revision; the changes tell their
        // last revisions and the one both parted at.
            searchParams = new URLSearchParams({
                projectId: 'p1',
                branch: 'main',
                base: 'feature',
                revision: 'main',
                file: 'rules/Main.xlsx',
            })
            vi.mocked(getRevisionChanges).mockResolvedValueOnce({
                base: revisionOf('t1'),
                revision: revisionOf('w2'),
                common: revisionOf('c1'),
                files: CHANGED as RevisionChanges['files'],
                conflicts: ['rules/Main.xlsx'],
            })
            vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

            openPage()

            // Your version, their version, and the revision both were made from.
            await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
                { path: 'rules/Main.xlsx', branch: 'main', revision: 'w2' },
                { path: 'rules/Main.xlsx', branch: 'main', revision: 't1' },
                { path: 'rules/Main.xlsx', branch: 'main', revision: 'c1' }))
            expect(getRevisionChanges).toHaveBeenCalledWith('p1', 'main', 'feature')
            const head = screen.getByTestId('compare-revisions-head')
            expect(within(head).getByTestId('compare-revisions')).toHaveTextContent('c1')
            expect(within(head).getByTestId('compare-revisions')).toHaveTextContent('w2')
            // The file both changed in the same parts is marked as a possible conflict.
            expect(within(head).getByTestId('file-conflict')).toBeInTheDocument()
        })

    it('compares a workbook their branch brings into yours with your version, the earlier side, first', async () => {
        // Sync receiving names your branch as the base and theirs as the later revision.
        searchParams = new URLSearchParams({
            projectId: 'p1',
            branch: 'feature',
            base: 'main',
            revision: 'feature',
            file: 'rules/Main.xlsx',
            yours: 'earlier',
        })
        vi.mocked(getRevisionChanges).mockResolvedValueOnce({
            base: revisionOf('t1'),
            revision: revisionOf('w2'),
            common: revisionOf('c1'),
            files: CHANGED as RevisionChanges['files'],
            conflicts: ['rules/Main.xlsx'],
        })
        vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
            { path: 'rules/Main.xlsx', branch: 'feature', revision: 't1' },
            { path: 'rules/Main.xlsx', branch: 'feature', revision: 'w2' },
            { path: 'rules/Main.xlsx', branch: 'feature', revision: 'c1' }))
    })

    it('reads a workbook the address names without its change as the changes tell what became of it', async () => {
        // Sync names no change: the workbook the later side deleted is read as absent there, not at that revision.
        searchParams = new URLSearchParams({
            projectId: 'p1',
            branch: 'main',
            base: 'feature',
            revision: 'main',
            file: 'rules/Old.xlsx',
        })
        vi.mocked(getRevisionChanges).mockResolvedValueOnce({
            base: revisionOf('t1'),
            revision: revisionOf('w2'),
            common: revisionOf('c1'),
            files: CHANGED as RevisionChanges['files'],
            conflicts: ['rules/Old.xlsx'],
        })
        vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
            { path: 'rules/Old.xlsx', absent: true },
            { path: 'rules/Old.xlsx', branch: 'main', revision: 't1' },
            { path: 'rules/Old.xlsx', branch: 'main', revision: 'c1' }))
    })

    it('reads a workbook the revision both histories parted at does not hold as an added one', async () => {
        searchParams = new URLSearchParams({
            projectId: 'p1',
            branch: 'feature',
            base: 't1',
            common: 'c1',
            file: 'rules/New.xlsx',
            change: 'added',
        })
        vi.mocked(startProjectComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startProjectComparison).toHaveBeenCalledWith('p1',
            { path: 'rules/New.xlsx', absent: true },
            { path: 'rules/New.xlsx' }))
    })

    it('reads a text of another branch from the revision both histories parted at', async () => {
        searchParams = new URLSearchParams({
            projectId: 'p1',
            branch: 'feature',
            base: 't1',
            common: 'c1',
            file: 'rules.xml',
        })

        openPage()

        await userEvent.click(await screen.findByTestId('text-versions'))
        await waitFor(() => expect(getFileText).toHaveBeenCalledWith('p1', 'rules.xml', 'c1'))
        expect(getFileText).toHaveBeenCalledWith('p1', 'rules.xml', undefined)
        expect(getFileText).not.toHaveBeenCalledWith('p1', 'rules.xml', 't1')
        expect(startProjectComparison).not.toHaveBeenCalled()
    })

    it('compares a conflicted workbook with its base, and its two versions on request', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/Main.xlsx' })
        vi.mocked(startConflictComparison)
            .mockResolvedValueOnce('cmp-1')
            .mockResolvedValueOnce('cmp-2')
            .mockResolvedValueOnce('cmp-3')

        openPage()

        // The three versions side by side are what the window shows first; the comparisons of two versions are a
        // click away.
        await waitFor(() => expect(startConflictVersionsComparison).toHaveBeenCalledWith('p1', 'rules/Main.xlsx'))
        expect(screen.queryByTestId('compare-files')).toBeNull()
        expect([...screen.getByTestId('compare-conflict-view').querySelectorAll('button')]
            .map(button => [button.textContent, button.getAttribute('aria-pressed')]))
            .toEqual([
                ['view_all_versions', 'true'],
                ['view_your_changes', 'false'],
                ['view_their_changes', 'false'],
                ['view_versions', 'false']
            ])
        expect(document.title).toBe('file_title')

        await userEvent.click(screen.getByText('view_their_changes'))
        await waitFor(() => expect(startConflictComparison)
            .toHaveBeenCalledWith('p1', 'rules/Main.xlsx', 'base', 'theirs'))
        await waitFor(() => expect(dropComparison).toHaveBeenCalledWith('cmp-0'))

        await screen.findByTestId('compare-tree')
        push('COMPLETED')

        expect(await screen.findByText('Rules')).toBeInTheDocument()
        // There is nothing to pick here, so there is nowhere to go back to.
        expect(screen.queryByTestId('compare-back')).toBeNull()
        // The two sides are versions of the merge, not a first and a second file.
        expect(screen.getByText('base_version → their_version')).toBeInTheDocument()
        await userEvent.click(screen.getByText('view_sides'))

        await userEvent.click(screen.getByText('view_your_changes'))

        await waitFor(() => expect(startConflictComparison)
            .toHaveBeenLastCalledWith('p1', 'rules/Main.xlsx', 'base', 'ours'))
        // The comparison of the view left is let go.
        await waitFor(() => expect(dropComparison).toHaveBeenCalledWith('cmp-1'))
        expect(screen.getByText('your_version')).toBeInTheDocument()
        // Your version stands left of the base, where it stands in every view, though the comparison starts from the
        // base.
        expect(paneOrder()).toEqual(['compare-pane-second', 'compare-pane-first'])

        await userEvent.click(screen.getByText('view_versions'))

        await waitFor(() => expect(startConflictComparison)
            .toHaveBeenLastCalledWith('p1', 'rules/Main.xlsx', 'ours', 'theirs'))
        await waitFor(() => expect(dropComparison).toHaveBeenCalledWith('cmp-2'))
        expect(screen.getByText('their_version')).toBeInTheDocument()
        expect(screen.queryByText('base_version')).toBeNull()
        expect(paneOrder()).toEqual(['compare-pane-first', 'compare-pane-second'])
    })

    it('lets go of a comparison that answers after another view was picked', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/Main.xlsx' })
        let answerFirst: (id: string) => void = () => undefined
        vi.mocked(startConflictVersionsComparison).mockImplementationOnce(() => new Promise(resolve => {
            answerFirst = resolve
        }))
        vi.mocked(startConflictComparison).mockResolvedValueOnce('cmp-2')

        openPage()
        await waitFor(() => expect(startConflictVersionsComparison).toHaveBeenCalledTimes(1))
        await userEvent.click(screen.getByText('view_versions'))
        await waitFor(() => expect(startConflictComparison).toHaveBeenCalledTimes(1))

        act(() => answerFirst('cmp-1'))

        // Nobody shows the comparison of the view left, so it is let go as soon as it answers.
        await waitFor(() => expect(dropComparison).toHaveBeenCalledWith('cmp-1'))
        await waitFor(() => expect(subscribe).toHaveBeenLastCalledWith(
            '/user/topic/compare/cmp-2/status', expect.any(Function)))
    })

    it('shows the comparison started last for a view picked again before its first comparison answers', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/Main.xlsx' })
        let answerFirst: (id: string) => void = () => undefined
        vi.mocked(startConflictVersionsComparison)
            .mockImplementationOnce(() => new Promise(resolve => {
                answerFirst = resolve
            }))
            .mockResolvedValueOnce('cmp-3')
        vi.mocked(startConflictComparison).mockResolvedValueOnce('cmp-2')

        openPage()
        await waitFor(() => expect(startConflictVersionsComparison).toHaveBeenCalledTimes(1))
        await userEvent.click(screen.getByText('view_versions'))
        await waitFor(() => expect(startConflictComparison).toHaveBeenCalledTimes(1))
        await userEvent.click(screen.getByText('view_all_versions'))
        await waitFor(() => expect(subscribe).toHaveBeenLastCalledWith(
            '/user/topic/compare/cmp-3/status', expect.any(Function)))

        act(() => answerFirst('cmp-1'))

        // The view is the one first shown, but the first comparison of it is let go unseen.
        await waitFor(() => expect(dropComparison).toHaveBeenCalledWith('cmp-1'))
        expect(subscribe).not.toHaveBeenCalledWith('/user/topic/compare/cmp-1/status', expect.any(Function))
        expect(dropComparison).not.toHaveBeenCalledWith('cmp-3')
    })

    it('reads a table of a conflict in three columns, your version, the base and theirs, side by side only', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/Main.xlsx' })

        openPage()
        await waitFor(() => expect(subscribe).toHaveBeenCalled())
        push('COMPLETED')
        await userEvent.click(await screen.findByText('Datatype Person'))

        await waitFor(() => expect(getConflictComparisonTable).toHaveBeenCalledWith('cmp-0', '0-0'))
        expect(getComparisonTable).not.toHaveBeenCalled()
        expect(await screen.findByTestId('compare-pane-yours')).toHaveTextContent('double')
        expect(screen.getByTestId('compare-pane-base')).toHaveTextContent('int')
        expect(screen.getByTestId('compare-pane-theirs')).toHaveTextContent('name')
        // One table would hold two changes of a cell, so the versions are not drawn as one.
        expect(screen.queryByTestId('compare-view')).toBeNull()
    })

    it('offers no three columns for a text, which is read two versions at a time', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules.xml' })

        openPage()

        await waitFor(() => expect(screen.getByText('view_all_versions')).toBeDisabled())
        expect(startConflictVersionsComparison).not.toHaveBeenCalled()
    })

    it('compares with the base the version of a branch that kept a file the other deleted', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/Main.xlsx' })
        vi.mocked(getConflictFileVersions).mockResolvedValue({ base: true, ours: true, theirs: false })
        vi.mocked(startConflictComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startConflictComparison)
            .toHaveBeenCalledWith('p1', 'rules/Main.xlsx', 'base', 'ours'))
        expect(screen.getByTestId('compare-conflict-head')).toHaveTextContent('file_status: status_deleted')
        // A view that needs their version cannot be picked.
        expect(screen.getByText('view_their_changes')).toBeDisabled()
        expect(screen.getByText('view_versions')).toBeDisabled()
    })

    it('compares the two versions alone when the base does not hold the file', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/Main.xlsx' })
        vi.mocked(getConflictFileVersions).mockResolvedValue({ base: false, ours: true, theirs: true })
        vi.mocked(startConflictComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startConflictComparison)
            .toHaveBeenCalledWith('p1', 'rules/Main.xlsx', 'ours', 'theirs'))
        expect(screen.getByText('view_their_changes')).toBeDisabled()
        expect(screen.getByText('view_your_changes')).toBeDisabled()
    })

    it('compares the two versions when it cannot tell which versions hold the file', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/Main.xlsx' })
        vi.mocked(getConflictFileVersions).mockRejectedValue(new Error('No conflict'))
        vi.mocked(startConflictComparison).mockResolvedValue('cmp-1')

        openPage()

        await waitFor(() => expect(startConflictComparison)
            .toHaveBeenCalledWith('p1', 'rules/Main.xlsx', 'ours', 'theirs'))
    })

    it('names the conflicted file and what the merge did to it', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'Project/rules/Main.xlsx' })
        vi.mocked(startConflictComparison).mockResolvedValue('cmp-1')

        openPage()

        // The window is opened away from the screen that asked for it, so it says which file this is.
        const head = await screen.findByTestId('compare-conflict-head')
        expect(head).toHaveTextContent('file_name: Main.xlsx')
        await waitFor(() => expect(head).toHaveTextContent('file_status: status_modified'))
    })

    it('says that one of the versions no longer holds the file', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'Project/rules/Main.xlsx' })
        vi.mocked(getConflictFileVersions).mockResolvedValue({ base: false, ours: true, theirs: false })

        openPage()

        expect(await screen.findByTestId('compare-conflict-deleted')).toBeInTheDocument()
        expect(screen.getByTestId('compare-conflict-head')).toHaveTextContent('file_status: status_deleted')
        // There is nothing to put the surviving version against, so nothing is compared.
        expect(startConflictComparison).not.toHaveBeenCalled()
    })

    it('reads a conflicted file that is not a workbook line by line', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/notes.txt' })
        vi.mocked(getConflictFileText).mockImplementation(async (_project, _path, side) => `a=${side}\n`)

        openPage()

        fireEvent.click(await screen.findByTestId('text-versions'))
        // The base is read first, so the diff reads as what their branch changed.
        expect(getConflictFileText).toHaveBeenNthCalledWith(1, 'p1', 'rules/notes.txt', 'base')
        expect(getConflictFileText).toHaveBeenNthCalledWith(2, 'p1', 'rules/notes.txt', 'theirs')
        expect(screen.getByTestId('compare-conflict-head')).toHaveTextContent('status_modified')
        expect(screen.getByTestId('text-versions')).toHaveAttribute('data-second-on-left', 'false')

        await userEvent.click(screen.getByText('view_versions'))
        fireEvent.click(screen.getByTestId('text-versions'))

        // Your version is compared with theirs; theirs was read already, so only yours is read.
        expect(getConflictFileText).toHaveBeenNthCalledWith(3, 'p1', 'rules/notes.txt', 'ours')
        expect(getConflictFileText).toHaveBeenCalledTimes(3)
        expect(screen.getByTestId('text-versions')).toHaveAttribute('data-second-on-left', 'false')

        await userEvent.click(screen.getByText('view_your_changes'))
        fireEvent.click(screen.getByTestId('text-versions'))

        // The versions of a conflict do not change: a view of versions read already reads none again. Your version is
        // shown on the left of the base.
        expect(getConflictFileText).toHaveBeenCalledTimes(3)
        expect(screen.getByTestId('text-versions')).toHaveAttribute('data-second-on-left', 'true')
        // A file of that kind is never handed to the comparison of workbooks.
        expect(startConflictComparison).not.toHaveBeenCalled()
    })

    it('reads a version again that could not be read', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/notes.txt' })
        vi.mocked(getConflictFileText)
            .mockRejectedValueOnce(new Error('The merge is over'))
            .mockImplementation(async (_project, _path, side) => `a=${side}\n`)

        openPage()
        fireEvent.click(await screen.findByTestId('text-versions'))
        await waitFor(() => expect(getConflictFileText).toHaveBeenCalledTimes(2))
        fireEvent.click(screen.getByTestId('text-versions'))

        // The base failed and is read again; their version was read and is not.
        await waitFor(() => expect(getConflictFileText).toHaveBeenCalledTimes(3))
        expect(getConflictFileText).toHaveBeenLastCalledWith('p1', 'rules/notes.txt', 'base')
    })

    it('does not read a file line by line when one of the versions no longer holds it', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/notes.txt' })
        vi.mocked(getConflictFileVersions).mockResolvedValue({ base: false, ours: true, theirs: false })

        openPage()

        expect(await screen.findByTestId('compare-conflict-deleted')).toBeInTheDocument()
        expect(screen.queryByTestId('text-versions')).not.toBeInTheDocument()
    })

    it('offers the equal elements in a window that has no files to pick', async () => {
        searchParams = new URLSearchParams({ projectId: 'p1', conflict: 'rules/Main.xlsx' })
        vi.mocked(startConflictComparison).mockResolvedValue('cmp-1')

        openPage()
        await waitFor(() => expect(subscribe).toHaveBeenCalled())
        push('COMPLETED')

        // The control heads the list of elements, because the files it usually stands next to are not here.
        const equal = await screen.findByTestId('compare-show-equal-elements')
        expect(screen.queryByText('Datatype Address')).toBeNull()
        await userEvent.click(equal)
        expect(screen.getByText('Datatype Address')).toBeInTheDocument()
    })

    it('leaves out the tables that differ in formatting only, and marks them once they are asked for', async () => {
        vi.mocked(getComparison).mockResolvedValue({
            ...COMPARISON,
            sheets: [{
                ...COMPARISON.sheets[0]!,
                children: [
                    { id: '0-0', name: 'Datatype Person', type: 'table', status: 'changed' },
                    { id: '0-1', name: 'Datatype Address', type: 'table', status: 'changed', formattingOnly: true },
                ],
            }],
        })
        vi.mocked(getComparisonTable).mockResolvedValue({ ...TABLE, formattingChanged: true })
        openPage()
        await startComparison()
        push('COMPLETED')

        await userEvent.click(await screen.findByText('Datatype Person'))
        await screen.findByTestId('compare-combined')
        expect(screen.queryByText('Datatype Address')).toBeNull()
        // The table picked changed its formatting as well, which is not told either.
        expect(screen.queryByTestId('compare-formatting-changed')).toBeNull()
        // Something else differs, so nothing is said of the formatting.
        expect(screen.queryByTestId('compare-only-formatting')).toBeNull()

        await userEvent.click(screen.getByTestId('compare-back'))
        await userEvent.click(screen.getByTestId('compare-show-formatting-changes'))
        await startComparison()
        push('COMPLETED')

        await userEvent.click(await screen.findByText('Datatype Person'))
        expect(screen.getByText('Datatype Address')).toBeInTheDocument()
        expect(await screen.findByTestId('compare-formatting-changed')).toBeInTheDocument()
    })

    it('says that only the formatting differs, and shows it when asked to', async () => {
        vi.mocked(getComparison).mockResolvedValue({
            ...COMPARISON,
            sheets: [{
                ...COMPARISON.sheets[0]!,
                children: [
                    { id: '0-0', name: 'Datatype Person', type: 'table', status: 'changed', formattingOnly: true },
                    { id: '0-1', name: 'Datatype Address', type: 'table', status: 'equal' },
                ],
            }],
        })
        openPage()
        await startComparison()
        push('COMPLETED')

        expect(await screen.findByTestId('compare-only-formatting')).toHaveTextContent('only_formatting')
        expect(screen.queryByText('Datatype Person')).toBeNull()

        await userEvent.click(screen.getByTestId('compare-only-formatting-show'))

        expect(screen.getByText('Datatype Person')).toBeInTheDocument()
        expect(screen.queryByTestId('compare-only-formatting')).toBeNull()
    })

    it('lists only the elements that differ, and the equal ones when they were asked for', async () => {
        openPage()
        await startComparison()
        push('COMPLETED')

        expect(await screen.findByText('Datatype Person')).toBeInTheDocument()
        expect(screen.queryByText('Datatype Address')).toBeNull()

        await userEvent.click(screen.getByTestId('compare-back'))
        // The files that were compared are gone, so the pair that is picked now is the pair compared.
        expect(screen.getByTestId('compare-file-list')).toBeEmptyDOMElement()
        await userEvent.click(screen.getByTestId('compare-show-equal-elements'))
        await startComparison()
        push('COMPLETED')

        expect(await screen.findByText('Datatype Address')).toBeInTheDocument()
    })

    it('draws the two versions as one table, and side by side when that is asked for', async () => {
        openPage()
        await startComparison()
        push('COMPLETED')
        await screen.findByText('Rules')

        // One table is how a comparison reads unless the reader says otherwise.
        expect(screen.getByTestId('compare-pane-combined')).toBeInTheDocument()
        expect(screen.queryByTestId('compare-pane-first')).toBeNull()

        await userEvent.click(screen.getByText('view_sides'))

        expect(screen.getByTestId('compare-pane-first')).toBeInTheDocument()
        expect(screen.queryByTestId('compare-pane-combined')).toBeNull()
    })

    it('lets the comparison go when the window is left, and only once', async () => {
        const page = openPage()
        await startComparison()
        push('COMPLETED')
        await screen.findByText('Rules')

        page.unmount()

        // The window may be closed or left for another page; the comparison is put down either way.
        await waitFor(() => expect(dropComparison).toHaveBeenCalledWith('cmp-1'))
        act(() => {
            window.dispatchEvent(new Event('pagehide'))
        })
        expect(dropComparison).toHaveBeenCalledTimes(1)
    })

    it('goes back to the files and lets the comparison go', async () => {
        openPage()
        await startComparison()
        push('COMPLETED')
        await screen.findByText('Rules')

        await userEvent.click(screen.getByTestId('compare-back'))

        expect(dropComparison).toHaveBeenCalledWith('cmp-1')
        expect(screen.getByTestId('compare-files')).toBeInTheDocument()
        expect(screen.queryByTestId('compare-tree')).toBeNull()
    })

    it('reads the two sides of the element that is picked', async () => {
        openPage()
        await startComparison()
        push('COMPLETED')
        await userEvent.click(await screen.findByText('view_sides'))

        await userEvent.click(await screen.findByText('Datatype Person'))

        await waitFor(() => expect(getComparisonTable).toHaveBeenCalledWith('cmp-1', '0-0'))
        const first = await screen.findByTestId('compare-pane-first')
        // The row that differs is shown with the row beside it until the equal rows are asked for.
        expect(first).toHaveTextContent('int')
        expect(first).toHaveTextContent('name')
        expect(first).not.toHaveTextContent('zip')

        await userEvent.click(screen.getByTestId('compare-show-equal-rows'))
        await waitFor(() => expect(screen.getByTestId('compare-pane-first')).toHaveTextContent('zip'))
    })

    it('reads a comparison that was over before the screen was listening', async () => {
        openPage()
        await startComparison()

        // No status arrives: the comparison had finished by the time the screen subscribed.
        expect(await screen.findByText('Rules')).toBeInTheDocument()
        expect(getComparison).toHaveBeenCalledWith('cmp-1')
    })

    it('waits for the comparison that is still running', async () => {
        // A comparison that has not finished answers that it is not ready, however often it is asked.
        vi.mocked(getComparison).mockRejectedValue(stillRunning())
        openPage()
        await startComparison()
        await waitFor(() => expect(getComparison).toHaveBeenCalledWith('cmp-1'))
        expect(screen.queryByTestId('compare-error')).toBeNull()
        expect(screen.queryByText('Rules')).toBeNull()

        vi.mocked(getComparison).mockResolvedValue(COMPARISON)
        push('COMPLETED')

        expect(await screen.findByText('Rules')).toBeInTheDocument()
    })

    it('says why the files could not be compared', async () => {
        // While the comparison runs it has no result to give; then it says it could not be made.
        vi.mocked(getComparison).mockRejectedValue(stillRunning())
        openPage()
        await startComparison()

        push('{"status":"ERROR","message":"Cannot read the file"}')

        expect(await screen.findByTestId('compare-error')).toHaveTextContent('Cannot read the file')
        // The reason takes the place the elements would have been listed in.
        expect(screen.queryByText('Rules')).toBeNull()
    })

    it('says why the comparison could not be started, without leaving the files', async () => {
        vi.mocked(startFileComparison).mockRejectedValueOnce(new Error('Only Excel files can be compared.'))
        openPage()

        pickFiles()
        await waitFor(() => expect(screen.getByTestId('compare-start')).not.toBeDisabled())
        await userEvent.click(screen.getByTestId('compare-start'))

        expect(await screen.findByTestId('compare-error')).toHaveTextContent('Only Excel files can be compared.')
        expect(screen.getByTestId('compare-files')).toBeInTheDocument()
    })

    it('lists the picked files and lets one of them go', async () => {
        openPage()

        pickFiles()

        expect(await screen.findByText('first.xlsx')).toBeInTheDocument()
        expect(screen.getByText('second.xlsx')).toBeInTheDocument()

        await userEvent.click(screen.getAllByTestId('compare-file-clear')[0]!)

        expect(screen.queryByText('first.xlsx')).toBeNull()
        expect(screen.getByText('second.xlsx')).toBeInTheDocument()
        expect(screen.getByTestId('compare-start')).toBeDisabled()
    })

    it('hides the list of elements and brings it back', async () => {
        openPage()
        await startComparison()
        push('COMPLETED')
        await screen.findByText('Rules')

        await userEvent.click(screen.getByTestId('compare-tree-hide'))

        // The control that brings the list back heads the first file, so it is never out of reach,
        // and the way back to the files goes with it rather than hiding with the list.
        expect(await screen.findByTestId('compare-tree-show')).toBeInTheDocument()
        expect(screen.queryByTestId('compare-tree-hide')).toBeNull()
        expect(screen.getByTestId('compare-back')).toBeInTheDocument()

        await userEvent.click(screen.getByTestId('compare-tree-show'))

        expect(await screen.findByTestId('compare-tree-hide')).toBeInTheDocument()
        expect(screen.getByText('Rules')).toBeInTheDocument()
    })

    it('releases the comparison when the window is closed', async () => {
        openPage()
        await startComparison()

        act(() => {
            window.dispatchEvent(new Event('pagehide'))
        })

        expect(dropComparison).toHaveBeenCalledWith('cmp-1')
    })
})
