import { renderHook, waitFor } from '@testing-library/react'
import { useWebSocket } from 'hooks/useWebSocket'
import { webSocketService } from 'services/websocket'

describe('useWebSocket', () => {
    const connectSpy = vi.spyOn(webSocketService, 'connect')
    const getConnectionStatusSpy = vi.spyOn(webSocketService, 'getConnectionStatus')

    beforeEach(() => {
        vi.clearAllMocks()
        connectSpy.mockResolvedValue()
        getConnectionStatusSpy.mockReturnValue(false)
    })

    afterAll(() => {
        connectSpy.mockRestore()
        getConnectionStatusSpy.mockRestore()
        vi.useRealTimers()
    })

    it('connects when the component mounts and tells when the connection is there', async () => {
        const { result } = renderHook(() => useWebSocket())

        await waitFor(() => expect(result.current).toBe(true))
        expect(connectSpy).toHaveBeenCalledOnce()
    })

    it('stays disconnected when the connection fails', async () => {
        connectSpy.mockRejectedValueOnce(new Error('connect failed'))

        const { result } = renderHook(() => useWebSocket())

        await waitFor(() => expect(connectSpy).toHaveBeenCalledOnce())
        expect(result.current).toBe(false)
    })
})
