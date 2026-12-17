import { useCallback, useEffect, useRef, useState } from 'react'
import { errorMessage } from '../../utils/errorMessage'
import { getProjectRevisions, REVISIONS_PAGE_SIZE, type ProjectRevision, type RevisionPage } from '../../services/repositories'
import { getFileRevisions } from '../../services/files'
import type { Project } from '../../types/projects'
import { formatDateTime, useDateFormats } from '../../utils/dateFormat'

/** How many characters of a revision hash identify it on screen. */
const SHORT_REVISION_LENGTH = 6

/** A revision a repository counts rather than hashes, such as the row id a database repository assigns. */
const NUMBERED_REVISION = /^-?\d+$/

/** A revision a repository hashes, such as a Git commit: hexadecimal digits only. */
const HASHED_REVISION = /^[0-9a-f]+$/i

/**
 * The technical revision as it is shown: a hash cut to its leading characters, any other revision whole.
 *
 * Only a hash is shortened. Any other revision is a name its leading characters do not stand for: the number a
 * database repository counts (1000123 cut to 100012 would name a different revision and the same one as its nine
 * neighbours), or the tag a save is named by when the repository has a tag prefix (Rules_12 cut to Rules_ would name
 * every revision alike).
 *
 * The full value stays in the model — it is what the server is asked about and what a user copies.
 */
export const shortRevision = (revision: string): string =>
    HASHED_REVISION.test(revision) && !NUMBERED_REVISION.test(revision)
        ? revision.slice(0, SHORT_REVISION_LENGTH)
        : revision

/**
 * The revisions of a page read next, after those already listed.
 *
 * Pages are read by their number, so a revision committed between two reads brings the last revision of a page
 * back at the head of the next one. A revision already listed is left out rather than listed twice.
 */
export const appendRevisions = (listed: ProjectRevision[], next: ProjectRevision[]): ProjectRevision[] => {
    const known = new Set(listed.map(revision => revision.revisionNo))
    return [...listed, ...next.filter(revision => !known.has(revision.revisionNo))]
}

/** Who made a revision, as the history names them. */
export const authorName = (revision: ProjectRevision): string =>
    revision.author?.displayName || revision.author?.email || '—'

/**
 * How a revision reads to a business user: which revision it is, then who changed the project and when.
 *
 * The revision opens the label because it is the only part that is always unique, and because the
 * dropdowns showing it are narrow: a label too long for the field is cut at the end, so anything
 * placed after the author and the date would be the first thing lost.
 */
export const revisionLabel = (revision: ProjectRevision): string => {
    const author = revision.author?.displayName || revision.author?.email
    const changedAt = formatDateTime(revision.createdAt) ?? revision.createdAt
    const changedBy = author ? `${author}: ${changedAt}` : changedAt
    return `${shortRevision(revision.revisionNo)} · ${changedBy}`
}

interface ProjectRevisions {
    /** The revisions loaded so far, newest first; null while the first page is loading. */
    revisions: ProjectRevision[] | null
    /** Ready-made dropdown options, labelled the way a business user reads a revision. */
    options: Array<{ value: string, label: string }>
    /** Why the history could not be read, if it could not. */
    error: string | null
    /** Whether the repository holds revisions older than the ones loaded. */
    hasMore: boolean
    /** Appends the next page of older revisions. */
    loadMore: () => void
    /** Whether that next page is on its way. */
    loadingMore: boolean
}

/**
 * A history, loaded a page at a time while the given dialog is open.
 *
 * Every dialog that lets the user reach back into the history — export, open, copy — reads it the same way.
 * The newest page arrives first and the rest is fetched on demand, so a long history stays reachable without
 * the dialog waiting for all of it.
 *
 * Naming a file reads that file's own history instead of the project's: only the revisions that changed it,
 * with the revision that removed it left out, so every revision offered is one the file can be read from.
 *
 * Naming a branch reads the history on that branch rather than on the one the project is on.
 */
export const useProjectRevisions = (
    project: Pick<Project, 'id'> | null,
    enabled: boolean,
    filePath?: string,
    branch?: string
): ProjectRevisions => {
    // The options are labelled by the time of each revision, in the formats of the reader.
    useDateFormats()
    const [revisions, setRevisions] = useState<ProjectRevision[] | null>(null)
    const [error, setError] = useState<string | null>(null)
    const [lastPage, setLastPage] = useState<RevisionPage | null>(null)
    const [loadingMore, setLoadingMore] = useState(false)
    // Guards the appends: a dialog reopened on another project must not collect the pages of the old one.
    const generation = useRef(0)

    const readPage = useCallback((page: number): Promise<RevisionPage> => {
        // A branch is asked for only where one is chosen; a file is read on the branch the project is on.
        const query = { size: REVISIONS_PAGE_SIZE, page, ...(branch ? { branch } : {}) }
        return filePath
            ? getFileRevisions(project!.id, filePath, query)
            : getProjectRevisions(project!.id, query)
    }, [project?.id, filePath, branch])

    useEffect(() => {
        // Bumped before the guard: a page still in flight when the dialog closes must not land in the
        // state the next project's dialog opens on.
        const current = ++generation.current
        if (!enabled || !project) {
            setRevisions(null)
            setError(null)
            setLastPage(null)
            setLoadingMore(false)
            return
        }
        setRevisions(null)
        setError(null)
        setLastPage(null)
        setLoadingMore(false)
        readPage(0)
            .then(page => {
                if (current === generation.current) {
                    setRevisions(page.content)
                    setLastPage(page)
                }
            })
            .catch(e => {
                if (current === generation.current) {
                    // An empty history renders the dialog's empty state instead of spinning forever.
                    setRevisions([])
                    setError(errorMessage(e))
                }
            })
    }, [enabled, project?.id, filePath, branch])

    // A total says outright whether anything is left; without one, a full page means there may be.
    const loaded = revisions?.length ?? 0
    const hasMore = lastPage !== null && (lastPage.total !== null
        ? loaded < lastPage.total
        : lastPage.numberOfElements === lastPage.pageSize && lastPage.numberOfElements > 0)

    const loadMore = () => {
        if (!project || !lastPage || loadingMore) {
            return
        }
        const current = generation.current
        setLoadingMore(true)
        readPage(lastPage.pageNumber + 1)
            .then(page => {
                if (current === generation.current) {
                    setRevisions(previous => appendRevisions(previous ?? [], page.content))
                    setLastPage(page)
                }
            })
            .catch(e => {
                if (current === generation.current) {
                    setError(errorMessage(e))
                }
            })
            .finally(() => {
                if (current === generation.current) {
                    setLoadingMore(false)
                }
            })
    }

    return {
        revisions,
        options: (revisions ?? []).filter(revision => !revision.deleted).map(revision => ({
            value: revision.revisionNo,
            label: revisionLabel(revision),
        })),
        error,
        hasMore,
        loadMore,
        loadingMore,
    }
}
