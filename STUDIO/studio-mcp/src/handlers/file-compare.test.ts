/**
 * Integration tests of openl_repository_project_revision_changes with a path, of src/handlers/file-compare.ts: the changes of one file between two
 * versions, a workbook table by table and any other text line by line.
 */

import { describe, it, expect } from 'vitest'
import { ProtocolErrorCode } from '@modelcontextprotocol/server'
import { executeTool } from './index.js'
import { bodyOf } from '../testing/mock-http.js'
import { harness, textOf, useToolHarness } from '../testing/harness.js'

useToolHarness()

/** Answers whether a version of a file of project p1 holds it: the working copy without a version. */
const answerMeta = (path: string, version: string | undefined, found = true, size = 10): void => {
    harness.mockHttp.onGet(`/projects/p1/files/${path}`, { params: expect.objectContaining({ view: 'meta', version }) })
        .reply(found ? 200 : 404, found ? { path, type: 'file', size } : { message: 'Not found' })
}

/** Answers the text of a version of a file of project p1. */
const answerText = (path: string, version: string | undefined, text: string): void => {
    harness.mockHttp.onGet(`/projects/p1/files/${path}`, { params: expect.objectContaining({ version }) })
        .reply(200, Buffer.from(text), { 'content-type': 'text/plain; charset=utf-8' })
}

/**
 * Answers the revisions of project p1 compared as the history names them, and the revision both parted at when the
 * base is of another history.
 */
const answerChanges = ({ base, revision, common }: { base: string, revision?: string, common?: string }): void => {
    harness.mockHttp.onGet('/projects/p1/history/changes').reply(200, {
        base: { revisionNo: base },
        ...(revision ? { revision: { revisionNo: revision } } : {}),
        ...(common ? { common: { revisionNo: common } } : {}),
        files: [],
    })
}

/** A table of rates, as one workbook of a comparison holds it at A1. */
const rates = (rows: Array<[string, string | number]>) => ({
    source: [[{ cell: 'A1', value: 'Rules rate' }], ...rows.map(([country, rate], i) => [
        { cell: `A${i + 2}`, value: country },
        { cell: `B${i + 2}`, value: rate },
    ])],
})

/** The changes of the named tables of a workbook of project p1 against revision r1, read one table at a time. */
const changesOfTables = async (path: string, tables: string[], offset = 0): Promise<string> => {
    const texts: string[] = []
    for (const table of tables) {
        texts.push(textOf(await executeTool('repository_project_revision_changes', { projectId: 'p1', path, base: 'r1', table, offset }, harness.client)))
    }
    return texts.join('\n')
}

describe('openl_repository_project_revision_changes of a file', () => {
    it('sums up what a save would commit in a workbook by its tables, and tells one table cell by cell when asked', async () => {
        harness.mockHttp.onGet('/projects/p1').reply(200, { id: 'p1', name: 'P', revision: 'r7' })
        answerMeta('rules/Rates.xlsx', 'r7')
        answerMeta('rules/Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Rates',
            status: 'changed',
            children: [
                { id: '0-0', name: 'Rules rate', status: 'changed' },
                { id: '0-1', name: 'Rules pushed', status: 'equal' },
                { id: '0-2', name: 'Rules moved', status: 'moved', moved: true },
            ],
        }]})
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name: 'Rules rate',
            status: 'changed',
            firstRange: 'A1:B4',
            secondRange: 'A1:B5',
            first: { ...rates([['US', 1], ['FR', 1.2], ['ES', 1.3]]), changedCells: ['B3'] },
            second: { ...rates([['US', 1], ['IT', 1.15], ['FR', 1.25]]), changedCells: ['B4'] },
            rows: [
                { first: 0, second: 0, status: 'equal' },
                { first: 1, second: 1, status: 'equal' },
                { second: 2, status: 'added' },
                { first: 2, second: 3, status: 'changed' },
                { first: 3, status: 'removed' },
            ],
            columns: [{ first: 0, second: 0, status: 'equal' }, { first: 1, second: 1, status: 'changed' }],
        })
        harness.mockHttp.onGet('/compare/c1/tables/0-2').reply(200, {
            id: '0-2',
            name: 'Rules moved',
            status: 'moved',
            moved: true,
            formattingChanged: true,
            firstRange: 'A16:B17',
            secondRange: 'E1:F2',
            rows: [],
            columns: [],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const summary = textOf(await executeTool('repository_project_revision_changes', { projectId: 'p1', path: 'rules/Rates.xlsx' }, harness.client))

        // The saved revision stands against the working copy, as the Save dialog compares them.
        expect(bodyOf(harness.mockHttp.history.post[0])).toEqual({
            first: { path: 'rules/Rates.xlsx', revision: 'r7' },
            second: { path: 'rules/Rates.xlsx' },
        })
        expect(summary).toBe([
            'rules/Rates.xlsx: revision r7 → the working copy',
            'Compare in OpenL Studio: http://localhost:8080/compare?projectId=p1&base=r7&file=rules%2FRates.xlsx',
            '',
            'Tables: 1 changed, 1 moved.',
            '',
            '2 tables.',
            '',
            '| sheet | table | change |\n| --- | --- | --- |\n'
            + '| Rates | Rules rate | changed |\n| Rates | Rules moved | moved |',
            '',
            'The changed cells of a table: name it in table as listed, only when the user asks for that table.',
        ].join('\n'))
        // No cell of a table is read for the summary, and the comparison is let go once read.
        expect(harness.mockHttp.history.get.filter(({ url }) => url?.includes('/tables/'))).toHaveLength(0)
        expect(harness.mockHttp.history.delete).toHaveLength(1)

        const rate = textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'rules/Rates.xlsx',
            table: 'Rules rate',
        }, harness.client))
        const moved = textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'rules/Rates.xlsx',
            table: 'moved',
        }, harness.client))

        expect(rate).toBe([
            // The changes of a table follow the summary that gave the link
            'rules/Rates.xlsx: revision r7 → the working copy',
            '',
            '### Rates / Rules rate: changed',
            '',
            '3 changes.',
            '',
            '- row 3 added: IT | 1.15\n- B4 (was B3, row FR): 1.2 → 1.25\n- old row 4 removed: ES | 1.3',
        ].join('\n'))
        expect(moved).toMatch(/\n### Rates \/ Rules moved: moved\nMoved from A16:B17 to E1:F2\.\nFormatting changed\.\n\nNo changes\.$/)
        expect(harness.mockHttp.history.delete).toHaveLength(3)
    })


    it('tells a cell whose merging or note changed alone by what changed, and a cell the merge covered with it', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Rates.xlsx', 'r1')
        answerMeta('rules/Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Rates',
            status: 'changed',
            children: [{ id: '0-0', name: 'Rules rate', status: 'changed' }],
        }]})
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name: 'Rules rate',
            status: 'changed',
            firstRange: 'A1:B2',
            secondRange: 'A1:B2',
            first: {
                source: [
                    [{ cell: 'A1', value: 'Rules rate', colspan: 2 }, { covered: true }],
                    [{ cell: 'A2', value: 'US' }, { cell: 'B2', value: 1 }]
                ],
                changedCells: ['A1', 'B2'],
            },
            second: {
                source: [
                    [{ cell: 'A1', value: 'Rules rate' }, { cell: 'B1' }],
                    [{ cell: 'A2', value: 'US' }, { cell: 'B2', value: 1, comment: 'Checked' }]
                ],
                changedCells: ['A1', 'B1', 'B2'],
            },
            rows: [{ first: 0, second: 0, status: 'changed' }, { first: 1, second: 1, status: 'changed' }],
            columns: [{ first: 0, second: 0, status: 'equal' }, { first: 1, second: 1, status: 'changed' }],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = await changesOfTables('rules/Rates.xlsx', ['rate'])

        // B1 is the part of the header the merge covered: the header tells it
        expect(text).toMatch(/### Rates \/ Rules rate: changed\n\n2 changes\.\n\n- A1: merged A1:B1 → not merged\n- B2 \(row US\): note '' → 'Checked'$/)
    })

    it('tells a kind changed, a cell emptied and a value holding a separator, and a rule by its properties', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Rates.xlsx', 'r1')
        answerMeta('rules/Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Rates',
            status: 'changed',
            children: [
                { id: '0-0', name: 'Rules rate', status: 'changed' },
                { id: '0-1', name: 'Rules rate', status: 'equal' },
            ],
        }]})
        // A version of the rule for one state: the properties row stands under the header
        const version = (state: string, rate: unknown, note: unknown, fee: unknown) => ({
            source: [
                [{ cell: 'A1', value: 'Rules rate' }],
                [{ cell: 'A2', value: 'properties' }, { cell: 'B2', value: 'state' }, { cell: 'C2', value: state }],
                [{ cell: 'A3', value: 'US' }, { cell: 'B3', value: rate }, { cell: 'C3', value: note }],
                [{ cell: 'A4', value: 'DE' }, { cell: 'B4', value: fee }, { cell: 'C4', value: 'x' }]
            ],
        })
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name: 'Rules rate',
            status: 'changed',
            firstRange: 'A1:C4',
            secondRange: 'A1:C4',
            first: { ...version('CA', '1', 'a', 5), changedCells: ['C2', 'B3', 'C3', 'B4'] },
            second: { ...version('NV', 1, 'a | b\nc', ''), changedCells: ['C2', 'B3', 'C3', 'B4'] },
            rows: [0, 1, 2, 3].map((row) => ({ first: row, second: row, status: row < 1 ? 'equal' : 'changed' })),
            columns: [0, 1, 2].map((column) => ({ first: column, second: column, status: 'changed' })),
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = await changesOfTables('rules/Rates.xlsx', ['Rules rate'])

        expect(text).toMatch(/### Rates \/ Rules rate \[state=NV\]: changed\n\n4 changes\.\n\n- C2 \(row property state\): CA → NV\n/)
        expect(text).toMatch(/\n- B3 \(row US\): 1 \(text\) → 1 \(number\)\n/)
        expect(text).toMatch(/\n- C3 \(row US \/ 1\): a → "a \| b\\nc"\n/)
        expect(text).toMatch(/\n- B4 \(row DE\): 5 → \(empty\)$/)
    })

    it('pages the changes of a table, and refuses a table it does not find or cannot tell apart', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Rates.xlsx', 'r1')
        answerMeta('rules/Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Rates',
            status: 'changed',
            children: [
                { id: '0-0', name: 'Rules Double rate(String country)', status: 'changed', firstRange: 'A1:B41' },
                { id: '0-1', name: 'Rules Double rate(String country)', status: 'changed', formattingOnly: true, secondRange: 'D1:E2' },
            ],
        }]})
        const countries = Array.from({ length: 40 }, (_, i): [string, number] => [`C${i}`, i])
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name: 'Rules Double rate(String country)',
            status: 'changed',
            firstRange: 'A1:B41',
            secondRange: 'A1:B41',
            first: { ...rates(countries), changedCells: countries.map((_, i) => `B${i + 2}`) },
            second: { ...rates(countries.map(([country, rate]) => [country, rate + 1])), changedCells: countries.map((_, i) => `B${i + 2}`) },
            rows: [0, ...countries.keys().map((i) => i + 1)].map((row) => ({ first: row, second: row, status: row === 0 ? 'equal' : 'changed' })),
            columns: [{ first: 0, second: 0, status: 'equal' }, { first: 1, second: 1, status: 'changed' }],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)
        const changesOf = async (args: object) => textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'rules/Rates.xlsx',
            base: 'r1',
            ...args,
        }, harness.client))

        const all = await changesOf({ table: 'Rules Double rate(String country) [A1:B41]' })
        const first = await changesOf({ table: 'Rules Double rate(String country) [A1:B41]', limit: 30 })
        const last = await changesOf({ table: 'Rules Double rate(String country) [A1:B41]', offset: 30 })

        // A table whose name another table of its sheet has is told apart by its properties, or else by its range
        expect(first).toContain('\n### Rates / Rules Double rate(String country) [A1:B41]: changed\n\n'
            + '40 changes; 1–30 below, the next page at offset=30.\n\n- B2 (row C0): 0 → 1\n')
        expect(first).toMatch(/\n- B31 \(row C29\): 29 → 30$/)
        // Without a limit the changes fill the answer
        expect(all).toContain('\n40 changes.\n')
        expect(last).toContain('\n40 changes; 31–40 below.\n\n- B32 (row C30): 30 → 31\n')
        await expect(changesOf({ table: 'rate' })).rejects.toThrow("'rate' names 2 tables that differ in 'rules/Rates.xlsx': "
            + "'Rates / Rules Double rate(String country) [A1:B41]', 'Rates / Rules Double rate(String country) [D1:E2]'. "
            + 'Name one as written here.')
        // A place in the comparison names no table: another table holds it once the versions change
        await expect(changesOf({ table: '0-0' })).rejects.toThrow("No table that differs in 'rules/Rates.xlsx' is named '0-0'")
        await expect(changesOf({ table: 'premium' })).rejects.toThrow("No table that differs in 'rules/Rates.xlsx' is named 'premium'")
        // The name the summary lists a version by tells it apart, in any case
        const labelled = await changesOf({ table: 'rules double RATE(String country) [a1:b41]' })
        expect(labelled).toContain('\n### Rates / Rules Double rate(String country) [A1:B41]: changed\n')
        // Every comparison started is let go, the refused ones too
        expect(harness.mockHttp.history.delete).toHaveLength(7)
    })

    it('tells apart tables of one name and range on different sheets by their sheet', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Rates.xlsx', 'r1')
        answerMeta('rules/Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: ['US', 'EU'].map((name, at) => ({
            name,
            status: 'changed',
            children: [{ id: `${at}-0`, name: 'Rules rate', status: 'changed', firstRange: 'A1:B2', secondRange: 'A1:B2' }],
        })) })
        harness.mockHttp.onGet('/compare/c1/tables/1-0').reply(200, {
            id: '1-0',
            name: 'Rules rate',
            status: 'changed',
            firstRange: 'A1:B2',
            secondRange: 'A1:B2',
            first: { ...rates([['DE', 1]]), changedCells: ['B2'] },
            second: { ...rates([['DE', 2]]), changedCells: ['B2'] },
            rows: [{ first: 0, second: 0, status: 'equal' }, { first: 1, second: 1, status: 'changed' }],
            columns: [{ first: 0, second: 0, status: 'equal' }, { first: 1, second: 1, status: 'changed' }],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)
        const changesOf = async (table: string) => textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'rules/Rates.xlsx',
            base: 'r1',
            table,
        }, harness.client))

        await expect(changesOf('Rules rate [A1:B2]')).rejects.toThrow(
            "'Rules rate [A1:B2]' names 2 tables that differ in 'rules/Rates.xlsx': 'US / Rules rate [A1:B2]', "
            + "'EU / Rules rate [A1:B2]'. Name one as written here.")
        expect(await changesOf('eu / rules rate [a1:b2]')).toMatch(/\n### EU \/ Rules rate: changed\n\n1 change\.\n\n- B2 \(row DE\): 1 → 2$/)
    })

    it('pages the tables of a workbook, counts them and the sheets by change, and tells a table one version holds row by row', async () => {
        answerChanges({ base: 'r1', revision: 'r2' })
        answerMeta('rules/Rates.xlsx', 'r1', false)
        answerMeta('rules/Rates.xlsx', 'r2')
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Rates',
            status: 'added',
            children: [
                { id: '0-0', name: 'Rules rate', status: 'added' },
                { id: '0-1', name: 'Rules age', status: 'added' },
            ],
        }, {
            name: 'Fees',
            status: 'changed',
            children: [{ id: '1-0', name: 'Rules fee', status: 'changed', moved: true }],
        }]})
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name: 'Rules rate',
            status: 'added',
            secondRange: 'A3:B4',
            second: rates([['US', 1]]),
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)
        const args = { projectId: 'p1', path: 'rules/Rates.xlsx', base: 'r1', revision: 'r2', branch: 'main' }

        const firstPage = textOf(await executeTool('repository_project_revision_changes', { ...args, limit: 1 }, harness.client))
        const page = textOf(await executeTool('repository_project_revision_changes', { ...args, offset: 1, limit: 1 }, harness.client))
        const rate = textOf(await executeTool('repository_project_revision_changes', { ...args, table: 'Rules rate' }, harness.client))

        // The base does not hold the file, so it is compared as an empty workbook.
        expect(bodyOf(harness.mockHttp.history.post[0])).toEqual({
            first: { path: 'rules/Rates.xlsx', absent: true },
            second: { path: 'rules/Rates.xlsx', revision: 'r2', branch: 'main' },
        })
        // The first page tells the link, the window told the base does not hold the file, which it reads as empty, and
        // how to read a table; the next pages tell neither again
        expect(firstPage).toContain('\nCompare in OpenL Studio: http://localhost:8080/compare?projectId=p1&branch=main&base=r1'
            + '&revision=r2&file=rules%2FRates.xlsx&change=added\n')
        expect(firstPage).toMatch(/\n\nThe changed cells of a table: name it in table as listed, only when the user asks for that table\.$/)
        expect(page).toBe('rules/Rates.xlsx: revision r1 (no file) → revision r2\n\n'
            + 'Tables: 2 added, 1 changed. Sheets: 1 added.\n\n'
            + '3 tables; 2–2 below, the next page at offset=2.\n\n'
            + '| sheet | table | change |\n| --- | --- | --- |\n| Rates | Rules age | added |')
        expect(rate).toMatch(/\n### Rates \/ Rules rate: added at A3:B4\n\n2 changes\.\n\n- row 3: Rules rate\n- row 4: US \| 1$/)
    })

    it('tells a table moved and changed, and one whose formatting alone changed, in the summary', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Rates.xlsx', 'r1')
        answerMeta('rules/Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Rates',
            status: 'changed',
            children: [
                { id: '0-0', name: 'Rules rate', status: 'changed', moved: true },
                { id: '0-1', name: 'Rules fee', status: 'changed', formattingOnly: true },
                { id: '0-2', name: 'Rules tax', status: 'removed' },
                { id: '0-3', name: 'Rules toll', status: 'changed', formattingOnly: true, moved: true },
            ],
        }, { name: 'Old', status: 'removed', children: [] }]})
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'rules/Rates.xlsx',
            base: 'r1',
        }, harness.client))

        expect(text).toContain('\nTables: 1 removed, 3 changed. Sheets: 1 removed.\n')
        expect(text).toContain('| Rates | Rules rate | changed, moved |\n| Rates | Rules fee | formatting only |\n'
            + '| Rates | Rules tax | removed |\n| Rates | Rules toll | formatting only, moved |')
    })

    it('says when no table of a workbook differs, and refuses a table of a file that is no workbook', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Rates.xlsx', 'r1')
        answerMeta('rules/Rates.xlsx', undefined)
        answerMeta('notes.txt', 'r1')
        answerMeta('notes.txt', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        // A note beside the tables is no table, though Studio compares its cells as one
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Rates',
            status: 'changed',
            children: [
                { id: '0-0', name: 'Rules rate', status: 'equal' },
                { id: '0-1', name: 'Note: rates are approximate', status: 'changed', other: true },
            ],
        }]})
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'rules/Rates.xlsx',
            base: 'r1',
            table: 'rate',
        }, harness.client))

        expect(text).toMatch(/\n\nNo table differs: the workbook changed outside its tables only, or was saved anew unchanged\.$/)
        await expect(executeTool('repository_project_revision_changes', { projectId: 'p1', path: 'notes.txt', base: 'r1', table: 'rate' }, harness.client))
            .rejects.toThrow("'notes.txt' is no workbook: it has no tables.")
        await expect(executeTool('repository_project_revision_changes', { projectId: 'p1', table: 'rate' }, harness.client))
            .rejects.toThrow('table is a table of the workbook path names: name the path.')
    })

    it('tells what a revision changed in a text file against the revision it was made on, as a unified diff', async () => {
        harness.mockHttp.onGet('/projects/p1/history/changes', { params: { revision: 'r2', fields: 'base,revision,common,files' } })
            .reply(200, { base: { revisionNo: 'r1' }, revision: { revisionNo: 'r2' }, files: [] })
        answerMeta('notes.txt', 'r1')
        answerMeta('notes.txt', 'r2')
        answerText('notes.txt', 'r1', 'one\ntwo\nthree\n')
        answerText('notes.txt', 'r2', 'one\n2\nthree\n')

        const text = textOf(await executeTool('repository_project_revision_changes', { projectId: 'p1', path: 'notes.txt', revision: 'r2' }, harness.client))

        expect(text).toBe('notes.txt: revision r1 → revision r2\n'
            + 'Compare in OpenL Studio: http://localhost:8080/compare?projectId=p1&base=r1&revision=r2&file=notes.txt\n\n'
            + '5 lines of the diff.\n\n```diff\n@@ -1,3 +1,3 @@\n one\n-two\n+2\n three\n```')
    })

    it('reads neither version of a text file when one is over 10 MB, and names the tool that links them', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('data/big.csv', 'r1')
        answerMeta('data/big.csv', undefined, true, 10 * 1024 * 1024 + 1)

        const text = textOf(await executeTool(
            'repository_project_revision_changes',
            { projectId: 'p1', path: 'data/big.csv', base: 'r1' },
            harness.client
        ))

        expect(text).toMatch(/^data\/big\.csv: revision r1 → the working copy\nCompare in OpenL Studio: \S+\n\n/)
        expect(text).toContain(
            '\n\nA version of the file is over 10 MB, too large to compare here: '
            + 'download both versions by the links of openl_read_project_file '
        )
        const read = harness.mockHttp.history.get.filter((request) => request.params?.view !== 'meta')
        expect(read.map((request) => request.url)).toEqual(['/projects/p1/history/changes'])
    })

    it('says when both versions of a text read the same, and when a file is not text', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('notes.txt', 'r1')
        answerMeta('notes.txt', undefined)
        answerText('notes.txt', 'r1', 'same\n')
        answerText('notes.txt', undefined, 'same\n')
        answerMeta('lib.jar', 'r1')
        answerMeta('lib.jar', undefined)
        harness.mockHttp.onGet('/projects/p1/files/lib.jar').reply(200, Buffer.from([0x50, 0x4b]), { 'content-type': 'application/java-archive' })

        const same = textOf(await executeTool('repository_project_revision_changes', { projectId: 'p1', path: 'notes.txt', base: 'r1' }, harness.client))
        const binary = textOf(await executeTool('repository_project_revision_changes', { projectId: 'p1', path: 'lib.jar', base: 'r1' }, harness.client))

        expect(same).toMatch(/^notes\.txt: revision r1 → the working copy\nCompare in OpenL Studio: \S+\n\nBoth versions read the same\.$/)
        expect(binary).toMatch(/not text/)
    })

    it('reads a revision named by a branch as the history names it, so its file is found', async () => {
        harness.mockHttp.onGet('/projects/p1/history/changes', { params: { revision: 'feature-vet-fee', base: 'r1', fields: 'base,revision,common,files' } })
            .reply(200, { base: { revisionNo: 'r1' }, revision: { revisionNo: 'f9e8d7' }, files: [] })
        answerMeta('rules.xml', 'r1')
        answerMeta('rules.xml', 'f9e8d7')
        answerText('rules.xml', 'r1', '<project/>\n')
        answerText('rules.xml', 'f9e8d7', '<project name="P"/>\n')

        const text = textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'rules.xml',
            revision: 'feature-vet-fee',
            base: 'r1',
        }, harness.client))

        // The link names the revision as the history does too
        expect(text).toBe('rules.xml: revision r1 → revision f9e8d7\n'
            + 'Compare in OpenL Studio: http://localhost:8080/compare?projectId=p1&base=r1&revision=f9e8d7&file=rules.xml\n\n'
            + '3 lines of the diff.\n\n```diff\n@@ -1 +1 @@\n-<project/>\n+<project name="P"/>\n```')
    })

    it('refuses a revision the history does not know instead of comparing a file it does not hold', async () => {
        harness.mockHttp.onGet('/projects/p1/history/changes').reply(404, {
            code: 'openl.error.404.project.revision.message',
            message: "The project revision 'HEAD~1' is not found.",
        })

        // The refusal tells how a revision is named
        await expect(executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'rules/Main.xlsx',
            base: 'HEAD~1',
        }, harness.client)).rejects.toThrow(/404.*is not found\.\nName a revision by the revisionNo/s)
        // Nothing is compared
        expect(harness.mockHttp.history.post).toHaveLength(0)
    })

    it('names a table by its name in OpenL, a header of a whole cell of text read in one pass', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Names.xlsx', 'r1')
        answerMeta('rules/Names.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        // As long a text as a cell of Excel holds, which the regular expressions this replaced took seconds over
        const long = `x${' '.repeat(16_000)}y${'<'.repeat(16_000)}`
        const headers = [
            'Datatype Gender <String>',
            'Datatype Gender extends Person',
            'Rules Double gender (Integer age)',
            'SimpleLookup Double gender(Integer age, String state)',
            long,
        ]
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Names',
            status: 'changed',
            children: headers.map((name, index) => ({ id: `0-${index}`, name, status: 'changed' })),
        }]})
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const started = performance.now()
        const refusal = executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'rules/Names.xlsx',
            base: 'r1',
            table: 'gender',
        }, harness.client)

        await expect(refusal).rejects.toThrow("'gender' names 4 tables that differ in 'rules/Names.xlsx': "
            + "'Names / Datatype Gender <String>', 'Names / Datatype Gender extends Person', "
            + "'Names / Rules Double gender (Integer age)', 'Names / SimpleLookup Double gender(Integer age, String state)'.")
        expect(performance.now() - started).toBeLessThan(1000)
    })

    it('names a field of a datatype by its name and a record of a data table by its first value', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Pets.xlsx', 'r1')
        answerMeta('rules/Pets.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Pets',
            status: 'changed',
            children: [
                { id: '0-0', name: 'Datatype Pet extends Animal', status: 'changed' },
                { id: '0-1', name: 'Data Pet pets', status: 'changed' },
            ],
        }]})
        const pet = (type: string, name: string) => ({
            source: [
                [{ cell: 'A1', value: 'Datatype Pet' }],
                [{ cell: 'A2', value: 'String' }, { cell: 'B2', value: 'name' }],
                [{ cell: 'A3', value: type }, { cell: 'B3', value: name }]
            ],
        })
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name: 'Datatype Pet',
            status: 'changed',
            firstRange: 'A1:B3',
            secondRange: 'A1:B3',
            first: { ...pet('Double', 'age'), changedCells: ['A3', 'B3'] },
            second: { ...pet('Integer', 'ageYears'), changedCells: ['A3', 'B3'] },
            rows: [0, 1, 2].map((row) => ({ first: row, second: row, status: row < 2 ? 'equal' : 'changed' })),
            columns: [0, 1].map((column) => ({ first: column, second: column, status: 'changed' })),
        })
        const pets = (second: string) => ({
            source: [
                [{ cell: 'D1', value: 'Data Pet pets' }],
                [{ cell: 'D2', value: 'id' }, { cell: 'E2', value: 'name' }, { cell: 'F2', value: 'kind' }],
                [{ cell: 'D3', value: 'P2' }, { cell: 'E3', value: second }, { cell: 'F3', value: 'dog' }]
            ],
        })
        harness.mockHttp.onGet('/compare/c1/tables/0-1').reply(200, {
            id: '0-1',
            name: 'Data Pet pets',
            status: 'changed',
            firstRange: 'D1:F3',
            secondRange: 'D1:F3',
            first: { ...pets('Rex'), changedCells: ['E3'] },
            second: { ...pets('Max'), changedCells: ['E3'] },
            rows: [0, 1, 2].map((row) => ({ first: row, second: row, status: row < 2 ? 'equal' : 'changed' })),
            columns: [0, 1, 2].map((column) => ({ first: column, second: column, status: column === 1 ? 'changed' : 'equal' })),
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        // A datatype is named by itself, not by the type it extends, in any case
        const text = await changesOfTables('rules/Pets.xlsx', ['pet', 'pets'])

        // The name of the field names it, a changed name names itself; a record is its id, not a field beside it
        expect(text).toMatch(/\n- A3 \(row ageYears\): Double → Integer\n- B3: age → ageYears\n/)
        expect(text).toMatch(/\n- E3 \(row P2\): Rex → Max$/)
    })

    it('names a cell of a spreadsheet, a lookup and constants as each kind of table names it, and tells formula results', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Calc.xlsx', 'r1')
        answerMeta('rules/Calc.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Calc',
            status: 'changed',
            children: [
                { id: '0-0', name: 'Spreadsheet SpreadsheetResult Calc()', status: 'changed' },
                { id: '0-1', name: 'SimpleLookup Double Rate(Integer age, String species)', status: 'changed' },
                { id: '0-2', name: 'Constants', status: 'changed' },
            ],
        }]})
        // A table of three rows whose last row changed, each cell of it given as the version holds it
        const cellsOf = (cells: object[]) => cells.map((cell, i) => ({ cell: `${'ABC'[i]}3`, ...cell }))
        const table = (name: string, titles: string[], changed: string[], before: object[], after: object[]) => {
            const head = [[{ cell: 'A1', value: name }], titles.map((value, i) => ({ cell: `${'ABC'[i]}2`, value }))]
            return {
                id: 'x',
                name,
                status: 'changed',
                firstRange: 'A1:C3',
                secondRange: 'A1:C3',
                first: { source: [...head, cellsOf(before)], changedCells: changed },
                second: { source: [...head, cellsOf(after)], changedCells: changed },
                rows: [0, 1, 2].map((r) => ({ first: r, second: r, status: r === 2 ? 'changed' : 'equal' })),
                columns: [0, 1, 2].map((c) => ({ first: c, second: c, status: c === 0 ? 'equal' : 'changed' })),
            }
        }
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, table('Spreadsheet SpreadsheetResult Calc()',
            ['Step', 'Low', 'High'], ['B3', 'C3'],
            [{ value: 'Factor' }, { value: 4, formula: '=C3*2' }, { value: 2 }],
            [{ value: 'Factor' }, { value: 6, formula: '=C3*2' }, { value: 3 }]))
        harness.mockHttp.onGet('/compare/c1/tables/0-1').reply(200, table('SimpleLookup Double Rate(Integer age, String species)',
            ['Age', 'Dog', 'Cat'], ['C3'],
            [{ value: '6-10' }, { value: 1.2 }, { value: 1.3 }],
            [{ value: '6-10' }, { value: 1.2 }, { value: 1.4 }]))
        harness.mockHttp.onGet('/compare/c1/tables/0-2').reply(200, table('Constants',
            ['Double', 'base', '1'], ['C3'],
            [{ value: 'Double' }, { value: 'rate' }, { value: 1.2 }],
            [{ value: 'Double' }, { value: 'rate' }, { value: 1.25 }]))
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = await changesOfTables('rules/Calc.xlsx', ['Calc', 'Rate', 'Constants'])

        // The formula is the same: its result is not, as the cell it reads changed
        expect(text).toMatch(/\n- B3 \(\$Low\$Factor\): =C3\*2 \(4\) → =C3\*2 \(6\)\n- C3 \(\$High\$Factor\): 2 → 3\n/)
        expect(text).toMatch(/\n- C3 \(row 6-10, column Cat\): 1\.3 → 1\.4\n/)
        expect(text).toMatch(/\n- C3 \(row rate\): 1\.2 → 1\.25$/)
    })

    it('names a value of a lookup by both levels of its titles, a title by nothing, and a kind changed with the text', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Rates.xlsx', 'r1')
        answerMeta('rules/Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        const name = 'SmartLookup Double Rate(Integer age, String plan, String species)'
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Rates',
            status: 'changed',
            children: [{ id: '0-0', name, status: 'changed' }],
        }]})
        // The title of the condition spans both rows of the titles, and each plan spans its two species
        const version = (title: string, gold: unknown, active: unknown) => ({
            source: [
                [{ cell: 'A1', value: name, colspan: 5 }, { covered: true }, { covered: true }, { covered: true }, { covered: true }],
                [
                    { cell: 'A2', value: 'Age', rowspan: 2 },
                    { cell: 'B2', value: 'Basic', colspan: 2 },
                    { covered: true },
                    { cell: 'D2', value: 'Gold', colspan: 2 },
                    { covered: true }
                ],
                [
                    { covered: true },
                    { cell: 'B3', value: 'Dog' },
                    { cell: 'C3', value: title },
                    { cell: 'D3', value: 'Dog' },
                    { cell: 'E3', value: 'Cat' }
                ],
                [
                    { cell: 'A4', value: '0-5' },
                    { cell: 'B4', value: 1 },
                    { cell: 'C4', value: 2 },
                    { cell: 'D4', value: 3 },
                    { cell: 'E4', value: gold }
                ],
                [
                    { cell: 'A5', value: '6-10' },
                    { cell: 'B5', value: active },
                    { cell: 'C5', value: 2 },
                    { cell: 'D5', value: 3 },
                    { cell: 'E5', value: 4 }
                ],
            ],
        })
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name,
            status: 'changed',
            firstRange: 'A1:E5',
            secondRange: 'A1:E5',
            first: { ...version('Cat', 4, 'TRUE'), changedCells: ['C3', 'E4', 'B5'] },
            second: { ...version('Hamster', 5, true), changedCells: ['C3', 'E4', 'B5'] },
            rows: [0, 1, 2, 3, 4].map((row) => ({ first: row, second: row, status: row < 2 ? 'equal' : 'changed' })),
            columns: [0, 1, 2, 3, 4].map((column) => ({ first: column, second: column, status: 'changed' })),
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = await changesOfTables('rules/Rates.xlsx', ['Rate'])

        expect(text).toMatch(/\n- C3: Cat → Hamster\n/)
        expect(text).toMatch(/\n- E4 \(row 0-5, column Gold \/ Cat\): 4 → 5\n/)
        expect(text).toMatch(/\n- B5 \(row 6-10, column Basic \/ Dog\): TRUE \(text\) → true \(boolean\)$/)
    })

    it('tells a column added under merged cells alone', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('Rates.xlsx', 'r1')
        answerMeta('Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [
            { name: 'Rates', status: 'changed', children: [{ id: '0-0', name: 'Method void run()', status: 'changed' }] },
        ] })
        const merged = (width: number) => ({
            source: ['Method void run()', 'return;'].map((value) => [
                { value, colspan: width },
                ...Array.from({ length: width - 1 }, () => ({ covered: true })),
            ]),
        })
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name: 'Method void run()',
            status: 'changed',
            firstRange: 'B2:C3',
            secondRange: 'B2:D3',
            first: merged(2),
            second: merged(3),
            rows: [0, 1].map((at) => ({ first: at, second: at, status: 'equal' })),
            columns: [...[0, 1].map((at) => ({ first: at, second: at, status: 'equal' })), { second: 2, status: 'added' }],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        expect(await changesOfTables('Rates.xlsx', ['run'])).toContain('- column D added: (merged) | (merged)')
    })

    it('quotes a text that reads as a number, and pages a removed column of many values by its rows', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('Rates.xlsx', 'r1')
        answerMeta('Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [
            { name: 'Rates', status: 'changed', children: [{ id: '0-0', name: 'Data Rate rates', status: 'changed' }] },
        ] })
        const codes = Array.from({ length: 5_000 }, (_, at) => `code${at}`)
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name: 'Data Rate rates',
            status: 'changed',
            firstRange: 'A1:B5000',
            secondRange: 'A1:A5000',
            first: { source: codes.map((code, at) => [{ cell: `A${at + 1}`, value: '1.10' }, { cell: `B${at + 1}`, value: code }]) },
            second: { source: codes.map((_, at) => [{ cell: `A${at + 1}`, value: at === 1 ? '1.20' : '1.10' }]), changedCells: ['A2'] },
            rows: codes.map((_, at) => ({ first: at, second: at, status: at === 1 ? 'changed' : 'equal' })),
            columns: [{ first: 0, second: 0, status: 'changed' }, { first: 1, status: 'removed' }],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        // Every page fits an answer, and the pages together tell every value once
        const pages: string[] = []
        for (let offset: number | undefined = 0; offset !== undefined;) {
            const text = await changesOfTables('Rates.xlsx', ['rates'], offset)
            expect(text.length).toBeLessThanOrEqual(25_000)
            pages.push(text)
            const next = /the next page at offset=(\d+)/.exec(text)?.[1]
            offset = next === undefined ? undefined : Number(next)
        }
        const all = pages.join('\n')

        expect(pages.length).toBeGreaterThan(1)
        expect(all.match(/code\d+/g)).toEqual(codes)
        expect(all).toMatch(/- old column B removed, rows 1–\d+: code0 \| code1 \|/)
        expect(all).toContain('- A2: "1.10" → "1.20"')
    })

    it('says when only the line ends of a text changed, which a commit still takes', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('notes.txt', 'r1')
        answerMeta('notes.txt', undefined)
        answerText('notes.txt', 'r1', 'one\ntwo')
        answerText('notes.txt', undefined, 'one\ntwo\n')

        const text = textOf(await executeTool('repository_project_revision_changes', { projectId: 'p1', path: 'notes.txt', base: 'r1' }, harness.client))

        expect(text).toContain('notes.txt: revision r1 → the working copy\n')
        expect(text).toContain('\n\nOnly the line ends changed, such as the line break at the end of the file.')
    })

    it('names an empty cell of a row added as empty', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('rules/Rates.xlsx', 'r1')
        answerMeta('rules/Rates.xlsx', undefined)
        harness.mockHttp.onPost('/projects/p1/compare').reply(202, { id: 'c1' })
        harness.mockHttp.onGet('/compare/c1').reply(200, { id: 'c1', identical: false, sheets: [{
            name: 'Rates',
            status: 'changed',
            children: [{ id: '0-0', name: 'Rules rate', status: 'changed' }],
        }]})
        harness.mockHttp.onGet('/compare/c1/tables/0-0').reply(200, {
            id: '0-0',
            name: 'Rules rate',
            status: 'changed',
            firstRange: 'A1:B2',
            secondRange: 'A1:B3',
            first: rates([['US', 1]]),
            second: { source: [...rates([['US', 1]]).source, [{ cell: 'A3', value: 'L10' }, { cell: 'B3' }]] },
            rows: [{ first: 0, second: 0, status: 'equal' }, { first: 1, second: 1, status: 'equal' }, { second: 2, status: 'added' }],
            columns: [{ first: 0, second: 0, status: 'equal' }, { first: 1, second: 1, status: 'equal' }],
        })
        harness.mockHttp.onDelete('/compare/c1').reply(204)

        const text = await changesOfTables('rules/Rates.xlsx', ['rate'])

        expect(text).toMatch(/\n- row 3 added: L10 \| \(empty\)$/)
    })

    it('refuses a file neither version holds as a mistake of the caller', async () => {
        answerChanges({ base: 'r1' })
        answerMeta('gone.txt', 'r1', false)
        answerMeta('gone.txt', undefined, false)

        await expect(executeTool('repository_project_revision_changes', { projectId: 'p1', path: 'gone.txt', base: 'r1' }, harness.client))
            .rejects.toMatchObject({
                code: ProtocolErrorCode.InvalidParams,
                message: expect.stringContaining("Neither revision r1 nor the working copy holds 'gone.txt'."),
            })
    })

    it('refuses to compare the working copy of a project never saved without a base, as a mistake of the caller', async () => {
        harness.mockHttp.onGet('/projects/p1').reply(200, { id: 'p1', name: 'P' })

        await expect(executeTool('repository_project_revision_changes', { projectId: 'p1', path: 'notes.txt' }, harness.client))
            .rejects.toMatchObject({
                code: ProtocolErrorCode.InvalidParams,
                message: expect.stringContaining('The working copy has no saved revision to compare with: name the base.'),
            })
    })

    it('compares a base of another branch from the revision both were made from, as a pull request does', async () => {
        answerChanges({ base: 't1', common: 'c1' })
        answerMeta('notes.txt', 'c1')
        answerMeta('notes.txt', undefined)
        answerText('notes.txt', 'c1', 'one\ntwo\n')
        answerText('notes.txt', undefined, 'one\nthree\n')

        const text = textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'notes.txt',
            base: 't1',
        }, harness.client))

        // What the working copy changed since it and t1 parted, not the difference from t1 itself
        expect(text).toContain('notes.txt: revision c1 (where it and revision t1 parted) → the working copy')
        // The window finds the revision both parted at itself
        expect(text).toContain('\nCompare in OpenL Studio: http://localhost:8080/compare?projectId=p1&base=t1&file=notes.txt\n')
        expect(text).toContain('-two\n+three')
    })

    it('pages the lines of a long diff, and links a file the first revision of a project added', async () => {
        harness.mockHttp.onGet('/projects/p1/history/changes').reply(200, { revision: { revisionNo: 'r1' }, files: [] })
        answerMeta('notes.txt', 'r1')
        answerText('notes.txt', 'r1', Array.from({ length: 80 }, (_, i) => `line ${i}\n`).join(''))

        const whole = textOf(await executeTool('repository_project_revision_changes', { projectId: 'p1', path: 'notes.txt', revision: 'r1' }, harness.client))
        const first = textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'notes.txt',
            revision: 'r1',
            limit: 50,
        }, harness.client))
        const next = textOf(await executeTool('repository_project_revision_changes', {
            projectId: 'p1',
            path: 'notes.txt',
            revision: 'r1',
            offset: 50,
            limit: 50,
        }, harness.client))

        // Without a limit the lines fill an answer
        expect(whole).toMatch(/\n81 lines of the diff\.\n\n```diff\n@@ -0,0 \+1,80 @@\n[^]*\+line 79\n```$/)

        // Every line of the file was added, under the line of its hunk
        expect(first).toBe('notes.txt: no earlier revision → revision r1\n'
            + 'Compare in OpenL Studio: http://localhost:8080/compare?projectId=p1&after=r1&file=notes.txt&change=added\n\n'
            + '81 lines of the diff; 1–50 below, the next page at offset=50.\n\n```diff\n@@ -0,0 +1,80 @@\n'
            + Array.from({ length: 49 }, (_, i) => `+line ${i}\n`).join('') + '```')
        // A page inside a hunk repeats the line of the hunk
        expect(next).toMatch(/\n81 lines of the diff; 51–81 below\.\n\n```diff\n@@ -0,0 \+1,80 @@\n\+line 49\n[^]*\+line 79\n```$/)
    })
})
