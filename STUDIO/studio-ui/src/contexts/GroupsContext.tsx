import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { GroupItem, GroupList } from '../types/group'
import { apiCall, type ApiCallOptions } from '../services'
import { UserGroupType } from '../constants'
import { PermissionContext } from './PermissionContext'
import { SystemContext } from './SystemContext'

type GroupsContextType = {
    groups: GroupItem[]
    loading: boolean
    error: Error | null
    reloadGroups: () => Promise<void>
}

const defaultValue: GroupsContextType = {
    groups: [],
    loading: false,
    error: null,
    reloadGroups: async () => {},
}

/**
 * The options of `LOCAL_LOAD_API_OPTIONS`, spelled out rather than imported from the request layer, whose module reads
 * the application store as it loads: the contexts reach nearly every screen, and a screen tested with the store mocked
 * would not load.
 */
const LOCAL_LOAD_OPTIONS: ApiCallOptions = { throwError: true, suppressErrorPages: true }

export const GroupsContext = createContext<GroupsContextType>(defaultValue)

/**
 * Provides the list of groups. The API /admin/management/groups is available only for admins;
 * the request is skipped when the user has no admin permission.
 *
 * A failed read is reported by the screen that shows the groups, through `error`; every page of the administration
 * is drawn inside the provider, so the failure takes no page that does not show them.
 */
export const GroupsProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
    const { hasAdminPermission } = useContext(PermissionContext)
    const { isGroupsManagementEnabled } = useContext(SystemContext)
    const [groups, setGroups] = useState<GroupItem[]>([])
    const [loading, setLoading] = useState(true)
    const [error, setError] = useState<Error | null>(null)

    // Each read is numbered, so an answer that comes after the one of a later read is dropped
    const latestRead = useRef(0)

    const fetchGroups = useCallback(async () => {
        const read = ++latestRead.current
        if (!isGroupsManagementEnabled || !hasAdminPermission()) {
            setGroups([])
            setError(null)
            setLoading(false)
            return
        }
        setError(null)
        setLoading(true)
        let mapped: GroupItem[] = []
        let failure: Error | null = null
        try {
            const response: GroupList = await apiCall('/admin/management/groups', undefined, LOCAL_LOAD_OPTIONS)
            mapped = Object.entries(response).map(([name, group]) => ({
                name,
                oldName: name,
                admin: group.privileges?.includes(UserGroupType.Admin),
                id: group.id,
                description: group.description,
                numberOfMembers: group.numberOfMembers.total,
            }))
        } catch (err) {
            failure = err instanceof Error ? err : new Error(String(err))
        }
        if (read === latestRead.current) {
            setGroups(mapped)
            setError(failure)
            setLoading(false)
        }
    }, [hasAdminPermission, isGroupsManagementEnabled])

    const isAdmin = hasAdminPermission()

    useEffect(() => {
        void fetchGroups()
    }, [fetchGroups, isAdmin, isGroupsManagementEnabled])

    const reloadGroups = useCallback(async () => {
        await fetchGroups()
    }, [fetchGroups])

    const value = useMemo(() => ({ groups, loading, error, reloadGroups }), [groups, loading, error, reloadGroups])

    return (
        <GroupsContext.Provider value={value}>
            {children}
        </GroupsContext.Provider>
    )
}
