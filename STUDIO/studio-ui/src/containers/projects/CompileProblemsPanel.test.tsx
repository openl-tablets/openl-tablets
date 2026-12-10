import { fireEvent, render as renderBare, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { CompileProblemsPanel } from './CompileProblemsPanel'
import { ProjectStatus } from '../../constants/project'
import type { Project } from '../../types/projects'
import type { ProjectCompileStatus, ProjectStatusDetailedMessage } from '../../services/projectStatus'

vi.mock('../../services/projectStatus', async importOriginal => ({
    ...(await importOriginal<typeof import('../../services/projectStatus')>()),
    subscribeProjectStatus: () => ({ unsubscribe: () => {} }),
}))

vi.mock('react-i18next', () => ({
    useTranslation: () => ({
        t: (key: string, values?: Record<string, unknown>) => (values ? `${key}:${Object.values(values).join(',')}` : key),
    }),
}))

const navigate = vi.fn()
vi.mock('react-router', async importOriginal => ({
    ...(await importOriginal<typeof import('react-router')>()),
    useNavigate: () => navigate,
}))

/** The panel sends the reader to a table, so it is drawn where a route can be followed. */
const render = (element: React.ReactElement) => renderBare(<MemoryRouter>{element}</MemoryRouter>)

const base: Project = {
    id: 'p1',
    name: 'Proj',
    branch: 'main',
    comment: '',
    modifiedAt: '',
    modifiedBy: '',
    repository: 'design',
    revision: '',
    status: ProjectStatus.Opened,
}

const status = (
    items: ProjectStatusDetailedMessage[],
    compileState?: ProjectCompileStatus['compileState']
): ProjectCompileStatus => ({
    compileState: compileState ?? (items.some(item => item.severity === 'ERROR') ? 'errors' : 'warnings'),
    compilation: {
        messages: {
            total: items.length,
            errors: items.filter(item => item.severity === 'ERROR').length,
            warnings: items.filter(item => item.severity === 'WARN').length,
            items,
        },
    },
})

/** The fold and the height are remembered in the browser; each test starts from its own, empty memory. */
const stubStorage = () => {
    const store: Record<string, string> = {}
    vi.stubGlobal('localStorage', {
        getItem: (key: string) => store[key] ?? null,
        setItem: (key: string, value: string) => { store[key] = value },
        removeItem: (key: string) => { delete store[key] },
    })
}

describe('CompileProblemsPanel', () => {
    beforeEach(() => {
        stubStorage()
    })

    it('does not exist for a project without errors or warnings', () => {
        render(<CompileProblemsPanel project={{ ...base, status: ProjectStatus.Closed }} />)

        expect(screen.queryByTestId('compile-problems')).toBeNull()
    })

    it('counts the errors and warnings in the header and lists the messages below', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([
                    { id: 1, severity: 'ERROR', summary: 'Broken table syntax', stacktrace: false },
                    { id: 2, severity: 'WARN', summary: 'Deprecated spreadsheet pattern', stacktrace: false },
                ]),
            }}
        />)

        // The counts are bare numbers beside their icons — no labels.
        expect(screen.getByTestId('compile-problems-errors')).toHaveTextContent('1')
        expect(screen.getByTestId('compile-problems-warnings')).toHaveTextContent('1')
        expect(screen.getByText('Broken table syntax')).toBeInTheDocument()
        expect(screen.getByText('Deprecated spreadsheet pattern')).toBeInTheDocument()
        // Messages carry no links yet.
        expect(screen.queryByRole('link')).toBeNull()
    })

    it('names the key and the file a localization problem is in, which its text does not repeat', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([
                    {
                        id: 3,
                        severity: 'WARN',
                        summary: 'A brace is left open.',
                        stacktrace: false,
                        location: { type: 'localization', path: 'i18n/message_fr.properties', line: 2, key: 'greeting', language: 'fr' },
                    },
                    {
                        id: 4,
                        severity: 'WARN',
                        summary: '1 key is not translated into French.',
                        stacktrace: false,
                        location: { type: 'localization', path: 'i18n/message_fr.properties', line: 1, language: 'fr' },
                    },
                ]),
            }}
        />)

        expect(screen.getByTestId('compile-message-3-place')).toHaveTextContent('greeting · message_fr.properties:')
        // A problem of the whole file is named by the file alone.
        expect(screen.getByTestId('compile-message-4-place')).toHaveTextContent('message_fr.properties:')
    })

    it('shows only the badge of a severity the project has', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([{ id: 1, severity: 'WARN', summary: 'One warning', stacktrace: false }]),
            }}
        />)

        expect(screen.queryByTestId('compile-problems-errors')).toBeNull()
        expect(screen.getByTestId('compile-problems-warnings')).toHaveTextContent('1')
    })

    it('folds by its header, keeping the counts in view, and remembers the fold', () => {
        const project = {
            ...base,
            compileStatus: status([{ id: 1, severity: 'ERROR', summary: 'Broken table syntax', stacktrace: false }]),
        }
        const { unmount } = render(<CompileProblemsPanel project={project} />)

        fireEvent.click(screen.getByTestId('compile-problems-header'))

        expect(screen.queryByText('Broken table syntax')).toBeNull()
        expect(screen.getByTestId('compile-problems-errors')).toHaveTextContent('1')

        // The fold survives leaving the screen.
        unmount()
        render(<CompileProblemsPanel project={project} />)
        expect(screen.queryByText('Broken table syntax')).toBeNull()

        fireEvent.click(screen.getByTestId('compile-problems-header'))
        expect(screen.getByText('Broken table syntax')).toBeInTheDocument()
    })

    it('lists every message, and expands a long one', () => {
        const longSummary = `${'Long warning text '.repeat(20)}\nline 2\nline 3\nline 4\nline 5`
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status(Array.from({ length: 12 }, (_, index) => ({
                    id: index + 1,
                    severity: 'WARN' as const,
                    summary: index === 0 ? longSummary : `Warning ${index + 1}`,
                    stacktrace: false,
                }))),
            }}
        />)

        // Not laid out, the list draws every message: it draws those in sight alone only where it can measure them
        expect(screen.getByText('Warning 12')).toBeInTheDocument()
        expect(screen.getByTestId('compile-message-1').textContent).not.toContain('line 5')

        fireEvent.click(screen.getByRole('button', { name: 'browser.compile.show_more_text' }))
        expect(screen.getByTestId('compile-message-1').textContent).toContain('line 5')

        fireEvent.click(screen.getByRole('button', { name: 'browser.compile.show_less' }))
        expect(screen.getByTestId('compile-message-1').textContent).not.toContain('line 5')
    })

    it('opens the table a problem was raised against, without asking the server for it', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([{
                    id: 7,
                    severity: 'ERROR' as const,
                    summary: 'Identifier is not found',
                    stacktrace: false,
                    location: {
                        type: 'table' as const,
                        id: 'table-9',
                        name: 'Greeting',
                        module: 'Bank Rating',
                        projectId: 'p9',
                    },
                }], 'errors'),
            }}
        />)

        fireEvent.click(screen.getByTestId('compile-message-7'))

        // The message carried the project, the module and the table, so nothing had to be asked for.
        expect(navigate).toHaveBeenCalledWith('/projects/p9/modules/Bank%20Rating?table=table-9')
    })

    it('opens a table of a dependency downloaded from the Maven repository there, by its id', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([{
                    id: 7,
                    severity: 'WARN' as const,
                    summary: 'Deprecated function',
                    stacktrace: false,
                    location: {
                        type: 'table' as const,
                        id: 'table-9',
                        module: 'Offer Configuration',
                        project: 'Offer API',
                        projectId: 'maven:com.example:offer-api:26.100.0',
                        cell: 'B46',
                    },
                }], 'warnings'),
            }}
        />)

        fireEvent.click(screen.getByTestId('compile-message-7'))

        // Not the project being compiled: the downloaded one the table is written in
        expect(navigate).toHaveBeenCalledWith(
            '/maven/com.example/offer-api/26.100.0/modules/Offer%20Configuration?table=table-9&errorCell=B46')
    })

    it('opens no place of a dependency that cannot be opened', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([{
                    id: 7,
                    severity: 'WARN' as const,
                    summary: 'Deprecated function',
                    stacktrace: false,
                    location: { type: 'table' as const, id: 'table-9', module: 'Offer Configuration', project: 'Offer API' },
                }], 'warnings'),
            }}
        />)

        fireEvent.click(screen.getByTestId('compile-message-7'))

        expect(navigate).not.toHaveBeenCalled()
    })

    it('sends the reader to the cell the problem was raised against', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([{
                    id: 7,
                    severity: 'ERROR' as const,
                    summary: 'Identifier is not found',
                    stacktrace: false,
                    location: {
                        type: 'table' as const,
                        id: 'table-9',
                        module: 'Bank Rating',
                        cell: 'D101',
                    },
                }], 'errors'),
            }}
        />)

        fireEvent.click(screen.getByTestId('compile-message-7'))

        // The table opens with that cell marked, the way the old editor marked it, in the project compiled: a message
        // raised in it names no project.
        expect(navigate).toHaveBeenCalledWith('/projects/p1/modules/Bank%20Rating?table=table-9&errorCell=D101')
    })

    it('opens the line of the file a problem points to', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([{
                    id: 7,
                    severity: 'ERROR' as const,
                    summary: 'A value of the front matter must be text or a list',
                    stacktrace: false,
                    location: {
                        type: 'module' as const,
                        name: 'Rates',
                        projectId: 'p9',
                        path: 'rules/Rates/Folder/unread.md',
                        line: 3,
                    },
                }], 'errors'),
            }}
        />)

        fireEvent.click(screen.getByTestId('compile-message-7'))

        // A file that holds no table is fixed on the page of the project, on the line the problem points to.
        expect(navigate).toHaveBeenCalledWith('/projects/p9?file=rules%2FRates%2FFolder%2Funread.md&line=3')
    })

    it('opens the line of the Markdown file a format error of a cell is about', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([{
                    id: 7,
                    severity: 'ERROR' as const,
                    summary: 'The row has more cells than the first row of the table',
                    stacktrace: false,
                    location: {
                        type: 'table' as const,
                        id: 'table-9',
                        module: 'Main',
                        projectId: 'p9',
                        cell: 'B3',
                        path: 'rules/Main/salute.md',
                        line: 9,
                    },
                }], 'errors'),
            }}
        />)

        fireEvent.click(screen.getByTestId('compile-message-7'))

        // Only the text of the file tells why the row is wrong: the cell of the table drawn from it does not.
        expect(navigate).toHaveBeenCalledWith('/projects/p9?file=rules%2FMain%2Fsalute.md&line=9')
    })

    it('keeps the reader where they are while a module is being compiled', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([{
                    id: 8,
                    severity: 'ERROR' as const,
                    summary: 'Identifier is not found',
                    stacktrace: false,
                    location: { type: 'table' as const, id: 'table-9', module: 'Bank Rating' },
                }], 'compiling'),
            }}
        />)

        fireEvent.click(screen.getByTestId('compile-message-8'))

        // One module is compiled at a time; opening another would only queue behind the one running.
        expect(navigate).not.toHaveBeenCalled()
    })

    it('stands on the counts a running compilation reports, before it can say which messages they are', () => {
        // What a compilation tells about itself while it runs: how many problems, not which.
        const compiling: ProjectCompileStatus = {
            compileState: 'compiling',
            compilation: { messages: { total: 3, errors: 2, warnings: 1 } },
        }

        render(<CompileProblemsPanel project={{ ...base, compileStatus: compiling }} />)

        // The panel does not disappear under the reader for as long as the compilation lasts.
        expect(screen.getByTestId('compile-problems')).toBeInTheDocument()
        expect(screen.getByTestId('compile-problems-errors')).toHaveTextContent('2')
        expect(screen.getByTestId('compile-problems-warnings')).toHaveTextContent('1')
        expect(screen.queryByTestId('compile-problems-infos')).toBeNull()
    })

    it('counts the information messages and lists them as the server does, after the warnings', () => {
        render(<CompileProblemsPanel
            project={{
                ...base,
                compileStatus: status([
                    { id: 2, severity: 'WARN', summary: 'Deprecated spreadsheet pattern', stacktrace: false },
                    {
                        id: 1,
                        severity: 'INFO',
                        summary: "Datatype 'Discount' is not used in the current project.",
                        stacktrace: false,
                    },
                ]),
            }}
        />)

        expect(screen.getByTestId('compile-problems-warnings')).toHaveTextContent('1')
        expect(screen.getByTestId('compile-problems-infos')).toHaveTextContent('1')
        const listed = screen.getAllByTestId(/^compile-message-\d+$/).map(row => row.getAttribute('data-testid'))
        expect(listed).toEqual(['compile-message-2', 'compile-message-1'])
    })

    it('stands for a project whose compilation told information messages alone', () => {
        // What the total counts beside the errors and the warnings is told as information messages
        const compiling: ProjectCompileStatus = {
            compileState: 'compiling',
            compilation: { messages: { total: 2, errors: 0, warnings: 0 } },
        }

        render(<CompileProblemsPanel project={{ ...base, compileStatus: compiling }} />)

        expect(screen.getByTestId('compile-problems-infos')).toHaveTextContent('2')
        expect(screen.queryByTestId('compile-problems-warnings')).toBeNull()
    })
})
