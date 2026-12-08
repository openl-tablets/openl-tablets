import { useEffect, useState } from 'react'
import { webSocketService } from '../services/websocket'

/**
 * Whether the connection to the server a component listens through is there.
 *
 * The connection is shared by the whole application: it is opened if it is not yet, and stays open when the
 * component goes.
 */
export const useWebSocket = (): boolean => {
    const [isConnected, setIsConnected] = useState(false)

    useEffect(() => {
        // A connection that fails is tried again by the service, and the status below tells when it is there.
        webSocketService.connect().then(() => setIsConnected(true), () => {})
    }, [])

    // The service says nothing when the connection drops or returns, so its status is asked every second.
    useEffect(() => {
        const interval = setInterval(() => setIsConnected(webSocketService.getConnectionStatus()), 1000)
        return () => clearInterval(interval)
    }, [])

    return isConnected
}
