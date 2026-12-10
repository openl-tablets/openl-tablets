import { lazy, Suspense, useEffect, useState } from 'react'
import { errorMessage as message } from '../../utils/errorMessage'
import { useTranslation } from 'react-i18next'
import { useBlocker } from 'react-router'
import { App, Alert, Button, Dropdown, Modal, Skeleton, Space, Tag, type MenuProps } from 'antd'
import {
    CloseOutlined,
    DownloadOutlined,
    EditOutlined,
    ExportOutlined,
    FolderOpenOutlined,
    MoreOutlined,
    SaveOutlined,
    TableOutlined,
    TranslationOutlined,
} from '@ant-design/icons'
import {
    downloadFile,
    fileContentUrl,
    updateFileContent,
} from '../../services/files'
import { isMessageFilePath } from '../../services/localization'
import type { ProjectCompileStatus } from '../../services/projectStatus'
import { searchTables } from '../../services/modules'
import { openImageWindow } from '../../utils/openImageWindow'
import { useSharedStyles } from './sharedStyles'
import { basename } from './projectPaths'
import { CopyFileModal } from './CopyFileModal'
import { DeleteFileModal } from './DeleteFileModal'
import { MoveFileModal } from './MoveFileModal'
import { UpdateFileModal } from './UpdateFileModal'
import { useStyles } from './FilePreviewPane.styles'
import {
    useFileText,
    type FileSelection,
    sameSelection,
    fileMenuItems,
    markdownTableModuleOf,
    useFileProblems,
    fileViewOf,
    BinaryFilePlaceholder,
    ImageView,
} from './filePreviewParts'

// The code editor pulls in CodeMirror; load it only when a text file is actually opened.
const CodeEditor = lazy(() => import('./CodeEditor').then(module => ({ default: module.CodeEditor })))

interface FilePreviewPaneProps {
    projectId: string
    /** Folders of the project, offered as the destination when copying. */
    folders: string[]
    repositoryId: string
    projectName: string
    branch?: string | null
    path: string | null
    /** The size of the file in bytes, when the tree has read it: a small file of an unknown format may be read as text. */
    size?: number | undefined
    /** The line of the file to show the cursor at, counted from 1: the one a compilation message points to. */
    line?: number | undefined
    canWrite: boolean
    canDelete: boolean
    /**
     * Whether deleting the file at a path leaves the project with no files while the user may not delete the project:
     * the delete dialog warns about it. Asked about the file the dialog deletes, once it is open.
     */
    leavesProjectEmpty?: (path: string) => boolean
    onChanged: () => void
    onDeleted: () => void
    /** The open file was renamed or moved: follow it to its new path so the pane does not 404 on the old one. */
    onMoved: (newPath: string) => void
    /** Bumped when the project reloads (save, close, …), forcing content to refetch and edit mode to reset. */
    reloadToken?: number
    /**
     * The files the reload behind the current token is known to cover — a folder stands for anything
     * under it. When the open file is not among them, its content is not re-fetched; null means the
     * change may have touched anything.
     */
    changedFiles?: string[] | null
    /** The name of the module each workbook of the project is, indexed by the file's path. */
    modules?: Record<string, string>
    /** Opens the module the file is, in the editor. */
    onOpenModule?: (moduleName: string) => void
    /** Opens the messages of the project, for a localization file, on the Localization screen. */
    onOpenLocalization?: (() => void) | undefined
    /**
     * Whether the project is open: only the files of an open project are checked, as the check reads the copy of the
     * project in the workspace and refuses a closed one. Every caller tells it from the status of the project.
     */
    projectOpened: boolean
    /** Opens a table of a module in the editor: the one a Markdown file of a module folder holds. */
    onOpenTable?: (moduleName: string, tableId: string) => void
    /**
     * The compilation status of the project: its messages tell where a Markdown file of a module folder breaks the
     * format, once the module of the file is compiled. Absent while the project is not compiled.
     */
    compileStatus?: ProjectCompileStatus | null | undefined
}

/**
 * What a project page shows for a file picked in the projects tree. Text files open read-only in a
 * syntax-highlighted viewer; the pencil switches to an editable view with save and cancel. Binary files
 * (e.g. .xlsx) offer a download. File-level actions live here, grouped in one button bar, rather than on
 * each tree row.
 */
export const FilePreviewPane = ({
    projectId,
    repositoryId,
    projectName,
    branch,
    path,
    size,
    line,
    folders,
    canWrite,
    canDelete,
    leavesProjectEmpty = () => false,
    onChanged,
    onDeleted,
    onMoved,
    reloadToken,
    changedFiles = null,
    modules = {},
    onOpenModule,
    onOpenLocalization,
    onOpenTable,
    projectOpened,
    compileStatus,
}: FilePreviewPaneProps) => {
    const { t } = useTranslation('repository')
    const { notification } = App.useApp()
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    const [activeSelection, setActiveSelection] = useState<FileSelection>({
        branch: branch ?? null,
        path,
        projectId,
        projectName,
        reloadToken,
        repositoryId,
    })
    const [pendingSelection, setPendingSelection] = useState<FileSelection | null>(null)
    const [saving, setSaving] = useState(false)
    const [updating, setUpdating] = useState(false)
    const [copying, setCopying] = useState(false)
    const [moving, setMoving] = useState<'move' | 'rename' | null>(null)
    const [deleting, setDeleting] = useState(false)
    const [editing, setEditing] = useState(false)
    const [openingTable, setOpeningTable] = useState(false)
    // The file of an unknown format the reader asked to read as text; any other file is shown by its format again.
    const [asTextPath, setAsTextPath] = useState<string | null>(null)

    const activePath = activeSelection.path
    const { kind, editable, image, readableAsText } = fileViewOf(activePath, asTextPath, size)
    const { content, setContent, original, originalOfSelection, loading, error, setError, markSaved } =
        useFileText(activeSelection, editable, changedFiles, t)
    const problems = useFileProblems(activeSelection, editable, projectOpened, originalOfSelection, modules,
        compileStatus)
    // A workbook the project declares as a module is opened in the editor rather than exported to be read.
    const openableModule = activePath && onOpenModule ? modules[activePath] : undefined
    // A localization file is read with the other languages on the Localization screen, besides as text here.
    const openableMessages = !!activePath && onOpenLocalization !== undefined && isMessageFilePath(activePath)
    // A Markdown file of a module folder is a table, which the editor shows as any table of a workbook.
    const tableModule = onOpenTable ? markdownTableModuleOf(modules, activePath) : undefined
    const dirty = content !== original
    const incomingSelection: FileSelection = {
        branch: branch ?? null,
        path,
        projectId,
        projectName,
        reloadToken,
        repositoryId,
    }

    // The file the screen asks for is taken up at once, unless what is on screen has unsaved changes: that
    // one waits until the reader says whether to keep it or let it go.
    useEffect(() => {
        if (sameSelection(activeSelection, incomingSelection)) {
            return
        }
        if (dirty) {
            setPendingSelection(incomingSelection)
            return
        }
        setPendingSelection(null)
        setActiveSelection(incomingSelection)
        // The incoming selection is built from these on every render, so they are what it changes with; the
        // object itself is new each time and would run this effect — and set state from it — for ever.
    }, [activeSelection, branch, dirty, path, projectId, projectName, reloadToken, repositoryId])

    // A draft not saved lives in this pane alone, which goes when the page shows anything else: another file, a folder,
    // a tab, another screen or project. The reader is asked first, and before closing the page.
    const leaving = useBlocker(({ currentLocation, nextLocation }) => dirty
        && (currentLocation.pathname !== nextLocation.pathname
            || new URLSearchParams(currentLocation.search).get('file') !== new URLSearchParams(nextLocation.search).get('file')))
    useEffect(() => {
        if (!dirty) {
            return undefined
        }
        const ask = (event: BeforeUnloadEvent) => event.preventDefault()
        window.addEventListener('beforeunload', ask)
        return () => window.removeEventListener('beforeunload', ask)
    }, [dirty])

    // A newly accepted file — or a project reload (save/close) — returns the pane to read-only view.
    useEffect(() => {
        setEditing(false)
        setError(null)
    }, [activePath, activeSelection.reloadToken])

    const save = async () => {
        if (!activePath) {
            return
        }
        setSaving(true)
        setError(null)
        try {
            await updateFileContent(activeSelection.projectId, activePath, content)
            markSaved(content)
            setEditing(false)
            onChanged()
        } catch (e) {
            setError(message(e))
        } finally {
            setSaving(false)
        }
    }

    const openTable = async () => {
        if (!activePath || !tableModule) {
            return
        }
        setOpeningTable(true)
        setError(null)
        try {
            const tables = await searchTables(activeSelection.projectId, { module: tableModule })
            // A table is known by the file it is written in, named from the root of the workspace
            const table = tables.find(candidate => candidate.file?.endsWith(`/${activePath}`))
            if (table) {
                onOpenTable?.(tableModule, table.id)
            } else {
                notification.info({ title: t('browser.files.no_table', { name: basename(activePath) }) })
            }
        } catch (e) {
            setError(message(e))
        } finally {
            setOpeningTable(false)
        }
    }

    const cancelEdit = () => {
        setContent(original)
        setEditing(false)
        setError(null)
    }

    const keepCurrentFile = () => {
        setPendingSelection(null)
        leaving.reset?.()
    }

    const discardCurrentFile = () => {
        if (leaving.state === 'blocked') {
            // The draft is let go before the way out is taken, so the file or folder it leads to is not asked about again.
            setContent(original)
            leaving.proceed()
            return
        }
        if (pendingSelection) {
            setPendingSelection(null)
            setActiveSelection(pendingSelection)
        }
    }

    if (!activePath) {
        return (
            <div className={shared.paneColumn}>
                <div className={shared.panePlaceholder} data-testid="file-preview-empty">
                    <FolderOpenOutlined />
                    <span>{t('browser.files.select_hint')}</span>
                </div>
            </div>
        )
    }

    // Edit and Export stay to hand; the rarer file actions gather under one menu, as they do elsewhere.
    const menuItems = fileMenuItems(canWrite, canDelete, t)
    const runFromMenu: MenuProps['onClick'] = ({ key }) => {
        const chosen: Record<string, () => void> = {
            rename: () => setMoving('rename'),
            move: () => setMoving('move'),
            update: () => setUpdating(true),
            copy: () => setCopying(true),
            delete: () => setDeleting(true),
        }
        chosen[key]?.()
    }

    const textBadge = editing ? t('browser.files.text_editor') : t('browser.files.text')
    const otherBadge = image ? t('browser.files.image') : t('browser.files.binary')
    const badge = editable ? textBadge : otherBadge
    const imageUrl = fileContentUrl(activeSelection.projectId, activePath, activeSelection.reloadToken)
    const openImage = () => {
        if (!openImageWindow(imageUrl, basename(activePath))) {
            notification.warning({ title: t('browser.files.tab_blocked') })
        }
    }
    const textView = loading
        ? <Skeleton active paragraph={{ rows: 10 }} style={{ padding: 16 }} title={false} />
        : (
            <div className={styles.body}>
                <Suspense fallback={<Skeleton active paragraph={{ rows: 10 }} style={{ padding: 16 }} title={false} />}>
                    <CodeEditor
                        // The line belongs to the file the URL names, not to one still shown while it is left
                        line={activePath === path ? line : undefined}
                        onChange={setContent}
                        path={activePath}
                        problems={problems}
                        readOnly={!editing}
                        value={content}
                    />
                </Suspense>
            </div>
        )

    return (
        <div className={shared.paneColumn} data-testid="file-preview">
            <div className={shared.paneHeader}>
                <span className={cx(shared.valueText, shared.ellipsis, styles.path)}>{activePath}</span>
                <Tag className={styles.badge} data-testid="file-kind">
                    {badge}
                </Tag>
                <Space className={styles.actions}>
                    {editing ? (
                        <>
                            <Button
                                data-testid="file-save"
                                disabled={!dirty}
                                icon={<SaveOutlined />}
                                loading={saving}
                                onClick={save}
                                size="small"
                                type="primary"
                            >
                                {t('browser.editor.save')}
                            </Button>
                            <Button data-testid="file-cancel" icon={<CloseOutlined />} onClick={cancelEdit} size="small">
                                {t('browser.editor.cancel')}
                            </Button>
                        </>
                    ) : (
                        <>
                            {openableMessages && (
                                <Button
                                    data-testid="file-open-localization"
                                    icon={<TranslationOutlined />}
                                    onClick={onOpenLocalization}
                                    size="small"
                                    type="primary"
                                >
                                    {t('browser.files.open_in_editor')}
                                </Button>
                            )}
                            {tableModule && (
                                <Button
                                    data-testid="file-open-table"
                                    icon={<TableOutlined />}
                                    loading={openingTable}
                                    onClick={() => void openTable()}
                                    size="small"
                                    type="primary"
                                >
                                    {t('browser.files.open_in_editor')}
                                </Button>
                            )}
                            {image && (
                                <Button data-testid="file-open-image" icon={<ExportOutlined />} onClick={openImage} size="small">
                                    {t('browser.files.open_in_tab')}
                                </Button>
                            )}
                            {editable && canWrite && originalOfSelection !== null && (
                                <Button data-testid="file-edit" icon={<EditOutlined />} onClick={() => setEditing(true)} size="small">
                                    {t('browser.editor.edit')}
                                </Button>
                            )}
                            <Button
                                data-testid="file-download"
                                icon={<DownloadOutlined />}
                                onClick={() => downloadFile(activeSelection.projectId, activePath)}
                                size="small"
                            >
                                {t('browser.files.download')}
                            </Button>
                            {menuItems.length > 0 && (
                                <Dropdown menu={{ items: menuItems, onClick: runFromMenu }} trigger={['click']}>
                                    <Button
                                        aria-label={t('browser.files.more_actions')}
                                        data-testid="file-actions"
                                        icon={<MoreOutlined />}
                                        size="small"
                                    />
                                </Dropdown>
                            )}
                        </>
                    )}
                </Space>
            </div>
            {error && <Alert showIcon className={styles.error} data-testid="file-preview-error" title={error} type="error" />}
            {/* A problem of the whole file is told over the text: it is about no line of it. */}
            {editable && !loading && problems?.filter(problem => !problem.place).map(problem => (
                <Alert
                    key={problem.message}
                    banner
                    data-testid="file-problem"
                    title={problem.message}
                    type={problem.severity}
                />
            ))}
            {editable && textView}
            {/* A picture is never text to edit. */}
            {image && (
                <ImageView
                    name={basename(activePath)}
                    onDownload={() => downloadFile(activeSelection.projectId, activePath)}
                    url={imageUrl}
                />
            )}
            {!editable && !image && (
                <BinaryFilePlaceholder
                    module={openableModule}
                    onDownload={() => downloadFile(activeSelection.projectId, activePath)}
                    onOpenAsText={readableAsText ? () => setAsTextPath(activePath) : undefined}
                    onOpenModule={onOpenModule}
                    unknown={kind === undefined}
                />
            )}
            <Modal
                destroyOnHidden
                cancelButtonProps={{ 'data-testid': 'file-discard-cancel' }}
                okButtonProps={{ 'data-testid': 'file-discard-confirm' }}
                okText={t('browser.files.discard_changes')}
                onCancel={keepCurrentFile}
                onOk={discardCurrentFile}
                open={pendingSelection !== null || leaving.state === 'blocked'}
                title={t('browser.files.discard_changes_title')}
            >
                {t('browser.files.discard_changes_desc')}
            </Modal>
            {activePath && (
                <CopyFileModal
                    folders={folders}
                    onClose={() => setCopying(false)}
                    onCopied={onChanged}
                    open={copying}
                    path={activePath}
                    projectId={activeSelection.projectId}
                />
            )}
            {activePath && moving && (
                <MoveFileModal
                    open
                    folders={folders}
                    mode={moving}
                    onClose={() => setMoving(null)}
                    onMoved={onMoved}
                    path={activePath}
                    projectId={activeSelection.projectId}
                />
            )}
            {activePath && (
                <DeleteFileModal
                    leavesProjectEmpty={deleting && leavesProjectEmpty(activePath)}
                    onClose={() => setDeleting(false)}
                    onDeleted={onDeleted}
                    open={deleting}
                    path={activePath}
                    projectId={activeSelection.projectId}
                />
            )}
            {activePath && (
                <UpdateFileModal
                    onClose={() => setUpdating(false)}
                    onUpdated={onChanged}
                    open={updating}
                    path={activePath}
                    projectId={activeSelection.projectId}
                    title={t('browser.files.update_title', { name: activePath.split('/').pop() })}
                />
            )}
        </div>
    )
}
