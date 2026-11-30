import { act } from '@testing-library/react'
import { layOut } from './layOut'

/** How wide the element that scrolls is shown. */
const WIDTH = 400
/** How far the element that scrolls holds content: farther than any test scrolls it. */
const CONTENT = 1_000_000

/**
 * Lays out the element a component draws to scroll in, as jsdom does not, for a test of a list drawn only while in
 * sight. The element of the test id is shown `height` tall and scrolls as far as asked; every other element is `row`
 * tall. A scroll of the element moves it at once and tells the list it scrolled.
 *
 * Laid out on the prototypes, so an element the component draws itself is laid out from its first drawing. Put back
 * once the test ends.
 *
 * @returns where the element is scrolled to, and a scroll of it as the reader makes it
 */
export const layOutScroller = (testId: string, height: number, row: number): {
    scrollTop: () => number
    scrolled: (top: number) => Promise<void>
} => {
    const tops = new WeakMap<Element, number>()
    const scroller = (): HTMLElement | null => document.querySelector(`[data-testid="${testId}"]`)
    const isScroller = (element: HTMLElement): boolean => element.getAttribute('data-testid') === testId
    const scrollTo = (element: HTMLElement, top: number): void => {
        tops.set(element, top)
        element.dispatchEvent(new Event('scroll'))
    }
    layOut(HTMLElement.prototype, 'clientHeight', function () {
        return isScroller(this) ? height : 0
    })
    layOut(HTMLElement.prototype, 'clientWidth', function () {
        return isScroller(this) ? WIDTH : 0
    })
    layOut(HTMLElement.prototype, 'scrollHeight', function () {
        return isScroller(this) ? CONTENT : 0
    })
    layOut(HTMLElement.prototype, 'offsetHeight', () => row)
    layOut(HTMLElement.prototype, 'scrollTop', function () {
        return tops.get(this) ?? 0
    })
    layOut(HTMLElement.prototype, 'scrollTo', function () {
        return ({ top }: ScrollToOptions) => scrollTo(this, top ?? tops.get(this) ?? 0)
    })
    return {
        scrollTop: () => {
            const element = scroller()
            return element ? tops.get(element) ?? 0 : 0
        },
        scrolled: async top => {
            await act(async () => {
                const element = scroller()
                if (element) {
                    scrollTo(element, top)
                }
            })
        },
    }
}
