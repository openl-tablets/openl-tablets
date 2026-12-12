import { useState } from 'react'
import { App } from 'antd'
import { errorMessage } from '../../utils/errorMessage'
import { EmptyError } from '../../services/apiCall'

/**
 * Runs the action of a dialog that changes the files of a project.
 *
 * The dialog is busy while the action runs, and a second run is not started meanwhile. Once the action is done its
 * outcome is told and the dialog closes. An action that failed is reported under the given title and leaves the
 * dialog open, so it can be asked for again. An expired session is not reported: the sign-in prompt answers it.
 *
 * @param onClose closes the dialog
 */
export const useFileAction = (onClose: () => void) => {
    const { notification } = App.useApp()
    const [busy, setBusy] = useState(false)

    /**
     * @param action   what the dialog does
     * @param done     told once the action is done, before the dialog closes
     * @param failed   the title a failure is reported under
     * @param onFailed told the failure after it is reported
     */
    const run = async (
        action: () => Promise<unknown>,
        done: () => void,
        failed: string,
        onFailed?: (error: unknown) => void
    ) => {
        if (busy) {
            return
        }
        setBusy(true)
        try {
            await action()
            done()
            onClose()
        } catch (error) {
            if (!(error instanceof EmptyError)) {
                notification.error({ title: failed, description: errorMessage(error) })
            }
            onFailed?.(error)
        } finally {
            setBusy(false)
        }
    }

    return { busy, run }
}
