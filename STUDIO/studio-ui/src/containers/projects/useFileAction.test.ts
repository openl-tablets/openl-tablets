import { act, renderHook } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useFileAction } from './useFileAction'
import { EmptyError } from '../../services/apiCall'

const notification = vi.hoisted(() => ({ error: vi.fn() }))

vi.mock('antd', () => ({ App: { useApp: () => ({ notification }) } }))

vi.mock('store', () => ({
    // apiCall reads the app store's error-page setters at module scope.
    useAppStore: { getState: () => new Proxy({}, { get: () => vi.fn() }) },
}))

describe('useFileAction', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('reports a failed action under its title and keeps the dialog open', async () => {
        const onClose = vi.fn()
        const onFailed = vi.fn()
        const refused = new Error('File is locked')
        const { result } = renderHook(() => useFileAction(onClose))

        await act(() => result.current.run(() => Promise.reject(refused), vi.fn(), 'Rename failed', onFailed))

        expect(notification.error).toHaveBeenCalledWith({ title: 'Rename failed', description: 'File is locked' })
        expect(onFailed).toHaveBeenCalledWith(refused)
        expect(onClose).not.toHaveBeenCalled()
        expect(result.current.busy).toBe(false)
    })

    it('leaves an expired session to the sign-in prompt instead of a toast', async () => {
        const onClose = vi.fn()
        const onFailed = vi.fn()
        const { result } = renderHook(() => useFileAction(onClose))

        await act(() => result.current.run(() => Promise.reject(new EmptyError()), vi.fn(), 'Rename failed', onFailed))

        expect(notification.error).not.toHaveBeenCalled()
        expect(onFailed).toHaveBeenCalled()
        expect(onClose).not.toHaveBeenCalled()
    })

    it('closes the dialog once the action is done', async () => {
        const onClose = vi.fn()
        const done = vi.fn()
        const { result } = renderHook(() => useFileAction(onClose))

        await act(() => result.current.run(() => Promise.resolve(), done, 'Rename failed'))

        expect(done).toHaveBeenCalled()
        expect(onClose).toHaveBeenCalled()
    })
})
