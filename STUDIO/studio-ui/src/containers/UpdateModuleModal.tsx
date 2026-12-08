import React, { useCallback } from 'react'
import { useTranslation } from 'react-i18next'
import { useGlobalEvents } from 'hooks'
import { WORKBOOK_EXTENSIONS } from 'utils/workbooks'
import { UpdateFileModal } from './projects/UpdateFileModal'

/**
 * Detail passed by the editor via the {@code openUpdateModuleModal} event.
 */
export interface UpdateModuleModalDetail {
    projectId: string
    /** Project-relative path of the module's rules file, e.g. "rules/Main.xlsx". */
    modulePath: string
    /** Runs after a successful upload, e.g. to reload the editor page. */
    onSuccess?: () => void
}

/**
 * Replaces the open module's rules file. It is the shared update dialog restricted to Excel files, mounted
 * once in {@link DefaultLayout} and opened by the editor.
 *
 * @example globalThis.dispatchEvent(new CustomEvent('openUpdateModuleModal', {detail: {projectId, modulePath}}))
 */
export const UpdateModuleModal: React.FC = () => {
    const { t } = useTranslation()
    const { detail } = useGlobalEvents<UpdateModuleModalDetail>('openUpdateModuleModal')

    const close = useCallback(() => {
        globalThis.dispatchEvent(new CustomEvent('openUpdateModuleModal', { detail: null }))
    }, [])

    const open = !!(detail && Object.keys(detail).length > 0)
    if (!detail) {
        return null
    }

    return (
        <UpdateFileModal
            extensions={[...WORKBOOK_EXTENSIONS]}
            onClose={close}
            onUpdated={() => detail.onSuccess?.()}
            open={open}
            path={detail.modulePath}
            projectId={detail.projectId}
            title={t('project:update_module_modal.title')}
        />
    )
}
