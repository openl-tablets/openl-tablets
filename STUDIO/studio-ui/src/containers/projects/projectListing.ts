import { ProjectStatus } from '../../constants/project'
import type { FacetCount, Project, ProjectStatusSummary, TagFacetSummary } from '../../types/projects'
import type { RepositoryInfo } from '../../types/repositories'
import { cached } from '../../utils/cached'
import { inTagTypeThenNameOrder } from '../tags/tagOrder'

/** The synthetic repository key a local-only project is filtered and counted under. */
export const LOCAL_REPO_KEY = '__local__'

/** The columns the list sorts by — exactly the columns the table shows. */
export const PROJECT_SORTS = ['name', 'branch', 'author', 'updated'] as const

export type ProjectSort = (typeof PROJECT_SORTS)[number]

export type SortDirection = 'asc' | 'desc'

/** The values picked in the Filters view of the rail — what the list and the tree beside it are filtered by. */
export interface ListingQuery {
    statuses: Set<string>
    repositories: Set<string>
    /** Tag filters written as `Type:Value`. */
    tags: Set<string>
    /** Current-branch filters — the branch each project is open on. */
    branches: Set<string>
}

/** The parameters of the list's URL that carry the picks of the Filters view, and nothing else. */
export const FILTER_PARAMS = ['status', 'repo', 'tags', 'branch'] as const

/** One of the parameters that carry the picks of the Filters view: the group of values it picks from. */
export type FilterParam = (typeof FILTER_PARAMS)[number]

/**
 * The tags a comma-joined value picks. A tag value may hold a comma, but neither a tag type nor a tag value may hold
 * a colon, so a part without one continues the tag before it.
 */
const tagsIn = (value: string): string[] => value.split(',').reduce<string[]>((tags, part) => {
    if (tags.length > 0 && !part.includes(':')) {
        tags[tags.length - 1] += ',' + part
    } else {
        tags.push(part)
    }
    return tags
}, [])

/**
 * The values one parameter of the list's URL picks.
 *
 * Branch names may legally contain a comma, so branch filters ride as repeated params (branch=a&branch=b)
 * rather than one comma-joined value like the other facets. A tag value may hold a comma too: its tag is told apart
 * by the colon each one has.
 */
export const pickedIn = (params: URLSearchParams, param: FilterParam): Set<string> => {
    if (param === 'branch') {
        return new Set(params.getAll(param).filter(Boolean))
    }
    const value = params.get(param) ?? ''
    return new Set((param === 'tags' ? tagsIn(value) : value.split(',')).filter(Boolean))
}

/** Writes the values one parameter of the list's URL picks, the way {@link pickedIn} reads them; none drop it. */
export const writePicked = (params: URLSearchParams, param: FilterParam, values: Iterable<string>): void => {
    const list = [...values]
    params.delete(param)
    if (param === 'branch') {
        list.forEach(value => params.append(param, value))
    } else if (list.length > 0) {
        params.set(param, list.join(','))
    }
}

/** The picks a URL of the list carries — or the stored state of the list, which has the same shape. */
export const listingQueryOf = (params: URLSearchParams): ListingQuery => ({
    statuses: pickedIn(params, 'status'),
    repositories: pickedIn(params, 'repo'),
    tags: pickedIn(params, 'tags'),
    branches: pickedIn(params, 'branch'),
})

/** Whether any value is picked in the Filters view. */
export const isFiltered = (query: ListingQuery): boolean =>
    query.statuses.size > 0 || query.repositories.size > 0 || query.tags.size > 0 || query.branches.size > 0

/** The workspace states of a project the user has open, whatever branch they took it from. */
const OPEN_STATES: ReadonlySet<string> = new Set([
    ProjectStatus.Opened,
    ProjectStatus.Editing,
    ProjectStatus.ViewingVersion,
])

/**
 * Whether the project is listed while no branch is picked. The list then keeps to the main line of each
 * repository: the projects its default branch holds, on whatever branch the user switched them to, and every
 * project of a repository without branches, a local one included.
 *
 * A project the user has open stays listed too, even when it lives only outside the default branch. Any other
 * project of another branch shows once its branch is picked.
 */
export const isInDefaultView = (project: Project): boolean =>
    project.inDefaultBranch === true
    || OPEN_STATES.has(project.status)
    || project.repositoryInfo?.features?.branches !== true

/**
 * The projects the picked facets are applied to: those of the default view while no branch is picked (see
 * {@link isInDefaultView}), and every project once one is — a picked branch replaces the rule.
 */
export const listingScope = (projects: Project[], branches: Set<string>): Project[] =>
    branches.size > 0 ? projects : projects.filter(isInDefaultView)

const contains = (value: string | undefined, needle: string): boolean =>
    (value ?? '').toLowerCase().includes(needle)

/**
 * The projects matching the search, which the facet counts are scoped to as well. One box searches
 * everything at once: a project matches when the text is found in its name, its author, its current branch, or
 * any of its tags — whichever of them the user happened to remember.
 */
export const searchProjects = (projects: Project[], query: string): Project[] => {
    const needle = query.trim().toLowerCase()
    if (!needle) {
        return projects
    }
    return projects.filter(project => projectMatches(project, needle))
}

/**
 * Whether the search finds the project: the text, in lower case, is in its name, its author, its current branch
 * or any of its tags. The list and the tree of the projects find a project by the same text.
 */
export const projectMatches = (project: Project, needle: string): boolean =>
    contains(project.name, needle)
    || contains(project.modifiedBy, needle)
    || contains(project.branch, needle)
    || Object.entries(project.tags ?? {}).some(([type, value]) => contains(type, needle) || contains(value, needle))

/** The selected tag values grouped by type — the "wanted" set the filter matches every project against. */
const wantedTags = (tags: Set<string>): Map<string, Set<string>> => {
    const wanted = new Map<string, Set<string>>()
    for (const tag of tags) {
        const separator = tag.indexOf(':')
        if (separator < 1) {
            continue
        }
        const type = tag.slice(0, separator).toLowerCase()
        const value = tag.slice(separator + 1).toLowerCase()
        const values = wanted.get(type)
        if (values) {
            values.add(value)
        } else {
            wanted.set(type, new Set([value]))
        }
    }
    return wanted
}

/** Whether the project carries one of the wanted values for every tag type that has a selection. */
const matchesTags = (project: Project, wanted: Map<string, Set<string>>): boolean => {
    if (wanted.size === 0) {
        return true
    }
    const carried = new Map(Object.entries(project.tags ?? {}).map(([type, value]) => [type.toLowerCase(), value.toLowerCase()]))
    // Several values of one type read as "either of them", different types as "all of them".
    return [...wanted.entries()].every(([type, values]) => {
        const value = carried.get(type)
        return value !== undefined && values.has(value)
    })
}

/**
 * The repository facet a project is filtered and counted under. A local project belongs to the Local facet, not to
 * the repository it was checked out from, so the count of a facet and the rows it lists always agree.
 */
export const repositoryFacetOf = (project: Project): string =>
    project.status === ProjectStatus.Local ? LOCAL_REPO_KEY : project.repository

const matchesRepositories = (project: Project, repositories: Set<string>): boolean =>
    repositories.size === 0 || repositories.has(repositoryFacetOf(project))

const matchesBranches = (project: Project, branches: Set<string>): boolean =>
    branches.size === 0 || (project.branch != null && branches.has(project.branch))

/**
 * The projects of a scope the list keeps for the facet part of the query — repositories, branches, tags, and
 * statuses. Kept apart from {@link searchProjects} and {@link listingScope}, so a caller that also counts facets
 * searches and scopes only once.
 */
export const refineProjects = (scope: Project[], query: ListingQuery): Project[] => {
    const wanted = wantedTags(query.tags)
    return scope.filter(project =>
        matchesRepositories(project, query.repositories)
        && matchesBranches(project, query.branches)
        && matchesTags(project, wanted)
        // Without a status filter a deleted project stays out of the list, as the API leaves it out.
        && (query.statuses.size === 0
            ? project.status !== ProjectStatus.Deleted
            : query.statuses.has(project.status)))
}

/** The projects the picks of the Filters view select — what the list shows before its search and paging. */
export const selectProjects = (projects: Project[], query: ListingQuery): Project[] =>
    refineProjects(listingScope(projects, query.branches), query)

/** The comparisons of texts the list orders by, one for each language. */
const textOrders = new Map<string, (left: string, right: string) => number>()

/** Compares texts the way the list orders them in a language: by letter, whatever the case or the accents. */
const textOrder = (locale: string) =>
    cached(textOrders, locale, () => new Intl.Collator(locale, { sensitivity: 'base' }).compare)

/** Orders anything named — a project, a repository, a tag value or a branch — by its name, in a language. */
const nameOrder = (locale: string) => {
    const byText = textOrder(locale)
    return (left: { name: string }, right: { name: string }): number => byText(left.name, right.name)
}

/** The text of a project each text column sorts by. */
const SORTED_TEXT: Record<Exclude<ProjectSort, 'updated'>, (project: Project) => string> = {
    name: project => project.name,
    branch: project => project.branch ?? '',
    author: project => project.modifiedBy ?? '',
}

/**
 * Sorts the projects by a column in its direction, in place, and returns them.
 *
 * The sort is stable: the projects the column ranks alike keep the order they had, so a list sorted by the time of
 * change and then by the author keeps the projects of each author in the order of their changes.
 *
 * A text is ordered by the alphabet of the language of the screen. A project with no branch or no author is ordered as
 * an empty text, so it comes first in ascending order and last in descending. A project with no time of change goes
 * last in either direction of the date.
 */
export const sortProjects = (
    projects: Project[],
    sort: ProjectSort,
    locale: string,
    direction: SortDirection = 'asc'
): Project[] => {
    const sign = direction === 'desc' ? -1 : 1
    if (sort !== 'updated') {
        const byText = textOrder(locale)
        const textOf = SORTED_TEXT[sort]
        return projects.sort((left, right) => sign * byText(textOf(left), textOf(right)))
    }
    // Each time is read once; it is not a number for a project without one, which then goes last.
    const changedAt = new Map(projects.map(project => [project, Date.parse(project.modifiedAt)]))
    return projects.sort((left, right) => {
        const leftAt = changedAt.get(left) ?? Number.NaN
        const rightAt = changedAt.get(right) ?? Number.NaN
        return Number(Number.isNaN(leftAt)) - Number(Number.isNaN(rightAt)) || sign * (leftAt - rightAt) || 0
    })
}

/** The summary field each project status is counted in. */
const STATUS_FIELD: Record<ProjectStatus, keyof ProjectStatusSummary> = {
    [ProjectStatus.Local]: 'local',
    [ProjectStatus.Opened]: 'opened',
    [ProjectStatus.Editing]: 'editing',
    [ProjectStatus.ViewingVersion]: 'viewingVersion',
    [ProjectStatus.Closed]: 'closed',
    [ProjectStatus.Deleted]: 'deleted',
}

/** The count a status summary holds for a project status, or 0 when there is no summary. */
export const statusCount = (counts: ProjectStatusSummary | undefined, status: ProjectStatus): number =>
    counts ? counts[STATUS_FIELD[status]] : 0

/** A branch facet value with the marks it carries — the default badge and the protected shield. */
export interface BranchFacetCount extends FacetCount {
    isDefault: boolean
    isProtected: boolean
}

/** A repository facet value with what its projects tell of the repository, which names one the user may not list. */
export interface RepositoryFacetCount extends FacetCount {
    info?: RepositoryInfo
}

/**
 * The status, repository and tag counts of the rail, counted over the scope and ignoring the picked facets — the
 * same way the API counts, so a multi-select rail does not collapse as values are ticked.
 *
 * The tag types follow the order of the configured ones, given by name; the types not configured come after
 * them in alphabetical order.
 */
export const countFacets = (
    scope: Project[],
    repositoryName: (id: string) => string,
    locale: string,
    tagTypes: readonly string[] = []
): {
    statusCounts: ProjectStatusSummary
    repositoryCounts: RepositoryFacetCount[]
    tagCounts: TagFacetSummary[]
} => {
    const statusCounts: ProjectStatusSummary = {
        local: 0,
        opened: 0,
        editing: 0,
        viewingVersion: 0,
        closed: 0,
        deleted: 0,
    }
    const repositories = new Map<string, number>()
    const repositoryInfos = new Map<string, RepositoryInfo>()
    const tags = new Map<string, Map<string, number>>()
    for (const project of scope) {
        const field = STATUS_FIELD[project.status]
        if (field) {
            statusCounts[field]++
        }
        const repositoryId = repositoryFacetOf(project)
        repositories.set(repositoryId, (repositories.get(repositoryId) ?? 0) + 1)
        if (project.repositoryInfo && repositoryId !== LOCAL_REPO_KEY) {
            repositoryInfos.set(repositoryId, project.repositoryInfo)
        }
        for (const [type, value] of Object.entries(project.tags ?? {})) {
            if (!type || !value) {
                continue
            }
            const values = tags.get(type) ?? new Map<string, number>()
            values.set(value, (values.get(value) ?? 0) + 1)
            tags.set(type, values)
        }
    }
    const byName = nameOrder(locale)
    const repositoryCounts = [...repositories.entries()]
        .map(([id, count]): RepositoryFacetCount => {
            const info = repositoryInfos.get(id)
            return { id, name: id === LOCAL_REPO_KEY ? 'Local' : repositoryName(id), count, ...(info && { info }) }
        })
        .sort(byName)
    const tagCounts = inTagTypeThenNameOrder(tagTypes, [...tags.entries()], ([type]) => type)
        .map(([type, values]) => ({
            type,
            values: [...values.entries()]
                .map(([value, count]) => ({ id: value, name: value, count }))
                .sort(byName),
        }))
    return { statusCounts, repositoryCounts, tagCounts }
}

/**
 * The branch counts of the rail: the branch each project is on. Counted apart from {@link countFacets}, because
 * the rail offers every branch — a branch whose projects the default view leaves out has to stay pickable.
 */
export const countBranches = (projects: Project[], locale: string): BranchFacetCount[] => {
    const branches = new Map<string, { count: number, isDefault: boolean, isProtected: boolean }>()
    for (const project of projects) {
        if (project.branch) {
            const branch = branches.get(project.branch)
            branches.set(project.branch, {
                count: (branch?.count ?? 0) + 1,
                isDefault: (branch?.isDefault ?? false) || (project.branchDefault ?? false),
                isProtected: (branch?.isProtected ?? false) || (project.branchProtected ?? false),
            })
        }
    }
    return [...branches.entries()]
        .map(([name, info]) => ({ id: name, name, count: info.count, isDefault: info.isDefault, isProtected: info.isProtected }))
        .sort(nameOrder(locale))
}
