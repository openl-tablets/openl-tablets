import { describe, expect, it } from 'vitest'
import {
    countBranches,
    countFacets,
    isFiltered,
    isInDefaultView,
    listingQueryOf,
    listingScope,
    pickedIn,
    refineProjects,
    searchProjects,
    selectProjects,
    sortProjects,
    writePicked,
} from './projectListing'
import { ProjectStatus } from '../../constants/project'
import type { Project } from '../../types/projects'

const project = (over: Partial<Project>): Project => ({
    id: over.id ?? 'p',
    name: over.name ?? 'Project',
    repository: over.repository ?? 'design',
    status: over.status ?? ProjectStatus.Closed,
    ...over,
} as Project)

const alpha = project({ id: 'p1', name: 'Alpha', modifiedBy: 'jane', branch: 'main', branchDefault: true, modifiedAt: '2026-01-02T00:00:00Z', tags: { Domain: 'Policy', LOB: 'Auto' } })
const beta = project({ id: 'p2', name: 'Beta', repository: 'flat', modifiedBy: 'john', branch: 'feature/rates', branchProtected: true, modifiedAt: '2026-03-01T00:00:00Z', status: ProjectStatus.Opened, tags: { Domain: 'Claims' } })
const local = project({ id: 'p3', name: 'Gamma', repository: 'design', status: ProjectStatus.Local })
const removed = project({ id: 'p4', name: 'Delta', status: ProjectStatus.Deleted })
const all = [alpha, beta, local, removed]

const noFilters = { statuses: new Set<string>(), repositories: new Set<string>(), tags: new Set<string>(), branches: new Set<string>() }

describe('searchProjects', () => {
    it('matches the name, the author, the branch and the tags at once, ignoring case', () => {
        expect(searchProjects(all, 'ph').map(p => p.id)).toEqual(['p1'])
        expect(searchProjects(all, 'JOHN').map(p => p.id)).toEqual(['p2'])
        expect(searchProjects(all, 'feature').map(p => p.id)).toEqual(['p2'])
        // A tag matches by its type as well as its value.
        expect(searchProjects(all, 'claims').map(p => p.id)).toEqual(['p2'])
        expect(searchProjects(all, 'domain').map(p => p.id)).toEqual(['p1', 'p2'])
        // One word found in different fields of different projects lists them all — the fields are OR'ed.
        expect(searchProjects(all, 'a').map(p => p.id)).toEqual(['p1', 'p2', 'p3', 'p4'])
        expect(searchProjects(all, '  ').map(p => p.id)).toEqual(['p1', 'p2', 'p3', 'p4'])
        expect(searchProjects(all, 'nowhere')).toEqual([])
    })
})

describe('refineProjects', () => {
    it('leaves a deleted project out until its status is asked for', () => {
        expect(refineProjects(all, noFilters).map(p => p.id)).toEqual(['p1', 'p2', 'p3'])
        expect(refineProjects(all, { ...noFilters, statuses: new Set([ProjectStatus.Deleted]) }).map(p => p.id))
            .toEqual(['p4'])
    })

    it('matches the local facet by status, not by repository', () => {
        expect(refineProjects(all, { ...noFilters, repositories: new Set(['__local__']) }).map(p => p.id))
            .toEqual(['p3'])
        expect(refineProjects(all, { ...noFilters, repositories: new Set(['flat']) }).map(p => p.id))
            .toEqual(['p2'])
        // A local project stays out of the repository it was checked out from, matching how it is counted.
        expect(refineProjects(all, { ...noFilters, repositories: new Set(['design']) }).map(p => p.id))
            .toEqual(['p1'])
    })

    it('reads several values of one tag type as either of them, and different types as all of them', () => {
        expect(refineProjects(all, { ...noFilters, tags: new Set(['Domain:Policy', 'Domain:Claims']) }).map(p => p.id))
            .toEqual(['p1', 'p2'])
        expect(refineProjects(all, { ...noFilters, tags: new Set(['Domain:Policy', 'LOB:Auto']) }).map(p => p.id))
            .toEqual(['p1'])
        expect(refineProjects(all, { ...noFilters, tags: new Set(['Domain:Policy', 'LOB:Home']) })).toEqual([])
    })

    it('keeps only the projects open on the chosen branches, ignoring those without one', () => {
        expect(refineProjects(all, { ...noFilters, branches: new Set(['feature/rates']) }).map(p => p.id))
            .toEqual(['p2'])
        // Several branches read as either of them.
        expect(refineProjects(all, { ...noFilters, branches: new Set(['main', 'feature/rates']) }).map(p => p.id))
            .toEqual(['p1', 'p2'])
    })
})

describe('the default view', () => {
    const branched = { name: 'Design', features: { branches: true, searchable: true, mappedFolders: false } }
    const flat = { name: 'Flat', features: { branches: false, searchable: false, mappedFolders: false } }
    const mainline = project({ id: 'm', branch: 'main', inDefaultBranch: true, repositoryInfo: branched })
    const switched = project({ id: 's', branch: 'feature/rates', inDefaultBranch: true, repositoryInfo: branched })
    const branchOnly = project({ id: 'b', branch: 'feature/rates', repositoryInfo: branched })
    const opened = project({ id: 'o', branch: 'old', status: ProjectStatus.Editing, repositoryInfo: branched })
    const viewed = project({ id: 'v', branch: 'old', status: ProjectStatus.ViewingVersion, repositoryInfo: branched })
    const inFlat = project({ id: 'f', repository: 'flat', repositoryInfo: flat })
    const scope = [mainline, switched, branchOnly, opened, viewed, inFlat, local]

    it('keeps the projects of the default branches, the open ones, and those of repositories without branches', () => {
        expect(scope.filter(isInDefaultView).map(p => p.id)).toEqual(['m', 's', 'o', 'v', 'f', 'p3'])
        expect(listingScope(scope, new Set()).map(p => p.id)).toEqual(['m', 's', 'o', 'v', 'f', 'p3'])
    })

    it('gives way to the branches once one is picked', () => {
        expect(listingScope(scope, new Set(['feature/rates']))).toBe(scope)
        expect(selectProjects(scope, { ...noFilters, branches: new Set(['feature/rates']) }).map(p => p.id))
            .toEqual(['s', 'b'])
        expect(selectProjects(scope, { ...noFilters, repositories: new Set(['design']) }).map(p => p.id))
            .toEqual(['m', 's', 'o', 'v'])
    })
})

describe('listingQueryOf', () => {
    it('reads the picks from the parameters of the list, a branch name with a comma included', () => {
        const query = listingQueryOf(new URLSearchParams('q=rates&status=OPENED,CLOSED&repo=design&tags=LOB:Auto'
            + '&branch=main&branch=release%2C2026&sort=name'))

        expect(query).toEqual({
            statuses: new Set(['OPENED', 'CLOSED']),
            repositories: new Set(['design']),
            tags: new Set(['LOB:Auto']),
            branches: new Set(['main', 'release,2026']),
        })
        expect(isFiltered(query)).toBe(true)
        expect(isFiltered(listingQueryOf(new URLSearchParams('q=rates&sort=name')))).toBe(false)
    })
})

describe('writePicked', () => {
    it('writes the picks the way they are read back, a branch holding a comma included', () => {
        const params = new URLSearchParams('q=rates&tags=LOB:Auto')

        writePicked(params, 'branch', ['main', 'feature/a,b'])
        writePicked(params, 'repo', ['design', 'local'])

        expect(params.getAll('branch')).toEqual(['main', 'feature/a,b'])
        expect(params.get('repo')).toBe('design,local')
        expect(pickedIn(params, 'branch')).toEqual(new Set(['main', 'feature/a,b']))
        expect(pickedIn(params, 'repo')).toEqual(new Set(['design', 'local']))
    })

    it('reads a tag whose value holds a comma back as one tag', () => {
        const params = new URLSearchParams()

        writePicked(params, 'tags', ['Region:North, East', 'LOB:Auto'])

        expect(pickedIn(params, 'tags')).toEqual(new Set(['Region:North, East', 'LOB:Auto']))
    })

    it('drops the parameter once nothing is picked, keeping the others', () => {
        const params = new URLSearchParams('q=rates&branch=main&branch=dev&tags=LOB:Auto')

        writePicked(params, 'branch', [])
        writePicked(params, 'tags', new Set())

        expect(params.toString()).toBe('q=rates')
    })
})

describe('sortProjects', () => {
    it('sorts by name, branch, author or date, in either direction', () => {
        expect(sortProjects([beta, alpha], 'name', 'en').map(p => p.id)).toEqual(['p1', 'p2'])
        expect(sortProjects([beta, alpha], 'name', 'en', 'desc').map(p => p.id)).toEqual(['p2', 'p1'])
        expect(sortProjects([beta, alpha], 'branch', 'en').map(p => p.id)).toEqual(['p2', 'p1'])
        expect(sortProjects([beta, alpha], 'author', 'en').map(p => p.id)).toEqual(['p1', 'p2'])
        expect(sortProjects([alpha, beta], 'author', 'en', 'desc').map(p => p.id)).toEqual(['p2', 'p1'])
        expect(sortProjects([alpha, beta], 'updated', 'en').map(p => p.id)).toEqual(['p1', 'p2'])
        expect(sortProjects([alpha, beta], 'updated', 'en', 'desc').map(p => p.id)).toEqual(['p2', 'p1'])
    })

    it('sorts the same list again, keeping the order it had among the projects a column ranks alike', () => {
        const other = { ...beta, modifiedBy: 'Jane' }
        const list = [alpha, other]

        expect(sortProjects(list, 'updated', 'en', 'desc')).toBe(list)
        expect(sortProjects(list, 'author', 'en').map(p => p.id)).toEqual(['p2', 'p1'])
        expect(sortProjects(list, 'updated', 'en').map(p => p.id)).toEqual(['p1', 'p2'])
        expect(sortProjects(list, 'author', 'en', 'desc').map(p => p.id)).toEqual(['p1', 'p2'])
    })

    it('orders a project without an author as an empty text, first up and last down', () => {
        const nobody: Project = { ...beta, id: 'p4' }
        delete nobody.modifiedBy
        const zoe = { ...alpha, modifiedBy: 'zoe' }

        expect(sortProjects([zoe, nobody], 'author', 'en').map(p => p.id)).toEqual(['p4', 'p1'])
        expect(sortProjects([nobody, zoe], 'author', 'en', 'desc').map(p => p.id)).toEqual(['p1', 'p4'])
    })

    it('keeps a project without a timestamp last in either direction of the date sort', () => {
        expect(sortProjects([local, alpha], 'updated', 'en').map(p => p.id)).toEqual(['p1', 'p3'])
        expect(sortProjects([local, alpha], 'updated', 'en', 'desc').map(p => p.id)).toEqual(['p1', 'p3'])
    })
})

describe('countFacets', () => {
    it('counts the statuses, the repositories and every tag value of the scope', () => {
        const counts = countFacets(all, id => (id === 'design' ? 'Design' : 'Git Flat'), 'en')

        expect(counts.statusCounts).toEqual({ local: 1, opened: 1, editing: 0, viewingVersion: 0, closed: 1, deleted: 1 })
        // A local project is counted under the local facet rather than its repository.
        expect(counts.repositoryCounts).toEqual([
            { id: 'design', name: 'Design', count: 2 },
            { id: 'flat', name: 'Git Flat', count: 1 },
            { id: '__local__', name: 'Local', count: 1 },
        ])
        expect(counts.tagCounts).toEqual([
            { type: 'Domain', values: [
                { id: 'Claims', name: 'Claims', count: 1 },
                { id: 'Policy', name: 'Policy', count: 1 },
            ]},
            { type: 'LOB', values: [{ id: 'Auto', name: 'Auto', count: 1 }] },
        ])
    })

    it('keeps what the projects tell of their repository, which names one the user may not list', () => {
        const granted = { ...alpha, repository: 'shared', repositoryInfo: { name: 'Shared', type: 'repo-git' } }

        const counts = countFacets([granted, beta], id => id, 'en')

        expect(counts.repositoryCounts.find(count => count.id === 'shared')).toEqual({
            id: 'shared',
            name: 'shared',
            count: 1,
            info: { name: 'Shared', type: 'repo-git' },
        })
        expect(counts.repositoryCounts.find(count => count.id === beta.repository)).not.toHaveProperty('info')
    })

    it('lists the tag types in the order of the configured ones, then the others by name', () => {
        const counts = countFacets(all, id => id, 'en', ['lob', 'Region'])

        expect(counts.tagCounts.map(facet => facet.type)).toEqual(['LOB', 'Domain'])
    })

    it('counts each branch and carries its default and protected marks', () => {
        expect(countBranches(all, 'en')).toEqual([
            { id: 'feature/rates', name: 'feature/rates', count: 1, isDefault: false, isProtected: true },
            { id: 'main', name: 'main', count: 1, isDefault: true, isProtected: false },
        ])
    })
})
