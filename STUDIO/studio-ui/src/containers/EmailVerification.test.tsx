import { act, render, screen } from '@testing-library/react'
import { StrictMode } from 'react'
import { EmailVerification } from './EmailVerification'
import * as services from '../services'
import type { MockedFunction } from 'vitest'

const navigate = vi.hoisted(() => vi.fn())

vi.mock('react-router', () => ({
    useLocation: () => ({ search: '?token=abc' }),
    useNavigate: () => navigate,
}))

vi.mock('../services', () => ({ apiCall: vi.fn() }))

vi.mock('store', () => ({ useUserStore: () => ({ userProfile: { username: 'jdoe' } }) }))

vi.mock('./users/useResendVerification', () => ({
    useResendVerification: () => ({ sending: false, cooldown: 0, resend: vi.fn() }),
}))

vi.mock('react-i18next', () => {
    const t = (key: string, options?: { seconds?: number }) => (options ? `${key} ${options.seconds}` : key)
    return { useTranslation: () => ({ t }) }
})

const mockApiCall = services.apiCall as MockedFunction<typeof services.apiCall>

describe('EmailVerification', () => {
    const reload = vi.fn()

    beforeEach(() => {
        vi.useFakeTimers()
        vi.stubGlobal('location', { ...window.location, reload })
    })

    afterEach(() => {
        vi.useRealTimers()
        vi.unstubAllGlobals()
    })

    it('counts down after the e-mail is verified and then opens the home page once', async () => {
        mockApiCall.mockResolvedValue(true)

        render(<StrictMode><EmailVerification /></StrictMode>)
        await act(async () => {
            await vi.advanceTimersByTimeAsync(0)
        })

        expect(mockApiCall).toHaveBeenCalledWith('/mail/verify/abc', undefined, { throwError: true })
        expect(screen.getByText('users:email_verified_redirect 10')).toBeInTheDocument()
        await act(async () => {
            await vi.advanceTimersByTimeAsync(9000)
        })
        expect(screen.getByText('users:email_verified_redirect 1')).toBeInTheDocument()
        expect(reload).not.toHaveBeenCalled()

        await act(async () => {
            await vi.advanceTimersByTimeAsync(3000)
        })

        expect(navigate).toHaveBeenCalledExactlyOnceWith('/')
        expect(reload).toHaveBeenCalledOnce()
    })
})
