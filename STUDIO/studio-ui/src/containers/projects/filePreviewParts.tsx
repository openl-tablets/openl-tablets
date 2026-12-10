import { useEffect, useMemo, useRef, useState } from 'react'
import { errorMessage as message } from '../../utils/errorMessage'
import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import { App, Button, Space, type MenuProps } from 'antd'
import {
    CopyOutlined,
    DeleteOutlined,
    DownloadOutlined,
    DragOutlined,
    FileTextOutlined,
    FontColorsOutlined,
    TableOutlined,
    UploadOutlined,
} from '@ant-design/icons'
import { getFileContent } from '../../services/files'
import type { ProjectStatusDetailedMessage, ProjectCompileStatus } from '../../services/projectStatus'
import { isMarkdownPath } from '../../utils/workbooks'
import { kindOf, TEXT_PREVIEW_LIMIT } from '../../utils/fileFormats'
import { useSharedStyles } from './sharedStyles'
import { trimTrailingSlashes } from './projectPaths'
import { useMessageFileProblems } from './useMessageFileProblems'
import type { EditorProblem } from './CodeEditor'
import { useStyles } from './FilePreviewPane.styles'

/**
 * Whether the messages of a compilation are those of a module: the compilation is over, so every message of it is told,
 * and it compiled the module, the one opened or the whole project.
 */
const isCompiled = (status: ProjectCompileStatus | null | undefined, module: string): boolean =>
    status !== null && status !== undefined && status.compileState !== 'idle' && status.compileState !== 'compiling'
    && (status.compilation?.modules?.compiledModules ?? []).includes(module)

/**
 * Where the compilation found a Markdown file breaking the format, each at the place of the file it is in, whether the
 * message names a cell of the table or a line of the file.
 */
const formatProblemsOf = (messages: readonly ProjectStatusDetailedMessage[], path: string): EditorProblem[] =>
    messages.flatMap(({ location, summary, severity }) => {
        if (location === undefined || location.type === 'localization' || location.path !== path) {
            return []
        }
        const told = { message: summary, severity: severity === 'ERROR' ? 'error' as const : 'warning' as const }
        return (location.places ?? []).map(place => ({ ...told, place }))
    })

/**
 * The module whose table a Markdown file holds: the module of the folder the file is in, at any depth.
 *
 * <p>A Markdown file of no module folder holds no table: it is documentation.
 */
const tableModuleOf = (modules: Record<string, string>, path: string): string | undefined => {
    const folder = Object.keys(modules)
        .filter(modulePath => path.startsWith(`${trimTrailingSlashes(modulePath)}/`))
        .sort((a, b) => b.length - a.length)[0]
    return folder === undefined ? undefined : modules[folder]
}

/**
 * The text of the file a selection names, re-read whenever the selection or the project reloads.
 *
 * <p>A reload that names what it touched and left the open file alone keeps what is on screen. A re-read
 * that brings back something other than what was last read says so, since someone else wrote the file.
 */
export const useFileText = (selection: FileSelection, editable: boolean, changedFiles: string[] | null, t: TFunction) => {
    const { notification } = App.useApp()
    const [content, setContent] = useState('')
    const [original, setOriginal] = useState('')
    // The file the text read belongs to, as `project|path`: the selection names another while its text is read.
    const [readFor, setReadFor] = useState<string | null>(null)
    const [loading, setLoading] = useState(false)
    const [error, setError] = useState<string | null>(null)
    // What the last fetch brought for which file — read to tell a re-read that changed the file
    // (worth telling the user about) from a first open or a switch to another file.
    const lastLoaded = useRef<{ key: string, text: string } | null>(null)
    // The toast reads `t` through a ref: a re-bound translator must not re-download the open file.
    const tRef = useRef(t)
    tRef.current = t
    // Rides a ref: the list always belongs to the reload that bumped the token, never re-runs the effect.
    const changedFilesRef = useRef(changedFiles)
    changedFilesRef.current = changedFiles
    const { path, projectId, reloadToken } = selection

    useEffect(() => {
        if (!path || !editable) {
            // Nothing is read for it, so nothing is remembered as read: a file opened again after this one
            // would otherwise be taken for the one already on screen and left empty.
            lastLoaded.current = null
            setContent('')
            setOriginal('')
            setReadFor(null)
            setLoading(false)
            setError(null)
            return
        }
        const touched = changedFilesRef.current
        const key = `${projectId}|${path}`
        if (touched !== null && lastLoaded.current?.key === key && !coversFile(touched, path)) {
            return
        }
        let cancelled = false
        setLoading(true)
        setError(null)
        getFileContent(projectId, path)
            .then(text => {
                if (cancelled) {
                    return
                }
                setContent(text)
                setOriginal(text)
                setReadFor(key)
                announceOtherWriter(notification, lastLoaded.current, key, text, path, tRef.current)
                lastLoaded.current = { key, text }
            })
            .catch(e => {
                if (cancelled) {
                    return
                }
                // The text of the file shown before is not this one's: left on screen, a save would write it here.
                setContent('')
                setOriginal('')
                setReadFor(null)
                setError(message(e))
            })
            .finally(() => { if (!cancelled) setLoading(false) })
        return () => { cancelled = true }
    }, [projectId, path, editable, reloadToken, notification])

    /** Takes what was just written as what the file now holds, so the re-read after it is no news. */
    const markSaved = (text: string) => {
        setOriginal(text)
        lastLoaded.current = { key: `${projectId}|${path}`, text }
    }

    // The text read of the file the selection names, or null while it is read: until then the text is another file's.
    const originalOfSelection = readFor === `${projectId}|${path}` ? original : null

    return { content, setContent, original, originalOfSelection, loading, error, setError, markSaved }
}

/** Says that the file changed under the reader, when the re-read brought back something else. */
const announceOtherWriter = (
    notification: ReturnType<typeof App.useApp>['notification'],
    last: { key: string, text: string } | null,
    key: string,
    text: string,
    path: string,
    t: TFunction
) => {
    if (last?.key === key && last.text !== text) {
        notification.info({ title: t('browser.live_file_synced', { name: path.split('/').pop() }) })
    }
}

/** True when one of the changed paths is the file itself or a folder above it. */
const coversFile = (changed: string[], filePath: string): boolean =>
    changed.some(entry => filePath === entry || filePath.startsWith(`${entry}/`))

export interface FileSelection {
    projectId: string
    repositoryId: string
    projectName: string
    branch: string | null
    path: string | null
    reloadToken: number | undefined
}

/** Whether the pane is already on the file the screen is asking for, in the branch and revision it asks for. */
export const sameSelection = (one: FileSelection, other: FileSelection) =>
    one.branch === other.branch
    && one.path === other.path
    && one.projectId === other.projectId
    && one.projectName === other.projectName
    && one.reloadToken === other.reloadToken
    && one.repositoryId === other.repositoryId

/** What the file menu offers, which is what the reader may do to the project. */
export const fileMenuItems = (
    canWrite: boolean,
    canDelete: boolean,
    t: (key: string) => string
): NonNullable<MenuProps['items']> => [
    ...(canWrite ? [
        { key: 'rename', icon: <FontColorsOutlined />, label: t('browser.files.rename') },
        { key: 'move', icon: <DragOutlined />, label: t('browser.files.move') },
        { key: 'update', icon: <UploadOutlined />, label: t('browser.files.update') },
        { key: 'copy', icon: <CopyOutlined />, label: t('browser.files.copy') },
    ] : []),
    ...(canDelete
        ? [{ key: 'delete', danger: true, icon: <DeleteOutlined />, label: t('browser.files.delete') }]
        : []),
]

/**
 * What the pane does with a localization file: its text is marked where the server finds something wrong in it, which
 * the server checks for a project it holds open.
 *
 * @param path       the file on screen
 * @param checkable  whether the file is read as text of an open project
 */
const messageFileOf = (path: string | null, checkable: boolean) => ({
    checked: checkable ? path : null,
})

/**
 * The module of a Markdown file of a module folder, which holds a table; none for any other file.
 */
export const markdownTableModuleOf = (modules: Record<string, string>, path: string | null): string | undefined =>
    path && isMarkdownPath(path) ? tableModuleOf(modules, path) : undefined

/**
 * Where the text of a file is marked as wrong. A localization file is checked by the server for a project it holds
 * open. A Markdown file of a module folder holds a table: the compilation of its module tells where the file breaks
 * the format. Until the module is compiled, nothing is known about it, so nothing is marked.
 */
export const useFileProblems = (
    selection: FileSelection,
    editable: boolean,
    projectOpened: boolean,
    originalOfSelection: string | null,
    modules: Record<string, string>,
    compileStatus: ProjectCompileStatus | null | undefined
): EditorProblem[] | undefined => {
    const { path } = selection
    const messageFile = messageFileOf(path, editable && projectOpened)
    const messageProblems = useMessageFileProblems(selection.projectId, messageFile.checked, originalOfSelection)
    const formatModule = editable ? markdownTableModuleOf(modules, path) : undefined
    const formatChecked = formatModule !== undefined && isCompiled(compileStatus, formatModule)
    const formatProblems = useMemo(
        () => (formatChecked && path
            ? formatProblemsOf(compileStatus?.compilation?.messages?.items ?? [], path)
            : undefined),
        [path, compileStatus, formatChecked]
    )
    return messageProblems ?? formatProblems
}

/**
 * What the pane shows for a file it cannot show as text: a workbook the project declares as a module is read in the
 * editor, any other file is downloaded. A file of a format not known says so, and a small one may be read as text.
 */
/**
 * How the pane shows the file at a path: as text, which it may edit, as a picture, or as bytes to download.
 *
 * A file of a format not known is shown as a binary file, unless the reader asked to read it as text. That is offered
 * only while the file is small: a large one is most likely not text at all.
 */
export const fileViewOf = (path: string | null, asTextPath: string | null, size: number | undefined) => {
    const kind = path ? kindOf(path) : undefined
    return {
        kind,
        editable: !!path && (kind === 'text' || asTextPath === path),
        image: kind === 'image',
        readableAsText: kind === undefined && size !== undefined && size < TEXT_PREVIEW_LIMIT,
    }
}

export const BinaryFilePlaceholder = ({ module, unknown, onDownload, onOpenAsText, onOpenModule }: {
    module: string | undefined
    unknown: boolean
    onDownload: () => void
    /** Reads the file as text; absent where the file is too large for that or its format is known. */
    onOpenAsText: (() => void) | undefined
    onOpenModule: ((module: string) => void) | undefined
}) => {
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const formatHint = unknown ? 'browser.files.unknown_hint' : 'browser.files.binary_hint'
    const hint = module ? 'browser.files.module_hint' : formatHint
    return (
        <div className={shared.panePlaceholder} data-testid="file-preview-binary">
            <span>{t(hint)}</span>
            {module ? (
                <Button
                    data-testid="file-open-module"
                    icon={<TableOutlined />}
                    onClick={() => onOpenModule?.(module)}
                    type="primary"
                >
                    {t('browser.files.open_in_editor')}
                </Button>
            ) : (
                <Space>
                    <Button icon={<DownloadOutlined />} onClick={onDownload}>
                        {t('browser.files.download')}
                    </Button>
                    {onOpenAsText && (
                        <Button data-testid="file-open-as-text" icon={<FileTextOutlined />} onClick={onOpenAsText}>
                            {t('browser.files.open_as_text')}
                        </Button>
                    )}
                </Space>
            )}
        </div>
    )
}

/** A picture of the project drawn in the pane; one the browser cannot draw is offered as a download instead. */
export const ImageView = ({ name, url, onDownload }: { name: string, url: string, onDownload: () => void }) => {
    const { t } = useTranslation('repository')
    const { styles: shared } = useSharedStyles()
    const { styles } = useStyles()
    const [failedUrl, setFailedUrl] = useState<string | null>(null)
    if (failedUrl === url) {
        return (
            <div className={shared.panePlaceholder} data-testid="file-preview-image-failed">
                <span>{t('browser.files.image_failed')}</span>
                <Button icon={<DownloadOutlined />} onClick={onDownload}>{t('browser.files.download')}</Button>
            </div>
        )
    }
    return (
        <div className={styles.image}>
            <img alt={name} data-testid="file-preview-image" onError={() => setFailedUrl(url)} src={url} />
        </div>
    )
}
