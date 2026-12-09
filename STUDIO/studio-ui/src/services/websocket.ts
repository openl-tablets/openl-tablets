import { Client, IMessage, StompConfig } from '@stomp/stompjs'

/** What the server pushed, as a listener takes it. */
export interface WebSocketMessage {
    body: string
}

interface WebSocketSubscription {
    id: string
    destination: string
    callback: (message: WebSocketMessage) => void
    stompSubscription?: { unsubscribe: () => void }
}

export class WebSocketConnectionTimeoutError extends Error {
    constructor(timeoutMs: number) {
        super(`WebSocket connection timeout after ${timeoutMs}ms`)
        this.name = 'WebSocketConnectionTimeoutError'
    }
}

/** A random token for a subscription id, drawn from the browser's cryptographic source. */
function randomSuffix(): string {
    const bytes = crypto.getRandomValues(new Uint8Array(5))
    return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
}

class WebSocketService {
    private readonly client: Client
    private readonly subscriptions: Map<string, WebSocketSubscription> = new Map()
    private isConnected = false
    private reconnectAttempts = 0
    private readonly reconnectListeners = new Set<() => void>()
    private readonly maxReconnectAttempts = 5
    private readonly reconnectDelay = 5000

    constructor() {
        const url = new URL(document.baseURI)
        const proto = url.protocol === 'https:' ? 'wss:' : 'ws:'
        // The handshake has an address of its own, apart from the REST API; url.pathname already ends in a slash.
        const wsUrl = `${proto}//${url.host}${url.pathname}ws`

        const stompConfig: StompConfig = {
            brokerURL: wsUrl,
            reconnectDelay: this.reconnectDelay,
            heartbeatIncoming: 10000,
            heartbeatOutgoing: 10000,
            onConnect: this.onConnect.bind(this),
            onDisconnect: this.onDisconnect.bind(this),
            // A connection lost without a DISCONNECT — the server restarted, the network dropped — ends here alone
            onWebSocketClose: this.onDisconnect.bind(this),
            onStompError: this.onError.bind(this),
        }

        this.client = new Client(stompConfig)
    }

    /** Asks the server for the messages of a subscription, and keeps what stops them. */
    private listen(subscription: WebSocketSubscription) {
        subscription.stompSubscription = this.client.subscribe(
            subscription.destination,
            (message: IMessage) => subscription.callback({ body: message.body }),
            { id: subscription.id }
        )
    }

    private onConnect() {
        this.isConnected = true
        this.reconnectAttempts = 0

        // Re-subscribe to all previous subscriptions
        this.subscriptions.forEach(subscription => this.listen(subscription))
        // A listener added before this connect waited without the connection, whether it was lost or not made yet
        this.reconnectListeners.forEach(listener => listener())
    }

    /**
     * Runs the listener on every connect after it is added, once the subscriptions are made: a reconnect, and the
     * first connect too, which may come only after failed attempts, while the server starts.
     *
     * <p>Nothing pushed while the connection was down arrives later, so what depends on the pushes reads the state
     * afresh: a compilation may have ended meanwhile, or the server may have been restarted under it.
     *
     * @returns what stops the listener
     */
    public onReconnect(listener: () => void): () => void {
        this.reconnectListeners.add(listener)
        return () => {
            this.reconnectListeners.delete(listener)
        }
    }

    /**
     * Forgets the connection: until the next connect, no frame is sent, and each subscription waits to be made again.
     * The subscriptions of the closed session are gone with it, so none is stopped through it.
     */
    private onDisconnect() {
        this.isConnected = false
        this.subscriptions.forEach(subscription => {
            delete subscription.stompSubscription
        })
    }

    private onError() {
        this.isConnected = false

        if (this.reconnectAttempts < this.maxReconnectAttempts) {
            this.reconnectAttempts++
            setTimeout(() => {
                this.connect().catch(() => {
                    // Reconnect failures are expected during transient outages; the next
                    // onStompError will schedule another attempt until the cap is reached.
                })
            }, this.reconnectDelay * this.reconnectAttempts)
        }
    }

    public connect(timeoutMs = 8000): Promise<void> {
        return new Promise((resolve, reject) => {
            if (this.isConnected) {
                resolve()
                return
            }

            this.client.activate()

            const deadline = Date.now() + timeoutMs
            let settled = false

            // Wait for connection with timeout protection
            const checkConnection = () => {
                if (settled) {
                    return
                }
                if (this.isConnected) {
                    settled = true
                    resolve()
                } else if (Date.now() >= deadline) {
                    settled = true
                    // Only the caller stops waiting. The client keeps trying, as while the server starts: once it
                    // connects, the subscriptions are made and the listeners told, so nothing waits for good on a
                    // connection given up at the first try.
                    reject(new WebSocketConnectionTimeoutError(timeoutMs))
                } else {
                    setTimeout(checkConnection, 100)
                }
            }
            checkConnection()
        })
    }

    public subscribe(
        destination: string,
        callback: (message: WebSocketMessage) => void,
        subscriptionId?: string
    ): string {
        const id = subscriptionId || `sub_${Date.now()}_${randomSuffix()}`

        const subscription: WebSocketSubscription = {
            id,
            destination,
            callback
        }

        this.subscriptions.set(id, subscription)

        if (this.isConnected) {
            this.listen(subscription)
        }

        return id
    }

    public unsubscribe(subscriptionId: string) {
        const subscription = this.subscriptions.get(subscriptionId)
        if (subscription) {
            subscription.stompSubscription?.unsubscribe()
            this.subscriptions.delete(subscriptionId)
        }
    }

    public send(destination: string, body: string) {
        if (this.isConnected) {
            this.client.publish({ destination, body })
        }
    }

    public getConnectionStatus(): boolean {
        return this.isConnected
    }

    public getSubscriptions(): WebSocketSubscription[] {
        return Array.from(this.subscriptions.values())
    }
}

// Create singleton instance
export const webSocketService = new WebSocketService()
export default webSocketService
