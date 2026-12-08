import { renderHook } from '@testing-library/react'
import { useTraceProgress } from './useTraceProgress'

const socket = vi.hoisted(() => ({
    connected: true,
    onSocketStatus: vi.fn(),
    unsubscribe: vi.fn(),
    subscribe: vi.fn(),
}))

vi.mock('hooks/useWebSocket', () => ({ useWebSocket: () => socket.connected }))
vi.mock('services/stompTopic', () => ({ subscribeTopic: socket.subscribe }))
vi.mock('store', () => ({
    useTraceStore: (pick: (store: { onSocketStatus: typeof socket.onSocketStatus }) => unknown) =>
        pick({ onSocketStatus: socket.onSocketStatus }),
}))

/** What the server reports on the topic the hook listens to. */
const report = (body: string) => (socket.subscribe.mock.calls[0]![1] as (body: string) => void)(body)

describe('useTraceProgress', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        socket.connected = true
        socket.subscribe.mockReturnValue({ unsubscribe: socket.unsubscribe })
    })

    it('tells the store the status of the trace of the table, until the screen goes', () => {
        const { unmount } = renderHook(() => useTraceProgress('p1', 'Table 1'))

        expect(socket.subscribe).toHaveBeenCalledExactlyOnceWith(
            expect.stringMatching(/\/tables\/Table%201\/trace\/status$/),
            expect.any(Function)
        )
        report(JSON.stringify({ status: 'error', message: 'Failed', sessionId: 's1' }))
        expect(socket.onSocketStatus).toHaveBeenLastCalledWith('error', 'Failed', 's1')
        // A status sent as plain text, not JSON.
        report('completed')
        expect(socket.onSocketStatus).toHaveBeenLastCalledWith('completed')

        unmount()

        expect(socket.unsubscribe).toHaveBeenCalledOnce()
    })

    it('listens to nothing without a connection or without a table', () => {
        socket.connected = false
        renderHook(() => useTraceProgress('p1', 't1'))
        socket.connected = true
        renderHook(() => useTraceProgress('p1', ''))

        expect(socket.subscribe).not.toHaveBeenCalled()
    })
})
