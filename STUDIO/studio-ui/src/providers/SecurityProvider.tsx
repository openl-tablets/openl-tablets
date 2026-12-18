import { FC, PropsWithChildren, useEffect, useMemo, useState } from 'react'
import { SystemContext, PermissionContext } from '../contexts'
import { apiCall } from '../services'
import { OpenlInfo, SystemSettings } from '../types/system'
import { SystemUserMode } from '../constants/system'
import { useUserStore } from 'store'

/**
 * Tells the screens what the system is set up to do and whether the user administers it.
 *
 * The settings are read again whenever the profile of the user is: what a user may see of them follows the profile.
 * A read again that fails keeps the settings read before, and a read for an earlier profile that answers late is
 * dropped.
 */
export const SecurityProvider: FC<PropsWithChildren> = ({ children }) => {
    const { userProfile } = useUserStore()
    const [systemSettings, setSystemSettings] = useState<SystemSettings>()
    const [openlInfo, setOpenlInfo] = useState<OpenlInfo>()

    useEffect(() => {
        // A failed read resolves nothing, and leaves what an earlier read found. A read made for the profile before
        // answers what that profile may see, so it is dropped once the profile has changed.
        let current = true
        const keep = <T,>(set: (value: T) => void) => (value: T | undefined) => {
            if (current && value !== undefined) {
                set(value)
            }
        }
        void apiCall('/public/info/openl.json').then(keep(setOpenlInfo))
        void apiCall('/settings').then(keep(setSystemSettings))
        return () => {
            current = false
        }
    }, [userProfile])

    const system = useMemo(() => {
        const features = systemSettings?.supportedFeatures
        return {
            systemSettings,
            isExternalAuthSystem: systemSettings?.userMode === SystemUserMode.EXTERNAL,
            isUserManagementEnabled: features?.userManagement || false,
            isGroupsManagementEnabled: features?.groupsManagement || false,
            isPersonalAccessTokenEnabled: features?.personalAccessToken || false,
            isAuditLogEnabled: features?.auditLog || false,
            isMarkdownTablesEnabled: features?.markdownTables || false,
            openlInfo,
            // A snapshot is told from the others of its version by its build number.
            appVersion: (openlInfo?.['openl.version'] || '')
                .replace('-SNAPSHOT', `-${openlInfo?.['openl.build.number'] || ''}`),
        }
    }, [systemSettings, openlInfo])

    const isAdministrator = !!userProfile?.administrator
    const permission = useMemo(() => ({ hasAdminPermission: () => isAdministrator }), [isAdministrator])

    return (
        <SystemContext.Provider value={system}>
            <PermissionContext.Provider value={permission}>
                {children}
            </PermissionContext.Provider>
        </SystemContext.Provider>
    )
}
