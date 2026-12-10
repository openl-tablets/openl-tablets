import { create } from 'zustand'
import { webSocketService, WebSocketMessage } from '../services/websocket'

interface NotificationStore {
    notification?: string
    setNotification: (notification: string) => void
    initializeWebSocket: () => void
    cleanupWebSocket: () => void
}

/** Where the notification comes from: the first answers with it as it is now, the second tells every change. */
const NOTIFICATION_TOPICS = ['/app/public/notification.txt', '/topic/public/notification.txt']

/** The subscriptions to the notification, to end them with the session. */
let subscribed: string[] = []

export const useNotificationStore = create<NotificationStore>(set => ({
    notification: '',
    setNotification: (notification: string) => {
        // The server answers every screen with the notification as it keeps it, this one included: a message of
        // blanks, for one, clears it. Nothing is sent while the connection is down.
        webSocketService.send('/app/admin/notification.txt', notification)
    },
    initializeWebSocket: () => {
        if (subscribed.length > 0) {
            return // Already initialized
        }
        // The subscriptions are made once the connection is there, and made again after every reconnect, which
        // answers with the notification as it is then. A connection that takes longer than the first wait, as
        // while the server starts, still brings the notification once it comes.
        const show = (message: WebSocketMessage) => set({ notification: message.body })
        subscribed = NOTIFICATION_TOPICS.map(topic => webSocketService.subscribe(topic, show))
        webSocketService.connect().catch(() => {
            // The service keeps trying to connect.
        })
    },
    cleanupWebSocket: () => {
        subscribed.forEach(id => webSocketService.unsubscribe(id))
        subscribed = []
    }
}))
