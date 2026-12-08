import { webSocketService } from '../services/websocket'
import { useNotificationStore } from './notificationStore'

vi.mock('../services/websocket', () => ({
    webSocketService: { send: vi.fn(), connect: vi.fn(), subscribe: vi.fn(), unsubscribe: vi.fn() },
}))

describe('notificationStore', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        useNotificationStore.setState({ isWebSocketConnected: false, notification: '' })
    })

    it('leaves the notification shown to the answer of the server', () => {
        useNotificationStore.setState({ isWebSocketConnected: true, notification: 'Old news' })

        useNotificationStore.getState().setNotification('   ')

        expect(webSocketService.send).toHaveBeenCalledWith('/app/admin/notification.txt', '   ')
        // The server clears a message of blanks and tells every screen so, this one included.
        expect(useNotificationStore.getState().notification).toBe('Old news')
    })

    it('sends nothing while it is not connected', () => {
        useNotificationStore.getState().setNotification('News')

        expect(webSocketService.send).not.toHaveBeenCalled()
    })

    it('shows what the server tells of the notification, until the session ends', async () => {
        vi.mocked(webSocketService.connect).mockResolvedValue()
        vi.mocked(webSocketService.subscribe).mockImplementation(destination => `id of ${destination}`)

        useNotificationStore.getState().initializeWebSocket()
        await vi.waitFor(() => expect(webSocketService.subscribe).toHaveBeenCalledTimes(2))

        expect(vi.mocked(webSocketService.subscribe).mock.calls.map(call => call[0]))
            .toEqual(['/app/public/notification.txt', '/topic/public/notification.txt'])
        vi.mocked(webSocketService.subscribe).mock.calls[1]![1]({ body: 'Maintenance at noon' })
        expect(useNotificationStore.getState().notification).toBe('Maintenance at noon')

        // Connected already: nothing is subscribed to twice.
        useNotificationStore.getState().initializeWebSocket()
        expect(webSocketService.connect).toHaveBeenCalledOnce()

        useNotificationStore.getState().cleanupWebSocket()

        expect(vi.mocked(webSocketService.unsubscribe).mock.calls.map(call => call[0]))
            .toEqual(['id of /app/public/notification.txt', 'id of /topic/public/notification.txt'])
        expect(useNotificationStore.getState().isWebSocketConnected).toBe(false)
    })

    it('stays disconnected when the connection fails', async () => {
        vi.mocked(webSocketService.connect).mockRejectedValue(new Error('down'))

        useNotificationStore.getState().initializeWebSocket()
        await vi.waitFor(() => expect(webSocketService.connect).toHaveBeenCalled())

        expect(webSocketService.subscribe).not.toHaveBeenCalled()
        expect(useNotificationStore.getState().isWebSocketConnected).toBe(false)
    })
})
