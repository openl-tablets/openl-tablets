import { useEffect } from 'react'
import { useWebSocket } from 'hooks/useWebSocket'
import { subscribeTopic } from 'services/stompTopic'
import { useTraceStore } from 'store'
import type { DebugStatus, TraceProgressMessage } from 'types/trace'
import { traceStatusTopic } from 'containers/execution/topics'

/**
 * Tells the trace store what the server reports of the trace of a table, while the table is named and the
 * connection is there.
 *
 * The status arrives as JSON, with the reason and the session it belongs to, or as a plain status.
 */
export const useTraceProgress = (projectId: string, tableId: string): void => {
    const isConnected = useWebSocket()
    const onSocketStatus = useTraceStore(s => s.onSocketStatus)

    useEffect(() => {
        if (!isConnected || !projectId || !tableId) {
            return
        }
        const subscription = subscribeTopic(traceStatusTopic(projectId, tableId), body => {
            try {
                const data: TraceProgressMessage = JSON.parse(body)
                onSocketStatus(data.status, data.message, data.sessionId)
            } catch {
                onSocketStatus(body as DebugStatus)
            }
        })
        return () => subscription.unsubscribe()
    }, [isConnected, projectId, tableId, onSocketStatus])
}

export default useTraceProgress
