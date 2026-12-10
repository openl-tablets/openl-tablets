import { webSocketService } from '../services/websocket'
import { useNotificationStore } from './notificationStore'

vi.mock('../services/websocket', () => ({
    webSocketService: { send: vi.fn(), connect: vi.fn(), subscribe: vi.fn(), unsubscribe: vi.fn() },
}))

describe('notificationStore', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        vi.mocked(webSocketService.connect).mockResolvedValue()
        vi.mocked(webSocketService.subscribe).mockImplementation(destination => `id of ${destination}`)
        useNotificationStore.setState({ notification: '' })
    })

    afterEach(() => {
        useNotificationStore.getState().cleanupWebSocket()
    })

    it('leaves the notification shown to the answer of the server', () => {
        useNotificationStore.setState({ notification: 'Old news' })

        useNotificationStore.getState().setNotification('   ')

        expect(webSocketService.send).toHaveBeenCalledWith('/app/admin/notification.txt', '   ')
        // The server clears a message of blanks and tells every screen so, this one included.
        expect(useNotificationStore.getState().notification).toBe('Old news')
    })

    it('shows what the server tells of the notification, until the session ends', () => {
        useNotificationStore.getState().initializeWebSocket()

        expect(vi.mocked(webSocketService.subscribe).mock.calls.map(call => call[0]))
            .toEqual(['/app/public/notification.txt', '/topic/public/notification.txt'])
        vi.mocked(webSocketService.subscribe).mock.calls[1]![1]({ body: 'Maintenance at noon' })
        expect(useNotificationStore.getState().notification).toBe('Maintenance at noon')

        // Subscribed already: nothing is subscribed to twice.
        useNotificationStore.getState().initializeWebSocket()
        expect(webSocketService.subscribe).toHaveBeenCalledTimes(2)
        expect(webSocketService.connect).toHaveBeenCalledOnce()

        useNotificationStore.getState().cleanupWebSocket()

        expect(vi.mocked(webSocketService.unsubscribe).mock.calls.map(call => call[0]))
            .toEqual(['id of /app/public/notification.txt', 'id of /topic/public/notification.txt'])
    })

    it('shows the notification once a connection that missed the first wait comes', async () => {
        vi.mocked(webSocketService.connect).mockRejectedValue(new Error('WebSocket connection timeout after 8000ms'))

        useNotificationStore.getState().initializeWebSocket()
        await vi.waitFor(() => expect(webSocketService.connect).toHaveBeenCalled())

        // The service makes the subscriptions whenever it connects; the store keeps listening through them.
        expect(webSocketService.subscribe).toHaveBeenCalledTimes(2)
        vi.mocked(webSocketService.subscribe).mock.calls[0]![1]({ body: 'Back after the restart' })
        expect(useNotificationStore.getState().notification).toBe('Back after the restart')
    })

    it('ends the subscriptions of a session signed out of before it connected', () => {
        vi.mocked(webSocketService.connect).mockReturnValue(new Promise(() => {}))

        useNotificationStore.getState().initializeWebSocket()
        useNotificationStore.getState().cleanupWebSocket()

        expect(webSocketService.unsubscribe).toHaveBeenCalledTimes(2)
    })
})
