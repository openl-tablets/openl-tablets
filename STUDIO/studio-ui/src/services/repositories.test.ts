import { beforeEach, describe, expect, it, vi } from 'vitest'
import apiCall, { ApiHttpError } from './apiCall'
import {
    copyProject,
    createProject,
    createProjectBranch,
    downloadProject,
    getDesignRepositoryBranches,
    getDesignRepositoryConfig,
    getDesignRepositories,
    getProject,
    getProjectBranches,
    getProjectFiles,
    getProjectRevisions,
    getRevisionChanges,
    getProjectTemplates,
    getProjects,
    getRepositoryConfig,
    getTagTypes,
    isProjectModifiedConflict,
    listRepoFolders,
    openProjectRevision,
    saveProject,
    setProjectStatus,
    switchProjectBranch,
    unlockProject,
} from './repositories'
import { ProjectStatus } from '../constants/project'
import { recentBranches } from '../utils/recentChoices'

vi.mock('./apiCall', async importOriginal => ({
    ...await importOriginal<typeof import('./apiCall')>(),
    default: vi.fn(),
}))

vi.mock('./config', () => ({ default: { CONTEXT: '/studio', API_ROOT: '/studio/rest' } }))

vi.mock('../utils/download', () => ({
    triggerDownload: vi.fn(),
}))

import { triggerDownload } from '../utils/download'

describe('listRepoFolders', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('lists the folders of a folder, leaving a failed read to the picker that asked', async () => {
        const folders = [{ name: 'b c', path: 'a/b c', type: 'folder' }]
        vi.mocked(apiCall).mockResolvedValue(folders)

        await expect(listRepoFolders('design 1', '/a/b c/')).resolves.toEqual(folders)

        expect(apiCall).toHaveBeenCalledWith(
            '/repos/design%201/files/a/b%20c/?foldersOnly=true&recursive=false',
            undefined,
            { throwError: true, suppressErrorPages: true }
        )
    })
})

describe('the rules of a repository', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        vi.mocked(apiCall).mockResolvedValue({})
    })

    it('are read for a project or a repository, a failed read left to the form that asked', async () => {
        await getRepositoryConfig('p 1')
        await getDesignRepositoryConfig('design 1')

        expect(vi.mocked(apiCall).mock.calls).toEqual([
            ['/projects/p%201/repository-config', undefined, { throwError: true, suppressErrorPages: true }],
            ['/repos/design%201/config', undefined, { throwError: true, suppressErrorPages: true }],
        ])
    })
})

describe('getProjects', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('requests one server page with repeated facet parameters', async () => {
        vi.mocked(apiCall).mockResolvedValue({
            content: [],
            numberOfElements: 0,
            pageNumber: 2,
            pageSize: 50,
            total: 0,
        })

        await getProjects({
            includes: ['deleted', 'status', 'summary'],
            branch: 'main',
            page: 2,
            repositories: ['design', '__local__'],
            size: 50,
            sort: 'updated',
        })

        const firstCall = vi.mocked(apiCall).mock.calls[0]
        expect(firstCall).toBeDefined()
        const url = firstCall![0]
        const query = new URLSearchParams(url.slice(url.indexOf('?') + 1))

        expect(url.startsWith('/projects?')).toBe(true)
        expect(query.getAll('include')).toEqual(['deleted', 'status', 'summary'])
        expect(query.get('branch')).toBe('main')
        expect(query.get('page')).toBe('2')
        expect(query.get('size')).toBe('50')
        expect(query.get('sort')).toBe('updated')
        expect(query.getAll('repository')).toEqual(['design', '__local__'])
    })

    it('requests one project with optional compilation status', async () => {
        vi.mocked(apiCall).mockResolvedValue({ id: 'abc' })

        await getProject('abc=', { includes: ['status', 'descriptor'] })

        expect(apiCall).toHaveBeenCalledWith('/projects/abc%3D?include=status&include=descriptor', undefined, { throwError: true })
    })

    it('requests only the fields a caller names of one project', async () => {
        vi.mocked(apiCall).mockResolvedValue({ compileStatus: null })

        await getProject('abc', { includes: ['status'], fields: 'compileStatus' })

        expect(apiCall).toHaveBeenCalledWith('/projects/abc?include=status&fields=compileStatus', undefined, { throwError: true })
    })

    it('reads the files a revision changed, leaving a failure to the list that shows them', async () => {
        const base = { revisionNo: 'b1', fullComment: 'Before' }
        const revision = { revisionNo: 'a1', fullComment: 'After' }
        const common = { revisionNo: 'c1', fullComment: 'Parted' }
        vi.mocked(apiCall).mockResolvedValueOnce({
            base,
            revision,
            common,
            files: [{ path: 'rules.xml', type: 'modified' }],
            conflicts: ['rules.xml'],
        })
            .mockResolvedValueOnce({ revision })

        await expect(getRevisionChanges('a+b', 'a1', 'b1')).resolves.toEqual({
            base,
            revision,
            common,
            files: [{ path: 'rules.xml', type: 'modified' }],
            conflicts: ['rules.xml'],
        })
        expect(apiCall).toHaveBeenCalledWith('/projects/a%2Bb/history/changes?revision=a1&base=b1', undefined,
            { throwError: true, suppressErrorPages: true })

        // The first revision of a project has nothing before it, and an answer that lists no file changed none. A
        // revision of the same history has no revision to part at, and so no conflict.
        await expect(getRevisionChanges('p', 'a1'))
            .resolves.toEqual({ base: null, revision, common: null, files: [], conflicts: [] })
    })

    it('passes local error-page handling options to project list and detail calls', async () => {
        const apiOptions = { throwError: true, suppressErrorPages: true }
        vi.mocked(apiCall).mockResolvedValue({ content: [] })

        await getDesignRepositories(apiOptions)
        expect(apiCall).toHaveBeenLastCalledWith('/repos', undefined, apiOptions)

        await getProjects({}, apiOptions)
        expect(apiCall).toHaveBeenLastCalledWith('/projects', undefined, apiOptions)

        await getProject('abc', {}, apiOptions)
        expect(apiCall).toHaveBeenLastCalledWith('/projects/abc', undefined, apiOptions)
    })

    it('requests the files of every folder of a project', async () => {
        vi.mocked(apiCall).mockResolvedValue([])

        await getProjectFiles('abc=')

        expect(apiCall).toHaveBeenCalledWith(
            '/projects/abc%3D/files/?viewMode=FLAT&recursive=true',
            undefined,
            { throwError: true, suppressErrorPages: true }
        )
    })

    it('saves a project without generating a commit comment', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await saveProject('abc')

        expect(apiCall).toHaveBeenCalledWith('/projects/abc', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ save: true }),
        }, { throwError: true })
    })

    it('sends only manually entered save comments', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await saveProject('abc', '  manual message  ')

        expect(apiCall).toHaveBeenCalledWith('/projects/abc', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ save: true, comment: 'manual message' }),
        }, { throwError: true })
    })

    it('can discard changes while closing a project', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await setProjectStatus('abc', ProjectStatus.Closed, { discardChanges: true })

        expect(apiCall).toHaveBeenCalledWith('/projects/abc', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ status: ProjectStatus.Closed, discardChanges: true }),
        }, { throwError: true })
    })

    it('opens a revision with a viewing transition because the backend requires it', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await openProjectRevision('abc', 'rev-1')

        expect(apiCall).toHaveBeenCalledWith('/projects/abc', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ revision: 'rev-1', status: ProjectStatus.Opened }),
        }, { throwError: true })
    })

    it('can discard changes while opening a revision', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await openProjectRevision('abc', 'rev-1', { discardChanges: true })

        expect(apiCall).toHaveBeenCalledWith('/projects/abc', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ revision: 'rev-1', status: ProjectStatus.Opened, discardChanges: true }),
        }, { throwError: true })
    })

    it('can discard changes while switching a branch, moving the dependencies along', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await switchProjectBranch('abc', 'feature', { discardChanges: true })

        expect(apiCall).toHaveBeenCalledWith('/projects/abc', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ branch: 'feature', switchDependencies: true, discardChanges: true }),
        }, { throwError: true })
    })

    it('opens a project with its dependencies moved onto its branch', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await setProjectStatus('abc', ProjectStatus.Opened, { openDependencies: true, switchDependencies: true })

        expect(apiCall).toHaveBeenCalledWith('/projects/abc', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ status: ProjectStatus.Opened, openDependencies: true, switchDependencies: true }),
        }, { throwError: true })
    })

    it('normalizes array responses from getProjects', async () => {
        vi.mocked(apiCall).mockResolvedValue([{ id: 'p1' }])

        await expect(getProjects({ page: 3 })).resolves.toEqual({
            content: [{ id: 'p1' }],
            pageNumber: 3,
            pageSize: 1,
            numberOfElements: 1,
            total: 1,
        })
    })

    it('detects project modified conflicts from API errors', () => {
        expect(isProjectModifiedConflict(new ApiHttpError(409, 'conflict', {
            code: 'openl.error.409.project.close.modified.message',
        }))).toBe(true)
        expect(isProjectModifiedConflict(new ApiHttpError(409, 'conflict', { code: 'other' }))).toBe(false)
        expect(isProjectModifiedConflict(new Error('plain'))).toBe(false)
    })

    it('unlocks projects through a dedicated endpoint', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await unlockProject('abc')
        expect(apiCall).toHaveBeenCalledWith('/projects/abc/lock', { method: 'DELETE' }, { throwError: true })
    })

    it('copies projects into another repository', async () => {
        vi.mocked(apiCall).mockResolvedValue({ id: 'sZIiCSgPtIfe', revision: 'r1' })

        // The source is named by its id alone, which names its repository too.
        await expect(copyProject('2QK5V769WQEQ8', 'target', 'Beta', {
            comment: '  copied  ',
            path: ' folder ',
            branch: 'feature/rates',
        })).resolves.toBe('sZIiCSgPtIfe')

        expect(apiCall).toHaveBeenCalledWith(
            '/repos/target/projects/Beta/from-project',
            {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    sourceProject: '2QK5V769WQEQ8',
                    comment: 'copied',
                    path: 'folder',
                    branch: 'feature/rates',
                }),
            },
            { throwError: true, suppressErrorPages: true }
        )
    })

    it('creates projects from uploads and templates', async () => {
        vi.mocked(apiCall).mockResolvedValue({ id: 'sZIiCSgPtIfe', revision: 'r1' })
        const file = new File(['zip'], 'Project.zip', { type: 'application/zip' })

        // The create answers the id of the new project, which the dialog opens.
        await expect(createProject('design', 'Rules', {
            files: [file],
            comment: 'Create Rules',
            path: 'folder',
            branch: 'feature/rates',
            openApi: { modelsPath: 'rules/Models.xlsx' },
        })).resolves.toBe('sZIiCSgPtIfe')

        const [url, request] = vi.mocked(apiCall).mock.calls[0]!
        expect(url).toContain('/repos/design/projects/Rules?')
        expect(url).toContain('comment=Create+Rules')
        expect(url).toContain('path=folder')
        expect(url).toContain('branch=feature%2Frates')
        expect(request?.method).toBe('PUT')
        expect(request?.body).toBeInstanceOf(FormData)
        // The dialog shows a refusal, such as a protected branch, in place of the full-page error.
        expect(vi.mocked(apiCall).mock.calls[0]![2]).toEqual({ throwError: true, suppressErrorPages: true })
    })

    it('loads templates', async () => {
        vi.mocked(apiCall).mockResolvedValue([])

        await getProjectTemplates()
        expect(apiCall).toHaveBeenCalledWith('/repos/project-templates', undefined,
            { throwError: true, suppressErrorPages: true })
    })

    it('downloads project archives', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        // The browser's zone travels with the request: the archive is named after the revision it holds,
        // and the moment in that name is written where the reader reads it.
        const zone = Intl.DateTimeFormat().resolvedOptions().timeZone

        downloadProject('abc')
        expect(triggerDownload).toHaveBeenCalledWith(
            `/studio/rest/projects/abc/files/?download=true&zone=${encodeURIComponent(zone)}`)

        downloadProject('abc', 'rev-1')
        expect(triggerDownload).toHaveBeenCalledWith(
            `/studio/rest/projects/abc/files/?download=true&version=rev-1&zone=${encodeURIComponent(zone)}`)
    })

    it('loads branches, revisions and tags', async () => {
        vi.mocked(apiCall)
            .mockResolvedValueOnce([{ name: 'main', base: true }])
            .mockResolvedValueOnce({
                content: [{ revisionNo: '1' }],
                pageNumber: 0,
                pageSize: 20,
                numberOfElements: 1,
                total: 1,
            })
            .mockResolvedValue(undefined)

        await expect(getProjectBranches('abc')).resolves.toEqual([{ name: 'main', base: true }])

        // EPBDS-16432: the history is asked for by project id, which survives an unsaved rename.
        await expect(getProjectRevisions('a+b/c', {
            search: ' fix ',
            techRevs: true,
            page: 1,
            size: 10,
        })).resolves.toEqual({
            content: [{ revisionNo: '1' }],
            pageNumber: 0,
            pageSize: 20,
            numberOfElements: 1,
            total: 1,
        })
        expect(apiCall).toHaveBeenCalledWith(
            '/projects/a%2Bb%2Fc/history?search=fix&techRevs=true&page=1&size=10',
            undefined,
            { throwError: true, suppressErrorPages: true }
        )

        vi.mocked(apiCall).mockResolvedValue([{ name: 'Team', extensible: true, nullable: false, values: [] }])
        await expect(getTagTypes()).resolves.toEqual([{ name: 'Team', extensible: true, nullable: false, values: [] }])
    })

    it('lists actual design-repository branches, forgetting the recent ones the repository no longer holds', async () => {
        localStorage.clear()
        recentBranches.remember('removed', 'design repo')
        recentBranches.remember('main', 'design repo')
        recentBranches.remember('removed', 'other repo')
        vi.mocked(apiCall).mockResolvedValue(['main', 'feature/rates'])

        await expect(getDesignRepositoryBranches('design repo')).resolves.toEqual(['main', 'feature/rates'])

        expect(recentBranches.read('design repo')).toEqual(['main'])
        expect(recentBranches.read('other repo')).toEqual(['removed'])

        expect(apiCall).toHaveBeenCalledWith(
            '/repos/design%20repo/branches',
            undefined,
            { throwError: true }
        )
    })

    it('creates a branch of a project', async () => {
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await createProjectBranch('abc', 'feature')

        expect(apiCall).toHaveBeenCalledWith('/projects/abc/branches', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ branch: 'feature' }),
        }, { throwError: true })
    })

})
