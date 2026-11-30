/**
 * Tests of src/compare-links.ts: the addresses of the Compare window of OpenL Studio.
 */

import { describe, it, expect } from 'vitest'
import { OpenLClient } from './client.js'
import { compareLine, compareLink } from './compare-links.js'

const client = new OpenLClient({ baseUrl: 'https://studio.example.com/openl', publicUrl: 'https://rules.example.com/' })

describe('compareLink', () => {
    it('names the revisions, the branch and the file, and a side without the file', () => {
        expect(compareLink(client, { projectId: 'p 1', branch: 'main', base: 'r1', revision: 'r2', path: 'rules/A.xlsx', change: 'deleted' }))
            .toBe('https://rules.example.com/compare?projectId=p+1&branch=main&base=r1&revision=r2&file=rules%2FA.xlsx&change=deleted')
    })

    it('compares the working copy when no later revision is named, and your version first when asked', () => {
        expect(compareLink(client, { projectId: 'p1', base: 'r1', path: 'A.xlsx', yoursEarlier: true }))
            .toBe('https://rules.example.com/compare?projectId=p1&base=r1&file=A.xlsx&yours=earlier')
    })

    it('names a file of a revision without an earlier one by that revision, and has no list without an earlier revision', () => {
        expect(compareLink(client, { projectId: 'p1', revision: 'r1', path: 'A.xlsx', change: 'added' }))
            .toBe('https://rules.example.com/compare?projectId=p1&after=r1&file=A.xlsx&change=added')
        expect(compareLink(client, { projectId: 'p1', revision: 'r1' })).toBeUndefined()
        expect(compareLink(client, { projectId: 'p1', path: 'A.xlsx' })).toBeUndefined()
    })
})

describe('compareLine', () => {
    it('hands a link over, and nothing without one', () => {
        expect(compareLine('https://rules.example.com/compare')).toEqual(['Compare in OpenL Studio: https://rules.example.com/compare'])
        expect(compareLine(undefined)).toEqual([])
    })
})
