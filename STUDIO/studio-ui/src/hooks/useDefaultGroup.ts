import { useState, useEffect } from 'react'
import { apiCall } from '../services'
import { LOCAL_LOAD_API_OPTIONS } from '../services/apiCall'
import { errorHandler } from '../utils/errorHandling'
import { SystemSettings } from '../types/system'

interface AuthenticationSettingsResponse {
    defaultGroup?: string
}

/**
 * Fetches the default group name from authentication settings.
 * Only fetches when not in Single-User mode (systemSettings?.userMode is truthy).
 * Used on Users and Groups tabs to display the current default group.
 *
 * A failed read is told apart from a default group that is not set (`failed`), and is not reported on screen.
 */
export function useDefaultGroup(systemSettings: SystemSettings | undefined): {
    defaultGroupName: string | undefined
    loading: boolean
    failed: boolean
} {
    const [defaultGroupName, setDefaultGroupName] = useState<string | undefined>(undefined)
    const [loading, setLoading] = useState(false)
    const [failed, setFailed] = useState(false)

    const shouldFetch = Boolean(systemSettings?.userMode)

    useEffect(() => {
        setFailed(false)
        if (!shouldFetch) {
            setDefaultGroupName(undefined)
            setLoading(false)
            return
        }

        let cancelled = false
        setLoading(true)

        apiCall('/admin/settings/authentication', undefined, LOCAL_LOAD_API_OPTIONS)
            .then((response: AuthenticationSettingsResponse) => {
                if (!cancelled) {
                    const name = response?.defaultGroup?.trim()
                    setDefaultGroupName(name && name.length > 0 ? name : undefined)
                }
            })
            .catch((error: unknown) => {
                errorHandler.logError(error, { message: 'Failed to read the default group' })
                if (!cancelled) {
                    setDefaultGroupName(undefined)
                    setFailed(true)
                }
            })
            .finally(() => {
                if (!cancelled) {
                    setLoading(false)
                }
            })

        return () => {
            cancelled = true
        }
    }, [shouldFetch])

    return { defaultGroupName, loading, failed }
}
