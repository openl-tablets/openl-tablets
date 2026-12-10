import { describe, it, expect } from 'vitest'
import { ProtocolErrorCode, type ServerNotification } from '@modelcontextprotocol/server'

import { HttpError } from '../http.js'
import { waitForResult } from './wait.js'

const OPTIONS = { timeoutMs: 10_000, progressMessage: 'Waiting', timeoutMessage: 'Too long' }
const NOT_READY = { status: 'notReady' as const }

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

    it('gives up with the timeout message once the time to wait has passed', async () => {
        const reads: number[] = []
        const waiting = waitForResult(({ timeoutMs }) => {
            reads.push(timeoutMs)
            return Promise.resolve(NOT_READY)
        }, { ...OPTIONS, timeoutMs: 50 })

        await expect(waiting).rejects.toMatchObject({ code: ProtocolErrorCode.InvalidRequest, message: 'Too long' })
        // Each read may take only the time left
        expect(reads.length).toBeGreaterThan(0)
        expect(reads.every((timeoutMs) => timeoutMs <= 50)).toBe(true)
    })

    it('tells a read that ran out of its time by the timeout message, and passes any other failure on', async () => {
        const request = { method: 'get' as const, baseURL: 'http://studio/rest', url: '/runs/1', headers: {}, timeout: 10_000 }
        const timeout = new HttpError('timeout of 10000ms exceeded', request, 'timeout')
        const refused = new HttpError('Request failed with status code 500', request, 'status', { status: 500, data: {} })

        await expect(waitForResult(() => Promise.reject(timeout), OPTIONS))
            .rejects.toMatchObject({ code: ProtocolErrorCode.InvalidRequest, message: 'Too long' })
        await expect(waitForResult(() => Promise.reject(refused), OPTIONS)).rejects.toBe(refused)
    })

    it('ends with an AbortError when the call is cancelled, before a read or while one goes on', async () => {
        const cancelled = new AbortController()
        cancelled.abort()
        let reads = 0
        const before = waitForResult(() => Promise.resolve(++reads), OPTIONS, { signal: cancelled.signal })

        await expect(before).rejects.toMatchObject({ name: 'AbortError' })
        expect(reads).toBe(0)

        // The failure of the read the cancellation broke off is not told
        const during = new AbortController()
        const broken = waitForResult(() => {
            during.abort()
            return Promise.reject(new Error('socket hang up'))
        }, OPTIONS, { signal: during.signal })

        await expect(broken).rejects.toMatchObject({ name: 'AbortError' })
    })
})
