import { renderHook, waitFor } from '@testing-library/react'
import { apiCall } from 'services'
import type { ApiCallOptions } from 'services'
import { SystemUserMode } from 'constants/system'
import { useDefaultGroup } from './useDefaultGroup'

vi.mock('services', () => ({ apiCall: vi.fn() }))

const multiUser = { userMode: SystemUserMode.INTERNAL }

/** A failed request as apiCall answers it: thrown when asked to, resolved to nothing otherwise. */
const failingRequest = (_url: string, _params?: RequestInit, opts?: ApiCallOptions) =>
    opts?.throwError ? Promise.reject(new Error('down')) : Promise.resolve(undefined)

describe('useDefaultGroup', () => {
    it('reads the default group of the authentication settings', async () => {
        vi.mocked(apiCall).mockResolvedValue({ defaultGroup: ' Viewers ' })

        const { result } = renderHook(() => useDefaultGroup(multiUser))

        await waitFor(() => expect(result.current.loading).toBe(false))
        expect(result.current).toEqual({ defaultGroupName: 'Viewers', loading: false, failed: false })
    })

    it('tells a failed read apart from a default group that is not set', async () => {
        vi.mocked(apiCall).mockImplementation(failingRequest)

        const { result } = renderHook(() => useDefaultGroup(multiUser))

        await waitFor(() => expect(result.current.failed).toBe(true))
        expect(result.current).toEqual({ defaultGroupName: undefined, loading: false, failed: true })
    })

    it('reads nothing in the single-user mode', () => {
        const { result } = renderHook(() => useDefaultGroup({}))

        expect(apiCall).not.toHaveBeenCalled()
        expect(result.current).toEqual({ defaultGroupName: undefined, loading: false, failed: false })
    })
})
