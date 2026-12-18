import { createContext } from 'react'
import { OpenlInfo, SystemSettings } from '../types/system'

type SystemContextType = {
    systemSettings?: SystemSettings | undefined
    openlInfo?: OpenlInfo | undefined
    appVersion?: string | undefined
    isExternalAuthSystem: boolean
    isUserManagementEnabled: boolean
    isGroupsManagementEnabled: boolean
    isPersonalAccessTokenEnabled: boolean
    isAuditLogEnabled: boolean
    /** Whether a table may be created or copied into Markdown files, an experimental feature off by default. */
    isMarkdownTablesEnabled?: boolean
}

export const SystemContext = createContext<SystemContextType>({
    isExternalAuthSystem: false,
    isUserManagementEnabled: false,
    isGroupsManagementEnabled: false,
    isPersonalAccessTokenEnabled: false,
    isAuditLogEnabled: false,
    isMarkdownTablesEnabled: false,
})
