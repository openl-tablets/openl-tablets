import { create } from 'zustand'
import { webSocketService, WebSocketMessage } from '../services/websocket'

interface NotificationStore {
    notification?: string
    isWebSocketConnected?: boolean
    setNotification: (notification: string) => void
    initializeWebSocket: () => void
    cleanupWebSocket: () => void
}

/** Where the notification comes from: the first answers with it as it is now, the second tells every change. */
const NOTIFICATION_TOPICS = ['/app/public/notification.txt', '/topic/public/notification.txt']

/** The subscriptions to the notification, to end them with the session. */
let subscribed: string[] = []

export const useNotificationStore = create<NotificationStore>((set, get) => ({
    notification: '',
    isWebSocketConnected: false,
    setNotification: (notification: string) => {
        if (get().isWebSocketConnected) {
            // The server answers every screen with the notification as it keeps it, this one included: a message
            // of blanks, for one, clears it.
            webSocketService.send('/app/admin/notification.txt', notification)
        }
    },
    initializeWebSocket: () => {
        if (get().isWebSocketConnected) {
            return // Already initialized
        }

        webSocketService.connect().then(() => {
            set({ isWebSocketConnected: true })
            const show = (message: WebSocketMessage) => set({ notification: message.body })
            subscribed = NOTIFICATION_TOPICS.map(topic => webSocketService.subscribe(topic, show))
        }).catch(() => {
            set({ isWebSocketConnected: false })
        })
    },
    cleanupWebSocket: () => {
        if (get().isWebSocketConnected) {
            subscribed.forEach(id => webSocketService.unsubscribe(id))
            subscribed = []
            set({ isWebSocketConnected: false })
        }
    }
}))
