import { renderHook } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { useRefetchOn } from './useRefetchOn'

const KEY = ['tests', 'p1', 't1']

describe('useRefetchOn', () => {
    it('reads nothing on the first render, and again each time the trigger changes', () => {
        const refetch = vi.fn(() => Promise.resolve())
        const { rerender } = renderHook(({ trigger }) => useRefetchOn(KEY, refetch, trigger), { initialProps: { trigger: 0 } })
        expect(refetch).not.toHaveBeenCalled()

        rerender({ trigger: 0 })
        expect(refetch).not.toHaveBeenCalled()

        rerender({ trigger: 1 })
        rerender({ trigger: 2 })
        expect(refetch).toHaveBeenCalledTimes(2)
    })

    it('reads nothing for a trigger that changed in the render that enables the query, which reads by itself', () => {
        const refetch = vi.fn(() => Promise.resolve())
        const { rerender } = renderHook(({ trigger, enabled }) => useRefetchOn(KEY, refetch, trigger, enabled), {
            initialProps: { trigger: 0, enabled: false },
        })

        rerender({ trigger: 1, enabled: true })
        expect(refetch).not.toHaveBeenCalled()

        rerender({ trigger: 2, enabled: true })
        expect(refetch).toHaveBeenCalledTimes(1)
    })

    it('reads nothing for a trigger that changed while the query is not enabled', () => {
        const refetch = vi.fn(() => Promise.resolve())
        const { rerender } = renderHook(({ trigger, enabled }) => useRefetchOn(KEY, refetch, trigger, enabled), {
            initialProps: { trigger: 0, enabled: false },
        })

        rerender({ trigger: 1, enabled: false })
        rerender({ trigger: 1, enabled: true })

        expect(refetch).not.toHaveBeenCalled()
    })

    it('reads nothing for a trigger that changed together with the key, as the screen moved to another read', () => {
        const refetch = vi.fn(() => Promise.resolve())
        const { rerender } = renderHook(({ id, trigger }) => useRefetchOn(['tests', id], refetch, trigger), {
            initialProps: { id: 't1', trigger: 'Rules' },
        })

        rerender({ id: 't2', trigger: 'Spreadsheet' })
        rerender({ id: 't1', trigger: 'Rules' })
        expect(refetch).not.toHaveBeenCalled()

        rerender({ id: 't1', trigger: 'Spreadsheet' })
        expect(refetch).toHaveBeenCalledTimes(1)
    })
})
