/**
 * Integration tests of the branch, merge and deletion tools of src/handlers/project-merge-handlers.ts.
 */

import { describe, expect, it } from 'vitest'
import { executeTool } from './index.js'
import { bodyOf } from '../testing/mock-http.js'
import { dataOf, harness, textOf, useToolHarness } from '../testing/harness.js'

useToolHarness()

describe('project branch and merge handlers', () => {
    it('lists project branches by default and repository-wide merge targets on request', async () => {
        const projectBranches = [
            { name: 'feature/rates' },
        ]
        const repositoryBranches = [
            { name: 'main', base: true, protected: true },
            ...projectBranches,
        ]
        const scopes: unknown[] = []
        harness.mockHttp.onGet('/projects/p1/branches').reply((config) => {
            const scope = config.params?.scope
            scopes.push(scope)
            return [200, scope === 'repository' ? repositoryBranches : projectBranches]
        })

        const projectResponse = await executeTool('list_project_branches', {
            projectId: 'p1',
        }, harness.client)
        const repositoryResponse = await executeTool('list_project_branches', {
            projectId: 'p1',
            scope: 'repository',
        }, harness.client)

        expect(scopes).toEqual(['project', 'repository'])
        expect(textOf(projectResponse)).toBe('1 branch.\n\n| branch | flags |\n| --- | --- |\n| feature/rates |  |')
        expect(textOf(repositoryResponse)).toContain('| main | base, protected |\n| feature/rates |  |')
    })

    it('lists the base and the protected branches first, filtered by name and paged', async () => {
        harness.mockHttp.onGet('/projects/p1/branches').reply(200, [
            ...Array.from({ length: 300 }, (_, i) => ({ name: `AT-${i}` })),
            { name: 'release-26', protected: true },
            { name: 'development', base: true },
        ])

        const first = textOf(await executeTool('list_project_branches', { projectId: 'p1', limit: 3 }, harness.client))
        const filtered = textOf(await executeTool('list_project_branches', {
            projectId: 'p1',
            name: 'at-29',
            offset: 1,
            limit: 2,
        }, harness.client))

        expect(first).toBe('302 branches; 1–3 below, the next page at offset=3.\n\n| branch | flags |\n| --- | --- |\n'
            + '| development | base |\n| release-26 | protected |\n| AT-0 |  |')
        expect(filtered).toBe('11 branches; 2–3 below, the next page at offset=3.\n\n| branch | flags |\n| --- | --- |\n'
            + '| AT-290 |  |\n| AT-291 |  |')
    })

    it('checks merge direction with the current backend request shape', async () => {
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature',
            targetBranch: 'main',
            status: 'mergeable',
            canMerge: true,
        })

        const response = await executeTool('check_project_merge', {
            projectId: 'p1',
            otherBranch: 'feature',
            mode: 'receive',
        }, harness.client)

        expect(bodyOf(harness.mockHttp.history.post[0])).toEqual({ mode: 'receive', otherBranch: 'feature' })
        expect(dataOf<Record<string, unknown>>(response)).toMatchObject({
            sourceBranch: 'feature',
            targetBranch: 'main',
            status: 'mergeable',
        })
    })

    it('tells the files that may conflict, estimated by the check without merging', async () => {
        const scope = {
            projects: [{
                id: 'p1',
                name: 'Pricing',
                path: 'Pricing',
                current: true,
                status: 'modified',
                changedFiles: 2,
                changedInBoth: ['Pricing/rules/Main.xlsx', 'Pricing/rules.xml'],
                conflicts: ['Pricing/rules/Main.xlsx'],
            }],
            hiddenProjects: 0,
        }
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature',
            targetBranch: 'main',
            status: 'mergeable',
            canMerge: true,
            scope,
        })

        const response = await executeTool('check_project_merge', {
            projectId: 'p1',
            otherBranch: 'feature',
            mode: 'receive',
        }, harness.client)

        expect(dataOf<Record<string, unknown>>(response)).toMatchObject({ scope })
    })

    it('returns up-to-date without issuing the mutating merge request', async () => {
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature',
            targetBranch: 'main',
            status: 'up-to-date',
            canMerge: true,
        })

        const response = await executeTool('merge_project_branches', {
            projectId: 'p1',
            otherBranch: 'feature',
            mode: 'receive',
        }, harness.client)

        expect(harness.mockHttp.history.post.map((request) => request.url)).toEqual(['/projects/p1/merge/check'])
        expect(dataOf<Record<string, unknown>>(response)).toMatchObject({
            status: 'up-to-date',
        })
    })

    it('returns the conflict recovery path without the superseded relationship check', async () => {
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature',
            targetBranch: 'main',
            status: 'mergeable',
            canMerge: true,
        })
        harness.mockHttp.onPost('/projects/p1/merge').reply(202)
        // Studio runs the merge in the background: the result is read until it is ready.
        harness.mockHttp.onGet('/projects/p1/merge').replyOnce(202, { status: 'notReady' })
        harness.mockHttp.onGet('/projects/p1/merge').replyOnce(200, {
            status: 'conflicts',
            conflictGroups: [{ projectName: 'Rating', files: ['rules/Main.xlsx'] }],
        })

        const response = await executeTool('merge_project_branches', {
            projectId: 'p1',
            otherBranch: 'feature',
            mode: 'receive',
        }, harness.client)

        expect(bodyOf(harness.mockHttp.history.post[1])).toEqual({ mode: 'receive', otherBranch: 'feature' })
        expect(harness.mockHttp.history.post[1].params).toEqual({ force: false })
        expect(harness.mockHttp.history.get.filter((request) => request.url === '/projects/p1/merge')).toHaveLength(2)
        const result = dataOf<Record<string, unknown>>(response)
        expect(result).not.toHaveProperty('success')
        expect(result).toMatchObject({
            status: 'conflicts',
            nextAction: expect.stringContaining('openl_get_merge_conflicts'),
        })
        expect(result).not.toHaveProperty('check')
        expect(result.nextAction).toEqual(expect.stringContaining('only as the user decides'))
    })

    it('tolerates a null merge blocker as equivalent to an omitted blocker', async () => {
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature',
            targetBranch: 'main',
            status: 'mergeable',
            canMerge: true,
            blockedBy: null,
        })
        harness.mockHttp.onPost('/projects/p1/merge').reply(202)
        harness.mockHttp.onGet('/projects/p1/merge').reply(200, { status: 'success' })

        const response = await executeTool('merge_project_branches', {
            projectId: 'p1',
            otherBranch: 'feature',
            mode: 'receive',
        }, harness.client)

        expect(dataOf<Record<string, unknown>>(response)).toMatchObject({
            status: 'success',
        })
    })

    it('refuses a merge blocker before issuing the mutating request', async () => {
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature',
            targetBranch: 'main',
            status: 'mergeable',
            canMerge: false,
            blockedBy: 'locked',
        })

        await expect(executeTool('merge_project_branches', {
            projectId: 'p1',
            otherBranch: 'feature',
            mode: 'receive',
        }, harness.client)).rejects.toThrow(/locked/)
        expect(harness.mockHttp.history.post.map((request) => request.url)).toEqual(['/projects/p1/merge/check'])
    })

    it('sends force only for the bypass-required blocker', async () => {
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature',
            targetBranch: 'main',
            status: 'mergeable',
            canMerge: true,
        })

        await expect(executeTool('merge_project_branches', {
            projectId: 'p1',
            otherBranch: 'feature',
            mode: 'receive',
            force: true,
        }, harness.client)).rejects.toThrow(/bypass-required/)
        expect(harness.mockHttp.history.post).toHaveLength(1)

        harness.mockHttp.reset()
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature',
            targetBranch: 'main',
            status: 'mergeable',
            canMerge: false,
            blockedBy: 'bypass-required',
        })
        harness.mockHttp.onPost('/projects/p1/merge').reply(202)
        harness.mockHttp.onGet('/projects/p1/merge').reply(200, { status: 'success' })

        await executeTool('merge_project_branches', {
            projectId: 'p1',
            otherBranch: 'feature',
            mode: 'receive',
            force: true,
        }, harness.client)
        expect(harness.mockHttp.history.post[1].params).toEqual({ force: true })
    })

    describe('a version of a conflicted file', () => {
        // A conflicted file is named by its path in the repository: the folder of the project comes first
        const availability = (text: boolean, base = true) => ({
            oursRevision: { branch: 'main', commit: 'abc', exists: true },
            theirsRevision: { branch: 'feature', commit: 'def', exists: true },
            conflictGroups: [{ projectName: 'Rating', files: ['Rating/rules/Main.xlsx', 'Rating/rules/config.txt'] }],
            fileAvailability: {
                'Rating/rules/Main.xlsx': { ours: true, base, theirs: true, text },
                'Rating/rules/config.txt': { ours: true, base, theirs: true, text },
            },
        })
        const project = { id: 'p1', name: 'Rating', repository: 'design', path: 'Rating', branch: 'main' }

        it('links each conflicted workbook to the comparison of your version with theirs, of every project', async () => {
            const conflicts = availability(false)
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, {
                ...conflicts,
                // Their branch deleted one workbook, and both branches added another, which the base does not hold
                fileAvailability: {
                    ...conflicts.fileAvailability,
                    'Rating/rules/Gone.xlsx': { ours: true, base: true, theirs: false, text: false },
                    'rules/Bank/Bank.xlsx': { ours: true, base: false, theirs: true, text: false },
                },
                conflictGroups: [
                    {
                        projectId: 'p1',
                        projectName: 'Rating',
                        projectPath: 'Rating',
                        files: ['Rating/rules/Main.xlsx', 'Rating/rules/Gone.xlsx', 'Rating/rules/config.txt', 'Elsewhere/Main.xlsx'],
                    },
                    { projectId: 'p2', projectName: 'Bank', projectPath: 'rules/Bank', files: ['rules/Bank/Bank.xlsx'] },
                    { projectName: '', projectPath: '', files: ['Root.xlsx'] },
                ],
            })

            const answer = dataOf(await executeTool('get_merge_conflicts', { projectId: 'p1' }, harness.client))

            // A text has no link, nor has a workbook of no project or outside the folder of its project; the window is
            // told which version, since the base, does not hold a workbook
            expect(answer.compareUrls).toEqual({
                'Rating/rules/Main.xlsx': 'http://localhost:8080/compare?projectId=p1&branch=main&base=abc&revision=def'
                    + '&file=rules%2FMain.xlsx&yours=earlier',
                'Rating/rules/Gone.xlsx': 'http://localhost:8080/compare?projectId=p1&branch=main&base=abc&revision=def'
                    + '&file=rules%2FGone.xlsx&change=deleted&yours=earlier',
                'rules/Bank/Bank.xlsx': 'http://localhost:8080/compare?projectId=p2&branch=main&base=abc&revision=def'
                    + '&file=Bank.xlsx&change=added&yours=earlier',
            })
            expect(answer.oursRevision).toEqual({ branch: 'main', commit: 'abc', exists: true })
            // The conflicts name every project: nothing else is read
            expect(harness.mockHttp.history.get).toHaveLength(1)
        })

        it('answers the conflicts alone when no workbook conflicts, or the revisions are not known', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').replyOnce(200, {
                ...availability(true),
                conflictGroups: [{ projectId: 'p1', projectName: 'Rating', files: ['Rating/rules/config.txt'] }],
            })
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, {
                conflictGroups: [{ projectId: 'p1', projectName: 'Rating', files: ['Rating/rules/Main.xlsx'] }],
            })

            const texts = dataOf(await executeTool('get_merge_conflicts', { projectId: 'p1' }, harness.client))
            const unknown = dataOf(await executeTool('get_merge_conflicts', { projectId: 'p1' }, harness.client))

            expect(texts).not.toHaveProperty('compareUrls')
            expect(unknown).not.toHaveProperty('compareUrls')
        })

        it('is a transfer link for a binary version where Studio authenticates, read by no tool call', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, availability(false))
            harness.mockHttp.onGet('/settings').reply(200, { userMode: 'INTERNAL' })
            harness.mockHttp.onPost('/transfer-links').reply(201, { path: 'transfers/abc', expiresAt: '2026-10-23T10:15:00Z' })
            harness.mockHttp.onGet('/projects/p1').reply(200, project)

            const response = await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'Rating/rules/Main.xlsx',
                side: 'OURS',
            }, harness.client)

            expect(bodyOf(harness.mockHttp.history.post[0])).toEqual({
                kind: 'conflictVersion',
                projectId: 'p1',
                path: 'Rating/rules/Main.xlsx',
                side: 'ours',
                branch: 'main',
            })
            expect(dataOf(response)).toMatchObject({
                url: 'http://localhost:8080/transfers/abc',
                expiresAt: '2026-10-23T10:15:00Z',
                repositoryId: 'design',
                repositoryPath: 'Rating/rules/Main.xlsx',
                branch: 'main',
                curl: "curl -fsS -o 'Main.xlsx' 'http://localhost:8080/transfers/abc'",
            })
            expect(harness.mockHttp.history.get.map((request) => request.url)).not.toContain(
                '/projects/p1/merge/conflicts/files')
        })

        it('is returned inline when it is a text of up to 5,000 bytes', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, availability(true))
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/files').reply(200, 'rate = 1.5\n', {
                'content-type': 'text/plain; charset=utf-8',
            })

            const response = await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'Rating/rules/config.txt',
                side: 'theirs',
            }, harness.client)

            // The side is taken in small letters too, as the decisions of a resolution name it
            expect(textOf(response)).toBe('rate = 1.5\n')
            expect(harness.mockHttp.history.get[1].params).toEqual({ file: 'Rating/rules/config.txt', side: 'THEIRS' })
        })

        it('is the address of the REST API for a larger text in single-user mode', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, availability(true))
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/files').reply(200, 'x'.repeat(5001), {
                'content-type': 'text/plain',
            })
            harness.mockHttp.onGet('/settings').reply(200, {})
            harness.mockHttp.onGet('/projects/p1').reply(200, project)

            const response = await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'Rating/rules/config.txt',
                side: 'THEIRS',
            }, harness.client)

            expect(dataOf(response)).toMatchObject({
                url: 'http://localhost:8080/rest/projects/p1/merge/conflicts/files?file=Rating%2Frules%2Fconfig.txt&side=theirs',
                size: 5001,
                repositoryPath: 'Rating/rules/config.txt',
                branch: 'feature',
            })
            expect(dataOf(response)).not.toHaveProperty('expiresAt')
            expect(dataOf(response)).not.toHaveProperty('mimeType')
            expect(harness.mockHttp.history.post).toHaveLength(0)
        })

        it('is read by its path within the project, which the conflicts list after the project folder', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, availability(true))
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/files').reply(200, 'rate = 1.5\n', { 'content-type': 'text/plain' })

            await executeTool('read_merge_conflict', { projectId: 'p1', path: 'rules/config.txt', side: 'OURS' }, harness.client)

            expect(harness.mockHttp.history.get[1].params).toEqual({ file: 'Rating/rules/config.txt', side: 'OURS' })
        })

        it('is refused with the conflicted files for a file of no conflict', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, availability(true))

            await expect(executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'rules/other.txt',
                side: 'OURS',
            }, harness.client)).rejects.toThrow(
                "'rules/other.txt' is no conflicted file of the pending merge; the conflicted files are Rating/rules/Main.xlsx, " +
                    'Rating/rules/config.txt.')
        })

        it('is refused when fileAvailability marks that it holds no file', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, availability(true, false))

            await expect(executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'Rating/rules/config.txt',
                side: 'BASE',
            }, harness.client)).rejects.toThrow(/does not hold the file/)
        })
    })

    describe('a conflicted workbook', () => {
        const cell = (address: string, value: unknown, more: Record<string, unknown> = {}) => ({
            cell: address,
            value,
            style: 0,
            ...more,
        })
        // A cell of the grid of a version, which Studio sends without its address
        const value = (content: unknown, more: Record<string, unknown> = {}) => ({ value: content, style: 0, ...more })
        // A rate table of three countries, the rate in Excel row `row` of a version being the one both branches changed
        const rows = (row: number, rate: number) => [
            [value('Rules rate', { colspan: 2 }), { covered: true }],
            [value('Country'), value('Rate')],
            ...['US', 'CA', 'MX'].map((country, index) => [value(country), value(index + 3 === row ? rate : index + 1)]),
        ]
        const version = (rate: number, row = 4) => ({
            range: 'A1:B5',
            cells: rows(row, rate),
            styles: [{ bold: true }],
            rows: 5,
            changedCells: [`B${row}`],
            formattingChanged: false,
            conflictCells: [`B${row}`],
        })
        const workbook = {
            sheets: [
                { name: 'Notes', status: 'theirs', ours: true, base: true, theirs: true, tables: [] },
                {
                    name: 'Rules',
                    status: 'conflict',
                    ours: true,
                    base: true,
                    theirs: true,
                    tables: [
                        {
                            id: 'Rules/A1:B2',
                            name: 'Rules rate',
                            reason: 'cells',
                            ours: version(10),
                            base: version(1),
                            theirs: version(20, 5),
                            merged: {
                                range: 'A1:B5',
                                cells: rows(4, 1).with(2, [value('USA'), value(1)]),
                                styles: [{ bold: true }],
                                rows: 5,
                                changedCells: ['A3'],
                                conflicts: [{
                                    row: 3,
                                    column: 1,
                                    cell: 'B4',
                                    ourCell: 'B4',
                                    theirCell: 'B5',
                                    ours: cell('B4', 10),
                                    theirs: cell('B5', 20),
                                }],
                            },
                        },
                        { id: 'Rules/A9:C12', name: 'Data Driver drivers', reason: 'rows', ours: version(3), base: version(2) },
                    ],
                },
            ],
            palette: false,
        }

        it('lists the conflicting tables, counting the conflicting cells of a table merged cell by cell', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/workbook').reply(200, workbook)

            const overview = dataOf(await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'rules/Main.xlsx',
            }, harness.client))

            expect(harness.mockHttp.history.get[0].params).toEqual({ file: 'rules/Main.xlsx' })
            expect(overview.sheets[0]).toEqual({
                name: 'Notes',
                status: 'theirs',
                inVersions: { ours: true, base: true, theirs: true },
                tables: [],
            })
            expect(overview.sheets[1].tables).toEqual([
                {
                    id: 'Rules/A1:B2',
                    name: 'Rules rate',
                    reason: 'cells',
                    byCells: true,
                    ranges: { ours: 'A1:B5', base: 'A1:B5', theirs: 'A1:B5', merged: 'A1:B5' },
                    // The cells themselves are read with the table
                    conflictCells: 1,
                },
                {
                    id: 'Rules/A9:C12',
                    name: 'Data Driver drivers',
                    reason: 'rows',
                    byCells: false,
                    ranges: { ours: 'A1:B5', base: 'A1:B5' },
                },
            ])
        })

        it('reads the rows of the conflict of one table in every version and merged, without the formatting of its cells', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/workbook').reply(200, workbook)

            const table = dataOf(await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'rules/Main.xlsx',
                table: 'Rules/A1:B2',
            }, harness.client))

            expect(table).toMatchObject({ sheet: 'Rules', id: 'Rules/A1:B2', byCells: true })
            // Each version keeps the header rows and the row that holds the conflict in it
            const header = { 0: ['Rules rate'], 1: ['Country', 'Rate'] }
            expect(table.theirs).toEqual({
                range: 'A1:B5',
                totalRows: 5,
                changedCells: ['B5'],
                conflictCells: ['B5'],
                formattingChanged: false,
                rows: { ...header, 4: ['MX', 20] },
                merges: [[0, 0, 1, 2]],
            })
            expect(table.ours.rows).toEqual({ ...header, 3: ['CA', 10] })
            expect(table.merged).toMatchObject({
                totalRows: 5,
                changedCells: ['A3'],
                rows: { ...header, 2: ['USA', 1], 3: ['CA', 1] },
            })
            // The address in a version is named only where it moved the cell
            expect(table.merged.conflicts).toEqual([{
                row: 3,
                column: 1,
                cell: 'B4',
                theirCell: 'B5',
                ours: { value: 10 },
                theirs: { value: 20 },
            }])
        })

        it('names the rows of the conflict past the rows Studio sends of a version', async () => {
            // Studio sends the first rows of a long table: the conflict in Excel row 900 is in its conflicts alone
            const merged = workbook.sheets[1].tables[0].merged!
            const far = { ...merged, conflicts: [{ ...merged.conflicts[0], row: 899, cell: 'B900', ourCell: 'B900', theirCell: 'B900' }] }
            const long = { ...workbook, sheets: [workbook.sheets[0], {
                ...workbook.sheets[1],
                tables: [{ ...workbook.sheets[1].tables[0], ours: version(10, 900), merged: far }],
            }] }
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/workbook').reply(200, long)

            const table = dataOf(await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'rules/Main.xlsx',
                table: 'Rules/A1:B2',
            }, harness.client))

            expect(table.ours.rows).toEqual({ 0: ['Rules rate'], 1: ['Country', 'Rate'] })
            expect(table.ours.rowsNotSent).toEqual([899])
            expect(table.merged.rowsNotSent).toEqual([899])
        })

        it('refuses a table that is no conflict of the workbook', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/workbook').reply(200, workbook)

            await expect(executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'rules/Main.xlsx',
                table: 'Rules/Z1:Z2',
            }, harness.client)).rejects.toThrow(/no conflicting table/)
        })
    })

    describe('a conflicted text file', () => {
        // Lines end with CR LF, as in a file written on Windows; the last one ends without a line break.
        const run = Array.from({ length: 10 }, (_, line) => `  <!-- ${line} -->\r\n`)
        const text = {
            blocks: [
                { kind: 'merged', text: '<project>\r\n' },
                { kind: 'conflict', ours: '  <module>Rates</module>\r\n', base: '', theirs: '  <module>Taxes</module>\r\n' },
                { kind: 'merged', text: run.join(''), ours: run.join(''), base: '', theirs: '' },
                { kind: 'conflict', ours: '  <v>2</v>\r\n', base: '  <v>1</v>\r\n', theirs: '  <v>3</v>\r\n' },
                { kind: 'merged', text: '</project>' },
            ],
        }

        it('reads the conflicts numbered, and a long run of merged lines by its ends', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/text').reply(200, text)

            const response = await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'rules.xml',
            }, harness.client)

            expect(harness.mockHttp.history.get[0].params).toEqual({ file: 'rules.xml' })
            expect(dataOf(response)).toEqual({
                file: 'rules.xml',
                conflicts: 2,
                blocks: [
                    { kind: 'merged', text: '<project>\r\n' },
                    {
                        kind: 'conflict',
                        conflict: 0,
                        ours: '  <module>Rates</module>\r\n',
                        base: '',
                        theirs: '  <module>Taxes</module>\r\n',
                    },
                    { kind: 'merged', head: run.slice(0, 3).join(''), omittedLines: 4, tail: run.slice(-3).join('') },
                    { kind: 'conflict', conflict: 1, ours: '  <v>2</v>\r\n', base: '  <v>1</v>\r\n', theirs: '  <v>3</v>\r\n' },
                    { kind: 'merged', text: '</project>' },
                ],
            })
        })

        it('reads a text named by its path within the project as the conflicts list it', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/text', { params: { file: 'rules.xml' } }).reply(404, {})
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, {
                conflictGroups: [{ projectName: 'Rating', files: ['Rating/rules.xml', 'Rating/rules/Main.xlsx'] }],
            })
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/text', { params: { file: 'Rating/rules.xml' } }).reply(200, text)

            const response = dataOf<any>(await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'rules.xml',
            }, harness.client))

            expect(response.file).toBe('Rating/rules.xml')
            expect(response.conflicts).toBe(2)
        })

        it('reads the rest of a conflicted text from a conflict, with the merged lines before it', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/text').reply(200, text)

            const response = dataOf<any>(await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'rules.xml',
                fromConflict: 1
            }, harness.client))

            expect(response.conflicts).toBe(2)
            expect(response.blocks.map((block: any) => block.kind)).toEqual(['merged', 'conflict', 'merged'])
            expect(response.blocks[1].conflict).toBe(1)
            await expect(executeTool('read_merge_conflict', { projectId: 'p1', path: 'rules.xml', fromConflict: 2 },
                harness.client)).rejects.toThrow(/no conflict 2/)
        })

        it('cuts a conflicted text over the size limit by whole blocks, continued at the next conflict', async () => {
            const big = (n: number) => ({ kind: 'conflict', ours: `${n}${'o'.repeat(6_000)}\n`, base: '', theirs: 't\n' })
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/text').reply(200, {
                blocks: [big(0), { kind: 'merged', text: 'm\n' }, big(1), big(2), big(3), big(4)],
            })

            const response = JSON.parse(textOf(await executeTool('read_merge_conflict', {
                projectId: 'p1',
                path: 'notes.txt',
            }, harness.client)))

            expect(response.truncated).toBe(true)
            expect(response.truncation_message).toMatch(/continue with fromConflict=\d/)
            expect(response.data.conflicts).toBe(5)
        })

        it('refuses decisions that are not one per conflict before resolving anything', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, {
                conflictGroups: [{ projectName: 'Rating', files: ['rules.xml'] }],
            })
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/text').reply(200, text)

            await expect(executeTool('resolve_merge_conflicts', {
                projectId: 'p1',
                resolutions: [{ path: 'rules.xml', conflicts: [{ side: 'ours' }] }],
            }, harness.client)).rejects.toThrow(/has 2 conflicts, but 1 decisions/)
            expect(harness.mockHttp.history.post).toHaveLength(0)
        })

        it('refuses a decision that leaves the file empty, which Studio cannot store, before resolving anything', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, {
                conflictGroups: [{ projectName: 'Rating', files: ['notes.txt'] }],
            })
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/text').reply(200, {
                blocks: [{ kind: 'conflict', ours: 'a\n', base: '', theirs: 'b\n' }],
            })

            await expect(executeTool('resolve_merge_conflicts', {
                projectId: 'p1',
                resolutions: [{ path: 'notes.txt', conflicts: [{ lines: '' }] }],
            }, harness.client)).rejects.toThrow(/would be empty/)
            expect(harness.mockHttp.history.post).toHaveLength(0)
        })

        it('resolves with a workbook merged as decided and the other files by their strategies, in either case', async () => {
            harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, {
                conflictGroups: [{ projectName: 'Rating', files: ['rules/Main.xlsx', 'rules.xml', 'rules-deploy.xml'] }],
            })
            harness.mockHttp.onGet('/projects/p1/merge/conflicts/text').reply(200, text)
            harness.mockHttp.onPost('/projects/p1/merge/conflicts/workbook').reply(200, Buffer.from('merged'))
            harness.mockHttp.onPost('/projects/p1/merge/conflicts/resolve').reply(200, {
                status: 'success',
                resolvedFiles: ['rules/Main.xlsx', 'rules.xml', 'rules-deploy.xml'],
            })
            const decisions = [
                { id: 'Rules/A1:B2', cells: { side: 'ours', cells: [{ row: 1, column: 1, side: 'theirs' }, { row: 1, column: 0, value: 'USA' }] } },
                { id: 'Notes', side: 'base' },
            ]
            // A side or a strategy is taken in capitals or in small letters, and sent as Studio names it
            const typed = [decisions[0], { id: 'Notes', side: 'BASE' }]

            const response = await executeTool('resolve_merge_conflicts', {
                projectId: 'p1',
                resolutions: [
                    { path: 'rules/Main.xlsx', decisions: typed },
                    { path: 'rules.xml', conflicts: [{ side: 'OURS-THEIRS' }, { lines: '  <v>4</v>\n' }] },
                    { path: 'rules-deploy.xml', strategy: 'theirs' },
                ],
                message: 'Merge rates',
            }, harness.client)

            expect(harness.mockHttp.history.get.find((request) => request.url?.endsWith('/text'))?.params)
                .toEqual({ file: 'rules.xml' })
            const [workbookRequest, resolveRequest] = harness.mockHttp.history.post
            expect(workbookRequest.params).toEqual({ file: 'rules/Main.xlsx' })
            expect(bodyOf(workbookRequest)).toEqual({ decisions })
            const form = resolveRequest.data as FormData
            expect(form.get('resolutions[0].filePath')).toBe('rules/Main.xlsx')
            expect(form.get('resolutions[0].strategy')).toBe('CUSTOM')
            const merged = form.get('resolutions[0].file') as File
            expect(merged.name).toBe('Main.xlsx')
            expect(await merged.text()).toBe('merged')
            expect(form.get('resolutions[1].filePath')).toBe('rules.xml')
            expect(form.get('resolutions[1].strategy')).toBe('CUSTOM')
            // Both modules are kept, and the typed line takes the line break of the file.
            const mergedText = form.get('resolutions[1].file') as File
            expect(mergedText.name).toBe('rules.xml')
            expect(await mergedText.text()).toBe(
                '<project>\r\n  <module>Rates</module>\r\n  <module>Taxes</module>\r\n' + run.join('') +
                '  <v>4</v>\r\n</project>'
            )
            expect(form.get('resolutions[2].filePath')).toBe('rules-deploy.xml')
            expect(form.get('resolutions[2].strategy')).toBe('THEIRS')
            expect(form.get('resolutions[2].file')).toBeNull()
            expect(form.get('message')).toBe('Merge rates')
            expect(dataOf(response)).toEqual({
                status: 'success',
                resolvedFiles: ['rules/Main.xlsx', 'rules.xml', 'rules-deploy.xml'],
            })
        })
    })

    it('refuses a resolution that leaves a conflicted file out before sending anything', async () => {
        // A file is named by its path within the project, which the conflicts list after the project folder
        harness.mockHttp.onGet('/projects/p1/merge/conflicts').reply(200, {
            conflictGroups: [{ projectName: 'Rating', files: ['Rating/rules/Main.xlsx', 'Rating/rules.xml'] }],
        })

        await expect(executeTool('resolve_merge_conflicts', {
            projectId: 'p1',
            resolutions: [{ path: 'rules.xml', strategy: 'OURS' }],
        }, harness.client)).rejects.toThrow('Every conflicted file needs a resolution; missing: Rating/rules/Main.xlsx.')
        expect(harness.mockHttp.history.post).toHaveLength(0)
    })

    it('refuses a cell decision with neither a side nor a value', async () => {
        await expect(executeTool('resolve_merge_conflicts', {
            projectId: 'p1',
            resolutions: [{ path: 'rules/Main.xlsx', decisions: [{ id: 'Rules/A1:B2', cells: { cells: [{ row: 1, column: 1 }] } }] }],
        }, harness.client)).rejects.toThrow()
        expect(harness.mockHttp.history.get).toHaveLength(0)
    })

    it('clears the pending conflict session', async () => {
        harness.mockHttp.onDelete('/projects/p1/merge/conflicts').reply(204)
        const response = await executeTool('cancel_merge_conflicts', {
            projectId: 'p1',
        }, harness.client)
        expect(dataOf<Record<string, unknown>>(response)).toEqual({ cancelled: true })
    })

    it('deletes a project only after its current name matches confirmation', async () => {
        harness.mockHttp.onGet('/projects/p1').reply(200, { id: 'p1', name: 'Rating' })
        harness.mockHttp.onDelete('/projects/p1').reply(204)

        await expect(executeTool('delete_project', {
            projectId: 'p1',
            confirmProjectName: 'Other',
        }, harness.client)).rejects.toThrow(/does not match/)
        expect(harness.mockHttp.history.delete).toHaveLength(0)

        const response = await executeTool('delete_project', {
            projectId: 'p1',
            confirmProjectName: 'Rating',
            comment: 'Remove retired project',
        }, harness.client)
        expect(harness.mockHttp.history.delete[0].params).toEqual({ comment: 'Remove retired project' })
        // A repository without branches deletes the project as a whole
        expect(dataOf<Record<string, unknown>>(response)).toEqual({ deleted: true })
    })

    it('tells that a project is deleted on its current branch only', async () => {
        harness.mockHttp.onGet('/projects/p1').reply(200, { id: 'p1', name: 'Rating', branch: 'feature' })
        harness.mockHttp.onDelete('/projects/p1').reply(204)

        const response = await executeTool('delete_project', { projectId: 'p1', confirmProjectName: 'Rating' }, harness.client)

        expect(dataOf<Record<string, unknown>>(response)).toEqual({ deletedOnBranch: 'feature' })
    })

    it('protects base/protected branches and preserves slashes when force-deleting', async () => {
        const branches = [
            { name: 'main', base: true },
            { name: 'release', protected: true },
            { name: 'feature/rates 2026' },
        ]
        harness.mockHttp.onGet('/projects/p1/branches').reply((config) => {
            expect(config.params?.scope).toBeUndefined()
            return [200, branches]
        })
        harness.mockHttp.onGet('/projects/p1').reply(200, {
            id: 'p1',
            name: 'Rating',
            branch: 'feature/rates 2026',
            status: 'OPENED',
        })
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature/rates 2026',
            targetBranch: 'main',
            status: 'up-to-date',
            canMerge: true,
        })
        harness.mockHttp.onDelete(/\/projects\/p1\/branches\//).reply(204)

        await expect(executeTool('delete_project_branch', {
            projectId: 'p1',
            branch: 'main',
        }, harness.client)).rejects.toThrow(/base branch/)
        await expect(executeTool('delete_project_branch', {
            projectId: 'p1',
            branch: 'release',
        }, harness.client)).rejects.toThrow(/protected/)

        await executeTool('delete_project_branch', {
            projectId: 'p1',
            branch: 'release',
            force: true,
            confirmDataLoss: true,
        }, harness.client)

        await executeTool('delete_project_branch', {
            projectId: 'p1',
            branch: 'feature/rates 2026',
        }, harness.client)
        expect(harness.mockHttp.history.delete.map(({ url, params }) => ({ url, params }))).toEqual([
            { url: '/projects/p1/branches/release', params: { force: true } },
            { url: '/projects/p1/branches/feature/rates%202026', params: { force: false } },
        ])
    })

    it('refuses an unmerged current branch until data loss is explicitly confirmed', async () => {
        const branches = [
            { name: 'main', base: true },
            { name: 'feature/rates' },
        ]
        harness.mockHttp.onGet('/projects/p1/branches').reply(200, branches)
        harness.mockHttp.onGet('/projects/p1').reply(200, {
            id: 'p1',
            name: 'Rating',
            branch: 'feature/rates',
            status: 'OPENED',
        })
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch: 'feature/rates',
            targetBranch: 'main',
            status: 'mergeable',
            canMerge: true,
        })
        const revision = (revisionNo: string, fullComment?: string) => ({
            revisionNo,
            createdAt: '2026-01-01T00:00:00Z',
            fullComment,
            author: { displayName: 'Ann' },
            deleted: false,
            technicalRevision: false,
        })
        // The branch holds two revisions of the project the base branch does not, over one both hold
        const histories: Record<string, unknown[]> = {
            'feature/rates': [revision('c3', 'Raise rates\n\nDetail'), revision('c2'), revision('c1', 'Start')],
            main: [revision('m2', 'Other'), revision('c1', 'Start')],
        }
        harness.mockHttp.onGet('/projects/p1/history').reply((config) => {
            const content = histories[config.params?.branch as string]
            return [200, { content, pageNumber: 0, pageSize: config.params?.size, numberOfElements: content.length, total: content.length }]
        })
        harness.mockHttp.onDelete('/projects/p1/branches/feature/rates').reply(204)

        const request = {
            projectId: 'p1',
            branch: 'feature/rates',
        }
        await expect(executeTool('delete_project_branch', request, harness.client)).rejects.toThrow(
            "Branch 'feature/rates' has commits that are not merged into base branch 'main'. "
                + 'Its revisions of this project that the base branch does not hold:\n'
                + '- c3 2026-01-01T00:00:00Z Ann: Raise rates\n- c2 2026-01-01T00:00:00Z Ann\n'
                + 'No branch was deleted.'
        )
        expect(harness.mockHttp.history.delete).toHaveLength(0)

        const response = await executeTool('delete_project_branch', {
            ...request,
            confirmDataLoss: true,
        }, harness.client)

        expect(harness.mockHttp.history.post.map(bodyOf)).toEqual([
            { mode: 'send', otherBranch: 'main' },
            { mode: 'send', otherBranch: 'main' },
        ])
        expect(dataOf<Record<string, unknown>>(response)).toMatchObject({
            deleted: 'feature/rates',
            divergenceStatus: 'unmerged',
            baseBranch: 'main',
            dataLossConfirmed: true,
        })
    })

    it('does not run a misleading divergence check from a branch other than the target and the base', async () => {
        const branches = [
            { name: 'main', base: true },
            { name: 'develop' },
            { name: 'feature/other' },
        ]
        harness.mockHttp.onGet('/projects/p1/branches').reply(200, branches)
        harness.mockHttp.onGet('/projects/p1').reply(200, {
            id: 'p1',
            name: 'Rating',
            branch: 'develop',
            status: 'OPENED',
        })

        await expect(executeTool('delete_project_branch', {
            projectId: 'p1',
            branch: 'feature/other',
        }, harness.client)).rejects.toThrow(/current branch 'develop'.*Open 'feature\/other' or base branch 'main'/)

        expect(harness.mockHttp.history.post).toHaveLength(0)
        expect(harness.mockHttp.history.delete).toHaveLength(0)
    })

    it('checks from the base branch whether the deletion target is merged into it', async () => {
        const branches = [
            { name: 'main', base: true },
            { name: 'feature/merged' },
            { name: 'feature/open' },
        ]
        harness.mockHttp.onGet('/projects/p1/branches').reply(200, branches)
        harness.mockHttp.onGet('/projects/p1').reply(200, {
            id: 'p1',
            name: 'Rating',
            branch: 'main',
            status: 'OPENED',
        })
        harness.mockHttp.onPost('/projects/p1/merge/check').reply((config) => {
            const { otherBranch } = JSON.parse(config.data as string) as { otherBranch: string }
            return [200, {
                sourceBranch: otherBranch,
                targetBranch: 'main',
                status: otherBranch === 'feature/merged' ? 'up-to-date' : 'mergeable',
            }]
        })
        harness.mockHttp.onDelete(/\/projects\/p1\/branches\//).reply(204)

        const response = await executeTool('delete_project_branch', {
            projectId: 'p1',
            branch: 'feature/merged',
        }, harness.client)
        await expect(executeTool('delete_project_branch', {
            projectId: 'p1',
            branch: 'feature/open',
        }, harness.client)).rejects.toThrow(/'feature\/open' has commits that are not merged into base branch 'main'/)

        expect(harness.mockHttp.history.post.map(bodyOf)).toEqual([
            { mode: 'receive', otherBranch: 'feature/merged' },
            { mode: 'receive', otherBranch: 'feature/open' },
        ])
        expect(dataOf<Record<string, unknown>>(response)).toEqual({
            deleted: 'feature/merged',
            divergenceStatus: 'up-to-date',
            baseBranch: 'main',
        })
        expect(harness.mockHttp.history.delete.map(({ url }) => url)).toEqual(['/projects/p1/branches/feature/merged'])
    })

    it.each([
        ['feature/concurrent', 'main'],
        ['feature/rates', 'develop'],
    ])('rejects an up-to-date check for unexpected branches (%s -> %s)', async (sourceBranch, targetBranch) => {
        const branches = [
            { name: 'main', base: true },
            { name: 'feature/rates' },
        ]
        harness.mockHttp.onGet('/projects/p1/branches').reply(200, branches)
        harness.mockHttp.onGet('/projects/p1').reply(200, {
            id: 'p1',
            name: 'Rating',
            branch: 'feature/rates',
            status: 'OPENED',
        })
        harness.mockHttp.onPost('/projects/p1/merge/check').reply(200, {
            sourceBranch,
            targetBranch,
            status: 'up-to-date',
            canMerge: true,
        })

        await expect(executeTool('delete_project_branch', {
            projectId: 'p1',
            branch: 'feature/rates',
        }, harness.client)).rejects.toThrow(
            `Studio checked branch '${sourceBranch}' into '${targetBranch}' instead of ` +
                "'feature/rates' into 'main', so deletion-target divergence was not verified."
        )

        expect(harness.mockHttp.history.delete).toHaveLength(0)
    })

    it('requires data-loss confirmation for unsaved changes without running merge check', async () => {
        const branches = [
            { name: 'main', base: true },
            { name: 'feature/rates' },
        ]
        harness.mockHttp.onGet('/projects/p1/branches').reply(200, branches)
        harness.mockHttp.onGet('/projects/p1').reply(200, {
            id: 'p1',
            name: 'Rating',
            branch: 'feature/rates',
            status: 'EDITING',
        })

        await expect(executeTool('delete_project_branch', {
            projectId: 'p1',
            branch: 'feature/rates',
        }, harness.client)).rejects.toThrow(/unsaved working-copy changes.*confirmDataLoss=true/)

        expect(harness.mockHttp.history.post).toHaveLength(0)
        expect(harness.mockHttp.history.delete).toHaveLength(0)
    })
})
