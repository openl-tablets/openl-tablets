import { useCallback, useEffect, useRef, useState } from 'react'
import type { ConfirmDiscard } from '../modules/useDiscardConfirm'
import { GO_AHEAD } from '../modules/useConfirmBefore'
import { notifyLoadFailure } from '../../services/apiCall'
import { useTranslation } from 'react-i18next'
import { App, Button, Empty, Skeleton, Space, Switch, Tag, Tooltip, Typography } from 'antd'
import { CheckCircleFilled, DownOutlined, RightOutlined, SearchOutlined } from '@ant-design/icons'
import { SearchInput } from '../../components/SearchInput'
import { useSearchScope } from '../../hooks/useSearchScope'
import {
    getProjectRevisions,
    isProjectModifiedConflict,
    openProjectRevision,
    REVISIONS_PAGE_SIZE,
    type ProjectRevision,
} from '../../services/repositories'
import { formatDateTime, useDateFormats } from '../../utils/dateFormat'
import { useSharedStyles } from './sharedStyles'
import { GitCommitMessage, type MessageLink } from './GitCommitMessage'
import { appendRevisions, authorName, shortRevision } from './revisions'
import { DiscardChangesModal } from '../DiscardChangesModal'
import { RevisionChanges } from './RevisionChanges'
import { openRevisionsCompareWindow } from './compare'
import { useStyles } from './RevisionsPanel.styles'

interface RevisionsPanelProps {
    /** URL-safe project id — what the history is asked about and what opens a revision. */
    projectId: string
    /** Revision currently opened by the project. */
    currentRevision?: string | null
    /** The branch the history is on, or nothing in a repository without branches. */
    branch?: string | null | undefined
    searchable?: boolean | undefined
    /**
     * Whether the history is searched from the search of the header, as a tab of a screen is. A dialog leaves it
     * out and keeps a search box of its own: the header is out of reach behind it.
     */
    headerSearch?: boolean | undefined
    onOpened: () => void
    /**
     * Runs the opening after asking whatever has to be asked first; absent where nothing has to be.
     *
     * <p>Opening a revision replaces the copy of the project in the workspace, so anything written on screen
     * and not yet saved is gone with the copy it was written in.
     */
    beforeOpen?: ConfirmDiscard | undefined
    /** Bumped when the project reloads (e.g. after a save), forcing the history to refetch. */
    reloadToken?: number
}

/** How many revisions are compared with each other. */
const COMPARED_REVISIONS = 2

/**
 * The project a revision was copied from, as a link to it.
 *
 * The server splits a comment written by a copy into the text before the project name, the name and the text after
 * it, and names the project of that name the reader sees; any other comment, or a name no such project carries,
 * links nowhere.
 */
const sourceLinkOf = ({ commentParts, sourceProjectId }: ProjectRevision): MessageLink | undefined => {
    const [before = '', name, after = ''] = commentParts ?? []
    return commentParts?.length === 3 && name && sourceProjectId
        ? { before, text: name, after, to: `/projects/${encodeURIComponent(sourceProjectId)}` }
        : undefined
}

/**
 * The revisions that hold the project as it is on the current revision: that revision, and, when it is a technical
 * one that changed other projects only, the newest revision under it that changed the project.
 */
const heldRevisionsOf = (items: readonly ProjectRevision[], currentRevision: string | null | undefined): Set<string> => {
    const held = new Set<string>()
    const at = items.findIndex(revision => revision.revisionNo === currentRevision)
    if (at < 0) {
        return held
    }
    held.add(items[at]!.revisionNo)
    const below = items.slice(at).find(revision => !revision.technicalRevision)
    if (below) {
        held.add(below.revisionNo)
    }
    return held
}

/**
 * A project's revision history as a timeline, backed by the project history API. Supports a text search, a
 * technical-revisions toggle and incremental paging. Any revision can be opened for viewing, mirroring the
 * legacy UI. History refetches whenever the project reloads, so a new revision from a save appears
 * immediately. The revision the project is on is current and offers no Open; so is the revision under it that holds
 * the project as it is, when the branch moved on with other projects only.
 *
 * <p>A click on a revision expands it and lists the files it changed, read the first time it is expanded and kept
 * while the history stays the same.
 *
 * <p>A click on the marker of a revision on the timeline picks it, and two revisions picked are compared with each
 * other in the comparison window: the files changed between them, each compared there, the earlier revision as the
 * base whatever order they were picked in. Nothing is opened for it, so the project stays on the revision it is on.
 * A new search or the technical revisions toggled let the picked revisions go.
 */
export const RevisionsPanel = ({
    projectId,
    currentRevision,
    branch,
    searchable = true,
    headerSearch = false,
    onOpened,
    beforeOpen,
    reloadToken,
}: RevisionsPanelProps) => {
    useDateFormats()
    const { notification } = App.useApp()
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    const [items, setItems] = useState<ProjectRevision[]>([])
    const [status, setStatus] = useState<'loading' | 'ready' | 'error'>('loading')
    const [page, setPage] = useState(0)
    const [pageInfo, setPageInfo] = useState({ pageSize: REVISIONS_PAGE_SIZE, numberOfElements: 0, total: null as number | null })
    const [loadingMore, setLoadingMore] = useState(false)
    const [search, setSearch] = useState('')
    const [appliedSearch, setAppliedSearch] = useState('')
    const [techRevs, setTechRevs] = useState(false)
    const [opening, setOpening] = useState<string | null>(null)
    const [discardOpenRevision, setDiscardOpenRevision] = useState<string | null>(null)
    const [expanded, setExpanded] = useState<ReadonlySet<string>>(new Set())
    const [shown, setShown] = useState<ReadonlySet<string>>(new Set())
    const [picked, setPicked] = useState<readonly string[]>([])
    const fetchGeneration = useRef(0)
    const revisionQuery = useCallback((page: number) => ({
        ...(searchable && appliedSearch ? { search: appliedSearch } : {}),
        techRevs: searchable && techRevs,
        page,
    }), [appliedSearch, searchable, techRevs])

    useSearchScope(searchable && headerSearch
        ? {
            id: 'revisions',
            label: t('common:search.scopes.revisions'),
            onChange: setSearch,
            placeholder: t('browser.history.search'),
            value: search,
        }
        : null)

    // Debounce the search so typing does not fire a request per keystroke.
    useEffect(() => {
        const id = setTimeout(() => setAppliedSearch(search), 300)
        return () => clearTimeout(id)
    }, [search])

    useEffect(() => {
        let cancelled = false
        const generation = fetchGeneration.current + 1
        fetchGeneration.current = generation
        setStatus('loading')
        setPage(0)
        setLoadingMore(false)
        setExpanded(new Set())
        setShown(new Set())
        setPicked([])
        getProjectRevisions(projectId, revisionQuery(0))
            .then(response => {
                if (cancelled || generation !== fetchGeneration.current) {
                    return
                }
                setItems(response.content)
                setPageInfo({ pageSize: response.pageSize, numberOfElements: response.numberOfElements, total: response.total })
                setStatus('ready')
            })
            .catch(() => { if (!cancelled && generation === fetchGeneration.current) setStatus('error') })
        return () => { cancelled = true }
    }, [projectId, reloadToken, revisionQuery])

    const hasMore = searchable && (pageInfo.total !== null
        ? items.length < pageInfo.total
        : pageInfo.numberOfElements === pageInfo.pageSize && pageInfo.numberOfElements > 0)

    const loadMore = async () => {
        const next = page + 1
        const generation = fetchGeneration.current
        setLoadingMore(true)
        try {
            const response = await getProjectRevisions(projectId, revisionQuery(next))
            if (generation !== fetchGeneration.current) {
                return
            }
            setItems(prev => appendRevisions(prev, response.content))
            setPage(next)
            setPageInfo({ pageSize: response.pageSize, numberOfElements: response.numberOfElements, total: response.total })
        } catch (e) {
            if (generation === fetchGeneration.current) {
                notifyLoadFailure(t('browser.history.error'), e, notification)
            }
        } finally {
            if (generation === fetchGeneration.current) {
                setLoadingMore(false)
            }
        }
    }

    const toggle = (revisionNo: string) => {
        setExpanded(previous => {
            const next = new Set(previous)
            if (!next.delete(revisionNo)) {
                next.add(revisionNo)
            }
            return next
        })
        setShown(previous => previous.has(revisionNo) ? previous : new Set(previous).add(revisionNo))
    }

    /** Picks a revision for a comparison, or lets it go; a third one waits until one of the two is let go. */
    const togglePick = (revisionNo: string): void => setPicked(previous => {
        if (previous.includes(revisionNo)) {
            return previous.filter(other => other !== revisionNo)
        }
        return previous.length < COMPARED_REVISIONS ? [...previous, revisionNo] : previous
    })

    /** Whether two revisions are picked, so no other can be. */
    const isFull = picked.length >= COMPARED_REVISIONS

    const markerHint = (isPicked: boolean): string => {
        if (isPicked) {
            return t('browser.history.unpick')
        }
        return isFull ? t('browser.history.picked_two') : t('browser.history.pick')
    }

    /** The picked revisions as the history orders them, the newest first, so the later one leads. */
    const pickedInOrder = items.map(revision => revision.revisionNo).filter(revisionNo => picked.includes(revisionNo))

    const compare = () => {
        const [later, earlier] = pickedInOrder
        if (later && earlier) {
            openRevisionsCompareWindow(projectId, branch ?? undefined, earlier, later)
        }
    }

    const selection = picked.length > 0 && (
        <Space className={styles.selection} data-testid="revisions-selection">
            <Typography.Text type="secondary">
                {pickedInOrder.length < COMPARED_REVISIONS
                    ? t('browser.history.pick_another')
                    : t('browser.history.picked', {
                        base: shortRevision(pickedInOrder[1]!),
                        revision: shortRevision(pickedInOrder[0]!),
                    })}
            </Typography.Text>
            <Button
                data-testid="revisions-compare"
                disabled={pickedInOrder.length < COMPARED_REVISIONS}
                onClick={compare}
                size="small"
                type="primary"
            >
                {t('browser.history.compare_revisions')}
            </Button>
            <Button data-testid="revisions-clear" onClick={() => setPicked([])} size="small">
                {t('browser.history.clear_selection')}
            </Button>
        </Space>
    )

    /** Opens a revision, asking first where the screen has something of its own to lose. */
    const openAsked = (revisionNo: string) => (beforeOpen ?? GO_AHEAD)(() => void open(revisionNo))

    const open = async (revisionNo: string, discardChanges = false) => {
        if (opening !== null) {
            return
        }
        setOpening(revisionNo)
        try {
            await openProjectRevision(projectId, revisionNo, discardChanges ? { discardChanges: true } : {})
            onOpened()
        } catch (e) {
            if (!discardChanges && isProjectModifiedConflict(e)) {
                setDiscardOpenRevision(revisionNo)
                return
            }
            notifyLoadFailure(t('browser.history.open_failed'), e, notification)
        } finally {
            setOpening(null)
        }
    }

    const held = heldRevisionsOf(items, currentRevision)

    // The row is there whether there is anything to filter or not, so the picked revisions never move the history.
    const filters = (
        <div className={styles.filters}>
            {searchable && (
                <>
                    {!headerSearch && (
                        <SearchInput
                            className={styles.search}
                            data-testid={`revisions-search-${projectId}`}
                            onChange={event => setSearch(event.target.value)}
                            placeholder={t('browser.history.search')}
                            size="small"
                            value={search}
                        />
                    )}
                    <label className={styles.techToggle}>
                        <Switch checked={techRevs} data-testid="revisions-tech" onChange={setTechRevs} size="small" />
                        {t('browser.history.tech_revs')}
                    </label>
                </>
            )}
            {selection}
        </div>
    )

    return (
        <div className={styles.panel}>
            {filters}
            {status === 'loading' && <Skeleton active paragraph={{ rows: 6 }} />}
            {status === 'error' && <Empty description={t('browser.history.error')} image={Empty.PRESENTED_IMAGE_SIMPLE} />}
            {status === 'ready' && items.length === 0 && (
                <Empty description={appliedSearch ? t('browser.history.no_match') : t('browser.history.none')} image={Empty.PRESENTED_IMAGE_SIMPLE} />
            )}
            {status === 'ready' && items.length > 0 && (
                <>
                    <ol className={styles.timeline} data-testid={`revisions-${projectId}`}>
                        {items.map((revision, index) => {
                            const current = held.has(revision.revisionNo)
                            const isExpanded = expanded.has(revision.revisionNo)
                            const isPicked = picked.includes(revision.revisionNo)
                            return (
                                <li key={revision.revisionNo} className={styles.item}>
                                    <div className={styles.rail}>
                                        {/* The marker of the revision on the timeline picks it for a comparison. Two
                                            revisions are compared, so a third waits until one is let go. */}
                                        <Tooltip title={markerHint(isPicked)}>
                                            <label className={styles.marker}>
                                                <input
                                                    // Not disabled: a disabled box tells nothing on hover, and the hint
                                                    // says why it does nothing.
                                                    aria-disabled={!isPicked && isFull}
                                                    checked={isPicked}
                                                    className={styles.markerBox}
                                                    data-testid={`revision-pick-${revision.revisionNo}`}
                                                    onChange={() => togglePick(revision.revisionNo)}
                                                    type="checkbox"
                                                    aria-label={t('browser.history.pick_revision', {
                                                        revision: shortRevision(revision.revisionNo),
                                                    })}
                                                />
                                                {isPicked
                                                    ? <CheckCircleFilled className={styles.picked} />
                                                    : (
                                                        <span
                                                            data-dot
                                                            className={cx(styles.dot, current && styles.dotCurrent)}
                                                            data-current={current || undefined}
                                                        />
                                                    )}
                                            </label>
                                        </Tooltip>
                                        {index < items.length - 1 && <span className={styles.line} />}
                                    </div>
                                    <div className={styles.card}>
                                        <div className={styles.cardHead}>
                                            {/* The arrow stands in a column of its own, so the comment and the line
                                                under it start at the same place. */}
                                            <div className={styles.headMain}>
                                                <button
                                                    data-expand
                                                    aria-expanded={isExpanded}
                                                    aria-label={t('browser.history.changes')}
                                                    className={styles.expand}
                                                    data-testid={`revision-toggle-${revision.revisionNo}`}
                                                    onClick={() => toggle(revision.revisionNo)}
                                                    type="button"
                                                >
                                                    {isExpanded ? <DownOutlined /> : <RightOutlined />}
                                                </button>
                                                <div>
                                                    <div className={styles.msgRow}>
                                                        <GitCommitMessage
                                                            strong
                                                            className={styles.msg}
                                                            link={sourceLinkOf(revision)}
                                                            message={revision.fullComment}
                                                            testId={`revision-comment-${revision.revisionNo}`}
                                                        />
                                                        {revision.technicalRevision && <Tag className={cx(shared.chipTag, styles.tag)}>{t('browser.history.technical')}</Tag>}
                                                    </div>
                                                    <div className={styles.meta}>
                                                        <span>{authorName(revision)}</span>
                                                        <span>{formatDateTime(revision.createdAt) ?? '—'}</span>
                                                        <span className={shared.valueText}>{shortRevision(revision.revisionNo)}</span>
                                                    </div>
                                                </div>
                                            </div>
                                            <div className={styles.actions}>
                                                {!current && !revision.technicalRevision && (
                                                    <Tooltip title={t('browser.history.open')}>
                                                        <Button
                                                            aria-label={t('browser.history.open')}
                                                            data-testid={`revision-open-${revision.revisionNo}`}
                                                            // One revision opens at a time: the workspace holds one.
                                                            disabled={opening !== null && opening !== revision.revisionNo}
                                                            icon={<SearchOutlined />}
                                                            loading={opening === revision.revisionNo}
                                                            onClick={() => openAsked(revision.revisionNo)}
                                                            size="small"
                                                        />
                                                    </Tooltip>
                                                )}
                                            </div>
                                        </div>
                                        {shown.has(revision.revisionNo) && (
                                            // Kept while collapsed, so expanding it again reads nothing.
                                            <div className={styles.changes} hidden={!isExpanded}>
                                                <RevisionChanges
                                                    branch={branch}
                                                    projectId={projectId}
                                                    revision={revision.revisionNo}
                                                />
                                            </div>
                                        )}
                                    </div>
                                </li>
                            )
                        })}
                    </ol>
                    {hasMore && (
                        <div className={styles.loadMore}>
                            <Button data-testid="revisions-load-more" loading={loadingMore} onClick={loadMore}>
                                {t('browser.history.load_more')}
                            </Button>
                        </div>
                    )}
                </>
            )}
            <DiscardChangesModal
                cancelButtonTestId="revision-discard-open-cancel"
                confirmButtonTestId="revision-discard-open-confirm"
                confirmText={t('browser.open_revision_discard_confirm_unsafe')}
                onCancel={() => setDiscardOpenRevision(null)}
                open={discardOpenRevision !== null}
                warning={t('browser.open_revision_discard_warning')}
                onConfirm={() => {
                    const revisionNo = discardOpenRevision
                    setDiscardOpenRevision(null)
                    if (revisionNo) {
                        void open(revisionNo, true)
                    }
                }}
            />
        </div>
    )
}
