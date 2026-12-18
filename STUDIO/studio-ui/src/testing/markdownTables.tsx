import type { ReactElement } from 'react'
import { SystemContext } from '../contexts/SystemContext'

/**
 * Draws a screen on a server whose administrator turned the experimental Markdown tables on, so a table may be
 * created and copied into Markdown files.
 *
 * @author Yury Molchan
 */
export const withMarkdownTables = (ui: ReactElement) => (
    <SystemContext.Provider
        value={{
            isExternalAuthSystem: false,
            isUserManagementEnabled: false,
            isGroupsManagementEnabled: false,
            isPersonalAccessTokenEnabled: false,
            isAuditLogEnabled: false,
            isMarkdownTablesEnabled: true,
        }}
    >
        {ui}
    </SystemContext.Provider>
)
