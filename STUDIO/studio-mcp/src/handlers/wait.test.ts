import { describe, it, expect } from 'vitest'
import type { ServerNotification } from '@modelcontextprotocol/server'

import { waitForResult } from './wait.js'

describe('waitForResult', () => {
    it('reports a progress that grows with each notification while the result is not ready', async () => {
        const notifications: ServerNotification[] = []
        let reads = 0
        const result = await waitForResult(
            () => Promise.resolve(++reads < 3 ? { status: 'notReady' as const } : 'done'),
            { timeoutMs: 10_000, progressMessage: 'Waiting', timeoutMessage: 'Too long' },
            {
                signal: new AbortController().signal,
                _meta: { progressToken: 't' },
                sendNotification: (notification) => {
                    notifications.push(notification)
                    return Promise.resolve()
                },
            }
        )

        expect(result).toBe('done')
        const progress = notifications.map((notification) => (notification.params as { progress: number }).progress)
        expect(progress).toHaveLength(2)
        // The progress of a request must increase with each notification, as MCP requires
        expect(progress[1]).toBeGreaterThan(progress[0])
    })
})
