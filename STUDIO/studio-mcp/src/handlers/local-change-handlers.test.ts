/**
 * Integration tests of the local change tools of src/handlers/local-change-handlers.ts: the local history of a module
 * of a project, what changed since one of its versions, and the restore of a version.
 */

import { beforeEach, describe, expect, it } from 'vitest'
import { executeTool } from './index.js'
import { bodyOf } from '../testing/mock-http.js'
import { dataOf, harness, textOf, useToolHarness } from '../testing/harness.js'

useToolHarness()

describe('local change handlers', () => {
    it('lists history for the requested project module', async () => {
        const items = [
            { id: '1787821200000_current', modifiedOn: '2026-08-27T09:00:00Z', current: true },
            { id: 'Revision Version' },
        ]
        harness.mockHttp.onGet('/projects/design%3AProject/local-history', {
            params: { module: 'Main Rules' },
        }).reply(200, items)

        const response = await executeTool('list_project_local_changes', {
            projectId: 'design:Project',
            module: 'Main Rules',
        }, harness.client)

        // Each entry is named by the historyId a restore takes
        expect(textOf(response)).toBe('2 versions.\n\n| historyId | kept at | current |\n| --- | --- | --- |\n'
            + '| 1787821200000_current | 2026-08-27T09:00:00Z | yes |\n| Revision Version |  |  |')
    })

    it('lists the history of every module when no module is named', async () => {
        harness.mockHttp.onGet('/projects/p1/modules').reply(200, [{ name: 'Main' }, { name: 'Lookups' }])
        harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Main' } })
            .reply(200, [{ id: 'm1_current', current: true }])
        harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Lookups' } })
            .reply(200, [{ id: 'l2_current', current: true }, { id: 'l1', modifiedOn: '2026-08-27T09:00:00Z' }])

        const text = textOf(await executeTool('list_project_local_changes', { projectId: 'p1' }, harness.client))

        expect(text).toBe('3 versions.\n\n| module | historyId | kept at | current |\n| --- | --- | --- | --- |\n'
            + '| Main | m1_current |  | yes |\n| Lookups | l2_current |  | yes |\n| Lookups | l1 | 2026-08-27T09:00:00Z |  |')
    })

    it('reads the page of versions the first line names (EPBDS-17067)', async () => {
        harness.mockHttp.onGet('/projects/p1/modules').reply(200, [{ name: 'Main' }, { name: 'Lookups' }])
        harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Main' } })
            .reply(200, [{ id: 'm1_current', current: true }])
        harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Lookups' } })
            .reply(200, [{ id: 'l2_current', current: true }, { id: 'l1' }])

        const first = textOf(await executeTool('list_project_local_changes', { projectId: 'p1', limit: 2 }, harness.client))
        const next = textOf(await executeTool('list_project_local_changes', {
            projectId: 'p1',
            limit: 2,
            offset: 2
        }, harness.client))

        expect(first.split('\n')[0]).toBe('3 versions; 1–2 below, the next page at offset=2.')
        expect(next).toBe('3 versions; 3–3 below.\n\n| module | historyId | kept at | current |\n| --- | --- | --- | --- |\n'
            + '| Lookups | l1 |  |  |')
    })

    it('names the tables a restore to a version would change, comparing it with the current one', async () => {
        harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Lookups' } })
            .reply(200, [{ id: 'l3_current', current: true }, { id: 'l2' }, { id: 'l1' }])
        harness.mockHttp.onPost('/projects/p1/local-history/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').replyOnce(202, { status: 'notReady' }).onGet('/compare/c1').reply(200, {
            id: 'c1',
            identical: false,
            sheets: [
                { name: 'Regions', status: 'changed', children: [
                    { name: 'RegionFactor', status: 'changed' },
                    { name: 'CityFactor', status: 'equal' },
                ] },
                { name: 'Rates', status: 'equal', children: [{ name: 'BaseRate', status: 'equal' }] },
                { name: 'MinPrem', status: 'added', children: [{ name: 'MinimumPremium', status: 'added' }] },
            ],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = textOf(await executeTool('list_project_local_changes', {
            projectId: 'p1',
            module: 'Lookups',
            historyId: 'l1',
        }, harness.client))

        expect(bodyOf(harness.mockHttp.history.post[0])).toEqual({ first: 'l1', second: 'l3_current' })
        expect(text).toContain('A restore of Lookups to l1 changes 2 tables;')
        expect(text).toContain('| Regions | RegionFactor | changed |\n| MinPrem | MinimumPremium | added |')
        // The comparison is dropped once read
        expect(harness.mockHttp.history.delete.map((request) => request.url)).toEqual(['/compare/c1'])
    })

    it('cuts the tables a restore would change to the size of an answer, counting the others', async () => {
        harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Lookups' } })
            .reply(200, [{ id: 'l2_current', current: true }, { id: 'l1' }])
        harness.mockHttp.onPost('/projects/p1/local-history/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, {
            id: 'c1',
            identical: false,
            sheets: [{ name: 'Rates', status: 'changed', children: Array.from({ length: 2_000 }, (_, i) =>
                ({ name: `RateFactorOfTheRegionNumber${i}`, status: 'changed' })) }],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = textOf(await executeTool('list_project_local_changes', {
            projectId: 'p1',
            module: 'Lookups',
            historyId: 'l1',
        }, harness.client))

        expect(text.length).toBeLessThanOrEqual(25_000)
        expect(text).toMatch(/^A restore of Lookups to l1 changes 2000 tables;/)
        expect(text).toMatch(/\| Rates \| RateFactorOfTheRegionNumber0 \| changed \|\n/)
        expect(text).toMatch(/\n\n… \d+ more tables\.\n\nThe changed cells of a table/)
    })

    it('names a sheet Studio compares whole alone, and no sheet changed only outside its tables', async () => {
        harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Lookups' } })
            .reply(200, [{ id: 'l2_current', current: true }, { id: 'l1' }])
        harness.mockHttp.onPost('/projects/p1/local-history/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, {
            id: 'c1',
            identical: false,
            sheets: [
                { name: 'Notes', status: 'removed' },
                { name: 'Regions', status: 'changed', children: [
                    { name: 'RegionFactor', status: 'equal' },
                    { name: 'A10:B12', status: 'changed', other: true },
                ] },
            ],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = textOf(await executeTool('list_project_local_changes', {
            projectId: 'p1',
            module: 'Lookups',
            historyId: 'l1',
        }, harness.client))

        expect(text).toContain('A restore of Lookups to l1 changes 1 table;')
        expect(text).toMatch(/\| Notes \| {2}\| removed \|$/m)
        expect(text).not.toContain('Regions')
    })

    describe('of one table since a version', () => {
        /** The changes of a table of the module Lookups since the version l1, by the name asked for. */
        const changesSince = async (table: string, page: { limit?: number, offset?: number } = {}): Promise<string> =>
            textOf(await executeTool('list_project_local_changes', {
                projectId: 'p1',
                module: 'Lookups',
                historyId: 'l1',
                table,
                ...page,
            }, harness.client))

        beforeEach(() => {
            harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Lookups' } })
                .reply(200, [{ id: 'l3_current', current: true }, { id: 'l2' }, { id: 'l1' }])
            harness.mockHttp.onPost('/projects/p1/local-history/compare').reply(202, { id: 'c1' })
            harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [
                { name: 'Costs', status: 'changed', children: [
                    { id: '0-0', name: 'SimpleRules Double MISCCost(String factor)', status: 'changed' },
                    { id: '0-1', name: 'SimpleRules Double IndustryFactor(String industry)', status: 'changed' },
                    { id: '0-2', name: 'SimpleRules Double Untouched(String industry)', status: 'equal' },
                ] },
            ] })
            const costs = (atp: number, fee: number) => ({
                source: [
                    [{ cell: 'B2', value: 'SimpleRules Double MISCCost(String factor)', colspan: 2 }, { cell: 'C2', covered: true }],
                    [{ cell: 'B3', value: 'Factor' }, { cell: 'C3', value: 'Cost' }],
                    [{ cell: 'B4', value: 'Fixed ATP' }, { cell: 'C4', value: atp }],
                    [{ cell: 'B5', value: 'Fee' }, { cell: 'C5', value: fee }],
                ],
                changedCells: ['C4', 'C5'],
            })
            harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
                id: '0-0',
                name: 'SimpleRules Double MISCCost(String factor)',
                status: 'changed',
                firstRange: 'B2:C5',
                secondRange: 'B2:C5',
                first: costs(0.01, 3),
                second: costs(0.5, 4),
                rows: ['equal', 'equal', 'changed', 'changed'].map((status, at) => ({ first: at, second: at, status })),
                columns: ['equal', 'changed'].map((status, at) => ({ first: at, second: at, status })),
            })
            harness.mockHttp.onDelete('/compare/c1').reply(204)
        })

        it('tells the old and the current value of each changed cell, and restores nothing (EPBDS-17065)', async () => {
            expect(await changesSince('MISCCost')).toBe([
                'Lookups: version l1 → the last version of the history',
                'An edit made in Excel, or a workbook uploaded or written as a file, after the last table edit in Studio is not compared: openl_get_table reads the table as it is.',
                'The version holds what stands before an arrow: openl_edit_table brings it back.',
                '',
                '### Costs / SimpleRules Double MISCCost(String factor): changed',
                '',
                '2 changes.',
                '',
                '- C4 (row Fixed ATP): 0.01 → 0.5',
                '- C5 (row Fee): 3 → 4',
            ].join('\n'))
            // The module is compared alone, from the version to the current one, and the comparison dropped once read
            expect(harness.mockHttp.history.post.map((request) => [request.url, bodyOf(request)])).toEqual([
                ['/projects/p1/local-history/compare', { first: 'l1', second: 'l3_current' }],
            ])
            expect(harness.mockHttp.history.delete.map((request) => request.url)).toEqual(['/compare/c1'])
        })

        it('pages the changes', async () => {
            const page = await changesSince('MISCCost', { limit: 1, offset: 1 })

            expect(page).toContain('2 changes; 2–2 below.')
            expect(page).toContain('- C5 (row Fee): 3 → 4')
            expect(page).not.toContain('C4')
            // The notes come with the first page only
            expect(page).not.toContain('An edit made in Excel')
        })

        it('tells how to bring back a table gone since, its covered cells in place, and that an added one has no old values', async () => {
            const answerWhole = (status: 'added' | 'removed'): void => {
                const side = {
                    source: [
                        [{ value: 'Rules Double gone(String kind)', colspan: 3 }, { covered: true }, { covered: true }],
                        [{ value: 'Dog', rowspan: 2 }, { value: 'Basic' }, { value: 1 }],
                        [{ covered: true }, { value: 'Gold' }, { value: 2, rowspan: 2 }],
                        [{ value: 'Cat' }, { value: 'Basic' }, { covered: true }],
                    ],
                    changedCells: [],
                }
                harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [
                    { name: 'Costs', status: 'changed', children: [{ id: '0-3', name: 'Rules Double gone(String kind)', status }] },
                ] })
                harness.mockHttp.onGet('/compare/c1/tables/0-3').reply(200, {
                    id: '0-3',
                    name: 'Rules Double gone(String kind)',
                    status,
                    ...(status === 'removed' ? { firstRange: 'B2:D5', first: side } : { secondRange: 'B2:D5', second: side }),
                })
            }

            answerWhole('removed')
            const removed = await changesSince('gone')
            answerWhole('added')
            const added = await changesSince('gone')

            expect(removed).toMatch(/No table has this header now: [^#]*### Costs \/ .*: removed at B2:D5/)
            expect(removed).toContain('openl_create_project_table creates it again')
            expect(removed).toMatch(/- row 2: Rules Double gone\(String kind\)\n- row 3: Dog \| Basic \| 1\n- row 4: \(merged\) \| Gold \| 2\n- row 5: Cat \| Basic \| \(merged\)$/)
            expect(added).toContain('a table listed as removed may be its earlier form')
            expect(added).not.toContain('openl_edit_table')
        })

        it('takes a table by the name the list tells it by, a line break in it and versions of one rule told apart', async () => {
            harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [
                { name: 'Costs', status: 'changed', children: [
                    { id: '0-0', name: 'Rules Double rate(String s,\nString t)', status: 'changed' },
                    { id: '0-1', name: 'Rules Double fee(String s)', status: 'changed', secondRange: 'B2:C5' },
                    { id: '0-2', name: 'Rules Double fee(String s)', status: 'changed', secondRange: 'B8:C11' },
                ] },
            ] })
            for (const id of ['0-0', '0-2']) {
                harness.mockHttp.onGet(`/compare/c1/tables/${id}`).reply(200, { id, name: `table ${id}`, status: 'changed' })
            }

            const list = textOf(await executeTool('list_project_local_changes',
                { projectId: 'p1', module: 'Lookups', historyId: 'l1' }, harness.client))
            const names = list.split('\n').filter((line) => line.startsWith('| Costs')).map((line) => line.split(' | ')[1])

            expect(names).toEqual([
                'Rules Double rate(String s, String t)',
                'Rules Double fee(String s) [B2:C5]',
                'Rules Double fee(String s) [B8:C11]',
            ])
            expect(await changesSince(names[0])).toContain('table 0-0')
            expect(await changesSince(names[2])).toContain('table 0-2')
        })

        it('refuses a table that did not change since the version, naming the module', async () => {
            await expect(changesSince('Untouched')).rejects
                .toThrow("No table that differs in 'Lookups' is named 'Untouched': list them without table. An edit made in Excel")
            expect(harness.mockHttp.history.delete).toHaveLength(1)
        })

        it('refuses a table without the version it is compared with', async () => {
            await expect(executeTool('list_project_local_changes', { projectId: 'p1', module: 'Lookups', table: 'MISCCost' },
                harness.client)).rejects.toThrow(/name the historyId of the version/)
        })
    })

    it('tells that nothing follows the last version of the history, without comparing', async () => {
        harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Lookups' } })
            .reply(200, [{ id: 'l3_current', current: true }])

        const text = textOf(await executeTool('list_project_local_changes', {
            projectId: 'p1',
            module: 'Lookups',
            historyId: 'l3_current',
        }, harness.client))

        expect(text).toMatch(/^l3_current is the last version of the history of Lookups: nothing later to compare\. An edit made in Excel/)
        expect(harness.mockHttp.history.post).toHaveLength(0)
    })

    it('tells a history without a current version allows no preview, without comparing', async () => {
        harness.mockHttp.onGet('/projects/p1/local-history', { params: { module: 'Lookups' } })
            .reply(200, [{ id: 'l1', current: false }])

        const text = textOf(await executeTool('list_project_local_changes', {
            projectId: 'p1',
            module: 'Lookups',
            historyId: 'l1',
        }, harness.client))

        expect(text).toBe('The history of Lookups marks no current version, so a restore to l1 cannot be compared with it: '
            + 'no preview can tell what the restore changes.')
        expect(harness.mockHttp.history.post).toHaveLength(0)
    })

    describe('restore', () => {
        const history = '/projects/design%3AProject/local-history'
        const restore = (historyId: string): ReturnType<typeof executeTool> =>
            executeTool('restore_project_local_change', {
                projectId: 'design:Project',
                module: 'Main Rules',
                historyId,
            }, harness.client)

        it.each([
            ['the version that was current', [
                { id: '200', modifiedOn: '08/27/2026 12:02 PM' },
                { id: '100', modifiedOn: '08/27/2026 12:01 PM' },
                { id: 'Revision Version_current', modifiedOn: 'Revision Version', current: true },
            ], '200'],
            ['the version kept of a workbook another program changed', [
                { id: '300', modifiedOn: '08/27/2026 12:03 PM' },
                { id: '200', modifiedOn: '08/27/2026 12:02 PM' },
                { id: '100', modifiedOn: '08/27/2026 12:01 PM' },
                { id: 'Revision Version_current', modifiedOn: 'Revision Version', current: true },
            ], '300'],
        ])('answers %s as the version that undoes it', async (_case, after, undo) => {
            harness.mockHttp.onGet(history, { params: { module: 'Main Rules' } }).replyOnce(200, [
                { id: '200_current', modifiedOn: '08/27/2026 12:02 PM', current: true },
                { id: '100', modifiedOn: '08/27/2026 12:01 PM' },
                { id: 'Revision Version', modifiedOn: 'Revision Version' },
            ])
            harness.mockHttp.onGet(history, { params: { module: 'Main Rules' } }).reply(200, after)
            harness.mockHttp.onPost(`${history}/restore`, { version: 'Revision Version' }).reply(204)

            expect(dataOf(await restore('Revision Version'))).toEqual({ restored: 'Revision Version', undo })
            expect(harness.mockHttp.history.post[0].params).toEqual({ module: 'Main Rules' })
        })

        it('names every table the restore undid, those edited after the version included', async () => {
            harness.mockHttp.onGet(history, { params: { module: 'Main Rules' } }).replyOnce(200, [
                { id: '300_current', current: true },
                { id: '200' },
                { id: '100' },
                { id: 'Revision Version' },
            ])
            harness.mockHttp.onGet(history, { params: { module: 'Main Rules' } })
                .reply(200, [{ id: '100_current', current: true }, { id: '400' }, { id: '200' }, { id: 'Revision Version' }])
            harness.mockHttp.onPost(`${history}/compare`).reply(202, { id: 'c1' })
            harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [
                { name: 'Rates', status: 'changed', children: [
                    { name: 'BaseRate', status: 'changed' },
                    { name: 'IndustryFactor', status: 'changed' },
                ] },
            ] })
            harness.mockHttp.onDelete('/compare/c1').reply(204)
            harness.mockHttp.onPost(`${history}/restore`, { version: '100' }).reply(204)

            expect(dataOf(await restore('100'))).toEqual({
                restored: '100',
                undo: '400',
                undone: [
                    { sheet: 'Rates', table: 'BaseRate', status: 'changed' },
                    { sheet: 'Rates', table: 'IndustryFactor', status: 'changed' },
                ],
            })
            // The comparison is made before the restore, against the version current then
            expect(bodyOf(harness.mockHttp.history.post[0])).toEqual({ first: '100', second: '300_current' })
        })

        it('restores nothing when the call is cancelled while the restore is compared', async () => {
            const controller = new AbortController()
            harness.mockHttp.onGet(history, { params: { module: 'Main Rules' } })
                .reply(200, [{ id: '300_current', current: true }, { id: '100' }])
            harness.mockHttp.onPost(`${history}/compare`).reply(202, { id: 'c1' })
            harness.mockHttp.onGet('/compare/c1').reply(() => {
                controller.abort()
                return [202, { id: 'c1' }]
            })
            harness.mockHttp.onDelete('/compare/c1').reply(204)

            await expect(executeTool('restore_project_local_change', {
                projectId: 'design:Project',
                module: 'Main Rules',
                historyId: '100',
            }, harness.client, { signal: controller.signal })).rejects.toThrow(/aborted/i)
            expect(harness.mockHttp.history.post.some((request) => request.url?.endsWith('/restore'))).toBe(false)
        })

        it('restores nothing when the call is cancelled while the comparison is cleared up', async () => {
            const controller = new AbortController()
            harness.mockHttp.onGet(history, { params: { module: 'Main Rules' } })
                .reply(200, [{ id: '300_current', current: true }, { id: '100' }])
            harness.mockHttp.onPost(`${history}/compare`).reply(202, { id: 'c1' })
            harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: true, sheets: [] })
            harness.mockHttp.onDelete('/compare/c1').reply(() => {
                controller.abort()
                return [204]
            })

            await expect(executeTool('restore_project_local_change', {
                projectId: 'design:Project',
                module: 'Main Rules',
                historyId: '100',
            }, harness.client, { signal: controller.signal })).rejects.toThrow(/aborted/i)
            expect(harness.mockHttp.history.post.some((request) => request.url?.endsWith('/restore'))).toBe(false)
        })

        it('answers a done restore when the history cannot be read after it', async () => {
            harness.mockHttp.onGet(history, { params: { module: 'Main Rules' } }).replyOnce(200, [
                { id: '200_current', modifiedOn: '08/27/2026 12:02 PM', current: true },
                { id: 'Revision Version', modifiedOn: 'Revision Version' },
            ])
            harness.mockHttp.onGet(history, { params: { module: 'Main Rules' } }).reply(500)
            harness.mockHttp.onPost(`${history}/restore`, { version: 'Revision Version' }).reply(204)

            expect(dataOf(await restore('Revision Version'))).toEqual({
                restored: 'Revision Version',
                note: expect.stringContaining('openl_list_project_local_changes lists the version that undoes it'),
            })
        })

        it('answers no undo when the restore left the module as it was', async () => {
            const unchanged = [
                { id: '200_current', modifiedOn: '08/27/2026 12:02 PM', current: true },
                { id: 'Revision Version', modifiedOn: 'Revision Version' },
            ]
            harness.mockHttp.onGet(history, { params: { module: 'Main Rules' } }).reply(200, unchanged)
            harness.mockHttp.onPost(`${history}/restore`, { version: '200_current' }).reply(204)

            expect(dataOf(await restore('200_current'))).toEqual({ restored: '200_current' })
        })
    })

    it('requires the project, and the module of a version, before any request', async () => {
        await expect(executeTool('list_project_local_changes', {
            projectId: 'design:Project',
            historyId: 'Revision Version',
        }, harness.client)).rejects.toThrow(/historyId is a version of the history of one module/)
        await expect(executeTool('restore_project_local_change', {
            module: 'Main Rules',
            historyId: 'Revision Version',
        }, harness.client)).rejects.toThrow(/projectId/)

        expect(harness.mockHttp.history.get).toHaveLength(0)
        expect(harness.mockHttp.history.post).toHaveLength(0)
    })
})
