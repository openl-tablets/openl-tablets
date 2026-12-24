/**
 * Unit tests for the guide registry: the documents of the table of contents OpenL Studio serves, their filtering, the
 * bodies read verbatim with unknown-id reporting, the part of migration notes for Rules Authors, free-text id scanning.
 */

import { describe, it, expect, beforeEach } from 'vitest'
import skillFiles from 'virtual:skills'

import { OpenLClient } from './client.js'
import {
    findKnownGuideIds,
    listGuides,
    readGuideBodies,
    rulesAuthorsPart,
} from './guides-registry.js'
import { MockHttp } from './testing/mock-http.js'
import { GUIDE_IDS, GUIDE_PAGES, mockUserGuides } from './testing/user-guides-fixture.js'

/** What the guide tools give for the migration notes of 6.4.0 and 7.0.0: their part for Rules Authors, titled. */
const NOTES_64 =
    '# OpenL Tablets 6.4.0 Migration Notes\n\n## Rules Authors\n\n* **Deleting a project is permanent.**\n\n' +
    '```bash\n## not a heading\n```\n\n### Trace\n\nOpens in the business view.\n'
const NOTES_700 =
    '# OpenL Tablets 7.0.0 Migration Notes\n\n## Rules Authors\n\n* A percent value equals the fraction it stands for.\n'

let client: OpenLClient
let mockHttp: MockHttp
let studios = 0

beforeEach(() => {
    // An OpenL Studio of its own for every test: the sizes of the migration notes are remembered by its address
    client = new OpenLClient({ baseUrl: `http://localhost:8080/studio${studios++}` })
    mockHttp = new MockHttp(client)
    mockUserGuides(mockHttp)
})

/** The paths of the files of the skills, as the ids of the guide tools name them. */
const SKILL_FILES = Object.keys(skillFiles)

describe('listGuides', () => {
    it('lists the specifications, the reference guide, the migration notes, oldest first, then the skills', async () => {
        const guides = await listGuides(client)

        expect(guides.slice(-SKILL_FILES.length).map((g) => g.type)).toEqual(SKILL_FILES.map(() => 'skill'))
        expect(guides.slice(0, -SKILL_FILES.length)).toEqual([
            {
                id: GUIDE_IDS.rulesXml,
                type: 'specification',
                title: 'Rules Project Descriptor (rules.xml)',
                path: 'docs/ref/rules.xml.md',
                size: Buffer.byteLength(GUIDE_PAGES['ref/rules.xml.md']),
            },
            {
                id: GUIDE_IDS.basicConcepts,
                type: 'guide',
                title: 'Basic Concepts',
                path: 'docs/reference-guide/01-introduction/03-basic-concepts.md',
                size: Buffer.byteLength(GUIDE_PAGES['reference-guide/01-introduction/03-basic-concepts.md']),
            },
            expect.objectContaining({ id: GUIDE_IDS.smartRules, title: 'Smart Rules Table' }),
            {
                id: GUIDE_IDS.migration64,
                type: 'migration',
                title: 'OpenL Tablets 6.4.0 Migration Notes',
                path: 'docs/migration-notes/6.4.0/migration.md',
                size: Buffer.byteLength(NOTES_64),
            },
            expect.objectContaining({ id: GUIDE_IDS.migration700, size: Buffer.byteLength(NOTES_700) }),
        ])
    })

    it('lists every file of the skills, a skill before its files, titled by its heading, without OpenL Studio', async () => {
        const skills = await listGuides(client, { type: 'skill' })

        expect(mockHttp.history.get).toEqual([])
        expect(skills).toHaveLength(SKILL_FILES.length)
        expect(skills).toContainEqual({
            id: 'skill/planning',
            type: 'skill',
            title: 'OpenL Change Planning',
            path: 'skill://planning/SKILL.md',
            size: Buffer.byteLength(skillFiles['planning/SKILL.md']),
        })
        const ids = skills.map((g) => g.id)
        expect(ids.indexOf('skill/planning')).toBe(ids.indexOf('skill/planning/references/templates.md') - 1)
        expect(skills.find((g) => g.id === 'skill/change-log-and-reapply/assets/openl-change-set.schema.json')?.title)
            .toBe('openl-change-set.schema.json')
    })

    it('finds a skill by a part of its description, whatever its case and line breaks, but not its other files', async () => {
        const found = await listGuides(client, { search: 'Merge Conflicts' })

        expect(found.map((g) => g.id)).toContain('skill/branching')
        expect(found.every((g) => g.type === 'skill' && !g.id.slice('skill/'.length).includes('/'))).toBe(true)
        expect((await listGuides(client, { search: 'conflicts, merging to the base' })).map((g) => g.id))
            .toEqual(['skill/branching'])
    })

    it('reads the table of contents beside the REST API, and only the migration notes it lists', async () => {
        await listGuides(client, { type: 'guide' })
        expect(mockHttp.history.get.map((request) => request.url)).toEqual(['../docs/toc.json'])

        await listGuides(client, { search: '6.4' })
        expect(mockHttp.history.get.map((request) => request.url).slice(1)).toEqual([
            '../docs/toc.json',
            '../docs/migration-notes/6.4.0/migration.md',
        ])
    })

    it('reads the migration notes of a release once, and sizes them from that read afterwards', async () => {
        const listed = await listGuides(client, { type: 'migration' })
        const read = mockHttp.history.get.length

        expect(await listGuides(client, { type: 'migration' })).toEqual(listed)
        expect(await findKnownGuideIds(client, `Read ${GUIDE_IDS.migration65} and ${GUIDE_IDS.migration700}.`))
            .toEqual([GUIDE_IDS.migration700])
        // The table of contents alone, twice: it tells the notes that changed by their size
        expect(mockHttp.history.get.slice(read).map((request) => request.url))
            .toEqual(['../docs/toc.json', '../docs/toc.json'])
    })

    it('sizes the migration notes once for an OpenL Studio, whatever public address a request names', async () => {
        const listed = await listGuides(client, { type: 'migration' })
        const other = new OpenLClient({ baseUrl: client.baseUrl, publicUrl: 'https://studio.example.com/' })
        const otherHttp = new MockHttp(other)
        mockUserGuides(otherHttp)

        expect(await listGuides(other, { type: 'migration' })).toEqual(listed)
        expect(otherHttp.history.get.map((request) => request.url)).toEqual(['../docs/toc.json'])
    })

    it('filters by type and by a case-insensitive search over id and title', async () => {
        expect((await listGuides(client, { type: 'specification' })).map((g) => g.id)).toEqual([GUIDE_IDS.rulesXml])
        expect((await listGuides(client, { search: 'SMART' })).map((g) => g.id)).toEqual([GUIDE_IDS.smartRules])
        expect((await listGuides(client, { search: 'descriptor' })).map((g) => g.id)).toEqual([GUIDE_IDS.rulesXml])
        expect(await listGuides(client, { type: 'specification', search: 'concepts' })).toEqual([])
    })
})

describe('readGuideBodies', () => {
    it('returns the bodies verbatim, links included, and reports unknown ids without throwing', async () => {
        const { found, unknown } = await readGuideBodies(client, [GUIDE_IDS.basicConcepts, 'spec/does-not-exist'])

        expect(found.map((f) => f.entry.id)).toEqual([GUIDE_IDS.basicConcepts])
        expect(found[0].body).toBe(GUIDE_PAGES['reference-guide/01-introduction/03-basic-concepts.md'])
        expect(unknown).toEqual(['spec/does-not-exist'])
    })

    it('returns the Rules Authors part of migration notes, and takes notes without one for unknown', async () => {
        const { found, unknown } = await readGuideBodies(client, [GUIDE_IDS.migration700, GUIDE_IDS.migration65])

        expect(found.map((f) => f.body)).toEqual([NOTES_700])
        expect(unknown).toEqual([GUIDE_IDS.migration65])
    })

    it('returns the files of the skills verbatim without OpenL Studio, which other ids read', async () => {
        const skills = await readGuideBodies(client, ['skill/testing', 'skill/planning/references/templates.md'])

        expect(skills.found.map((f) => f.body)).toEqual([skillFiles['testing/SKILL.md'], skillFiles['planning/references/templates.md']])
        expect(mockHttp.history.get).toEqual([])

        const mixed = await readGuideBodies(client, ['skill/testing', GUIDE_IDS.rulesXml, 'skill/unknown'])
        expect(mixed.found.map((f) => f.entry.id)).toEqual(['skill/testing', GUIDE_IDS.rulesXml])
        expect(mixed.unknown).toEqual(['skill/unknown'])
    })

    it('reports an unknown skill among skills without OpenL Studio, even when it serves no guides', async () => {
        mockHttp.onGet('../docs/toc.json').reply(500)

        expect((await readGuideBodies(client, ['skill/testing', 'skill/unknown'])).unknown).toEqual(['skill/unknown'])
        expect(mockHttp.history.get).toEqual([])
    })

    it('knows the file every relative link of a skill names by the id under the one of the skill', async () => {
        const linked = Object.entries(skillFiles).flatMap(([path, text]) =>
            [...text.matchAll(/\]\((?![a-z]+:|#)([^)#\s]+)/g)].map(([, target]) =>
                `skill/${new URL(target, `file:///${path}`).pathname.slice(1)}`))

        expect(linked).toContain('skill/planning/references/templates.md')
        expect((await readGuideBodies(client, linked)).unknown).toEqual([])
    })

    it('de-duplicates requested ids preserving first occurrence', async () => {
        const { found } = await readGuideBodies(client, [GUIDE_IDS.rulesXml, GUIDE_IDS.basicConcepts, GUIDE_IDS.rulesXml])
        expect(found.map((f) => f.entry.id)).toEqual([GUIDE_IDS.rulesXml, GUIDE_IDS.basicConcepts])
    })
})

describe('rulesAuthorsPart', () => {
    it('takes the section up to the next one of its level, skipping a heading inside code', () => {
        expect(rulesAuthorsPart('Intro\n\n## Rules Authors\n\n```\n## code\n```\n### Sub\n\nText\n\n## Developers\n\nX\n'))
            .toBe('## Rules Authors\n\n```\n## code\n```\n### Sub\n\nText')
    })

    it('takes the last section to the end, whatever the line breaks, and nothing from notes without it', () => {
        expect(rulesAuthorsPart('## Developers\r\n\r\nX\r\n## Rules Authors  \r\n\r\n* Y\r\n'))
            .toBe('## Rules Authors  \n\n* Y')
        expect(rulesAuthorsPart('## Developers\n\n### Rules Authors\n')).toBeUndefined()
    })
})

describe('findKnownGuideIds', () => {
    it('returns the ids referenced in the text, in index order', async () => {
        const text = `Check ${GUIDE_IDS.smartRules} first, then ${GUIDE_IDS.rulesXml}. Ignore spec/unknown-thing.`
        expect(await findKnownGuideIds(client, text)).toEqual([GUIDE_IDS.rulesXml, GUIDE_IDS.smartRules])
    })

    it('returns the skills and their files the text names', async () => {
        const text = 'Follow skill/planning, then skill/planning/references/templates.md; skill/plan is none.'
        expect(await findKnownGuideIds(client, text)).toEqual(['skill/planning', 'skill/planning/references/templates.md'])
    })

    it('takes an id only as a whole, not as the start of a longer one', async () => {
        const text = `Read migration/7.0.0.1, migration/6.4.0-rc and xspec/rules.xml; see ${GUIDE_IDS.basicConcepts}.`
        expect(await findKnownGuideIds(client, text)).toEqual([GUIDE_IDS.basicConcepts])
    })

    it('leaves out the migration notes that ask nothing of Rules Authors, as openl_get_guides refuses them', async () => {
        const text = `Read ${GUIDE_IDS.migration65} and ${GUIDE_IDS.migration700}.`
        expect(await findKnownGuideIds(client, text)).toEqual([GUIDE_IDS.migration700])
    })

    it('leaves out only the migration notes it cannot read, keeping the other references', async () => {
        mockHttp.onGet('../docs/migration-notes/7.0.0/migration.md').reply(500)
        const text = `Check ${GUIDE_IDS.rulesXml} and ${GUIDE_IDS.migration700}, then ${GUIDE_IDS.migration64}.`
        expect(await findKnownGuideIds(client, text)).toEqual([GUIDE_IDS.rulesXml, GUIDE_IDS.migration64])
    })

    it('returns [] instead of failing when OpenL Studio does not serve its guides (enrichment only)', async () => {
        mockHttp.onGet('../docs/toc.json').reply(500)
        expect(await findKnownGuideIds(client, 'mentions spec/rules.xml')).toEqual([])
    })
})
