import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { App } from 'antd'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { getProjectFiles, getProjects } from '../../services/repositories'
import { OverviewPanel, withProject } from './OverviewPanel'
import { ProjectStatus } from '../../constants/project'
import { getFileText, uploadFile, writeRootFile } from '../../services/files'
import { getProjectMigration, migrateProject } from '../../services/migration'
import type { Project } from '../../types/projects'
import { forgetWorkspaceReads } from '../../services/keptReads'

// Type without the per-keystroke delay: these forms render real antd and re-render on every character, so
// the default cadence dragged the descriptor-editing tests over the coverage build's timeout under load.
const user = userEvent.setup({ delay: null })

vi.mock('react-i18next', () => ({
    useTranslation: () => ({
        t: (key: string, opts?: { count?: number }) => (opts?.count !== undefined ? `${key}:${opts.count}` : key),
        i18n: { language: 'en', resolvedLanguage: 'en' },
    }),
}))

vi.mock('../../services/projectStatus', () => ({
    subscribeProjectStatus: () => ({ unsubscribe: () => {} }),
}))

// The declared text of the overview is read from (and written to) rules.xml; each test sets the file.
vi.mock('../../services/files', () => ({
    getFileText: vi.fn(),
    uploadFile: vi.fn().mockResolvedValue(undefined),
    writeRootFile: vi.fn().mockResolvedValue(undefined),
}))

const setRulesXml = (xml: string) => vi.mocked(getFileText).mockResolvedValue(xml)

/** The input behind the OpenAPI upload button — what a file is picked through. */
const fileInput = (): HTMLInputElement => {
    const input = document.querySelector('input[type="file"]')
    if (!(input instanceof HTMLInputElement)) {
        throw new Error('the OpenAPI upload input is not rendered')
    }
    return input
}

const openApiFile = () => new File(['{}'], 'spec.json', { type: 'application/json' })

vi.mock('../../services/repositories', () => ({
    // The Overview reads the files once: they say whether rules.xml is there, and offer the specifications.
    getProjectFiles: vi.fn().mockResolvedValue([
        { type: 'file', path: 'api/openapi.json' },
        { type: 'file', path: 'rules.xml' },
        { type: 'file', path: 'rules/Main.xlsx' },
    ]),
    getTagTypes: vi.fn().mockResolvedValue([]),
    // The projects of the own repository that the branch of the project holds, as the server tells them.
    getProjects: vi.fn().mockResolvedValue({ content: [{ name: 'Common Datatypes' }] }),
}))

// The projects the tree lists: the other repositories are offered from them, whatever branch they are on.
vi.mock('../../services/projectIndex', () => ({
    invalidateProjectIndex: vi.fn(),
    getProjectIndex: vi.fn().mockResolvedValue({
        projects: [
            { name: 'Rates', repository: 'shared', branch: 'release', status: 'CLOSED' },
            { name: 'Side Feature', repository: 'design', branch: 'side', status: 'CLOSED' },
            { name: 'Gone', repository: 'shared', branch: 'main', status: 'DELETED' },
        ],
        statuses: [],
        projectIndexHealth: {},
    }),
}))

vi.mock('../../services/migration', () => ({
    getProjectMigration: vi.fn().mockResolvedValue({
        rulesXml: { movableRootModules: [], migratable: false, newModules: [] },
        rulesDeploy: { migratable: false },
    }),
    migrateProject: vi.fn().mockResolvedValue(undefined),
    EMPTY_MIGRATION: {
        rulesXml: { movableRootModules: [], migratable: false, newModules: [] },
        rulesDeploy: { migratable: false },
    },
}))

const setMigration = (rulesXml: { movableRootModules: string[], migratable: boolean, newModules?: string[] }) =>
    vi.mocked(getProjectMigration).mockResolvedValue({
        rulesXml: { newModules: [], ...rulesXml },
        rulesDeploy: { migratable: false },
    })

const base: Project = {
    id: 'p1',
    name: 'Proj',
    branch: '',
    comment: '',
    modifiedAt: '',
    modifiedBy: '',
    repository: 'design',
    revision: '',
    status: ProjectStatus.Local,
}

/** The panel under test — a reload rerenders this same element with a bumped token. */
const panel = (project: Project, { repoType, reloadToken = 0 }: { repoType?: string | undefined, reloadToken?: number } = {}) => (
    <App>
        <MemoryRouter>
            <OverviewPanel onUnlock={() => {}} project={project} reloadToken={reloadToken} repoLabel="design" repoType={repoType} />
        </MemoryRouter>
    </App>
)

const renderPanel = async (project: Project, repoType?: string) => {
    let result!: ReturnType<typeof render>
    // The overview reads rules.xml on mount; flush that async effect so nothing updates after the test.
    await act(async () => {
        result = render(panel(project, { repoType }))
        await Promise.resolve()
        await Promise.resolve()
    })
    return result
}

describe('OverviewPanel', () => {
    beforeEach(() => {
        // What one test read must not answer the next one.
        forgetWorkspaceReads()
        // No rules.xml text by default; a test that needs it sets its own.
        setRulesXml('')
        // Nothing is written on mount, so what a test finds written is what the test itself caused.
        vi.mocked(uploadFile).mockClear()
        vi.mocked(writeRootFile).mockClear()
    })

    it('hides empty sections and metadata fields without placeholders', async () => {
        await renderPanel(base)
        expect(screen.getByText('browser.overview.status')).toBeInTheDocument()
        expect(screen.getByText('browser.overview.repository')).toBeInTheDocument()
        expect(screen.queryByText('browser.overview.description')).toBeNull()
        expect(screen.queryByText('browser.overview.depends_on')).toBeNull()
        expect(screen.queryByText('browser.overview.version_patterns')).toBeNull()
        expect(screen.queryByText('browser.overview.exposed_methods')).toBeNull()
        expect(screen.queryByText('browser.overview.branch')).toBeNull()
        expect(screen.queryByText('browser.overview.path')).toBeNull()
        expect(screen.queryByText('—')).toBeNull()
    })

    it('shows a project that can only be read with its coordinates, and offers no edit', async () => {
        setRulesXml('<project><name>Domain</name><comment>Shared rules</comment></project>')
        await renderPanel({
            ...base,
            id: 'maven:com.example:domain:1.0.0',
            repository: 'maven:com.example:domain:1.0.0',
            readOnly: true,
            capabilities: { canDeploy: true, canExport: true },
            descriptor: { modules: [{ name: 'Main', path: 'rules/Main.xlsx' }], modulesDefault: false },
        }, 'maven')

        expect(await screen.findByText('Shared rules')).toBeInTheDocument()
        expect(screen.getByRole('link', { name: 'Main' })).toHaveAttribute('href', '/maven/com.example/domain/1.0.0/modules/Main')
        expect(screen.getByTestId('overview-coordinates')).toHaveTextContent('com.example:domain:1.0.0')
        expect(screen.getByText('browser.overview.repository')).toBeInTheDocument()
        // A downloaded project has no status of the workspace: it is not a local project
        expect(screen.queryByText('browser.overview.status')).toBeNull()
        expect(screen.queryByTestId('overview-edit')).toBeNull()
        expect(getFileText).toHaveBeenCalledWith('maven:com.example:domain:1.0.0', 'rules.xml')
    })

    it('renders depends-on entries as links to the referenced projects', async () => {
        await renderPanel({
            ...base,
            dependencies: [{ name: 'Common Datatypes', id: 'dep-id-1', branch: 'main' }],
        })
        expect(screen.getByText('browser.overview.depends_on')).toBeInTheDocument()
        expect(screen.getByRole('link', { name: 'Common Datatypes' })).toHaveAttribute('href', '/projects/dep-id-1')
    })

    it('opens the dependency graph of a compiled project, and offers none for one that is closed or has no modules', async () => {
        const opened = vi.spyOn(window, 'open').mockReturnValue(null)
        const dependencies = [{ name: 'Common Datatypes', id: 'dep-id-1', branch: 'main' }]
        const descriptor = { modules: [{ name: 'Main', path: 'rules/Main.xlsx' }] }
        const nothingMatched = { modules: [{ path: 'rules/**/*.xlsx', modules: [] }] }
        const { unmount } = await renderPanel({ ...base, dependencies, descriptor })
        fireEvent.click(screen.getByTestId('dependency-graph'))
        expect(opened).toHaveBeenCalledExactlyOnceWith('/projects/p1/graph?level=projects', 'graph_win', expect.any(String))
        unmount()

        for (const project of [{ descriptor, status: ProjectStatus.Closed }, { descriptor: nothingMatched }, {}]) {
            const { unmount: close } = await renderPanel({ ...base, dependencies, ...project })
            expect(screen.queryByTestId('dependency-graph')).toBeNull()
            close()
        }
    })

    it('shows a declared dependency the workspace does not have, and marks it as missing', async () => {
        await renderPanel({
            ...base,
            dependencies: [
                { name: 'Common Datatypes', id: 'dep-1' },
                { name: 'Ghost', missing: true },
            ],
        })

        expect(screen.getByRole('link', { name: 'Common Datatypes' })).toBeInTheDocument()
        // Nothing to open: the project it names is not there.
        expect(screen.queryByRole('link', { name: 'Ghost' })).toBeNull()
        expect(screen.getByText('Ghost')).toBeInTheDocument()
        expect(screen.getByTestId('dependency-missing-Ghost')).toBeInTheDocument()
    })

    it('tells a dependency another dependency brings in from one rules.xml declares', async () => {
        await renderPanel({
            ...base,
            dependencies: [
                { name: 'Common Datatypes', id: 'dep-1' },
                { name: 'Shared Rates', id: 'dep-2', transitive: true },
            ],
        })

        expect(screen.getByTestId('dependency-transitive-Shared Rates')).toBeInTheDocument()
        expect(screen.queryByTestId('dependency-transitive-Common Datatypes')).toBeNull()
    })

    it('marks the branch of a dependency the same way as the branch of the project', async () => {
        await renderPanel({
            ...base,
            dependencies: [{ name: 'Common Datatypes', id: 'dep-1', branch: 'main', branchDefault: true }],
            usedBy: [{ name: 'Auto Pricing', id: 'used-1', branch: 'release', branchProtected: true }],
        })

        expect(screen.getByTestId('dependency-branch-dep-1-default')).toBeInTheDocument()
        expect(screen.queryByTestId('dependency-branch-dep-1-protected')).toBeNull()
        expect(screen.getByTestId('dependency-branch-used-1-protected')).toBeInTheDocument()
        expect(screen.queryByTestId('dependency-branch-used-1-default')).toBeNull()
    })

    it('reads the files of the project once, for the descriptor and the specifications alike', async () => {
        setRulesXml('<project><name>P</name></project>')

        await renderPanel({ ...base, capabilities: { canWrite: true } })

        expect(getProjectFiles).toHaveBeenCalledTimes(1)
        expect(getProjectFiles).toHaveBeenCalledWith(base.id)
        expect(getFileText).toHaveBeenCalledWith(base.id, 'rules.xml')
    })

    it('reads no rules.xml the files of the project do not hold', async () => {
        vi.mocked(getProjectFiles).mockResolvedValueOnce([{ type: 'file', path: 'Main.xlsx' }] as never)

        await renderPanel({ ...base, capabilities: { canWrite: true } })

        expect(getFileText).not.toHaveBeenCalledWith(base.id, 'rules.xml')
    })

    it('reads the descriptor text from rules.xml and the modules from the project', async () => {
        setRulesXml(`
            <project>
                <comment>A ruleset</comment>
                <properties-file-name-pattern>.*-%state%</properties-file-name-pattern>
                <exposed-methods><include>calc*</include><exclude>debug*</exclude></exposed-methods>
            </project>
        `)
        await renderPanel({
            ...base,
            tags: { Region: 'EU' },
            descriptor: { modules: [{ name: 'Pricing', path: 'rules/Pricing.xlsx' }] },
        })
        const left = within(screen.getByTestId('overview-left'))
        const right = within(screen.getByTestId('overview-right'))

        // From the file.
        expect(await left.findByText('A ruleset')).toBeInTheDocument()
        expect(left.getByText('.*-%state%')).toBeInTheDocument()
        expect(left.getByText('calc*')).toBeInTheDocument()
        expect(left.getByText('debug*')).toBeInTheDocument()
        // From the project.
        expect(left.getByText('browser.overview.modules:1')).toBeInTheDocument()
        expect(left.getByText('Pricing')).toBeInTheDocument()
        // The tags belong to the facts about the project, on the right.
        expect(right.getByText('browser.overview.tags')).toBeInTheDocument()
        expect(right.getByText('EU')).toBeInTheDocument()
    })

    it('counts the declarations of rules.xml, folding what a pattern matched under it', async () => {
        await renderPanel({
            ...base,
            descriptor: { modules: [
                { name: 'Main', path: 'rules/Main.xlsx' },
                { name: 'Rules', path: 'rules/**/*.xlsx', modules: [
                    { name: 'Auto', path: 'rules/Auto.xlsx' },
                    { name: 'Home', path: 'rules/Home.xlsx' },
                ]},
                { name: 'Tests', path: 'tests/**/*.xlsx', modules: [] },
            ]},
        })

        // Three declarations, three rows — whatever the patterns matched.
        expect(screen.getByText('browser.overview.modules:3')).toBeInTheDocument()
        expect(screen.getByText('rules/**/*.xlsx')).toBeInTheDocument()
        // What a pattern matched are the modules a reader opens, so they are there from the start.
        expect(screen.getByText('rules/Auto.xlsx')).toBeInTheDocument()
        expect(screen.getByText('rules/Home.xlsx')).toBeInTheDocument()
        // A pattern that matched nothing has no switcher, only the mark that it stands for nothing.
        expect(screen.getByTestId('module-unmatched-tests/**/*.xlsx')).toBeInTheDocument()

        await user.click(screen.getByTestId('module-matched-rules/**/*.xlsx'))

        expect(screen.queryByText('rules/Auto.xlsx')).toBeNull()
        expect(screen.queryByText('rules/Home.xlsx')).toBeNull()
    })

    it('marks a module the file has compiled on its own', async () => {
        setRulesXml(`
            <project>
                <modules>
                    <module>
                        <name>Tests</name>
                        <rules-root path="tests/**/*.xlsx"/>
                        <webstudioConfiguration>
                            <compileThisModuleOnly>true</compileThisModuleOnly>
                        </webstudioConfiguration>
                    </module>
                    <module>
                        <name>Main</name>
                        <rules-root path="rules/Main.xlsx"/>
                    </module>
                </modules>
            </project>
        `)
        await renderPanel({
            ...base,
            descriptor: { modules: [
                {
                    name: 'Tests',
                    path: 'tests/**/*.xlsx',
                    modules: [{ name: 'ClaimTests', path: 'tests/ClaimTests.xlsx' }],
                },
                { name: 'Main', path: 'rules/Main.xlsx' },
            ]},
        })

        expect(await screen.findByTestId('module-compile-only-Tests')).toBeInTheDocument()
        // The engine gives the flag to every module the pattern matched, and those rows are on screen now.
        expect(screen.getByTestId('module-compile-only-ClaimTests')).toBeInTheDocument()
        expect(screen.queryByTestId('module-compile-only-Main')).toBeNull()
    })

    it('marks defaulted modules and sources, and overlays a module method-filter from the file', async () => {
        setRulesXml(`
            <project>
                <modules>
                    <module>
                        <rules-root path="rules/**/*.xlsx"/>
                        <method-filter><includes><value>calc*</value></includes></method-filter>
                    </module>
                </modules>
            </project>
        `)
        await renderPanel({
            ...base,
            descriptor: {
                modules: [{ name: 'Rules', path: 'rules/**/*.xlsx' }],
                modulesDefault: true,
                sources: ['groovy/', 'lib/*.jar'],
                sourcesDefault: true,
            },
        })

        expect(screen.getByTestId('modules-default')).toBeInTheDocument()
        expect(screen.getByText('browser.overview.sources')).toBeInTheDocument()
        expect(screen.getByTestId('sources-default')).toBeInTheDocument()
        // The module's own filter is read from the file and shown under the module.
        expect(await screen.findByTestId('module-filter-rules/**/*.xlsx')).toBeInTheDocument()
    })

    it('reads a pattern that names no module of its own by what it stands for', async () => {
        await renderPanel({
            ...base,
            descriptor: {
                modules: [{ path: 'rules/**/*.xlsx', modules: [{ name: 'Auto', path: 'rules/Auto.xlsx' }] }],
            },
        })

        expect(screen.getByText('browser.overview.modules_pattern')).toBeInTheDocument()
    })

    it('reads the engine defaults as the rules and the tests found automatically', async () => {
        await renderPanel({
            ...base,
            descriptor: {
                modules: [
                    { path: 'rules/**/*.xlsx', modules: [{ name: 'Pricing', path: 'rules/Pricing.xlsx' }] },
                    { path: 'tests/**/*.xlsx', modules: [{ name: 'PricingTest', path: 'tests/PricingTest.xlsx' }] },
                ],
                modulesDefault: true,
                sources: ['groovy/', 'lib/*.jar'],
                sourcesDefault: true,
            },
        })

        // Defaulted modules read by what they are — never as a "pattern".
        expect(screen.getByText('browser.overview.modules_auto')).toBeInTheDocument()
        expect(screen.getByText('browser.overview.modules_auto_tests')).toBeInTheDocument()
        expect(screen.queryByText('browser.overview.modules_pattern')).toBeNull()
    })

    it('offers a migrate when the rules.xml can be rewritten, still allowing editing', async () => {
        setMigration({ movableRootModules: [], migratable: true })

        await renderPanel({ ...base, capabilities: { canWrite: true } })

        expect(await screen.findByTestId('overview-migrate')).toBeInTheDocument()
        expect(screen.getByTestId('overview-edit')).toBeInTheDocument()
        expect(screen.queryByTestId('overview-migrate-notice')).toBeNull()
    })

    it('disables the migrate when a rewrite would turn undeclared workbooks into modules', async () => {
        setMigration({ movableRootModules: [], migratable: true, newModules: ['rules/Extra.xlsx'] })

        await renderPanel({ ...base, capabilities: { canWrite: true } })

        // The server refuses this migrate, so the button is shown disabled rather than firing a doomed request.
        expect(await screen.findByTestId('overview-migrate')).toBeDisabled()
        // Only the migrate is blocked — editing the existing rules.xml is still allowed.
        expect(screen.getByTestId('overview-edit')).toBeInTheDocument()
    })

    it('withholds editing and offers a migrate when the project has no rules.xml', async () => {
        setMigration({ movableRootModules: ['Pricing.xlsx', 'Rating.xlsx'], migratable: true })

        await renderPanel({ ...base, capabilities: { canWrite: true } })

        expect(await screen.findByTestId('overview-migrate')).toBeInTheDocument()
        // Editing is withheld until the root workbooks are moved.
        expect(screen.queryByTestId('overview-edit')).toBeNull()
    })

    it('runs the migrate after confirmation', async () => {
        setMigration({ movableRootModules: [], migratable: true })
        await renderPanel({ ...base, capabilities: { canWrite: true } })

        await user.click(await screen.findByTestId('overview-migrate'))
        const dialog = await screen.findByRole('dialog')
        await user.click(within(dialog).getByRole('button', { name: 'browser.overview.migrate' }))

        await waitFor(() => expect(migrateProject).toHaveBeenCalledWith('p1', 'rulesXml'))
    })

    it('disables the edit button while a migrate is in flight', async () => {
        setMigration({ movableRootModules: [], migratable: true })
        let resolveMigrate!: () => void
        vi.mocked(migrateProject).mockReturnValueOnce(new Promise(resolve => { resolveMigrate = () => resolve(undefined) }))
        await renderPanel({ ...base, capabilities: { canWrite: true } })

        await user.click(await screen.findByTestId('overview-migrate'))
        const dialog = await screen.findByRole('dialog')
        await user.click(within(dialog).getByRole('button', { name: 'browser.overview.migrate' }))

        // While the migrate write is still in flight, editing the same rules.xml must be blocked.
        await waitFor(() => expect(screen.getByTestId('overview-edit')).toBeDisabled())

        await act(async () => {
            resolveMigrate()
            await Promise.resolve()
        })
    })

    it('keeps auto-discovered modules and sources read-only with a note while editing', async () => {
        await renderPanel({
            ...base,
            capabilities: { canWrite: true },
            descriptor: {
                modules: [{ path: 'rules/**/*.xlsx', modules: [{ name: 'Auto', path: 'rules/Auto.xlsx' }] }],
                modulesDefault: true,
                sources: ['groovy/', 'lib/*.jar'],
                sourcesDefault: true,
            },
        })

        await user.click(screen.getByTestId('overview-edit'))

        // The auto-discovered modules stay read-only with a note instead of the editable list.
        expect(screen.getByTestId('modules-readonly')).toBeInTheDocument()
        expect(screen.queryByTestId('edit-module-add')).toBeNull()
        // The engine-default classpath is read-only the same way.
        expect(screen.getByTestId('sources-readonly')).toBeInTheDocument()
        expect(screen.queryByTestId('edit-source-add')).toBeNull()
    })

    it('folds a section away by its own heading', async () => {
        setRulesXml('<project><comment>A ruleset</comment></project>')
        await renderPanel(base)

        expect(await screen.findByText('A ruleset')).toBeInTheDocument()

        await user.click(screen.getByText('browser.overview.description'))

        expect(screen.queryByText('A ruleset')).toBeNull()

        await user.click(screen.getByText('browser.overview.description'))

        expect(screen.getByText('A ruleset')).toBeInTheDocument()
    })

    it('offers no editing to a user who may not write the project', async () => {
        setRulesXml('<project><comment>A ruleset</comment></project>')
        await renderPanel(base)

        expect(screen.queryByTestId('overview-edit')).toBeNull()
    })

    it('edits the descriptor text in place and saves it back to rules.xml', async () => {
        setRulesXml('<project><name>P</name><comment>old</comment></project>')
        const onChanged = vi.fn()
        await act(async () => {
            render(
                <App>
                    <MemoryRouter>
                        <OverviewPanel
                            onChanged={onChanged}
                            onUnlock={() => {}}
                            project={{ ...base, capabilities: { canWrite: true } }}
                            repoLabel="design"
                        />
                    </MemoryRouter>
                </App>
            )
            await Promise.resolve()
            await Promise.resolve()
        })

        await user.click(screen.getByTestId('overview-edit'))
        // A version pattern is added and typed in — an empty list section shows in the editing view.
        await user.click(screen.getByTestId('edit-version-pattern-add'))
        await user.type(screen.getByTestId('edit-version-pattern-0'), '%lob%-%state%')
        // A declared module — its name and rules-root path.
        await user.click(screen.getByTestId('edit-module-add'))
        await user.type(screen.getByTestId('edit-module-0'), 'Main')
        await user.type(screen.getByTestId('edit-module-0-path'), 'rules/Main.xlsx')
        await user.clear(screen.getByTestId('edit-description'))
        await user.type(screen.getByTestId('edit-description'), 'new')
        await user.click(screen.getByTestId('overview-save'))

        await waitFor(() => expect(writeRootFile).toHaveBeenCalledWith(
            'p1',
            'rules.xml',
            expect.stringContaining('<comment>new</comment>'),
            'overwrite'
        ))
        const saved = vi.mocked(writeRootFile).mock.calls.at(-1)![2]
        expect(saved).toContain('<properties-file-name-pattern>%lob%-%state%</properties-file-name-pattern>')
        expect(saved).toContain('<rules-root path="rules/Main.xlsx"/>')
        // The project name the user did not touch is carried over.
        expect(saved).toContain('<name>P</name>')
        expect(onChanged).toHaveBeenCalled()
    })

    it('has a module compiled on its own, and writes the flag to rules.xml', async () => {
        setRulesXml('<project><name>P</name><modules><module><name>Tests</name><rules-root path="tests/*.xlsx"/></module></modules></project>')
        await renderPanel({ ...base, capabilities: { canWrite: true } })

        await user.click(screen.getByTestId('overview-edit'))
        await user.click(screen.getByTestId('edit-module-0-compile-only'))
        await user.click(screen.getByTestId('overview-save'))

        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())
        const saved = vi.mocked(writeRootFile).mock.calls.at(-1)![2]
        expect(saved).toContain('<compileThisModuleOnly>true</compileThisModuleOnly>')
    })

    it('edits the sources and the declared dependencies, and writes them to rules.xml', async () => {
        setRulesXml('<project><name>P</name></project>')
        await act(async () => {
            render(
                <App>
                    <MemoryRouter>
                        <OverviewPanel
                            onUnlock={() => {}}
                            repoLabel="design"
                            project={{
                                ...base,
                                branch: 'master',
                                status: ProjectStatus.Opened,
                                capabilities: { canWrite: true },
                                descriptor: { sources: ['groovy/'], sourcesDefault: false },
                            }}
                        />
                    </MemoryRouter>
                </App>
            )
            await Promise.resolve()
            await Promise.resolve()
        })

        await user.click(screen.getByTestId('overview-edit'))
        // A source entry.
        await user.click(screen.getByTestId('edit-source-add'))
        await user.type(screen.getByTestId('edit-source-0'), 'lib/*.jar')
        // A dependency is picked from the existing projects, not typed by hand.
        await user.click(screen.getByTestId('edit-dependency-add'))
        fireEvent.mouseDown(within(screen.getByTestId('edit-dependency-0')).getByRole('combobox'))
        // The own repository offers what the branch of the project holds; another repository offers any branch.
        expect(await screen.findByRole('option', { name: 'Common Datatypes' })).toBeInTheDocument()
        expect(screen.getByRole('option', { name: 'Rates' })).toBeInTheDocument()
        // A project of the own repository on another branch, and a deleted one, are not offered.
        expect(screen.queryByRole('option', { name: 'Side Feature' })).toBeNull()
        expect(screen.queryByRole('option', { name: 'Gone' })).toBeNull()
        expect(getProjects).toHaveBeenCalledWith(
            expect.objectContaining({ repositories: ['design'], branch: 'master' }),
            expect.anything()
        )

        await user.click(screen.getByTestId('overview-save'))

        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())
        const saved = vi.mocked(writeRootFile).mock.calls.at(-1)![2]
        expect(saved).toContain('<classpath>')
        expect(saved).toContain('<entry path="lib/*.jar"/>')
    })




    it('reads the dependency candidates again when the edited project moves to another branch', async () => {
        setRulesXml('<project><name>P</name></project>')
        // The answer for the first branch comes last: it must not replace the list of the branch now shown.
        let answerOldBranch!: (page: unknown) => void
        vi.mocked(getProjects)
            .mockImplementationOnce(() => new Promise(resolve => { answerOldBranch = resolve }) as never)
            .mockResolvedValueOnce({ content: [{ name: 'Side Only' }] } as never)
        const project = { ...base, branch: 'master', status: ProjectStatus.Opened, capabilities: { canWrite: true } }
        const result = await renderPanel(project)

        await user.click(screen.getByTestId('overview-edit'))
        await act(async () => {
            result.rerender(panel({ ...project, branch: 'side' }, { reloadToken: 1 }))
            await Promise.resolve()
            await Promise.resolve()
        })
        await act(async () => {
            answerOldBranch({ content: [{ name: 'Master Only' }] })
            await Promise.resolve()
        })

        await user.click(screen.getByTestId('edit-dependency-add'))
        fireEvent.mouseDown(within(screen.getByTestId('edit-dependency-0')).getByRole('combobox'))
        expect(await screen.findByRole('option', { name: 'Side Only' })).toBeInTheDocument()
        expect(screen.queryByRole('option', { name: 'Master Only' })).toBeNull()
    })

    it('configures the OpenAPI file and mode inline, the way the legacy editor did', async () => {
        setRulesXml('<project><name>P</name></project>')
        await act(async () => {
            render(
                <App>
                    <MemoryRouter>
                        <OverviewPanel
                            onUnlock={() => {}}
                            project={{ ...base, capabilities: { canWrite: true } }}
                            repoLabel="design"
                        />
                    </MemoryRouter>
                </App>
            )
            await Promise.resolve()
            await Promise.resolve()
        })

        await user.click(screen.getByTestId('overview-edit'))

        // The file is picked from the project, not typed: only specification files are offered.
        fireEvent.mouseDown(within(screen.getByTestId('edit-openapi-path')).getByRole('combobox'))
        expect(await screen.findByRole('option', { name: 'api/openapi.json' })).toBeInTheDocument()
        expect(screen.queryByRole('option', { name: 'rules/Main.xlsx' })).toBeNull()

        // Switching the mode to generation reveals the module names it needs.
        expect(screen.queryByTestId('edit-openapi-algorithm')).toBeNull()
        await user.click(screen.getByText('browser.overview.openapi_generation'))
        await user.type(screen.getByTestId('edit-openapi-algorithm'), 'Algorithms')

        await user.click(screen.getByTestId('overview-save'))

        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())
        const saved = vi.mocked(writeRootFile).mock.calls.at(-1)![2]
        expect(saved).toContain('<mode>GENERATION</mode>')
        expect(saved).toContain('<algorithm-module-name>Algorithms</algorithm-module-name>')
    })

    it('refuses one name for both generated modules where the names are entered', async () => {
        setRulesXml('<project><name>P</name></project>')
        await renderPanel({ ...base, capabilities: { canWrite: true } })
        await user.click(screen.getByTestId('overview-edit'))
        await user.click(screen.getByText('browser.overview.openapi_generation'))

        await user.type(screen.getByTestId('edit-openapi-algorithm'), 'Models')
        await user.type(screen.getByTestId('edit-openapi-model'), 'models')

        // Letter case aside the two names are one, as the Editor judged them: said under both, and not saved.
        expect(screen.getByTestId('edit-openapi-algorithm-error')).toHaveTextContent('browser.overview.openapi_names_same')
        expect(screen.getByTestId('edit-openapi-model-error')).toHaveTextContent('browser.overview.openapi_names_same')
        expect(screen.getByTestId('overview-save')).toBeDisabled()

        await user.type(screen.getByTestId('edit-openapi-model'), 'Types')

        expect(screen.queryByTestId('edit-openapi-model-error')).toBeNull()
        expect(screen.getByTestId('overview-save')).toBeEnabled()
    })

    it('keeps a project that already saved one name for both generated modules editable', async () => {
        setRulesXml(`
            <project>
                <name>P</name>
                <openapi>
                    <path>openapi.json</path>
                    <mode>GENERATION</mode>
                    <model-module-name>models</model-module-name>
                    <algorithm-module-name>Models</algorithm-module-name>
                </openapi>
            </project>
        `)
        await renderPanel({ ...base, capabilities: { canWrite: true } })
        await user.click(screen.getByTestId('overview-edit'))

        // The server takes the names as they were saved, so only an edit that makes them one is refused here.
        expect(screen.getByTestId('edit-openapi-algorithm')).toHaveValue('Models')
        expect(screen.queryByTestId('edit-openapi-algorithm-error')).toBeNull()
        expect(screen.getByTestId('overview-save')).toBeEnabled()
    })

    it('names the specification the engine reads, which rules.xml need not declare', async () => {
        // A descriptor naming openapi.json for reconciliation says no more than the engine does by itself,
        // so the model drops the block on save — and the project would read as having no specification.
        vi.mocked(getProjectFiles).mockResolvedValueOnce([
            { type: 'file', path: 'openapi.json' },
            { type: 'file', path: 'rules.xml' },
            { type: 'file', path: 'rules/Main.xlsx' },
        ] as never)
        setRulesXml(`
            <project>
                <name>P</name>
            </project>
        `)
        await act(async () => {
            render(
                <App>
                    <MemoryRouter>
                        <OverviewPanel
                            onUnlock={() => {}}
                            project={{ ...base, capabilities: { canWrite: true } }}
                            repoLabel="design"
                        />
                    </MemoryRouter>
                </App>
            )
            await Promise.resolve()
            await Promise.resolve()
        })

        expect(await screen.findByTestId('openapi-by-default')).toBeInTheDocument()
        expect(screen.queryByTestId('openapi-none')).toBeNull()
    })

    it('still finds the specification of the project when its rules.xml cannot be read', async () => {
        vi.mocked(getProjectFiles).mockResolvedValueOnce([
            { type: 'file', path: 'openapi.json' },
            { type: 'file', path: 'rules.xml' },
        ] as never)
        vi.mocked(getFileText).mockRejectedValueOnce(new Error('unreadable'))

        await renderPanel({ ...base, capabilities: { canWrite: true } })

        expect(await screen.findByTestId('openapi-by-default')).toBeInTheDocument()
        expect(screen.queryByTestId('openapi-none')).toBeNull()
    })

    it('finds the specification a write added once the project is read again', async () => {
        // The project holds no specification when the overview opens.
        vi.mocked(getProjectFiles).mockResolvedValueOnce([
            { type: 'file', path: 'rules.xml' },
            { type: 'file', path: 'rules/Main.xlsx' },
        ] as never)
        setRulesXml('<project><name>P</name></project>')
        const project = { ...base, capabilities: { canWrite: true } }
        const result = await renderPanel(project)
        expect(await screen.findByTestId('openapi-none')).toBeInTheDocument()

        // Writing the specification adds openapi.json, which rules.xml need not name, and reloads the
        // project; the section looks for the file again rather than keeping the answer it read on opening.
        vi.mocked(getProjectFiles).mockResolvedValueOnce([
            { type: 'file', path: 'openapi.json' },
            { type: 'file', path: 'rules.xml' },
            { type: 'file', path: 'rules/Main.xlsx' },
        ] as never)
        await act(async () => {
            result.rerender(panel(project, { reloadToken: 1 }))
            await Promise.resolve()
            await Promise.resolve()
        })

        expect(await screen.findByTestId('openapi-by-default')).toBeInTheDocument()
        expect(screen.queryByTestId('openapi-none')).toBeNull()
    })

    it('removes the whole OpenAPI configuration when the file is cleared', async () => {
        setRulesXml(`
            <project>
                <name>P</name>
                <openapi>
                    <path>openapi.json</path>
                    <model-module-name>Models</model-module-name>
                    <algorithm-module-name>Algorithms</algorithm-module-name>
                    <mode>GENERATION</mode>
                </openapi>
            </project>
        `)
        await act(async () => {
            render(
                <App>
                    <MemoryRouter>
                        <OverviewPanel
                            onUnlock={() => {}}
                            project={{ ...base, capabilities: { canWrite: true } }}
                            repoLabel="design"
                        />
                    </MemoryRouter>
                </App>
            )
            await Promise.resolve()
            await Promise.resolve()
        })

        await user.click(screen.getByTestId('overview-edit'))
        // The clear control of the file picker is the way to drop the configuration.
        const select = screen.getByTestId('edit-openapi-path')
        await user.click(select.querySelector('.ant-select-clear')!)

        await user.click(screen.getByTestId('overview-save'))

        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())
        const saved = vi.mocked(writeRootFile).mock.calls.at(-1)![2]
        expect(saved).not.toContain('<openapi>')
        expect(saved).not.toContain('<mode>')
    })

    it('picks an OpenAPI file without writing anything to the project', async () => {
        setRulesXml('<project><name>P</name></project>')
        await renderPanel({ ...base, capabilities: { canWrite: true } })

        await user.click(screen.getByTestId('overview-edit'))
        await user.upload(fileInput(), openApiFile())

        // The descriptor names the picked file at once, so the edit reads as it would be saved.
        expect(within(screen.getByTestId('edit-openapi-path')).getByTitle('spec.json')).toBeInTheDocument()
        // Nothing reached the project though, and the edit is still the user's to finish.
        expect(uploadFile).not.toHaveBeenCalled()
        expect(writeRootFile).not.toHaveBeenCalled()
        expect(screen.getByTestId('overview-save')).toBeInTheDocument()
    })

    it('writes a picked OpenAPI file into the project with the save that keeps it', async () => {
        setRulesXml('<project><name>P</name></project>')
        await renderPanel({ ...base, capabilities: { canWrite: true } })

        await user.click(screen.getByTestId('overview-edit'))
        const spec = openApiFile()
        await user.upload(fileInput(), spec)
        await user.click(screen.getByTestId('overview-save'))

        // A file of that name in the project is replaced: the picked one is what the descriptor names.
        await waitFor(() => expect(uploadFile).toHaveBeenCalledWith('p1', '', spec, 'spec.json', true))
        const saved = vi.mocked(writeRootFile).mock.calls.at(-1)![2]
        expect(saved).toContain('<path>spec.json</path>')
    })

    it('keeps the edit when the picked OpenAPI file cannot be written', async () => {
        vi.mocked(uploadFile).mockRejectedValueOnce(new Error('no space left'))
        setRulesXml('<project><name>P</name></project>')
        await renderPanel({ ...base, capabilities: { canWrite: true } })

        await user.click(screen.getByTestId('overview-edit'))
        await user.upload(fileInput(), openApiFile())
        await user.click(screen.getByTestId('overview-save'))

        // A descriptor naming a file the project does not have is worse than an edit left to finish, so
        // the save stops and the picked file stays on offer for another try.
        await waitFor(() => expect(screen.getByTestId('overview-save')).toBeEnabled())
        expect(writeRootFile).not.toHaveBeenCalled()
        expect(within(screen.getByTestId('edit-openapi-path')).getByTitle('spec.json')).toBeInTheDocument()
    })

    it('forgets a picked OpenAPI file when the edit is cancelled', async () => {
        setRulesXml('<project><name>P</name></project>')
        await renderPanel({ ...base, capabilities: { canWrite: true } })

        await user.click(screen.getByTestId('overview-edit'))
        await user.upload(fileInput(), openApiFile())
        await user.click(screen.getByTestId('overview-cancel'))

        // The next edit starts from the descriptor as it is, so the dropped file is written by no save.
        await user.click(screen.getByTestId('overview-edit'))
        await user.click(screen.getByTestId('overview-save'))

        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())
        expect(uploadFile).not.toHaveBeenCalled()
        expect(vi.mocked(writeRootFile).mock.calls.at(-1)![2]).not.toContain('spec.json')
    })

    it('keeps an edit under way when the project is read again', async () => {
        setRulesXml('<project><name>P</name></project>')
        const project = { ...base, capabilities: { canWrite: true } }
        const result = await renderPanel(project)

        await user.click(screen.getByTestId('overview-edit'))
        await user.type(screen.getByTestId('edit-description'), 'Rates')

        // Anything the project changes — an upload of its own, a commit by someone else — pings the page,
        // which re-reads the project underneath the edit.
        await act(async () => {
            result.rerender(panel(project, { reloadToken: 1 }))
            await Promise.resolve()
            await Promise.resolve()
        })

        // The edit ends by its own Save or Cancel, so it is still on screen with what was typed into it.
        expect(screen.getByTestId('overview-save')).toBeInTheDocument()
        expect(screen.getByTestId('edit-description')).toHaveValue('Rates')
    })

    it('lets a reload answer when the save it raced with failed', async () => {
        setRulesXml('<project><name>P</name></project>')
        const project = { ...base, capabilities: { canWrite: true } }
        const result = await renderPanel(project)

        await user.click(screen.getByTestId('overview-edit'))

        // A reload starts while the edit is open, and its read of rules.xml hangs.
        let rulesXml!: (xml: string) => void
        vi.mocked(getFileText).mockReturnValueOnce(new Promise<string>(resolve => { rulesXml = resolve }))
        await act(async () => {
            result.rerender(panel(project, { reloadToken: 1 }))
            await Promise.resolve()
            await Promise.resolve()
        })

        // The save fails, so it wrote nothing and has no newer text of its own to keep.
        vi.mocked(writeRootFile).mockRejectedValueOnce(new Error('locked'))
        await user.click(screen.getByTestId('overview-save'))
        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())

        await act(async () => {
            rulesXml('<project><name>P</name><comment>from the reload</comment></project>')
            await Promise.resolve()
            await Promise.resolve()
        })
        await user.click(screen.getByTestId('overview-cancel'))

        // Nothing overtook the read, so what it brought is what the descriptor now reads as.
        expect(screen.getByText('from the reload')).toBeInTheDocument()
    })

    it('keeps the way out of an edit when a reload cannot read the descriptor', async () => {
        setRulesXml('<project><name>P</name></project>')
        const project = { ...base, capabilities: { canWrite: true } }
        const result = await renderPanel(project)

        await user.click(screen.getByTestId('overview-edit'))
        await user.type(screen.getByTestId('edit-description'), 'Rates')

        vi.mocked(getProjectFiles).mockRejectedValueOnce(new Error('offline'))
        await act(async () => {
            result.rerender(panel(project, { reloadToken: 1 }))
            await Promise.resolve()
            await Promise.resolve()
        })

        // The read failed and says so, but the fields it failed under keep their Save and Cancel: the
        // sections show fields off the edit alone, so taking the toolbar away would strand the user.
        expect(screen.getByTestId('overview-descriptor-error')).toBeInTheDocument()
        expect(screen.getByTestId('overview-save')).toBeInTheDocument()
        expect(screen.getByTestId('overview-cancel')).toBeInTheDocument()
        expect(screen.getByTestId('edit-description')).toHaveValue('Rates')
    })

    it('keeps what a save wrote when a read from before it answers afterwards', async () => {
        setRulesXml('<project><name>P</name></project>')
        const project = { ...base, capabilities: { canWrite: true } }
        const result = await renderPanel(project)

        await user.click(screen.getByTestId('overview-edit'))
        await user.type(screen.getByTestId('edit-description'), 'Rates')

        // A reload starts while the edit is open, and its read of rules.xml hangs.
        let rulesXml!: (xml: string) => void
        vi.mocked(getFileText).mockReturnValueOnce(new Promise<string>(resolve => { rulesXml = resolve }))
        await act(async () => {
            result.rerender(panel(project, { reloadToken: 1 }))
            // Two flushes, as the other reload tests use: the read awaits its lookup before the content.
            await Promise.resolve()
            await Promise.resolve()
        })

        await user.click(screen.getByTestId('overview-save'))
        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())

        // The read finally answers with the text from before the save.
        await act(async () => {
            rulesXml('<project><name>P</name><comment>stale</comment></project>')
            await Promise.resolve()
            await Promise.resolve()
        })

        // The save is the newer word on the file, so what it wrote is what the read view shows.
        expect(screen.getByText('Rates')).toBeInTheDocument()
        expect(screen.queryByText('stale')).toBeNull()
    })

    it('keeps what a save wrote when a read from before it fails afterwards', async () => {
        setRulesXml('<project><name>P</name></project>')
        const project = { ...base, capabilities: { canWrite: true } }
        const result = await renderPanel(project)

        await user.click(screen.getByTestId('overview-edit'))
        await user.type(screen.getByTestId('edit-description'), 'Rates')

        // A reload starts while the edit is open, and its read of rules.xml hangs.
        let failRead!: (error: Error) => void
        vi.mocked(getFileText).mockReturnValueOnce(new Promise<string>((_resolve, reject) => { failRead = reject }))
        await act(async () => {
            result.rerender(panel(project, { reloadToken: 1 }))
            await Promise.resolve()
            await Promise.resolve()
        })

        await user.click(screen.getByTestId('overview-save'))
        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())

        // The read finally fails, after the save went through.
        await act(async () => {
            failRead(new Error('offline'))
            await Promise.resolve()
            await Promise.resolve()
        })

        // The save is the newer word on the file, so the descriptor shows what it wrote rather than an error.
        expect(screen.getByText('Rates')).toBeInTheDocument()
        expect(screen.queryByTestId('overview-descriptor-error')).toBeNull()
    })

    it('marks a protected current branch with a shield', async () => {
        const { container } = await renderPanel({ ...base, branch: 'main', branchProtected: true })
        expect(container.querySelector('.anticon-safety')).toBeTruthy()
    })

    it('badges the branch that is the repository main one', async () => {
        await renderPanel({ ...base, branch: 'main', branchDefault: true })
        expect(screen.getByTestId('overview-branch-default')).toBeInTheDocument()
    })

    it('shows no default badge for an ordinary branch', async () => {
        await renderPanel({ ...base, branch: 'feature/rates' })
        expect(screen.queryByTestId('overview-branch-default')).toBeNull()
    })

    it('shows no shield for an unprotected branch', async () => {
        const { container } = await renderPanel({ ...base, branch: 'main' })
        expect(container.querySelector('.anticon-safety')).toBeNull()
    })

    it('shows the revision shortened, keeping the full one for copying', async () => {
        await renderPanel({ ...base, revision: 'abcdef1234567890' })

        expect(screen.getByText('abcdef')).toBeInTheDocument()
        expect(screen.queryByText('abcdef1234567890')).toBeNull()
    })

    it('shows a logical repository icon', async () => {
        await renderPanel(base, 'repo-jdbc')

        expect(screen.getByTestId('repo-badge-database')).toBeInTheDocument()
    })

    it('keeps the descriptor toolbar in place while the project is read again', async () => {
        const project = { ...base, capabilities: { canWrite: true } }
        const result = await renderPanel(project)
        expect(screen.getByTestId('overview-edit')).toBeInTheDocument()

        // A reload re-reads rules.xml. Taking the toolbar away until the new text lands would read as a
        // flicker, not as progress — the reload shows itself over the whole project instead.
        let rulesXml!: (xml: string) => void
        vi.mocked(getFileText).mockReturnValueOnce(new Promise<string>(resolve => { rulesXml = resolve }))
        result.rerender(panel(project, { reloadToken: 1 }))

        expect(screen.getByTestId('overview-edit')).toBeInTheDocument()
        // In place, but not on offer: an edit started here would take its draft from the descriptor about
        // to be replaced and save it back over the newer one.
        expect(screen.getByTestId('overview-edit')).toBeDisabled()

        await act(async () => {
            rulesXml('')
            await Promise.resolve()
        })
        expect(screen.getByTestId('overview-edit')).toBeInTheDocument()
        expect(screen.getByTestId('overview-edit')).not.toBeDisabled()
    })
})

describe('withProject', () => {
    it('drops the auto-included flag of a dependency whose project is cleared', () => {
        const dependency = { name: 'Domain', autoIncluded: true, mavenArtifact: 'g:a:jar:1.0' }

        expect(withProject(dependency, undefined))
            .toEqual({ name: '', autoIncluded: false, mavenArtifact: 'g:a:jar:1.0' })
        expect(withProject(dependency, 'Common')).toEqual({ ...dependency, name: 'Common' })
    })
})
