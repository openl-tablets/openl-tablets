/**
 * Integration tests of the project tools of src/handlers/project-handlers.ts: the list and the details of projects,
 * their compile status, open/save/close, branches, creation and copies, and their modules and worksheets.
 */

import { describe, it, expect } from 'vitest'
import { executeTool, getAllTools } from './index.js'
import type { ProjectStatusView, ProjectViewModel } from '../types.js'
import { STATUS_SUMMARY_QUERY } from '../client.js'
import { bodyOf } from '../testing/mock-http.js'
import { mockRepositories, pageOf, projectView } from '../testing/openl-api-mocks.js'
import { dataOf, harness, textOf, useToolHarness } from '../testing/harness.js'

useToolHarness()

const projectId = 'design:insurance-rules:hash123'
const projectPath = `/projects/${encodeURIComponent(projectId)}`
/** The path of the project the lifecycle tests address by "design-project1". */
const lifecyclePath = '/projects/design-project1'

/**
 * Studio answers the status as the `compileStatus` of the project it returns for `include=status`: the project names
 * its id, branch and revision, which the status leaves out.
 */
const withStatus = (status: object, project: object = { branch: 'main' }): object =>
    ({ id: projectId, ...project, compileStatus: status })

/** A compilation that ended, with the given diagnostics. */
const compiled = (compileState: string, items: object[] = [], tests = 0): object => ({
    compileState,
    compilation: {
        messages: { items, total: items.length, errors: 0, warnings: 0 },
        modules: { total: 1, compiled: 1 },
        tests: { total: tests },
    },
})

const projects = (count: number, status: 'OPENED' | 'CLOSED') => Array.from({ length: count }, (_, i) =>
    projectView(status, { id: `design:p${i}:hash${i}`, name: `p${i}`, path: `p${i}` }))

describe('project lists and details', () => {
    it('openl_list_projects resolves the repository by its display name and answers each id once, as projectId', async () => {
        harness.mockHttp.onGet('/repos').reply(200, mockRepositories)
        harness.mockHttp.onGet('/projects', { params: { repository: 'design', offset: 0, size: 50 } })
            .reply(200, pageOf([projectView('OPENED', { id: 'design:Project 1:hash123', name: 'Project 1' })]))

        const result = await executeTool('list_projects', { repository: 'Design Repository' }, harness.client)

        expect(textOf(result)).toBe('1 project.\n\n| projectId | name | repository | branch | status |\n'
            + '| --- | --- | --- | --- | --- |\n'
            + '| design:Project 1:hash123 | Project 1 | design |  | OPENED |')
    })

    it('openl_list_projects tells where a project the default branch does not hold comes from', async () => {
        harness.mockHttp.onGet('/projects', { params: { offset: 0, size: 50 } }).reply(200, pageOf([
            projectView('CLOSED', { id: 'p1', branch: 'main' }),
            projectView('CLOSED', {
                id: 'p2',
                branch: 'release-2024.1',
                defaultBranch: 'main',
                removedFromDefaultBranch: true,
            }),
            projectView('CLOSED', { id: 'p3', branch: 'feature-pricing', defaultBranch: 'main' }),
            projectView('CLOSED', { id: 'p4', defaultBranch: 'main' }),
        ]))

        const text = textOf(await executeTool('list_projects', {}, harness.client))

        // A project shown on no branch tells no origin, as the Projects page shows none.
        expect(text).not.toContain('undefined')
        expect(text).toContain('| status | origin |')
        expect(text).toContain('| main | CLOSED |  |')
        expect(text).toContain('| release-2024.1 | CLOSED | removed from main |')
        expect(text).toContain('| feature-pricing | CLOSED | new in feature-pricing |')
    })

    it('openl_list_projects leaves the origin out of a page whose projects the default branch holds', async () => {
        harness.mockHttp.onGet('/projects', { params: { offset: 0, size: 50 } })
            .reply(200, pageOf([projectView('CLOSED', { id: 'p1', branch: 'main', inDefaultBranch: true })]))

        expect(textOf(await executeTool('list_projects', {}, harness.client))).not.toContain('origin')
    })

    it.each([
        [{ include: ['details'] }, {}],
        [{ sort: 'updated' }, { sort: 'updated' }],
    ])('openl_list_projects with %j names the last change, which Studio is not asked for', async (args, params) => {
        harness.mockHttp.onGet('/projects', { params: { ...params, offset: 0, size: 50 } })
            .reply(200, pageOf([projectView('CLOSED', { id: 'p1' })]))

        const text = textOf(await executeTool('list_projects', args, harness.client))

        expect(text).toContain('| status | modified |')
        expect(text).toContain('| CLOSED | 2024-01-01T00:00:00Z by admin |')
    })

    it('openl_list_projects sorted by the last change names it, leaving out the time or the author Studio does not name', async () => {
        harness.mockHttp.onGet('/projects', { params: { sort: 'updated', offset: 0, size: 50 } }).reply(200, pageOf([
            projectView('CLOSED', { id: 'p1', modifiedBy: undefined }),
            projectView('CLOSED', { id: 'p2', modifiedAt: undefined }),
            projectView('CLOSED', { id: 'p3', modifiedAt: undefined, modifiedBy: undefined }),
        ]))

        const text = textOf(await executeTool('list_projects', { sort: 'updated' }, harness.client))

        expect(text).toContain('| CLOSED | 2024-01-01T00:00:00Z |')
        expect(text).toContain('| CLOSED | by admin |')
        expect(text).toContain('| CLOSED |  |')
        expect(text).not.toContain('undefined')
    })

    it('openl_list_projects returns requested summary and status expansions', async () => {
        harness.mockHttp.onGet('/projects', {
            params: { include: ['summary', 'status'], offset: 0, size: 50 },
        }).reply(200, {
            ...pageOf([
                projectView('OPENED', { id: 'p1', compileStatus: { compileState: 'warnings' } }),
                projectView('CLOSED', { id: 'p2', compileStatus: { compileState: 'idle' } }),
            ], { total: 2 }),
            repositoryCounts: [{ repository: 'design', count: 3 }],
            statusCounts: { OPENED: 2, CLOSED: 1 },
            tagCounts: [{ tag: 'release', count: 1 }],
            projectIndexHealth: {
                design: { state: 'ready', failedBranches: [] },
                rating: { state: 'indexing', failedBranches: [] },
                archive: { state: 'degraded', failedBranches: ['release'] },
            },
        })

        const text = textOf(await executeTool('list_projects', {
            include: ['summary', 'status'],
        }, harness.client))

        // The compile state each project carries fills its column
        expect(text).toContain('| status | compileState |')
        expect(text).toContain('| p1 | project1 | design |  | OPENED | warnings |')
        expect(text).toContain('| p2 | project1 | design |  | CLOSED | idle |')
        expect(text).toContain('Summary: {"repositoryCounts":[{"repository":"design","count":3}],'
            + '"statusCounts":{"OPENED":2,"CLOSED":1},"tagCounts":[{"tag":"release","count":1}]}')
        // A branch that failed keeps the projects Studio last indexed of it
        expect(text).toContain('The project index of rating (indexing), archive (degraded, failed: release) is not ready: '
            + 'projects of other branches may be missing, and a branch that failed lists its projects as last indexed.')
    })

    it('openl_list_projects adds nothing after the table while the project index of the repository listed is ready, nor the repositories the page describes', async () => {
        harness.mockHttp.onGet('/repos').reply(200, mockRepositories)
        harness.mockHttp.onGet('/projects', { params: { repository: 'design', offset: 0, size: 50 } }).reply(200, {
            ...pageOf([projectView('CLOSED', { id: 'p1' })]),
            repositories: { design: { name: 'Design', type: 'repo-git' } },
            projectIndexHealth: { design: { state: 'ready', failedBranches: [] }, rating: { state: 'indexing', failedBranches: [] } },
        })

        const text = textOf(await executeTool('list_projects', { repository: 'design' }, harness.client))

        expect(text.trimEnd().split('\n').at(-1)).toMatch(/^\| p1 \|/)
    })

    it('openl_list_projects pages the projects Studio pages, also from an offset off the page grid', async () => {
        const allProjects = projects(120, 'CLOSED')
        harness.mockHttp.onGet('/projects').reply((config) => {
            const offset = Number(config.params?.offset)
            const pageSize = Number(config.params?.size)
            const content = allProjects.slice(offset, offset + pageSize)
            return [200, pageOf(content, { pageNumber: Math.floor(offset / pageSize), pageSize, total: allProjects.length })]
        })

        const page = async (offset: number): Promise<string[]> =>
            textOf(await executeTool('list_projects', { limit: 50, offset }, harness.client)).split('\n')

        const [second, third, shifted] = [await page(50), await page(100), await page(25)]
        expect(second[0]).toBe('120 projects; 51–100 below, the next page at offset=100.')
        expect(second[4]).toContain('| p50 |')
        expect(third[0]).toBe('120 projects; 101–120 below.')
        expect(third.filter((line) => line.startsWith('| design:'))).toHaveLength(20)
        expect(shifted[0]).toBe('120 projects; 26–75 below, the next page at offset=75.')
        expect(shifted[4]).toContain('| p25 |')
    })

    it('openl_get_project answers the project Studio describes, its details and the projects using it in full on request', async () => {
        const usedBy = [{ id: 'p2', name: 'Rating (Deployment)', branch: 'main', status: 'CLOSED', repository: 'design' }]
        const details = { tags: { LOB: 'Dental' }, comment: 'Add rates', branchDefault: true, inDefaultBranch: true }
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('OPENED', { ...details, usedBy: usedBy as ProjectViewModel['usedBy'] }))

        const result = await executeTool('get_project', { projectId: 'design-project1' }, harness.client)
        const detailed = await executeTool('get_project', { projectId: 'design-project1', include: ['details'] }, harness.client)

        const { id, path, ...project } = projectView('OPENED')
        expect(dataOf(result)).toEqual({ projectId: id, ...project, usedBy: [{ id: 'p2', name: 'Rating (Deployment)' }] })
        expect(dataOf(detailed)).toEqual({ projectId: id, ...project, path, ...details, usedBy })
        // details is the tool's own: Studio is asked for none
        expect(harness.mockHttp.history.get.map((request) => request.params?.include)).toEqual([undefined, undefined])
    })

    it('reads a project downloaded from the Maven repository by its maven id, as a project of the workspace', async () => {
        const maven = 'maven:com.example:domain:1.0.0'
        harness.mockHttp.onGet(`/projects/${encodeURIComponent(maven)}`)
            .reply(200, projectView('LOCAL', { id: maven, name: 'Domain', readOnly: true }))

        const project = dataOf(await executeTool('get_project', { projectId: maven }, harness.client))

        expect(project).toMatchObject({ projectId: maven, name: 'Domain', readOnly: true })
    })

    it('names the capabilities of a project it reads, leaving out one Studio marks unavailable', async () => {
        const capabilities = { canOpen: true, canSave: false, canDeploy: true } as ProjectViewModel['capabilities']
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('OPENED', { capabilities }))

        const project = dataOf(await executeTool('get_project', { projectId: 'design-project1' }, harness.client))

        expect(project.capabilities).toEqual(['canOpen', 'canDeploy'])
    })

    it('answers the compile status Studio tells inside the project', async () => {
        const compileStatus = { compileState: 'ok' }
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('OPENED', {
            branch: 'main',
            revision: 'r1',
            repositoryInfo: { name: 'Design' },
            compileStatus,
        } as Partial<ProjectViewModel>))
        const project = dataOf(await executeTool('get_project', { projectId: 'design-project1' }, harness.client))

        expect(project.compileStatus).toEqual({ compileState: 'ok' })
        // openl_get_project keeps the repository of its one project
        expect(project.repositoryInfo).toEqual({ name: 'Design' })
    })

    it('openl_list_project_modules and openl_list_module_sheets read the modules and the worksheets of a project', async () => {
        const modules = [{ name: 'Main', path: 'rules/*.xlsx', modules: [{ name: 'Rates', path: 'rules/Rates.xlsx' }] }]
        harness.mockHttp.onGet('/projects/p1/modules').reply(200, modules)
        harness.mockHttp.onGet('/projects/p1/modules/Main%20Rules/sheets').reply(200, ['Rates', 'Tests'])

        const moduleResult = await executeTool('list_project_modules', { projectId: 'p1' }, harness.client)
        const sheetResult = await executeTool('list_module_sheets', {
            projectId: 'p1',
            module: 'Main Rules',
        }, harness.client)

        // A module a pattern matches is listed beside the module of the pattern
        expect(textOf(moduleResult)).toBe('2 modules.\n\n| module | path |\n| --- | --- |\n| Main | rules/*.xlsx |\n'
            + '| Rates | rules/Rates.xlsx |')
        expect(textOf(sheetResult)).toBe('2 sheets.\n\n| sheet |\n| --- |\n| Rates |\n| Tests |')
    })

    it('reads the page of modules and of worksheets the first line names (EPBDS-17067)', async () => {
        const modules = Array.from({ length: 5 }, (_, index) => ({ name: `M${index + 1}`, path: `rules/M${index + 1}.xlsx` }))
        harness.mockHttp.onGet('/projects/p1/modules').reply(200, modules)
        harness.mockHttp.onGet('/projects/p1/modules/M1/sheets').reply(200, ['S1', 'S2', 'S3'])

        const first = textOf(await executeTool('list_project_modules', { projectId: 'p1', limit: 2 }, harness.client))
        const next = textOf(await executeTool('list_project_modules', { projectId: 'p1', limit: 2, offset: 2 }, harness.client))
        const sheets = textOf(await executeTool('list_module_sheets', {
            projectId: 'p1',
            module: 'M1',
            limit: 1,
            offset: 2
        }, harness.client))

        expect(first.split('\n')[0]).toBe('5 modules; 1–2 below, the next page at offset=2.')
        expect(next).toBe('5 modules; 3–4 below, the next page at offset=4.\n\n| module | path |\n| --- | --- |\n'
            + '| M3 | rules/M3.xlsx |\n| M4 | rules/M4.xlsx |')
        expect(sheets).toBe('3 sheets; 3–3 below.\n\n| sheet |\n| --- |\n| S3 |')
    })
})

describe('module dependencies', () => {
    // As Studio answers: an empty list is left out
    const module = (id: string, rest: object = {}) => {
        const name = id.split('/')[1]
        return { id, name, path: `rules/${name}.xlsx`, ...rest }
    }
    const graph = {
        projects: [
            {
                name: 'Quotes',
                projectId: 'q1',
                dependencies: [{ name: 'Rates' }, { name: 'Common', autoIncluded: true }, { name: 'Lost', notOpened: true }],
                modules: [
                    module('Quotes/Main', {
                        dependencies: ['Quotes/Helper', 'Rates/Zone'],
                        dependents: ['Quotes/Helper'],
                        references: [
                            { text: 'Rates/Z*', modules: ['Rates/Zone'], file: 'rules/Main.xlsx', sheet: 'Env', cell: 'C5' },
                            { text: 'Helper', modules: ['Quotes/Helper'], file: 'rules/Main.xlsx', sheet: 'Env', cell: 'C6' },
                            { text: 'Nowhere', problem: 'notFound', file: 'rules/Main.xlsx', sheet: 'Env', cell: 'C7' },
                            { text: 'Same', problem: 'ambiguous', file: 'rules/main.md' },
                        ],
                    }),
                    module('Quotes/Helper', { dependents: ['Quotes/Main'] }),
                ],
            },
            { name: 'Rates', projectId: 'r1', dependents: ['Quotes'], modules: [module('Rates/Zone', { notCompiled: true })] },
        ],
        moduleCycles: [['Quotes/Helper', 'Quotes/Main']],
    }

    it('answers the cycles, the projects and each module with the cells its dependencies are written in', async () => {
        harness.mockHttp.onGet('/projects/p1/modules/graph').reply(200, graph)

        const text = textOf(await executeTool('get_module_dependencies', { projectId: 'p1' }, harness.client))

        expect(text).toBe([
            '2 projects, 3 modules, 1 cycle, 3 unresolved.',
            `Open in OpenL Studio: ${harness.client.publicUrl}projects/p1/graph`,
            'Module cycle: Quotes/Helper, Quotes/Main',
            'Project Quotes (q1) depends on: Rates, Common (auto-included), Lost (NOT OPEN)',
            'Quotes/Main (rules/Main.xlsx) uses: Rates/Zone by "Rates/Z*" [rules/Main.xlsx Env!C5], '
            + 'Quotes/Helper [rules/Main.xlsx Env!C6], "Nowhere" NOT FOUND [rules/Main.xlsx Env!C7], '
            + '"Same" AMBIGUOUS [rules/main.md]; used by: Quotes/Helper',
            'Quotes/Helper (rules/Helper.xlsx) used by: Quotes/Main',
            'Project Rates (r1) used by: Quotes',
            'Rates/Zone (rules/Zone.xlsx) NOT COMPILED, its dependencies are not known',
        ].join('\n'))
    })

    it('counts a name that a module writes in two cells once, and tells both cells', async () => {
        const nowhere = (cell: string) => ({ text: 'Nowhere', problem: 'notFound', file: 'Main.xlsx', sheet: 'Env', cell })
        const main = module('Quotes/Main', { references: [nowhere('C5'), nowhere('C6')] })
        harness.mockHttp.onGet('/projects/p1/modules/graph').reply(200, { projects: [{ name: 'Quotes', modules: [main] }] })

        const text = textOf(await executeTool('get_module_dependencies', { projectId: 'p1' }, harness.client))

        expect(text).toContain('1 project, 1 module, 1 unresolved.')
        expect(text).toContain('"Nowhere" NOT FOUND [Main.xlsx Env!C5], "Nowhere" NOT FOUND [Main.xlsx Env!C6]')
    })

    it('cuts a long list of names, so that one module does not take the whole answer', async () => {
        const dependents = Array.from({ length: 52 }, (_, index) => `Quotes/M${index}`)
        const types = module('Common/Types', { dependents })
        harness.mockHttp.onGet('/projects/p1/modules/graph').reply(200, { projects: [{ name: 'Common', modules: [types] }] })

        const text = textOf(await executeTool('get_module_dependencies', { projectId: 'p1' }, harness.client))

        expect(text).toMatch(/Quotes\/M49, … 2 more$/)
        expect(text).not.toContain('Quotes/M50')
    })

    it('leaves the modules out at the level of projects', async () => {
        harness.mockHttp.onGet('/projects/p1/modules/graph').reply(200, { ...graph, projectCycles: [['Quotes', 'Rates']] })

        const text = textOf(await executeTool('get_module_dependencies', { projectId: 'p1', level: 'projects' }, harness.client))

        expect(text).toBe([
            '2 projects, 1 cycle, 1 unresolved.',
            `Open in OpenL Studio: ${harness.client.publicUrl}projects/p1/graph?level=projects`,
            'Project cycle: Quotes, Rates',
            'Project Quotes (q1) depends on: Rates, Common (auto-included), Lost (NOT OPEN)',
            'Project Rates (r1) used by: Quotes',
        ].join('\n'))
    })

    it('reads the direct neighborhood of a module unless a depth is asked', async () => {
        harness.mockHttp.onGet('/projects/p1/modules/graph').reply(200, graph)

        const both = textOf(await executeTool('get_module_dependencies', { projectId: 'p1', module: 'Main' }, harness.client))
        const below = textOf(await executeTool('get_module_dependencies', {
            projectId: 'p1',
            module: 'Main',
            direction: 'dependencies'
        }, harness.client))
        await executeTool('get_module_dependencies', {
            projectId: 'p1',
            module: 'Rates/Zone',
            direction: 'dependents',
            depth: 3
        }, harness.client)

        expect(harness.mockHttp.history.get.map(({ params }) => params)).toEqual([
            { module: 'Main', depth: 1 },
            { module: 'Main', direction: 'dependencies', depth: 1 },
            { module: 'Rates/Zone', direction: 'dependents', depth: 3 },
        ])
        expect(both.split('\n').slice(0, 2)).toEqual([
            '2 projects, 3 modules, 1 cycle, 3 unresolved. "used by" names only what is listed here.',
            `Open in OpenL Studio: ${harness.client.publicUrl}projects/p1/graph?module=Main`,
        ])
        expect(below.split('\n')[0]).toBe('2 projects, 3 modules, 1 cycle, 3 unresolved.')
    })

    it.each([
        [{ level: 'projects', module: 'Main' }, 'module cannot be combined with level projects'],
        [{ depth: 2 }, 'direction and depth require module'],
        [{ direction: 'both' }, 'direction and depth require module'],
    ])('refuses %j', async (args, message) => {
        await expect(executeTool('get_module_dependencies', { projectId: 'p1', ...args }, harness.client)).rejects.toThrow(message)
    })

    it('cuts a graph over the size of an answer by whole lines, and says how to read the others', async () => {
        const modules = Array.from({ length: 900 }, (_, index) => module(`Quotes/Module${index}`, { dependents: ['Quotes/Main'] }))
        harness.mockHttp.onGet('/projects/p1/modules/graph')
            .reply(200, { projects: [{ ...graph.projects[0], modules }] })

        const text = textOf(await executeTool('get_module_dependencies', { projectId: 'p1' }, harness.client))

        expect(text.length).toBeLessThanOrEqual(25_000)
        expect(text).toMatch(/\n… \d+ more lines: narrow the graph by module, or read level projects\.$/)
    })
})

describe('project localization', () => {
    it('checks the localization files and names each problem by its file, its places in it and the key', async () => {
        harness.mockHttp.onGet(`${projectPath}/localization/problems`).reply(200, [
            {
                id: 7,
                summary: 'Written twice, on lines 1 and 3: the last text wins.',
                severity: 'WARN',
                location: { type: 'localization', path: 'i18n/message.properties', line: 3, key: 'greeting', places: [{ line: 3, column: 0, endLine: 3, endColumn: 8 }] },
            },
        ])

        const text = textOf(await executeTool('project_localization_problems', { projectId }, harness.client))

        expect(text.split('\n')).toEqual([
            '1 problem in the localization files:',
            'WARN i18n/message.properties 3:1-3:8 greeting: Written twice, on lines 1 and 3: the last text wins.',
        ])
        // The places are those of the file, which an agent edits.
        expect(harness.mockHttp.history.get[0].params).toMatchObject({ positions: 'file' })
    })

    it('says so when the localization files have no problems', async () => {
        harness.mockHttp.onGet(`${projectPath}/localization/problems`).reply(200, [])

        expect(textOf(await executeTool('project_localization_problems', { projectId }, harness.client)))
            .toBe('No problems in the localization files.')
    })

    /** A page of the keys as Studio answers it, with the languages of the project beside the page. */
    const messagesPage = (content: object[], total: number, languages: object[] = [{ tag: '' }, { tag: 'de' }, { tag: 'fr', legacy: true }]) =>
        ({ ...pageOf(content, { pageSize: 2, total }), languages })

    it('reads a page of the keys as a table, a column per language', async () => {
        harness.mockHttp.onGet(`${projectPath}/localization`).reply(200, messagesPage([
            { key: 'greeting', values: { '': 'Hello, {0}!', de: 'Hallo, {0}!', fr: '' }, warnings: [{ language: 'fr', summary: 'Placeholders [] differ from [0].' }] },
            { key: 'note', values: { '': null, de: 'Notiz | kurz' }, shared: { fr: { value: 'Une note', project: 'Base', projectId: 'b1' } } },
        ], 5))

        const text = textOf(await executeTool('project_localization_messages', { projectId, search: ' gree', limit: 2, offset: 2 }, harness.client))

        expect(text.split('\n')).toEqual([
            '5 keys; 3–4 below, the next page at offset=4.',
            '',
            '| key | default | de | fr | warnings |',
            '| --- | --- | --- | --- | --- |',
            String.raw`| greeting | Hello, {0}! | Hallo, {0}! | "" | fr: Placeholders [] differ from [0]. |`,
            String.raw`| note | (no value) | Notiz \| kurz | [Base] Une note |  |`,
            '',
            'Not in UTF-8: fr; the first change writes such a file whole in UTF-8.',
        ])
        expect(harness.mockHttp.history.get[0].params).toEqual({ search: ' gree', offset: 2, size: 2 })
    })

    it('reads one key alone, whatever the filters, and says when nothing has it', async () => {
        harness.mockHttp.onGet(`${projectPath}/localization`)
            .replyOnce(200, messagesPage([{ key: 'total', values: { '': 'Total' } }], 1))
            .onGet(`${projectPath}/localization`)
            .replyOnce(200, messagesPage([], 0))

        const text = textOf(await executeTool('project_localization_messages', { projectId, key: 'total', problems: true }, harness.client))
        const missing = textOf(await executeTool('project_localization_messages', { projectId, key: 'nowhere' }, harness.client))

        expect(text).toContain('| total | Total |  |  |  |')
        expect(text).toContain('An empty cell falls back to the parent language')
        expect(harness.mockHttp.history.get[0].params).toEqual({ key: 'total', offset: 0, size: 50 })
        expect(missing).toBe("No language of the project, nor of a project it depends on, has the key 'nowhere'.")
    })

    it('tells how to start the localization of a project without its files', async () => {
        harness.mockHttp.onGet(`${projectPath}/localization`).reply(200, pageOf([], { total: 0 }))

        expect(textOf(await executeTool('project_localization_messages', { projectId }, harness.client)))
            .toContain('The project has no localization files')
    })

    it('sends the changes in one batch, as Studio names them', async () => {
        harness.mockHttp.onPost(`${projectPath}/localization/actions`).reply(204)

        const text = textOf(await executeTool('project_localization_edit', {
            projectId,
            actions: [
                { action: 'set_value', key: 'total', language: 'de', value: 'Summe: {0}' },
                { action: 'remove_value', key: 'total', language: 'fr' },
                // The operation as the REST API names it, and the arguments under the names agents carry over
                { operation: 'addKey', key: 'note', texts: { '': 'A note' } },
                { action: 'remove_key', key: 'old' },
                { action: 'add_language', language: 'it' },
                { action: 'add_language', language: 'es', values: { total: 'Total' } },
            ],
        }, harness.client))

        expect(text).toBe('6 changes written to the localization files.')
        expect(bodyOf(harness.mockHttp.history.post[0])).toEqual({
            actions: [
                { operation: 'setValue', key: 'total', language: 'de', value: 'Summe: {0}' },
                { operation: 'removeValue', key: 'total', language: 'fr' },
                { operation: 'addKey', key: 'note', values: { '': 'A note' } },
                { operation: 'removeKey', key: 'old' },
                { operation: 'addLanguage', language: 'it' },
                { operation: 'addLanguage', language: 'es', values: { total: 'Total' } },
            ],
        })
    })

    it('refuses a change without what its action takes, or with what it does not, before Studio is called', async () => {
        const refused = (action: object) => executeTool('project_localization_edit', { projectId, actions: [action] }, harness.client)

        await expect(refused({ action: 'set_value', key: 'total', language: 'de' })).rejects.toThrow("'set_value' takes 'value'.")
        await expect(refused({ action: 'remove_key', key: 'total', language: 'de' })).rejects.toThrow("'remove_key' takes no 'language'.")
        await expect(refused({ action: 'add_key', key: 'note', values: {} })).rejects.toThrow('at least one language')
        await expect(refused({ action: 'set_value', key: 'total', language: 'de-LU', value: 'x' })).rejects.toThrow("'de_LU'")
        // The engine names the file of a locale with the country in upper case: it would never read message_de_lu.
        await expect(refused({ action: 'add_language', language: 'de_lu' })).rejects.toThrow("'de_LU'")
        expect(harness.mockHttp.history.post).toHaveLength(0)
    })
})

describe('project status', () => {
    it('starts lazy compilation on idle by default and returns the resulting status', async () => {
        harness.mockHttp
            .onGet(projectPath)
            .replyOnce(200, withStatus({ compileState: 'idle' }))
            .onGet(projectPath)
            .replyOnce(200, withStatus(compiled('ok', [], 34)))
        harness.mockHttp.onGet(`${projectPath}/tables`, { params: { offset: 0, size: 1 } }).reply(200, pageOf([], { pageSize: 1, total: 0 }))

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        expect(text).toBe('Compile state: ok; 0 errors, 0 warnings; 34 test tables; 1 of 1 module compiled.\nBranch: main.')
        expect(harness.mockHttp.history.get.filter((request) => request.url.endsWith('/tables'))).toHaveLength(1)
        // The default path above starts compilation, so MCP clients must not be
        // told that the tool is unconditionally read-only.
        expect(getAllTools().find((tool) => tool.name === 'project_status')?.annotations?.readOnlyHint).toBe(false)
    })

    it('tells the warnings of the localization files of a project that stays idle, each in its file', async () => {
        const idle = withStatus({
            compileState: 'idle',
            compilation: {
                messages: {
                    total: 2,
                    errors: 0,
                    warnings: 2,
                    items: [
                        {
                            id: 1,
                            summary: 'Written twice, on lines 1 and 3: the last text wins.',
                            severity: 'WARN',
                            location: { type: 'localization', path: 'i18n/message.properties', line: 3, key: 'greeting', places: [{ line: 3, column: 0, endLine: 3, endColumn: 8 }] },
                        },
                        {
                            id: 2,
                            summary: '2 keys are not translated into French: the default texts are shown.',
                            severity: 'WARN',
                            location: { type: 'localization', path: 'i18n/message_fr.properties', line: 1, language: 'fr' },
                        },
                    ],
                },
            },
        })
        harness.mockHttp.onGet(projectPath).reply(200, idle)
        harness.mockHttp.onGet(`${projectPath}/tables`, { params: { offset: 0, size: 1 } }).reply(200, pageOf([], { pageSize: 1, total: 0 }))

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        // Nothing compiles, yet every warning of the files is told: none names a table to be counted in another.
        expect(text).toBe('Compile state: idle; 0 errors, 2 warnings.\nBranch: main.\n\n'
            + 'Messages, errors first, 2 of 2:\n'
            + 'WARN i18n/message.properties 3:1-3:8 greeting: Written twice, on lines 1 and 3: the last text wins.\n'
            + 'WARN i18n/message_fr.properties: 2 keys are not translated into French: the default texts are shown.\n\n'
            + 'Studio has no compilable module registered for this project; compileState remains idle.')
    })

    it('names the dependencies the compilation cannot see, closed or missing (EPBDS-17398)', async () => {
        const items = [{ id: 1, summary: "Identifier 'sprProject1' is not found.", severity: 'ERROR' }]
        harness.mockHttp.onGet(projectPath).reply(200, {
            ...withStatus(compiled('errors', items)),
            dependencies: [
                { name: 'sprProject1', status: 'CLOSED' },
                { name: 'Rates', status: 'CLOSED', maven: true },
                { name: 'Common', status: 'OPENED' },
                { name: 'Lost', missing: true },
            ],
        })

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        expect(text.split('\n')[2]).toBe('Not compiled with it: sprProject1 (closed), Lost (missing); '
            + 'openl_open_project with openDependencies opens the closed ones.')
    })

    it('cuts many compile messages to the limit and names the arguments that choose them', async () => {
        const items = Array.from({ length: 400 }, (_, id) => ({ id, summary: `Field 'f${id}' is not defined.${' '.repeat(60)}`, severity: 'ERROR' }))
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(compiled('errors', items)))

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        expect(text.length).toBeLessThanOrEqual(25_000)
        expect(text).toContain('\nMessages, errors first, 400 of 400:\n')
        expect(text).toMatch(/\n… \d+ more messages: choose them with severity or limit\.$/)
    })

    it('compiles the project again from files another program changed, with a note to read its tables again', async () => {
        harness.mockHttp
            .onGet(projectPath)
            .replyOnce(200, withStatus({ ...compiled('ok', [], 34), changedOnDisk: true }))
            .onGet(projectPath)
            .replyOnce(200, withStatus(compiled('ok', [], 35)))
        harness.mockHttp
            .onGet(projectPath, { params: STATUS_SUMMARY_QUERY })
            .replyOnce(200, withStatus({ compileState: 'ok', changedOnDisk: true }))
            .onGet(projectPath, { params: STATUS_SUMMARY_QUERY })
            .replyOnce(200, withStatus({ compileState: 'compiling' }))
            .onGet(projectPath, { params: STATUS_SUMMARY_QUERY })
            .reply(200, withStatus({ compileState: 'ok' }))
        harness.mockHttp.onGet(`${projectPath}/modules`).reply(200, [{ name: 'Main Rules', path: 'rules/Main.xlsx' }])
        harness.mockHttp.onPost(`${projectPath}/modules/Main%20Rules/compile`).reply((config) => [config.params?.reset ? 202 : 400])

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        expect(harness.mockHttp.history.post).toHaveLength(1)
        expect(text).toMatch(/^Compile state: ok; .*35 test tables/)
        expect(text).toMatch(/\n\nFiles of the project were changed outside Studio, .*Read the tables again/)
    })

    it('compiles a project whose compilation was stopped again, and answers its result', async () => {
        harness.mockHttp
            .onGet(projectPath)
            .replyOnce(200, withStatus(compiled('cancelled')))
            .onGet(projectPath)
            .replyOnce(200, withStatus(compiled('ok', [], 3)))
        harness.mockHttp.onGet(projectPath, { params: STATUS_SUMMARY_QUERY })
            .reply(200, withStatus({ compileState: 'ok' }))
        harness.mockHttp.onGet(`${projectPath}/modules`).reply(200, [{ name: 'Main Rules', path: 'rules/Main.xlsx' }])
        harness.mockHttp.onPost(`${projectPath}/modules/Main%20Rules/compile`).reply(202)

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        expect(harness.mockHttp.history.post).toHaveLength(1)
        expect(text)
            .toBe('Compile state: ok; 0 errors, 0 warnings; 3 test tables; 1 of 1 module compiled.\nBranch: main.')
    })

    it('waits for a compilation already running, such as the one after an edit, and answers its result', async () => {
        harness.mockHttp
            .onGet(projectPath)
            .replyOnce(200, withStatus({ ...compiled('compiling'), compileState: 'compiling' }))
            .onGet(projectPath, { params: STATUS_SUMMARY_QUERY })
            .replyOnce(200, withStatus({ compileState: 'compiling' }))
            .onGet(projectPath, { params: STATUS_SUMMARY_QUERY })
            .replyOnce(200, withStatus({ compileState: 'errors' }))
            .onGet(projectPath)
            .replyOnce(200, withStatus(compiled('errors', [{ summary: 'Bad formula', severity: 'ERROR' }])))

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        expect(text).toBe('Compile state: errors; 0 errors, 0 warnings; 0 test tables; 1 of 1 module compiled.\nBranch: main.\n\n'
            + 'Messages, errors first, 1 of 1:\nERROR: Bad formula')
        expect(harness.mockHttp.history.get.some((request) => request.url.endsWith('/tables'))).toBe(false)
    })

    it('reports a compilation that outlasts timeoutMs as compiling, without the counts it has not made yet', async () => {
        harness.mockHttp.onGet(projectPath).reply(200, withStatus({ ...compiled('compiling'), compileState: 'compiling' }))

        const text = textOf(await executeTool('project_status', { projectId, timeoutMs: 300 }, harness.client))

        // Zero errors of a compilation that has not ended would read as a project that compiles
        expect(text).toBe('Compile state: compiling; 1 of 1 module compiled.\nBranch: main.\n\n'
            + 'The compilation is still running in Studio. Call openl_project_status again for its result.')
    })

    it('reports an idle project as compiling when its compilation outlasts timeoutMs', async () => {
        harness.mockHttp
            .onGet(projectPath)
            .replyOnce(200, withStatus({ compileState: 'idle' }))
            .onGet(projectPath)
            .reply(200, withStatus({ compileState: 'compiling' }))
        harness.mockHttp.onGet(`${projectPath}/tables`).timeout()

        const text = textOf(await executeTool('project_status', {
            projectId,
            timeoutMs: 300
        }, harness.client))

        expect(text).toMatch(/^Compile state: compiling\.\n.*Call openl_project_status again/s)
        expect(harness.mockHttp.history.get.find((request) => request.url.endsWith('/tables'))?.timeout).toBe(300)
    })

    it('switches an opened project to the requested branch before reading its state', async () => {
        let openedBranch = 'main'
        harness.mockHttp.onGet(projectPath).reply((config) => [200, config.params?.include
            ? withStatus(compiled('ok'), { branch: openedBranch })
            : { id: projectId, repository: 'design', status: 'OPENED', branch: openedBranch }])
        harness.mockHttp.onPatch(projectPath).reply((config) => {
            openedBranch = bodyOf(config).branch
            return [204]
        })

        const result = await executeTool('project_status', { projectId, branch: 'develop' }, harness.client)

        expect(textOf(result)).toContain('\nBranch: develop.')
        // The dependencies follow the project onto the branch, as a switch in Studio takes them
        expect(harness.mockHttp.history.patch.map(bodyOf)).toEqual([{ branch: 'develop', switchDependencies: true }])
    })

    it('reads the status of the branch the project is opened on without switching it', async () => {
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(compiled('ok'), { branch: 'develop' }))

        const result = await executeTool('project_status', { projectId, branch: 'develop' }, harness.client)

        expect(textOf(result)).toMatch(/^Compile state: ok; .*\nBranch: develop\.$/)
        expect(harness.mockHttp.history.patch).toHaveLength(0)
    })

    it('reads a final compile state once, without compiling the project', async () => {
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(compiled('errors', [
            { id: 7, summary: "Datatype 'Foo' not found", severity: 'ERROR' },
        ])))

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        expect(text).toMatch(/^Compile state: errors;.*\nERROR: Datatype 'Foo' not found$/s)
        expect(harness.mockHttp.history.get).toHaveLength(1)
    })

    it('drops the messages of a successful compilation and keeps its counts', async () => {
        const fixture: ProjectStatusView = {
            compileState: 'ok',
            compilation: {
                messages: { items: [{ id: 1, summary: 'INFO_ITEM', severity: 'INFO' }], total: 1, errors: 0, warnings: 0 },
                modules: { total: 2, compiled: 2, compiledModules: ['A', 'B'] },
                tests: { total: 7 },
            },
        }
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(fixture))

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        // The modules are counted, not named again
        expect(text).toBe('Compile state: ok; 0 errors, 0 warnings; 7 test tables; 2 of 2 modules compiled.\nBranch: main.')
    })

    it('keeps the messages of a successful compilation of the severity asked for', async () => {
        harness.mockHttp.onGet(projectPath).reply(200, withStatus({
            compileState: 'ok',
            compilation: {
                messages: { items: [{ id: 1, summary: 'INFO_ITEM', severity: 'INFO' }], total: 1, errors: 0, warnings: 0 },
                modules: { total: 1, compiled: 1 },
            },
        }))

        const text = textOf(await executeTool('project_status', { projectId, severity: ['INFO'] }, harness.client))

        expect(text).toMatch(/\nMessages, errors first, 1 of 1:\nINFO: INFO_ITEM$/)
    })

    it('names the tables of each changed workbook on request, comparing them one by one with the saved revision', async () => {
        const fixture: ProjectStatusView = {
            compileState: 'ok',
            compilation: { messages: { items: [], total: 0, errors: 0, warnings: 0 }, modules: { total: 1, compiled: 1 }, tests: { total: 0 } },
            pendingChanges: { total: 3, files: [
                { path: 'Rating/rules/Main.xlsx', type: 'modified' },
                { path: 'Rating/rules.xml', type: 'modified' },
                { path: 'Rating/rules/New.xlsx', type: 'added' },
            ] },
        }
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(fixture, { branch: 'main', revision: 'r1', path: 'Rating' }))
        harness.mockHttp.onPost(`${projectPath}/compare`).reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [
            { name: 'Rates', status: 'changed', children: [
                { name: 'RateCard', status: 'changed' },
                // a table only pushed down by the rows inserted above it holds the same
                { name: 'Base', status: 'equal' },
                { name: 'Limits', status: 'moved' },
                // a note beside the tables is no table
                { name: 'Note: rates are approximate', status: 'changed', other: true },
            ] },
            { name: 'Notes', status: 'changed', children: [
                { name: 'Reviewed in May', status: 'changed', other: true },
            ] },
        ] })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = textOf(await executeTool('project_status', { projectId, changes: true }, harness.client))

        // The project is read once, with its status and its path
        expect(harness.mockHttp.history.get.filter((request) => request.url === projectPath)).toHaveLength(1)
        // Only the changed workbook is compared, by its path in the project, the saved revision against the working copy
        expect(harness.mockHttp.history.post.map(bodyOf)).toEqual([{
            first: { path: 'rules/Main.xlsx', branch: 'main', revision: 'r1' },
            second: { path: 'rules/Main.xlsx' },
        }])
        expect(text).toBe('Compile state: ok; 0 errors, 0 warnings; 0 test tables; 1 of 1 module compiled.\nBranch: main. Revision: r1.\n'
            + 'Changed since the last save, 3 files:\n- rules/Main.xlsx modified: Rates/RateCard changed, Rates/Limits moved\n'
            + '- rules.xml modified\n- rules/New.xlsx added')
    })

    it('names the first 50 changed files and counts the others, comparing only the workbooks named', async () => {
        const files = Array.from({ length: 52 }, (_, index) => ({ path: `Rating/rules/T${index + 1}.xlsx`, type: 'modified' as const }))
        harness.mockHttp.onGet(projectPath).reply(200, withStatus({ compileState: 'ok', pendingChanges: { total: 52, files } },
            { revision: 'r1', path: 'Rating' }))
        harness.mockHttp.onPost(`${projectPath}/compare`).reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: true, sheets: [] })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const lines = textOf(await executeTool('project_status', { projectId, changes: true }, harness.client)).split('\n')

        expect(lines.filter((line) => line.startsWith('- rules/'))).toHaveLength(50)
        expect(lines).toContain('- rules/T50.xlsx modified')
        expect(lines).not.toContain('- rules/T51.xlsx modified')
        expect(lines.at(-1)).toBe('- … 2 more files: openl_repository_project_revision_changes lists them all.')
        expect(harness.mockHttp.history.post).toHaveLength(50)
    })

    it('names a message about a localization file by the file, its places from 1 and the key', async () => {
        const fixture: ProjectStatusView = {
            compileState: 'warnings',
            compilation: {
                messages: {
                    items: [
                        {
                            id: 1,
                            summary: 'Full-width',
                            severity: 'WARN',
                            location: {
                                type: 'localization',
                                path: 'i18n/message_zh_TW.properties',
                                line: 2,
                                key: 'total',
                                language: 'zh_TW',
                                places: [{ line: 2, column: 12, endLine: 2, endColumn: 13 }, { line: 2, column: 19, endLine: 2, endColumn: 22 }],
                            },
                        },
                        { id: 2, summary: 'Untranslated', severity: 'WARN', location: { type: 'localization', path: 'i18n/message_fr.properties', line: 1 } },
                    ],
                    total: 2,
                    errors: 0,
                    warnings: 2,
                },
                modules: { total: 2, compiled: 2 },
                tests: { total: 0 },
            },
        }
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(fixture))

        const text = textOf(await executeTool('project_status', { projectId, grouped: false }, harness.client))

        expect(text.split('\n').slice(-2)).toEqual([
            'WARN i18n/message_zh_TW.properties 2:13, 2:20-2:22 total: Full-width',
            'WARN i18n/message_fr.properties: Untranslated',
        ])
    })

    it('names the place of a message by its table, without the project the status is of', async () => {
        const table = { type: 'table', id: 't1', name: 'Rates', module: 'Main', cell: 'B2', start: 0, end: 4 }
        const fixture: ProjectStatusView = {
            compileState: 'errors',
            compilation: {
                messages: {
                    items: [
                        { id: 1, summary: 'Bad formula', severity: 'ERROR', stacktrace: true, location: table },
                        { id: 2, summary: 'Bad type', severity: 'ERROR', location: { ...table, projectId: 'dep', project: 'Common' } },
                        { id: 3, summary: 'Bad module', severity: 'ERROR', location: { type: 'module', module: 'Main' } },
                    ],
                    total: 3,
                    errors: 3,
                    warnings: 0,
                },
                modules: { total: 1, compiled: 1 },
                tests: { total: 0 },
            },
        }
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(fixture))

        const text = textOf(await executeTool('project_status', { projectId, grouped: false }, harness.client))

        // A message of a dependency names its project first, and one without a table its module
        expect(text.split('\n').slice(-3)).toEqual([
            'ERROR Rates (t1) B2: Bad formula',
            'ERROR Common: Rates (t1) B2: Bad type',
            'ERROR module Main: Bad module',
        ])
    })

    it.each([
        [{}, [
            "ERROR RateCalc (RateCalc): Need to close '(' (+1 more)",
            "ERROR RateTest (RateTest): Cannot parse '2.55' (+2 more)",
            'WARN RateCalc (RateCalc): Unused value'
        ]],
        [{ grouped: false }, [
            "ERROR RateCalc (RateCalc): Need to close '('",
            "ERROR RateCalc (RateCalc): Identifier 'round' is not found",
            "ERROR RateTest (RateTest): Cannot parse '2.55'",
            "ERROR RateTest (RateTest): Cannot parse '31.24'",
            "ERROR RateTest (RateTest): Cannot parse '47.96'",
            'WARN RateCalc (RateCalc): Unused value'
        ]],
    ])("counts the messages of a table after its first of a severity in 'more' unless %j", async (options, lines) => {
        const at = (id: string, summary: string, severity = 'ERROR') => ({ summary, severity, location: { id, name: id } })
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(compiled('errors', [
            at('RateCalc', "Need to close '('"),
            at('RateCalc', "Identifier 'round' is not found"),
            at('RateTest', "Cannot parse '2.55'"),
            at('RateTest', "Cannot parse '31.24'"),
            at('RateCalc', 'Unused value', 'WARN'),
            at('RateTest', "Cannot parse '47.96'"),
        ])))

        const text = textOf(await executeTool('project_status', { projectId, ...options }, harness.client))

        expect(text.split('\n').slice(-lines.length)).toEqual(lines)
    })

    it.each([
        [{}, ['ERROR_THIRD', 'ERROR_FIFTH', 'WARN_FIRST', 'WARN_FOURTH', 'INFO_SECOND']],
        [{ severity: ['ERROR', 'INFO'] }, ['ERROR_THIRD', 'ERROR_FIFTH', 'INFO_SECOND']],
        [{ limit: 3 }, ['ERROR_THIRD', 'ERROR_FIFTH', 'WARN_FIRST']],
    ])('sorts the messages by severity, then filters and caps them as %j asks', async (options, summaries) => {
        // Backend returns items in id-ascending order — WARNs first, then ERRORs.
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(compiled('errors', [
            { id: 1, summary: 'WARN_FIRST', severity: 'WARN' },
            { id: 2, summary: 'INFO_SECOND', severity: 'INFO' },
            { id: 3, summary: 'ERROR_THIRD', severity: 'ERROR' },
            { id: 4, summary: 'WARN_FOURTH', severity: 'WARN' },
            { id: 5, summary: 'ERROR_FIFTH', severity: 'ERROR' },
        ])))

        const text = textOf(await executeTool('project_status', {
            projectId,
            ...options
        }, harness.client))

        expect(text.split('\n').slice(-summaries.length)).toEqual(summaries.map((summary) => `${summary.split('_')[0]}: ${summary}`))
    })

    it('cuts a status over the size limit by whole messages, errors first, and says how to read the rest', async () => {
        const items = Array.from({ length: 400 }, (_, id) => ({
            id,
            summary: `${id % 2 ? 'WARN' : 'ERROR'} ${'x'.repeat(100)}`,
            severity: id % 2 ? 'WARN' : 'ERROR',
        }))
        harness.mockHttp.onGet(projectPath).reply(200, withStatus(compiled('errors', items)))

        const text = textOf(await executeTool('project_status', { projectId }, harness.client))

        const lines = text.split('\n')
        const messages = lines.slice(lines.indexOf('Messages, errors first, 400 of 400:') + 1, -1)
        expect(text.length).toBeLessThanOrEqual(25_000)
        expect(lines[0]).toMatch(/^Compile state: errors;/)
        expect(messages.length).toBeGreaterThan(100)
        // The 200 errors come before the 200 warnings
        expect(messages.slice(0, 200).every((line) => line.startsWith('ERROR: '))).toBe(true)
        expect(lines.at(-1)).toBe(`… ${400 - messages.length} more messages: choose them with severity or limit.`)
    })
})

describe('open, save and close', () => {
    it.each([
        // The dependencies open with it, as Studio opens them (EPBDS-17398), and follow it to its branch (EPBDS-8462)
        [{}, { status: 'OPENED', openDependencies: true, switchDependencies: true }],
        [{ branch: 'develop' }, { status: 'OPENED', openDependencies: true, switchDependencies: true, branch: 'develop' }],
        [{ revision: 'abc123' }, { status: 'OPENED', revision: 'abc123', openDependencies: true, switchDependencies: true }],
        [{ openDependencies: true }, { status: 'OPENED', openDependencies: true, switchDependencies: true }],
        // Asked to, it opens alone
        [{ openDependencies: false }, { status: 'OPENED', openDependencies: false }],
    ])('openl_open_project opens a closed project as %j asks', async (args, patch) => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('CLOSED'))
        harness.mockHttp.onPatch(lifecyclePath).reply(204)

        const result = await executeTool('open_project', { projectId: 'design-project1', ...args }, harness.client)

        expect(harness.mockHttp.history.patch.map(bodyOf)).toEqual([patch])
        expect(dataOf(result)).toEqual({ opened: true })
    })

    it('openl_open_project leaves an opened project as it is, which Studio would refuse to open again', async () => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('EDITING'))

        const result = await executeTool('open_project', { projectId: 'design-project1' }, harness.client)

        expect(harness.mockHttp.history.patch).toHaveLength(0)
        expect(dataOf(result)).toEqual({ alreadyOpen: true })
    })

    it('openl_open_project switches the branch alone of an opened project', async () => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('OPENED'))
        harness.mockHttp.onPatch(lifecyclePath).reply(204)

        const result = await executeTool('open_project', {
            projectId: 'design-project1',
            branch: 'develop',
        }, harness.client)

        expect(harness.mockHttp.history.get).toHaveLength(1)
        // The dependencies follow it onto the branch, as a switch in Studio takes them
        expect(harness.mockHttp.history.patch.map(bodyOf)).toEqual([{ branch: 'develop', switchDependencies: true }])
        expect(dataOf(result)).toEqual({ opened: true })
    })

    it('openl_open_project opens an opened project again on the branch at the revision asked for (EPBDS-16798)', async () => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('OPENED'))
        harness.mockHttp.onPatch(lifecyclePath).reply(204)

        const result = await executeTool('open_project', {
            projectId: 'design-project1',
            branch: 'develop',
            revision: 'abc123',
            openDependencies: true
        }, harness.client)

        expect(harness.mockHttp.history.patch.map(bodyOf)).toEqual([
            { status: 'OPENED', revision: 'abc123', openDependencies: true, switchDependencies: true, branch: 'develop' },
        ])
        expect(dataOf(result)).toEqual({ opened: true })
    })

    it('openl_open_project reports why it failed to open on a branch, without a second attempt', async () => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('CLOSED'))
        harness.mockHttp.onPatch(lifecyclePath).reply(404, { message: "Branch 'missing' is not found." })

        await expect(executeTool('open_project', {
            projectId: 'design-project1',
            branch: 'missing',
        }, harness.client)).rejects.toThrow(/Branch 'missing' is not found/)
        expect(harness.mockHttp.history.patch).toHaveLength(1)
    })

    it('openl_save_project saves and closes the project in one PATCH', async () => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('EDITING'))
        harness.mockHttp.onPatch(lifecyclePath).reply(204)

        const result = await executeTool('save_project', {
            projectId: 'design-project1',
            comment: 'Save and close',
            closeAfterSave: true,
        }, harness.client)

        expect(harness.mockHttp.history.patch.map(bodyOf)).toEqual([{ save: true, comment: 'Save and close', status: 'CLOSED' }])
        expect(dataOf(result)).toEqual({ saved: true, closed: true })
    })

    it('openl_save_project omits the comment for a file repository', async () => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('EDITING', {
            repositoryInfo: { name: 'File', features: { comments: false } },
        }))
        harness.mockHttp.onPatch(lifecyclePath).reply(204)

        const result = await executeTool('save_project', {
            projectId: 'design-project1',
        }, harness.client)

        expect(harness.mockHttp.history.patch.map(bodyOf)).toEqual([{ save: true }])
        expect(dataOf(result)).toEqual({ saved: true })
    })

    it('openl_save_project closes a project without unsaved changes when closeAfterSave asks for it', async () => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('OPENED'))
        harness.mockHttp.onPatch(lifecyclePath).reply(204)

        const result = await executeTool('save_project', {
            projectId: 'design-project1',
            comment: 'Save and close',
            closeAfterSave: true
        }, harness.client)

        expect(harness.mockHttp.history.patch.map(bodyOf)).toEqual([{ status: 'CLOSED' }])
        expect(dataOf(result)).toEqual({ saved: false, closed: true })
    })

    it.each([
        ['a project without unsaved changes', 'OPENED', {}, { status: 'CLOSED' }, { closed: true }],
        [
            'saving the changes',
            'EDITING',
            { saveChanges: true, comment: 'Save before close' },
            { save: true, comment: 'Save before close', status: 'CLOSED' },
            { closed: true, saved: true }
        ],
        [
            'discarding the changes',
            'EDITING',
            { discardChanges: true },
            { status: 'CLOSED', discardChanges: true },
            { closed: true, discarded: true }
        ],
    ] as const)('openl_close_project closes %s in one PATCH', async (_case, status, args, patch, answer) => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView(status))
        harness.mockHttp.onPatch(lifecyclePath).reply(204)

        const result = await executeTool('close_project', {
            projectId: 'design-project1',
            ...args
        }, harness.client)

        expect(harness.mockHttp.history.patch.map(bodyOf)).toEqual([patch])
        expect(dataOf(result)).toEqual(answer)
    })

    it('openl_close_project saves and closes a file repository project without a comment', async () => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('EDITING', {
            repositoryInfo: { name: 'File', features: { comments: false } },
        }))
        harness.mockHttp.onPatch(lifecyclePath).reply(204)

        const result = await executeTool('close_project', {
            projectId: 'design-project1',
            saveChanges: true
        }, harness.client)

        expect(harness.mockHttp.history.patch.map(bodyOf)).toEqual([{ save: true, status: 'CLOSED' }])
        expect(dataOf(result)).toEqual({ closed: true, saved: true })
    })

    it('openl_close_project takes discardChanges as the one confirmation of discarding unsaved changes', async () => {
        // The tool is marked destructive, for the client to ask the user too
        expect(getAllTools().find((tool) => tool.name === 'close_project')?.inputSchema.properties).not.toHaveProperty('confirmDiscard')
    })

    it.each([
        ['neither saveChanges nor discardChanges', {}, /unsaved changes.*saveChanges.*discardChanges/s],
        [
            'both saveChanges and discardChanges',
            { saveChanges: true, discardChanges: true, comment: 'c' },
            /Cannot set both saveChanges and discardChanges/
        ],
    ])('openl_close_project refuses to close unsaved changes with %s', async (_case, args, message) => {
        harness.mockHttp.onGet(lifecyclePath).reply(200, projectView('EDITING'))

        await expect(executeTool('close_project', { projectId: 'design-project1', ...args }, harness.client)).rejects.toThrow(message)
        expect(harness.mockHttp.history.patch).toHaveLength(0)
    })
})

describe('branches, creation and copies', () => {
    /** The id Studio answers a create or a copy with, the one the project list shows. */
    const createdId = 'T19W2T33ZAYMF'

    it.each(['abc123', undefined])('openl_create_project_branch creates the branch from the revision %s', async (revision) => {
        harness.mockHttp.onPost(`${projectPath}/branches`).reply(201)

        const result = await executeTool('create_project_branch', {
            projectId,
            branch: 'feature/test-branch',
            revision,
        }, harness.client)

        expect(bodyOf(harness.mockHttp.history.post[0])).toEqual({ branch: 'feature/test-branch', revision })
        expect(dataOf(result)).toEqual({ created: 'feature/test-branch' })
    })

    it.each([undefined, 'dev'])('openl_create_project creates an empty project on the branch %s and answers its id', async (branch) => {
        harness.mockHttp.onGet('/repos').reply(200, mockRepositories)
        harness.mockHttp.onPut('/repos/design/projects/Offer-CW').reply(200, { id: createdId, revision: 'abc123', branch: branch ?? 'main' })

        const result = await executeTool('create_project', {
            repository: 'Design Repository',
            name: 'Offer-CW',
            branch,
        }, harness.client)

        expect(dataOf(result)).toEqual({ projectId: createdId, branch: branch ?? 'main', revision: 'abc123' })
    })

    it.each([undefined, 'dev'])('openl_create_project copies a project on Studio onto the branch %s', async (branch) => {
        const sourceProjectId = 'mapped:Offer-US:opaque-id'
        harness.mockHttp.onGet('/repos').reply(200, mockRepositories)
        // Studio finds the source project by its id: the copy names no repository of the source.
        harness.mockHttp.onPost('/repos/design/projects/Offer-CW/from-project', { sourceProject: sourceProjectId, branch })
            .reply(200, { id: createdId, revision: 'def456', branch: branch ?? 'main' })

        const result = await executeTool('create_project', {
            repository: 'design',
            template: sourceProjectId,
            name: 'Offer-CW',
            branch,
        }, harness.client)

        expect(dataOf(result)).toEqual({ projectId: createdId, branch: branch ?? 'main', revision: 'def456' })
    })

    it.each([
        ['a create whose name is taken', undefined, 'put', '/repos/design/projects/Existing', 409, /duplicated\.project\.message/],
        [
            'a copy whose destination is taken',
            'mapped:Offer-US:opaque-id',
            'post',
            '/repos/design/projects/Existing/from-project',
            409,
            /duplicated\.project\.message/
        ],
        [
            'a copy of a source that does not exist',
            'missing-project-id',
            'post',
            '/repos/design/projects/Existing/from-project',
            404,
            /source project 'missing-project-id' was not found/
        ],
    ] as const)('openl_create_project refuses %s with the reason', async (_case, template, method, url, status, message) => {
        harness.mockHttp.onGet('/repos').reply(200, mockRepositories);
        (method === 'put' ? harness.mockHttp.onPut(url) : harness.mockHttp.onPost(url)).reply(status, { message: 'duplicated.project.message' })

        await expect(executeTool('create_project', { repository: 'design', template, name: 'Existing' }, harness.client))
            .rejects.toThrow(message)
    })
})
