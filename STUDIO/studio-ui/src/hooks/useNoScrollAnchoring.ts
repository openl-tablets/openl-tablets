import { useEffect } from 'react'
import { defaultRangeExtractor, type Range } from '@tanstack/react-virtual'

/**
 * Turns the scroll anchoring of the browser off on the element a list scrolls in while the list is drawn as it
 * scrolls. Such a list keeps the place the reader scrolled to by itself as the items above it are measured, so the
 * browser is not to move the place a second time. Put back as it was once the list is drawn whole again, or gone.
 *
 * @param scroller the element the list scrolls in, null or absent while there is none
 * @param enabled  whether the list is drawn as it scrolls
 */
export const useNoScrollAnchoring = (scroller: HTMLElement | null | undefined, enabled: boolean): void => {
    useEffect(() => {
        if (!enabled || scroller == null) {
            return undefined
        }
        const { style } = scroller
        const anchoring = style.getPropertyValue('overflow-anchor')
        style.setProperty('overflow-anchor', 'none')
        return () => {
            style.setProperty('overflow-anchor', anchoring)
        }
    }, [enabled, scroller])
}

/**
 * The items a list drawn as it scrolls draws: those in sight and a few around them, and the item at `kept` wherever
 * the list is scrolled — the one being worked on. A negative `kept` keeps none.
 */
export const keepDrawn = (kept: number) => (range: Range): number[] => {
    const indexes = defaultRangeExtractor(range)
    return kept < 0 || indexes.includes(kept) ? indexes : [...indexes, kept].sort((one, other) => one - other)
}
