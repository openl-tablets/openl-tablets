import { beforeEach, describe, expect, it, vi } from 'vitest'
import apiCall from './apiCall'
import { getProjectAcl, removeProjectAcl, searchProjectAclSubjects, setProjectAcl } from './acl'
import { Role } from '../constants'

vi.mock('./apiCall', async importOriginal => ({
    ...await importOriginal<typeof import('./apiCall')>(),
    default: vi.fn(),
    asArray: (value: unknown) => Array.isArray(value) ? value : [],
}))

describe('acl service', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('requests project-scoped ACL subject suggestions', async () => {
        vi.mocked(apiCall).mockResolvedValue(['jane'])

        const result = await searchProjectAclSubjects('abc=', true, ' ja ', 7)

        expect(result).toEqual(['jane'])
        expect(apiCall).toHaveBeenCalledWith(
            '/acls/projects/abc%3D/subjects?principal=true&search=ja&pageSize=7',
            undefined,
            { throwError: true, suppressErrorPages: true }
        )
    })

    it('requests inherited project ACL entries when requested', async () => {
        vi.mocked(apiCall).mockResolvedValue([
            { role: 'VIEWER', sid: { sid: 'jane', principal: true }, source: 'repository' },
        ])

        const result = await getProjectAcl('abc=', { inherited: true })

        expect(result).toEqual([
            { role: 'VIEWER', source: 'repository', sub: { sid: 'jane', principal: true } },
        ])
        expect(apiCall).toHaveBeenCalledWith(
            '/acls/projects/abc%3D?inherited=true',
            undefined,
            { throwError: true, suppressErrorPages: true }
        )
    })

    it('grants and revokes a role, leaving a refusal to the screen that asked', async () => {
        vi.mocked(apiCall).mockResolvedValue(true)

        await setProjectAcl('abc=', 'qa team', Role.VIEWER, false)
        await removeProjectAcl('abc=', 'jane', true)

        expect(apiCall).toHaveBeenCalledWith(
            '/acls/projects/abc%3D?sid=qa%20team&principal=false',
            expect.objectContaining({ method: 'PUT' }),
            { throwError: true, suppressErrorPages: true }
        )
        expect(apiCall).toHaveBeenCalledWith(
            '/acls/projects/abc%3D?sid=jane&principal=true',
            { method: 'DELETE' },
            { throwError: true, suppressErrorPages: true }
        )
    })
})
