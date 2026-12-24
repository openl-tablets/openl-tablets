import { useCallback, useEffect, useMemo, useState } from 'react'
import { type NavigateOptions, NavigationType, useNavigate, useNavigationType, useSearchParams } from 'react-router'
import type { Project, ProjectStatusSummary, TagFacetSummary } from '../../types/projects'
import {
    type BranchFacetCount,
    countBranches,
    countFacets,
    FILTER_PARAMS,
    type FilterParam,
    type ListingQuery,
    type RepositoryFacetCount,
    listingScope,
    pickedIn,
    type ProjectSort,
    refineProjects,
    searchProjects,
    type SortDirection,
    sortProjects,
    writePicked,
} from './projectListing'
import { loadProjectFilters, saveProjectFilters } from './filterStorage'

/** The facet counts of the rail, counted in the browser from the projects it already holds. */
interface ProjectFacets {
    statusCounts: ProjectStatusSummary
    repositoryCounts: RepositoryFacetCount[]
    tagCounts: TagFacetSummary[]
    branchCounts: BranchFacetCount[]
}

type SetParams = (
    update: URLSearchParams | ((previous: URLSearchParams) => URLSearchParams),
    options?: NavigateOptions
) => void

/** How long the search waits for the typing to settle before it is applied and kept. */
export const SEARCH_DEBOUNCE_MS = 300

/**
 * The parameters the list of projects is read by, and the way to change them.
 *
 * <p>They are the address's own on the list, and the ones the list was left with while a project is shown in its
 * place. {@code restoring} is true until the first visit has settled which of them apply.
 */
export const useListingAddress = (projectShown: boolean) => {
    const navigate = useNavigate()
    const [urlParams, setUrlParams] = useSearchParams()
    // A plain visit to the list restores the filters of the last one: the first visit to the screen, and every way back
    // from a project by a link that names no parameters, as the crumb of a project and the tab of the header do. A
    // link with its own parameters describes what its sender wanted to show, and the list the reader emptied stays
    // empty, so both are left alone. Nothing is fetched until the first visit is settled.
    const [restoring, setRestoring] = useState(true)
    const navigationType = useNavigationType()
    const plainVisit = !projectShown && urlParams.size === 0
        && (restoring || navigationType !== NavigationType.Replace)
    // While a project is shown the address is the project's own: the list goes on with the parameters it was left
    // with, and changing them leads back to the list. A plain visit shows them at once, while the address takes them.
    const heldParams = useMemo(
        () => (projectShown || plainVisit ? loadProjectFilters() : null),
        [plainVisit, projectShown]
    )
    const params = heldParams ?? urlParams
    const setParams = useCallback<SetParams>((update, options) => {
        if (heldParams === null) {
            setUrlParams(update, options)
            return
        }
        const next = typeof update === 'function' ? update(new URLSearchParams(heldParams)) : update
        if (!projectShown) {
            setUrlParams(next, options)
            return
        }
        saveProjectFilters(next)
        void navigate(next.size > 0 ? `/projects?${next.toString()}` : '/projects')
    }, [heldParams, navigate, projectShown, setUrlParams])
    useEffect(() => {
        if (!projectShown && heldParams !== null && heldParams.size > 0) {
            setUrlParams(heldParams, { replace: true })
        } else {
            setRestoring(false)
        }
    }, [heldParams, projectShown, setUrlParams])

    // Persisted after the typing settles: the search box writes to the URL on every keystroke.
    useEffect(() => {
        const timeout = window.setTimeout(() => saveProjectFilters(params), SEARCH_DEBOUNCE_MS)
        return () => window.clearTimeout(timeout)
    }, [params])

    return { params, setParams, restoring }
}

/**
 * The changes the list of projects makes to the address it is read from: its search, sort, page and picked filters.
 *
 * <p>A change of the picks forgets the picks a group of the tree was opened with.
 */
export const useListingParams = (setParams: SetParams, setGroupPicks: (picks: Record<string, ListingQuery>) => void) => {
    const setParam = useCallback((key: string, value: string | null, resetPage = false) => {
        setParams(prev => {
            const next = new URLSearchParams(prev)
            if (value === null || value === '') {
                next.delete(key)
            } else {
                next.set(key, value)
            }
            if (resetPage) {
                next.delete('page')
            }
            return next
        }, { replace: true })
    }, [setParams])

    // A text column starts ascending and the date column newest-first; picking the same column again
    // flips it. The sort only enters the URL on a click, so no arrow shows before one.
    const sortBy = useCallback((column: ProjectSort) => {
        setParams(prev => {
            const next = new URLSearchParams(prev)
            const active = prev.get('sort') === column
            const descending = active ? prev.get('dir') !== 'desc' : column === 'updated'
            if (descending) {
                next.set('dir', 'desc')
            } else {
                next.delete('dir')
            }
            next.set('sort', column)
            next.delete('page')
            return next
        }, { replace: true })
    }, [setParams])

    // A pick of the Filters view narrows the tree again.
    const pickFilters = useCallback((param: FilterParam, values: string[], picked: boolean) => {
        setGroupPicks({})
        setParams(prev => {
            const next = new URLSearchParams(prev)
            const chosen = pickedIn(prev, param)
            values.forEach(value => (picked ? chosen.add(value) : chosen.delete(value)))
            writePicked(next, param, chosen)
            next.delete('page')
            return next
        }, { replace: true })
    }, [setGroupPicks, setParams])

    const deleteParams = useCallback((...keys: string[]) => {
        setParams(prev => {
            const next = new URLSearchParams(prev)
            keys.forEach(key => next.delete(key))
            return next
        }, { replace: true })
    }, [setParams])

    // Clearing the picks brings both views of the rail back to the default view; the search keeps its text.
    const resetFilters = useCallback(() => {
        setGroupPicks({})
        deleteParams(...FILTER_PARAMS, 'page')
    }, [deleteParams, setGroupPicks])

    // The no-match state clears the search too, not just the facets.
    const clearAll = useCallback(() => {
        setGroupPicks({})
        deleteParams('q', ...FILTER_PARAMS, 'page')
    }, [deleteParams, setGroupPicks])

    return { setParam, sortBy, pickFilters, resetFilters, clearAll }
}

interface Listing {
    allProjects: Project[]
    search: string
    query: ListingQuery
    sort: ProjectSort | null
    direction: SortDirection
    pageSize: number
    requestedPage: number
    locale: string
    repositoryName: (repository: string) => string
    configuredTagTypes: string[]
}

/** The projects the list shows for its search, picks, sort and page, with the counts its rail offers the picks by. */
export const useListedProjects = ({
    allProjects,
    search,
    query,
    sort,
    direction,
    pageSize,
    requestedPage,
    locale,
    repositoryName,
    configuredTagTypes,
}: Listing) => {
    const { branches } = query
    // The search scope, shared by the facet counts and the list so the text search runs only once.
    const searched = useMemo(() => searchProjects(allProjects, search), [allProjects, search])
    // Without a picked branch the list keeps to the default view, and so do the counts of the rail. The branch
    // counts cover every searched project instead, so a branch whose projects the default view leaves out can
    // still be picked.
    const scope = useMemo(() => listingScope(searched, branches), [branches, searched])
    // What the rail counts: the scope, with the picked facets ignored — the way the API counted it.
    const facets = useMemo<ProjectFacets>(
        () => ({
            ...countFacets(scope, repositoryName, locale, configuredTagTypes),
            branchCounts: countBranches(searched, locale),
        }),
        [configuredTagTypes, locale, repositoryName, scope, searched]
    )
    // Each sort sorts the same filtered list again, in place. The sort is stable, so the projects a column ranks alike
    // keep the order the sort before it gave them. The list is filtered anew, in the order of the names, only when the
    // data or the filters change.
    const refined = useMemo(() => sortProjects(refineProjects(scope, query), 'name', locale), [locale, query, scope])
    const matched = useMemo(
        () => [...sortProjects(refined, sort ?? 'name', locale, direction)],
        [direction, locale, refined, sort]
    )

    const totalProjects = matched.length
    const totalPages = Math.max(1, Math.ceil(totalProjects / pageSize))
    const currentPage = Math.min(requestedPage, totalPages)
    const projects = useMemo(
        () => matched.slice((currentPage - 1) * pageSize, currentPage * pageSize),
        [currentPage, matched, pageSize]
    )

    return { facets, totalProjects, totalPages, currentPage, projects }
}
