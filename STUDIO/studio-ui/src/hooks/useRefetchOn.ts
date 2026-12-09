import { useEffect, useRef } from 'react'
import { hashKey, type QueryKey } from '@tanstack/react-query'

/**
 * Reads again what a query of the screen read, whenever the trigger changes: after an action, a switch of the branch
 * or a ping.
 *
 * The first read of the screen takes what the query kept for it, so moving between the screens of a project costs no
 * request. A trigger that changes while the query is not enabled, or in the render that enables it, reads nothing
 * again: the query reads by itself once enabled.
 *
 * A trigger that changes together with the key reads nothing again either. The screen moved to another read, which
 * takes what was kept for it, as a first read does.
 *
 * @author Yury Molchan
 */
export const useRefetchOn = (
    queryKey: QueryKey,
    refetch: () => Promise<unknown>,
    trigger: unknown,
    enabled = true
): void => {
    const key = hashKey(queryKey)
    const seen = useRef({ key, trigger, enabled })
    useEffect(() => {
        const before = seen.current
        seen.current = { key, trigger, enabled }
        if (before.enabled && enabled && before.key === key && !Object.is(before.trigger, trigger)) {
            void refetch()
        }
    }, [refetch, key, trigger, enabled])
}
