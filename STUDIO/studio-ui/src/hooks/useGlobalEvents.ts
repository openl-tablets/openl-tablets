import { useCallback, useEffect, useState } from 'react'

/**
 * Listens for the event a screen dispatches to open a dialog mounted once in the layout, and closes the dialog
 * again.
 *
 * A dialog is closed by re-dispatching its own event with no detail, so the same event name is the whole
 * protocol: one side opens with a payload, the other clears it. {@code opened} tells whether a payload is held.
 */
export const useGlobalEvents = <T>(eventName: string) => {
    const [detail, setDetail] = useState<T>()

    useEffect(() => {
        const handler = (event: Event) => {
            const customEvent = event as CustomEvent
            setDetail(customEvent.detail)
        }
        window.addEventListener(eventName, handler)

        return () => {
            window.removeEventListener(eventName, handler)
        }
    }, [eventName])

    const close = useCallback(() => {
        globalThis.dispatchEvent(new CustomEvent(eventName, { detail: null }))
    }, [eventName])

    return { detail, close, opened: !!(detail && Object.keys(detail).length > 0) }
}
