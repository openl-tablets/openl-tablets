import { act, renderHook } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useResendVerification } from './useResendVerification'
import { apiCall } from '../../services'
import { EmptyError } from '../../services/apiCall'

const notification = vi.hoisted(() => ({ error: vi.fn(), success: vi.fn() }))

vi.mock('antd', () => ({ App: { useApp: () => ({ notification }) } }))
vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})
vi.mock('../../services', () => ({ apiCall: vi.fn() }))
vi.mock('../../utils/errorHandling', () => ({ errorHandler: { logError: vi.fn() } }))
vi.mock('store', () => ({
    // apiCall reads the app store's error-page setters at module scope.
    useAppStore: { getState: () => new Proxy({}, { get: () => vi.fn() }) },
}))

describe('useResendVerification', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('tells that the email could not be sent', async () => {
        vi.mocked(apiCall).mockRejectedValue(new Error('mail server down'))
        const { result } = renderHook(() => useResendVerification('jane'))

        await act(() => result.current.resend())

        expect(notification.error).toHaveBeenCalledWith({ title: 'users:failed_to_send_verification_email' })
        expect(result.current.sending).toBe(false)
    })

    it('leaves an expired session to the sign-in prompt instead of a toast', async () => {
        vi.mocked(apiCall).mockRejectedValue(new EmptyError())
        const { result } = renderHook(() => useResendVerification('jane'))

        await act(() => result.current.resend())

        expect(notification.error).not.toHaveBeenCalled()
        expect(result.current.sending).toBe(false)
    })
})
