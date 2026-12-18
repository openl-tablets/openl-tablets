import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Button, Descriptions, Empty, Select, Skeleton, Space, Tooltip } from 'antd'
import {
    ArrowUpOutlined,
    DeleteOutlined,
    EditOutlined,
} from '@ant-design/icons'
import { useTheme } from 'antd-style'
import type { ProjectProperty } from 'types/tables'
import type { PropertyInheritance, TablePropertyDetail } from '../../services/modules'
import { tableDetailsQuery } from '../../services/keptReads'
import { queryClient } from '../../services/queryClient'
import { getProjectProperties } from '../../services/projects'
import { updateTableProperties } from '../../services/tables'
import { notifyLoadFailure } from '../../services/apiCall'
import { booleanText, storedSetting } from '../../utils/localStore'
import { ResizeHandle, useDragSize } from '../../components/ResizeHandle'
import { initialPropertyValue, PropertyValueInput } from '../tableModals/PropertyValueInput'
import { isValidPropertyValue, PROPERTY_SEARCH, toPropertyGroups } from '../tableModals/shared'
import type { Written } from './TableEditor'
import type { ConfirmWrite } from './useOverwriteConfirm'
import { formatLocalDateTime, useDateFormats } from '../../utils/dateFormat'
import { useStoredSetting } from '../../hooks/useStoredSetting'
import { FOLDED_WIDTH, FoldRailButton, PanelSpine } from '../projects/RailFold'
import { useStyles } from './TableDetailsPanel.styles'

/** The name takes a fixed share of the panel, so a value is not squeezed into a column of its own. */
const LABEL_WIDTH = 130

/** Whether the panel stands open, kept so a reader who folds it away keeps it folded. */
const STORAGE_KEY = 'openl.module.tableDetails'

/** Whether the panel is open; open, the default, stores nothing. */
const openSetting = storedSetting(STORAGE_KEY, true, booleanText)
/** The width it was last dragged to, kept for the next table the reader opens. */
const WIDTH_STORAGE_KEY = 'openl.module.tableDetails.width'

const WIDTH = { min: 220, max: 720, fallback: 320 }

/** What the reader has written but not saved: a value for each property they touched, {@code null} to take away. */
type PropertyDraft = Record<string, string | null>

interface TableDetailsPanelProps {
    projectId: string
    moduleName: string
    /** The table on screen; nothing is read while none is picked. */
    tableId: string | null
    /**
     * Whether the module's own list names the table on screen — false while the module is being read again.
     *
     * <p>Writing the properties rewrites the table, and the module is compiled again before what it now says can
     * be read: the properties are read again once the list names the table again, and what is shown stays until
     * then.
     */
    listed?: boolean
    /** Opens the properties table an inherited value comes from. */
    onOpenTable: (tableId: string) => void
    /** Whether the reader may edit the project; the properties are written only then. */
    canWrite?: boolean
    /** Runs a write after asking whatever has to be asked first; absent where nothing has to be. */
    confirmWrite?: ConfirmWrite | undefined
    /**
     * Written before the properties are, answering the table they are then written to.
     *
     * <p>The properties are rows of the table itself, so whatever else of the table is waiting to be written
     * goes in first — and the table may stand under another id once it has. Answering null calls the whole
     * write off. Absent where nothing else of the table can be waiting.
     */
    beforeSave?: (() => Promise<Written | null>) | undefined
    /**
     * The table after a write — under a new id when the write renamed it or changed its `id` property.
     *
     * <p>Told of the cells written before the properties too, when the properties are then refused: the cells
     * stay written, and the table may stand under another id.
     */
    onSaved?: ((tableId: string) => void) | undefined
    /**
     * The version of the table read, which a save of the properties names so that it does not overwrite a change made
     * since. Not named when the cells were written first in the same save: that write gave the table a new version.
     */
    version?: string | undefined
}

/**
 * What the table on screen says about itself besides its cells, in a panel down its right-hand side — where the
 * old Editor kept its Table Details.
 *
 * The properties are read whole: those the table declares and those it inherits from the properties table of its
 * module or its category, each saying which it is. That is what the panel is for — with the table's header
 * hidden, an inherited value appears nowhere else on screen, and the properties table it comes from is a click
 * away.
 */
export const TableDetailsPanel = ({
    projectId,
    moduleName,
    tableId,
    listed = true,
    onOpenTable,
    canWrite = false,
    confirmWrite,
    beforeSave,
    onSaved,
    version,
}: TableDetailsPanelProps) => {
    useDateFormats()
    const { t } = useTranslation('repository')
    const { styles } = useStyles()
    const theme = useTheme()
    const [open, setOpen] = useStoredSetting(openSetting)
    const { size: width, startResize } = useDragSize(WIDTH_STORAGE_KEY, 'left', WIDTH)
    // The details of the table as they were read moments ago are shown in the first frame, not after it. While the
    // module's own list does not name the table, they are not read: writing the properties rewrites the table, and
    // what it now says is read once the list names it again — the write made the details stale — and what is shown
    // stays until then. Another table shows nothing until its own are read.
    const detailsRead = useQuery({
        ...tableDetailsQuery(projectId, tableId ?? '', moduleName),
        enabled: open && tableId !== null && listed,
    }, queryClient)
    // A failure is told, never shown as a table without properties.
    const failed = tableId !== null && detailsRead.isError
    const details = open && tableId !== null && !failed ? detailsRead.data ?? null : null
    // Read again after a change, the details on screen no longer describe the table: they make way for the read.
    const loading = detailsRead.isFetching && (detailsRead.isPending || detailsRead.isStale)
    const [editing, setEditing] = useState(false)
    const [saving, setSaving] = useState(false)
    // Only what the reader touched: a value they wrote, or nothing at all for a property they took away.
    const [draft, setDraft] = useState<PropertyDraft>({})
    // The id a save whose properties were refused sent the screen to; see the effect that clears the draft.
    const following = useRef<string | null>(null)
    // The dictionary says how each property is written — a date, a flag, one or several values of an
    // enumeration — so it is read as soon as a table is shown: a date is written in the formats of the reader even
    // before anything is edited. It is the dictionary of the table's own kind, which the details name: a Rules table and a Spreadsheet may be given different properties. Held by
    // kind, since the definitions never change: a kind once read costs nothing again, and an answer that arrives
    // late fills its own kind's slot rather than standing in for another's.
    const [dictionaries, setDictionaries] = useState<Record<string, ProjectProperty[]>>({})
    // The kinds whose dictionary is on its way, so that a second look before it answers does not ask again.
    const reading = useRef(new Set<string>())
    const kind = details?.kind
    const dictionary = useMemo(() => (kind && dictionaries[kind]) || [], [dictionaries, kind])

    // The whole panel reads at the size of the table beside it — the group headings included, which stand out
    // by their weight rather than by being larger than the name of the table they describe.
    const cellStyles = useMemo(() => ({
        label: { width: LABEL_WIDTH, fontSize: theme.fontSizeSM },
        content: { fontSize: theme.fontSizeSM },
        title: { fontSize: theme.fontSizeSM, lineHeight: theme.lineHeightSM },
    }), [theme])

    const { error } = detailsRead
    useEffect(() => {
        if (error !== null) {
            notifyLoadFailure(t('browser.module.details_load_failed'), error)
        }
    }, [error, t])

    // What is being written belongs to the table it was written on: another table is read afresh. The id a refused
    // save sent the screen to is the same table, renamed by its cells, so what the reader wrote stays there.
    useEffect(() => {
        const renamed = following.current === tableId
        following.current = null
        if (!renamed) {
            setEditing(false)
            setDraft({})
        }
    }, [tableId])

    useEffect(() => {
        if (!kind || kind in dictionaries || reading.current.has(kind)) {
            return
        }
        reading.current.add(kind)
        // A read that failed is not held: it is asked for again the next time the reader writes.
        getProjectProperties(projectId, kind)
            .then(read => setDictionaries(held => ({ ...held, [kind]: read })))
            .catch(() => undefined)
            .finally(() => reading.current.delete(kind))
    }, [editing, projectId, kind, dictionaries])

    const definitionOf = useCallback(
        (name: string) => dictionary.find(property => property.name === name),
        [dictionary]
    )

    /** The properties on screen, group by group: what the table says, with what the reader wrote over it. */
    const groups = useMemo(() => {
        const shown = (details?.groups ?? []).map(group => ({
            name: group.name,
            properties: group.properties
                .filter(property => draft[property.name] !== null)
                .map((property): TablePropertyDetail => ({
                    ...property,
                    value: property.name in draft ? draft[property.name] ?? '' : property.value,
                })),
        })).filter(group => group.properties.length > 0)
        // A property the reader added stands in the group the dictionary gives it, with the ones already there.
        const known = new Set((details?.groups ?? []).flatMap(group => group.properties.map(one => one.name)))
        for (const name of Object.keys(draft)) {
            const definition = definitionOf(name)
            if (known.has(name) || draft[name] === null || !definition) {
                continue
            }
            const row: TablePropertyDetail = {
                name,
                displayName: definition.displayName,
                value: draft[name] ?? '',
            }
            const group = shown.find(candidate => candidate.name === definition.group)
            if (group) {
                group.properties.push(row)
            } else {
                shown.push({ name: definition.group, properties: [row] })
            }
        }
        return shown
    }, [details, draft, definitionOf])

    /** The properties the table may still be given, less the ones the reader has already added. */
    const offered = useMemo(
        () => toPropertyGroups(dictionary.filter(property =>
            (details?.available ?? []).includes(property.name) && !(property.name in draft))),
        [dictionary, details, draft]
    )

    /**
     * Whether the reader wrote the property a value it does not accept, such as a Datatype Package with a word Java
     * reserves. Such a value is marked and keeps the properties from being saved. A blank one takes the property away.
     */
    const rejected = (name: string) => {
        const value = draft[name]
        return !!value?.trim() && !isValidPropertyValue(definitionOf(name), value)
    }

    const save = async () => {
        if (tableId === null) {
            return
        }
        // Only what the reader touched is sent: the table keeps every property this panel was not asked about.
        const written = Object.entries(draft).map(([name, value]) => ({ name, value }))
        setSaving(true)
        try {
            // Whatever else of the table is waiting to be written goes first, and says where to write these:
            // the properties are rows of the same table, and writing them may move it.
            const cells = beforeSave === undefined ? { tableId, changed: false } : await beforeSave()
            if (cells === null) {
                return
            }
            const table = await updateTableProperties(projectId, cells.tableId, written, moduleName,
                cells.changed ? undefined : version)
            if (table !== null) {
                setEditing(false)
                setDraft({})
                onSaved?.(table)
            } else if (cells.changed) {
                // The properties were refused, but the cells are written and may have renamed the table. The screen
                // reads it again, under the id it now has, and the properties stay here to be saved again.
                following.current = cells.tableId
                onSaved?.(cells.tableId)
            }
        } finally {
            setSaving(false)
        }
    }

    const cancel = () => {
        setEditing(false)
        setDraft({})
    }

    /** A value as the reader reads it: a date in the formats of the reader, anything else as it is written. */
    const shownValue = (property: TablePropertyDetail) => definitionOf(property.name)?.type === 'date'
        ? formatLocalDateTime(property.value)
        : property.value

    /** One property as it is written: the editor its own type asks for, and the way to take it away. */
    const written = (property: TablePropertyDetail) => (
        <div className={styles.value} data-testid={`table-details-${property.name}`}>
            <PropertyValueInput
                aria-label={property.displayName}
                data-testid={`table-details-input-${property.name}`}
                definition={definitionOf(property.name)}
                onChange={value => setDraft(current => ({ ...current, [property.name]: String(value) }))}
                placeholder={property.displayName}
                status={rejected(property.name) ? 'error' : ''}
                value={property.value}
            />
            <Tooltip title={t('browser.module.details_remove')}>
                <Button
                    aria-label={t('browser.module.details_remove')}
                    className={styles.source}
                    data-testid={`table-details-remove-${property.name}`}
                    icon={<DeleteOutlined />}
                    onClick={() => setDraft(current => ({ ...current, [property.name]: null }))}
                    size="small"
                    type="text"
                />
            </Tooltip>
        </div>
    )

    if (!open) {
        return (
            <aside className={styles.panel} data-testid="table-details" style={{ width: FOLDED_WIDTH }}>
                <PanelSpine
                    name={t('browser.module.details')}
                    onUnfold={() => setOpen(true)}
                    side="right"
                    testId="table-details-expand"
                />
            </aside>
        )
    }

    return (
        <aside className={styles.panel} data-testid="table-details" style={{ width }}>
            <ResizeHandle edge="left" onPointerDown={startResize} testId="table-details-resizer" />
            <div className={styles.header}>
                <span className={styles.title}>{t('browser.module.details')}</span>
                {canWrite && details?.canEditProperties && !editing && (
                    <Tooltip title={t('browser.module.details_edit')}>
                        <Button
                            aria-label={t('browser.module.details_edit')}
                            data-testid="table-details-edit"
                            icon={<EditOutlined />}
                            onClick={() => (confirmWrite ?? (write => write()))(() => setEditing(true))}
                            size="small"
                            type="text"
                        />
                    </Tooltip>
                )}
                <FoldRailButton onFold={() => setOpen(false)} side="right" testId="table-details" />
            </div>
            <div className={styles.body} data-testid="table-details-body">
                {loading && <Skeleton active title data-testid="table-details-loading" paragraph={{ rows: 4 }} />}
                {!loading && !failed && (details === null || groups.length === 0) && !editing && (
                    <Empty
                        data-testid="table-details-empty"
                        description={t('browser.module.details_none')}
                        image={Empty.PRESENTED_IMAGE_SIMPLE}
                    />
                )}
                {!loading && groups.map(group => (
                    <Descriptions
                        key={group.name}
                        bordered
                        className={styles.group}
                        column={1}
                        data-testid={`table-details-group-${group.name}`}
                        size="small"
                        styles={cellStyles}
                        title={group.name}
                        items={group.properties.map(property => ({
                            key: property.name,
                            label: (
                                <span className={property.inheritedFrom ? styles.inherited : undefined}>
                                    {property.displayName}
                                </span>
                            ),
                            children: editing
                                ? written(property)
                                : (
                                    <div className={styles.value} data-testid={`table-details-${property.name}`}>
                                        <span className={property.inheritedFrom ? styles.inherited : undefined}>
                                            {shownValue(property)}
                                        </span>
                                        {property.inheritedFrom && (
                                            <Tooltip title={inheritedTitle(property.inheritedFrom, t)}>
                                                <Button
                                                    aria-label={inheritedTitle(property.inheritedFrom, t)}
                                                    className={styles.source}
                                                    data-testid={`table-details-source-${property.name}`}
                                                    disabled={!property.inheritedTableId}
                                                    icon={<ArrowUpOutlined />}
                                                    size="small"
                                                    type="text"
                                                    onClick={() => property.inheritedTableId
                                                        && onOpenTable(property.inheritedTableId)}
                                                />
                                            </Tooltip>
                                        )}
                                    </div>
                                ),
                        }))}
                    />
                ))}
                {editing && (
                    <Select
                        className={styles.add}
                        data-testid="table-details-add"
                        options={offered}
                        placeholder={t('browser.module.details_add')}
                        showSearch={PROPERTY_SEARCH}
                        size="small"
                        value={null}
                        onChange={(name: string) => setDraft(current => ({
                            ...current,
                            [name]: String(initialPropertyValue(definitionOf(name))),
                        }))}
                    />
                )}
            </div>
            {editing && (
                <div className={styles.actions}>
                    <Space size="small">
                        <Button data-testid="table-details-cancel" disabled={saving} onClick={cancel} size="small">
                            {t('browser.module.details_cancel')}
                        </Button>
                        <Button
                            data-testid="table-details-save"
                            disabled={Object.keys(draft).length === 0 || Object.keys(draft).some(rejected)}
                            loading={saving}
                            onClick={save}
                            size="small"
                            type="primary"
                        >
                            {t('browser.module.details_save')}
                        </Button>
                    </Space>
                </div>
            )}
        </aside>
    )
}

/** Says which properties table a value was inherited from, so the reader knows what the arrow opens. */
const inheritedTitle = (level: PropertyInheritance, t: (key: string) => string): string =>
    t(`browser.module.details_inherited_${level}`)
