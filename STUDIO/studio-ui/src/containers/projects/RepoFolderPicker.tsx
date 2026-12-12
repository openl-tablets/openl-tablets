import { useCallback, useEffect, useState, type Key } from 'react'
import { App, type TreeDataNode } from 'antd'
import { errorMessage } from '../../utils/errorMessage'
import { fileName } from '../../utils/fileFormats'
import { listRepoFolders } from '../../services/repositories'
import { EmptyError } from '../../services/apiCall'
import type { FsNode } from '../../types/files'
import { FolderPickerDialog, useFolderNode } from './FolderPickerDialog'

/** Return a copy of the tree with freshly loaded children attached under the node with the given key. */
export const attachChildren = (nodes: TreeDataNode[], key: Key, children: TreeDataNode[]): TreeDataNode[] =>
    nodes.map(node => {
        if (node.key === key) {
            return { ...node, children }
        }
        if (node.children) {
            return { ...node, children: attachChildren(node.children, key, children) }
        }
        return node
    })

interface RepoFolderPickerProps {
    /** Whether the picker dialog is open. */
    open: boolean
    /** Design repository whose folders are browsed. */
    repositoryId: string
    /** Called with the repository-relative path of the picked folder. */
    onSelect: (path: string) => void
    /** Called when the dialog is dismissed or a folder is picked. */
    onClose: () => void
}

/**
 * The folders of a design repository, loaded one level at a time as the user expands them, so the picker
 * stays responsive on very large repositories.
 */
export const RepoFolderPicker = ({ open, repositoryId, onSelect, onClose }: RepoFolderPickerProps) => {
    const { notification } = App.useApp()
    const folderNode = useFolderNode()
    // null while the root level is loading; an array (possibly empty) once loaded.
    const [treeData, setTreeData] = useState<TreeDataNode[] | null>(null)

    const toNode = useCallback((folder: FsNode) => folderNode(folder.path, fileName(folder.path)), [folderNode])
    // An expired session is answered by the sign-in prompt; its error has no message, so a toast would be blank.
    const reportFailure = useCallback((error: unknown) => {
        if (!(error instanceof EmptyError)) {
            notification.error({ title: errorMessage(error) })
        }
    }, [notification])


    const loadChildren = useCallback(async (node: TreeDataNode) => {
        try {
            const folders = await listRepoFolders(repositoryId, String(node.key))
            setTreeData(prev => attachChildren(prev ?? [], node.key, folders.map(toNode)))
        } catch (e) {
            setTreeData(prev => attachChildren(prev ?? [], node.key, []))
            reportFailure(e)
        }
    }, [repositoryId, reportFailure, toNode])

    // The root level of the repository shown; a read for one shown before is dropped.
    useEffect(() => {
        if (!open) {
            return undefined
        }
        let cancelled = false
        setTreeData(null)
        listRepoFolders(repositoryId)
            .then(folders => {
                if (!cancelled) {
                    setTreeData(folders.map(toNode))
                }
            })
            .catch((e: unknown) => {
                if (!cancelled) {
                    setTreeData([])
                    reportFailure(e)
                }
            })
        return () => { cancelled = true }
    }, [open, repositoryId, reportFailure, toNode])

    return (
        <FolderPickerDialog
            data-testid="repo-folder-tree"
            loadData={loadChildren}
            onClose={onClose}
            onSelect={onSelect}
            open={open}
            treeData={treeData}
        />
    )
}
