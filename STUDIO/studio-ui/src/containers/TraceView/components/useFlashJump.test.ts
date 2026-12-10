import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useFlashJump } from './useFlashJump'

describe('useFlashJump', () => {
    beforeEach(() => {
        vi.useFakeTimers()
    })

    afterEach(() => {
        vi.useRealTimers()
    })

    it('brings the row into sight and flashes it for a while', () => {
        const scrollToRow = vi.fn()
        const { result } = renderHook(() => useFlashJump(scrollToRow))

        act(() => result.current.jumpToRow('a'))
        expect(scrollToRow).toHaveBeenCalledWith('a', true)
        expect(result.current.flashKey).toBe('a')

        act(() => vi.advanceTimersByTime(1600))
        expect(result.current.flashKey).toBeNull()
    })

    it('flashes the whole time again on a second jump to the same row', () => {
        const { result } = renderHook(() => useFlashJump(vi.fn()))

        act(() => result.current.jumpToRow('a'))
        act(() => vi.advanceTimersByTime(1000))
        act(() => result.current.jumpToRow('a'))
        act(() => vi.advanceTimersByTime(1000))
        expect(result.current.flashKey).toBe('a')

        act(() => vi.advanceTimersByTime(600))
        expect(result.current.flashKey).toBeNull()
    })

    it('moves the flash to the row of the latest jump', () => {
        const { result } = renderHook(() => useFlashJump(vi.fn()))

        act(() => result.current.jumpToRow('a'))
        act(() => vi.advanceTimersByTime(1000))
        act(() => result.current.jumpToRow('b'))
        act(() => vi.advanceTimersByTime(1000))
        expect(result.current.flashKey).toBe('b')
    })
})
