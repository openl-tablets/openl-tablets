import { renderHook, act, waitFor } from '@testing-library/react'
import { useWebSocket } from 'hooks/useWebSocket'
import { webSocketService } from 'services/websocket'

describe('useWebSocket', () => {
    const connectSpy = vi.spyOn(webSocketService, 'connect')
    const subscribeSpy = vi.spyOn(webSocketService, 'subscribe')
    const unsubscribeSpy = vi.spyOn(webSocketService, 'unsubscribe')
    const getConnectionStatusSpy = vi.spyOn(webSocketService, 'getConnectionStatus')

    beforeEach(() => {
        vi.clearAllMocks()
        connectSpy.mockResolvedValue()
        getConnectionStatusSpy.mockReturnValue(false)
    })

    afterAll(() => {
        connectSpy.mockRestore()
        subscribeSpy.mockRestore()
        unsubscribeSpy.mockRestore()
        getConnectionStatusSpy.mockRestore()
    })

    it('connects when the component mounts and tells when the connection is there', async () => {
        const { result } = renderHook(() => useWebSocket())

        await waitFor(() => expect(result.current.isConnected).toBe(true))
        expect(connectSpy).toHaveBeenCalledOnce()
    })

    it('stays disconnected when the connection fails', async () => {
        connectSpy.mockRejectedValueOnce(new Error('connect failed'))

        const { result } = renderHook(() => useWebSocket())

        await waitFor(() => expect(connectSpy).toHaveBeenCalledOnce())
        expect(result.current.isConnected).toBe(false)
    })

    it('does not connect when it is told not to', () => {
        renderHook(() => useWebSocket({ autoConnect: false }))

        expect(connectSpy).not.toHaveBeenCalled()
    })

    it('drops with the component what it subscribed to and did not unsubscribe from', () => {
        subscribeSpy.mockReturnValueOnce('sub-1').mockReturnValueOnce('sub-2')
        const { result, unmount } = renderHook(() => useWebSocket({ autoConnect: false }))

        act(() => {
            result.current.subscribe('/topic/one', vi.fn(), 'sub-1')
            result.current.subscribe('/topic/two', vi.fn())
            result.current.unsubscribe('sub-1')
        })
        expect(unsubscribeSpy).toHaveBeenCalledExactlyOnceWith('sub-1')

        unmount()

        expect(unsubscribeSpy).toHaveBeenCalledTimes(2)
        expect(unsubscribeSpy).toHaveBeenLastCalledWith('sub-2')
    })
})
