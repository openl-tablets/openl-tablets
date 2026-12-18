import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button, Checkbox, Empty, Modal, Select, Skeleton, Space, Spin, Tooltip, Tree, Typography } from 'antd'
import { ApartmentOutlined, CheckCircleFilled, SlidersOutlined } from '@ant-design/icons'
import { useTheme } from 'antd-style'
import type { ModuleTable } from 'types/tables'
import { type CellSearchScope, cellScopeOf } from '../../services/modules'
import { useSharedStyles } from '../projects/sharedStyles'
import { ResizableRail } from '../projects/ResizableRail'
import { railFolded } from '../projects/RailFold'
import { joinClasses } from '../../utils/joinClasses'
import { groupIcon, tableIcon } from './tableIcons'
import {
    tableViewSetting,
    TABLE_VIEWS,
    treeOf,
    type TableNode,
} from './tableGrouping'
import { versionLabel } from '../../utils/tableVersion'
import { useDateFormats } from '../../utils/dateFormat'
import { useSearchScope } from '../../hooks/useSearchScope'
import { useStoredSetting } from '../../hooks/useStoredSetting'
import { useElementSize } from '../../hooks/useElementSize'
import { HiddenByFilterNote } from './HiddenByFilterNote'
import { useStyles } from './ModuleTablesTree.styles'

/** The width the rail was last dragged to, kept so a reader who made room for long names keeps it. */
const WIDTH_STORAGE_KEY = 'openl.module.rail.width'
const WIDTH = { min: 180, max: 640, fallback: 256 }
/** Whether the reader folded the rail away, kept for the next module. */
const moduleRailFolded = railFolded('openl.module.rail.collapsed')

/** One node as the tree draws it. */
interface TreeDataNode {
    key: string
    title: React.ReactNode
    icon: React.ReactNode
    selectable: boolean
    /** How many errors were raised about the tables under this row, this row's own table included. */
    errors: number
    /** Set on a row the tree draws apart — a table that takes no part in the rules. */
    className?: string
    'data-testid'?: string
    children: TreeDataNode[]
}

/** What a row is called, and how many errors stand behind it. */
const nodeTitle = (node: TableNode, styles: TreeStyles, errors: number): React.ReactNode => {
    const named = (
        <span className={styles.node}>
            {/* A group with no hint of its own shows its whole name on the name the tree cuts short. */}
            <span
                className={joinClasses(styles.label, errors > 0 && styles.broken)}
                title={node.table === undefined && !node.hint ? node.title : undefined}
            >
                {node.title}
            </span>
            {errors > 0 && <span className={styles.errors} data-testid="module-table-errors">{errors}</span>}
        </span>
    )
    const table = node.table
    if (table === undefined) {
        return node.hint ? <Tooltip title={node.hint}>{named}</Tooltip> : named
    }
    // The full signature is what the Editor showed on a node, so a name cut short still says what it is.
    return <Tooltip title={table.signature ?? versionLabel(table.name, table.dimensions)}>{named}</Tooltip>
}

/** The classes the tree draws a row and a table's state in. */
interface TreeStyles {
    node: string
    label: string
    inactive: string
    broken: string
    errors: string
    marked: string
    tested: string
}

/**
 * One node of the tree as Ant Design draws it, with what the compilation made of the table it names.
 *
 * <p>A group carries the errors of everything under it, as the Editor's tree carried them: a branch says how
 * much is broken inside it without having to be opened. Counted on the way back up, so a tree of any size is
 * walked once.
 */
const toTreeNode = (node: TableNode, styles: TreeStyles): TreeDataNode => {
    const children = node.children.map(child => toTreeNode(child, styles))
    const errors = children.reduce((total, child) => total + child.errors, node.table?.errors ?? 0)
    return {
        key: node.table ? node.table.id : node.key,
        title: nodeTitle(node, styles, errors),
        icon: node.table
            ? (
                <span
                    className={styles.marked}
                    data-testid={node.table.hasTests === true ? 'module-table-tested' : undefined}
                >
                    {tableIcon(node.table.kind)}
                    {node.table.hasTests === true && <CheckCircleFilled className={styles.tested} />}
                </span>
            )
            : groupIcon(node.groupedBy),
        selectable: node.table !== undefined,
        errors,
        ...(node.table?.active === false ? { className: styles.inactive, 'data-testid': 'module-table-inactive' } : {}),
        children,
    }
}

/** The keys of the groups on the way down to the given table, so its branch stands open. */
const pathTo = (nodes: TableNode[], tableId: string, trail: string[] = []): string[] | null => {
    for (const node of nodes) {
        if (node.table?.id === tableId) {
            return trail
        }
        const found = pathTo(node.children, tableId, [...trail, node.key])
        if (found) {
            return found
        }
    }
    return null
}

/** The keys of every group of the tree, so each table a filter matched can be seen. */
const groupKeys = (nodes: TableNode[]): string[] =>
    nodes.flatMap(node => node.table === undefined ? [node.key, ...groupKeys(node.children)] : [])

interface ModuleTablesTreeProps {
    /** The tables of the module, or null while they have not been read — a closed project, or a compile still running. */
    tables: ModuleTable[] | null
    /**
     * Names the module the tables belong to, of its project and branch: the groups opened in one module are not
     * carried over to another.
     */
    module: string
    /** Whether the project is closed: its tables are not read until it is opened. */
    closed?: boolean
    /** The table shown beside the tree, so the tree marks where the reader is. */
    selectedTableId?: string | undefined
    onSelectTable: (table: ModuleTable) => void
    /**
     * How many times the screen cleared the text the tree is filtered by: the tree keeps the text, and clears it once
     * this changes.
     */
    filterResets?: number
    /** Searches every cell of the project for the text the reader sent with Enter, as far as {@link cellScope} says. */
    onSearchCells: (text: string) => void
    /** How far a search of the cells reaches: the project, or the projects it depends on too. */
    cellScope: CellSearchScope
    /** Chooses how far a search of the cells reaches, as the control of the search field offers. */
    onCellScope: (scope: CellSearchScope) => void
    /** Whether the free-form tables — the ones OpenL does not recognize — are listed with the rest. */
    showOther: boolean
    /** Asks for the free-form tables to be listed, or to be left out again. */
    onShowOther: (shown: boolean) => void
    /**
     * Reads every table of the module, the free-form ones included, so that a search can tell how many tables the
     * filter hides from it.
     */
    onFindAll?: () => Promise<ModuleTable[]>
    /**
     * Set while the list on screen is being read again, with or without the free-form tables. The list stays
     * on screen, dimmed, so the reader keeps their place; the filter is held while any list is on its way, or
     * a choice made in it would start a second read of the same module beside the one in flight.
     */
    reloading: boolean
}

/**
 * The left rail of the editor: the tables of the module being read. Which module that is, is chosen in the
 * header, where the module's name stands.
 *
 * The tables are grouped here rather than by the server: the list arrives flat, carrying what every view groups
 * by, so changing the view rearranges what the browser already holds and costs no request. The chosen view is
 * remembered in this browser; until one is chosen, the tree opens by Excel sheet.
 *
 * The tree opens only the way down to the table being read, so a module of hundreds of tables opens as a short
 * list rather than as everything at once. The groups the reader opens stay open while they open other tables.
 *
 * The free-form tables are not in the list unless asked for, as the Editor's tree hid its utility tables until
 * its filter dialog said otherwise; the rail keeps that dialog behind the sliders beside the grouping, and the
 * server lists them on the choice made there.
 */
export const ModuleTablesTree = ({
    tables,
    module,
    closed = false,
    selectedTableId,
    onSelectTable,
    filterResets = 0,
    onSearchCells,
    cellScope,
    onCellScope,
    showOther,
    onShowOther,
    onFindAll,
    reloading,
}: ModuleTablesTreeProps) => {
    const { t } = useTranslation('repository')
    const { styles } = useStyles()
    const { styles: shared } = useSharedStyles()
    const token = useTheme()
    const [view, setView] = useStoredSetting(tableViewSetting)
    const [expanded, setExpanded] = useState<string[]>([])
    const [search, setSearch] = useState('')
    // A filter the screen cleared is cleared here, as the reader would clear it.
    const [resets, setResets] = useState(filterResets)
    if (resets !== filterResets) {
        setResets(filterResets)
        setSearch('')
    }
    const fold = useStoredSetting(moduleRailFolded)
    const [folded, setFolded] = fold
    // The filter dialog works on a copy of the choice, applied or thrown away when it closes, as the Editor's did.
    const [filterOpen, setFilterOpen] = useState(false)
    const [draftOther, setDraftOther] = useState(showOther)
    // The control of the field chooses how far Enter searches: one list for every drawing, as the field compares it.
    const cellScopes = useMemo(() => [
        { value: 'project', label: t('browser.module.search_scope_project') },
        { value: 'all', label: t('browser.module.search_scope_all') },
    ], [t])
    // The header searches what the rail shows, by name, as the reader types: the tables of this module are already in
    // the browser, so the filter costs no request. Enter asks the server for every table of the project holding the
    // text in any cell — or of the projects it depends on too, as the control of the field says — which the screen
    // lists where the table is read; the text stays, and the rail filtered by it.
    useSearchScope({
        id: 'tables',
        label: t('common:search.scopes.tables'),
        onChange: text => {
            setSearch(text)
            // What the search finds is shown in the rail, so a search typed while it is folded away unfolds it.
            if (folded && text.trim() !== '') {
                setFolded(false)
            }
        },
        placeholder: t('browser.module.search_placeholder'),
        value: search,
        onEnter: onSearchCells,
        action: {
            choice: cellScope,
            choices: cellScopes,
            icon: <ApartmentOutlined />,
            label: t('browser.module.search_scope'),
            onChoice: choice => onCellScope(cellScopeOf(choice)),
        },
    })
    // A version is labelled by the dates it is told by, in the formats of the reader.
    const dateFormats = useDateFormats()
    const wanted = search.trim().toLowerCase()
    const matches = useCallback(
        (table: ModuleTable) => versionLabel(table.name, table.dimensions, dateFormats).toLowerCase().includes(wanted),
        [wanted, dateFormats]
    )
    const shown = useMemo(() => wanted === '' ? tables ?? [] : (tables ?? []).filter(matches),
        [tables, wanted, matches])

    // A search with the free-form tables filtered out tells how many of them it would find, read once per list.
    const [every, setEvery] = useState<{ of: ModuleTable[], tables: ModuleTable[] } | null>(null)
    const counting = !showOther && wanted !== '' && tables !== null && onFindAll !== undefined
    // The list read for the count belongs to the list on screen: a new list is counted again, the same one is not.
    useEffect(() => {
        if (!counting || every?.of === tables) {
            return
        }
        let current = true
        onFindAll()
            // The count is a hint beside the list: a failed read leaves it out.
            .then(found => current && setEvery({ of: tables, tables: found }), () => undefined)
        return () => {
            current = false
        }
    }, [counting, every, onFindAll, tables])
    const hidden = useMemo(() => {
        if (!counting || every?.of !== tables) {
            return 0
        }
        const listed = new Set(tables.map(table => table.id))
        return every.tables.filter(table => !listed.has(table.id) && matches(table)).length
    }, [counting, every, tables, matches])

    // The note wraps onto as many lines as the rail needs, so the list below it takes the room the note leaves.
    const { ref: noteRef, size: note } = useElementSize<HTMLDivElement>()

    const nodes = useMemo(() => treeOf(shown, view, t, dateFormats), [shown, view, t, dateFormats])

    // A filter opens every group, so each table it matched is seen. Otherwise the branch holding the open table is
    // opened, and the groups the user opened stay open beside it: while they open other tables, and while the same
    // list is read again — after a save, a live change or Refresh. Refresh drops the list, and the open table with
    // it, while it reads them again: what stood open is kept for the list that comes back. Another module, another
    // view, or a filter cleared, opens only the branch of the open table again — also when the reader comes back to
    // a module before the list of the one they left for arrived.
    const filtering = wanted !== ''
    const scope = `${module}\n${view}`
    const expandedFor = useRef<string | null>(null)
    useEffect(() => {
        if (tables === null) {
            if (expandedFor.current !== scope) {
                expandedFor.current = null
            }
            return
        }
        const last = expandedFor.current
        expandedFor.current = filtering ? null : scope
        if (filtering) {
            setExpanded(groupKeys(nodes))
            return
        }
        const path = selectedTableId ? pathTo(nodes, selectedTableId) ?? [] : []
        if (last === scope) {
            // The same list when every group on the way is already open: a click on a table of an open group
            // redraws nothing.
            setExpanded(open => path.every(key => open.includes(key)) ? open : [...new Set([...open, ...path])])
        } else {
            setExpanded(path)
        }
    }, [filtering, nodes, scope, selectedTableId, tables])

    const viewOptions = useMemo(
        () => TABLE_VIEWS.map(name => ({ value: name, label: t(`browser.module.view_${name}`) })),
        [t]
    )

    // Built once per tree: the rail redraws on every status the compilation pushes and on every step of a
    // drag, and a module of hundreds of tables would be rebuilt, icons and all, each time.
    const marks = useMemo(() => ({
        node: shared.railNode,
        label: shared.railLabel,
        inactive: styles.inactive,
        broken: styles.broken,
        errors: styles.errors,
        marked: styles.marked,
        tested: styles.tested,
    }), [shared.railNode, shared.railLabel, styles.inactive, styles.broken, styles.errors, styles.marked, styles.tested])
    const treeData = useMemo(() => nodes.map(node => toTreeNode(node, marks)), [nodes, marks])

    // A screenful of rows at a time, drawn at once rather than slid open — the height a fold animates is
    // painted by the page, frame by frame (measured at 64 repaints over 350 ms for one folder against 9).
    const railTree = {
        blockNode: true,
        showIcon: true,
        className: joinClasses(shared.railTree, shared.railTreeFit),
        itemHeight: token.controlHeightSM,
        motion: false as const,
    }

    /**
     * What the rail draws: the tables of the module being read — the shape of a list while they are still on
     * their way, and a word when the search matched none of them.
     */
    const railBody = (room: { height: number, width: number }) => {
        if (hidden > 0) {
            return (
                <>
                    <div ref={noteRef}>
                        <HiddenByFilterNote
                            className={styles.hidden}
                            count={hidden}
                            onShow={() => onShowOther(true)}
                            testId="module-tables-hidden"
                        />
                    </div>
                    {listBody({ height: Math.max(room.height - note.height, 0), width: room.width })}
                </>
            )
        }
        return listBody(room)
    }

    const listBody = (room: { height: number, width: number }) => {
        if (tables === null && closed) {
            return (
                <Empty
                    className={styles.state}
                    data-testid="module-tables-closed"
                    description={t('browser.module.tables_closed')}
                />
            )
        }
        if (tables === null) {
            return (
                <Skeleton active className={styles.state} paragraph={{ rows: 8 }} title={false} />
            )
        }
        if (shown.length === 0) {
            return (
                <Empty
                    className={styles.state}
                    data-testid="module-tables-empty"
                    description={t(search.trim() === '' ? 'browser.module.no_tables' : 'browser.module.no_match')}
                />
            )
        }
        return (
            <Tree
                {...railTree}
                data-testid="module-tables-tree"
                expandedKeys={expanded}
                height={room.height}
                onExpand={keys => setExpanded(keys as string[])}
                selectedKeys={selectedTableId ? [selectedTableId] : []}
                treeData={treeData}
                onSelect={(_keys, info) => {
                    // Only a table is selectable, and a table row is keyed by its own id.
                    const table = shown.find(candidate => candidate.id === String(info.node.key))
                    if (table) {
                        onSelectTable(table)
                    }
                }}
            />
        )
    }

    return (
        <>
            <ResizableRail
                fold={fold}
                name={t('common:search.scopes.tables')}
                testId="module-rail"
                width={WIDTH}
                widthKey={WIDTH_STORAGE_KEY}
                top={(
                    <Space.Compact block className={shared.compactField}>
                        <Select
                            data-testid="module-tables-view"
                            onChange={setView}
                            options={viewOptions}
                            size="small"
                            value={view}
                        />
                        <Tooltip title={t('browser.module.filter')}>
                            <Button
                                aria-label={t('browser.module.filter')}
                                data-testid="module-tables-filter"
                                disabled={reloading || tables === null}
                                icon={<SlidersOutlined />}
                                size="small"
                                onClick={() => {
                                    setDraftOther(showOther)
                                    setFilterOpen(true)
                                }}
                            />
                        </Tooltip>
                    </Space.Compact>
                )}
            >
                {room => (
                    <Spin data-testid="module-tables-reloading" spinning={reloading}>
                        {railBody(room)}
                    </Spin>
                )}
            </ResizableRail>
            <Modal
                cancelText={t('common:btn.cancel')}
                okText={t('common:btn.apply')}
                onCancel={() => setFilterOpen(false)}
                open={filterOpen}
                title={t('browser.module.filter')}
                width={420}
                onOk={() => {
                    setFilterOpen(false)
                    if (draftOther !== showOther) {
                        onShowOther(draftOther)
                    }
                }}
            >
                <Checkbox
                    checked={draftOther}
                    data-testid="module-tables-other"
                    onChange={event => setDraftOther(event.target.checked)}
                >
                    {t('browser.module.show_other')}
                </Checkbox>
                <Typography.Paragraph type="secondary">{t('browser.module.show_other_hint')}</Typography.Paragraph>
            </Modal>
        </>
    )
}
