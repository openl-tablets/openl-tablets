import { useEffect, useRef } from 'react'

/**
 * Runs the callback when the user comes back to the tab — the window regains focus or the document
 * becomes visible again. The screens use it to re-read what a sleeping or backgrounded tab may have
 * kept stale past its trust window.
 *
 * It runs once for each return: coming back to the tab makes the document visible and focuses the
 * window, and the screen reads again once, not once for each. A tab that has not been left since the
 * screen opened has not been come back to.
 *
 * The latest callback is always the one called, so callers may pass an inline closure.
 */
export function useWindowFocus(onFocus: () => void): void {
    const onFocusRef = useRef(onFocus)
    onFocusRef.current = onFocus

    useEffect(() => {
        let away = document.visibilityState !== 'visible' || !document.hasFocus()
        const leave = () => {
            away = true
        }
        const comeBack = () => {
            if (away && document.visibilityState === 'visible') {
                away = false
                onFocusRef.current()
            }
        }
        const onVisibility = () => (document.visibilityState === 'visible' ? comeBack() : leave())
        window.addEventListener('blur', leave)
        window.addEventListener('focus', comeBack)
        document.addEventListener('visibilitychange', onVisibility)
        return () => {
            window.removeEventListener('blur', leave)
            window.removeEventListener('focus', comeBack)
            document.removeEventListener('visibilitychange', onVisibility)
        }
    }, [])
}
