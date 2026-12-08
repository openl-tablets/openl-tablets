import { useEffect, useRef, useState, useCallback } from 'react'
import { webSocketService, WebSocketMessage } from '../services/websocket'

interface UseWebSocketOptions {
    /** Whether to open the connection when the component mounts. On by default. */
    autoConnect?: boolean
}

interface UseWebSocketReturn {
    isConnected: boolean
    subscribe: (destination: string, callback: (message: WebSocketMessage) => void, subscriptionId?: string) => string
    unsubscribe: (subscriptionId: string) => void
}

/**
 * The connection to the server that a component listens to.
 *
 * The connection is shared by the whole application, so it stays open when the component goes. What the
 * component subscribed to is dropped with it.
 */
export const useWebSocket = ({ autoConnect = true }: UseWebSocketOptions = {}): UseWebSocketReturn => {
    const [isConnected, setIsConnected] = useState(false)
    const subscriptions = useRef(new Set<string>())

    const subscribe = useCallback((
        destination: string,
        callback: (message: WebSocketMessage) => void,
        subscriptionId?: string
    ) => {
        const id = webSocketService.subscribe(destination, callback, subscriptionId)
        subscriptions.current.add(id)
        return id
    }, [])

    const unsubscribe = useCallback((subscriptionId: string) => {
        webSocketService.unsubscribe(subscriptionId)
        subscriptions.current.delete(subscriptionId)
    }, [])

    useEffect(() => {
        if (autoConnect) {
            // A connection that fails is tried again by the service, and the status below tells when it is there.
            webSocketService.connect().then(() => setIsConnected(true), () => {})
        }

        const subscribed = subscriptions.current
        return () => {
            subscribed.forEach(id => webSocketService.unsubscribe(id))
            subscribed.clear()
        }
    }, [autoConnect])

    // The service says nothing when the connection drops or returns, so its status is asked every second.
    useEffect(() => {
        const interval = setInterval(() => setIsConnected(webSocketService.getConnectionStatus()), 1000)
        return () => clearInterval(interval)
    }, [])

    return { isConnected, subscribe, unsubscribe }
}
