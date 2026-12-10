import { useEffect, useRef, useState } from 'react'

/**
 * Scroll-and-flash for step-reference jumps: brings the row of the given key into sight and pulses it briefly, so the
 * eye lands on the original step. The row flashes as it comes into sight, however far out of sight it was.
 *
 * A new jump restarts the flash, so a second jump to the same row flashes it for the whole time again.
 *
 * @param scrollToRow brings the row of a key into sight, gliding there when asked
 */
export const useFlashJump = (scrollToRow: (key: string, glide: boolean) => void): {
    flashKey: string | null
    jumpToRow: (key: string) => void
} => {
    const [flashKey, setFlashKey] = useState<string | null>(null)
    const timer = useRef<number | undefined>(undefined)
    useEffect(() => () => window.clearTimeout(timer.current), [])
    const jumpToRow = (key: string): void => {
        scrollToRow(key, true)
        setFlashKey(key)
        window.clearTimeout(timer.current)
        timer.current = window.setTimeout(() => setFlashKey(null), 1600)
    }
    return { flashKey, jumpToRow }
}

export default useFlashJump
