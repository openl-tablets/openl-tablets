import { render } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useWindowFocus } from './useWindowFocus'

const Probe = ({ onFocus }: { onFocus: () => void }) => {
    useWindowFocus(onFocus)
    return null
}

/** Makes the document visible or hidden, as switching tabs does, and tells it. */
const showDocument = (visibility: DocumentVisibilityState) => {
    vi.spyOn(document, 'visibilityState', 'get').mockReturnValue(visibility)
    document.dispatchEvent(new Event('visibilitychange'))
}

describe('useWindowFocus', () => {
    beforeEach(() => {
        vi.spyOn(document, 'hasFocus').mockReturnValue(true)
    })

    afterEach(() => {
        vi.restoreAllMocks()
    })

    it('fires once when the user comes back to the tab, which shows the document and focuses the window', () => {
        const onFocus = vi.fn()
        render(<Probe onFocus={onFocus} />)

        window.dispatchEvent(new Event('blur'))
        showDocument('hidden')
        showDocument('visible')
        window.dispatchEvent(new Event('focus'))

        expect(onFocus).toHaveBeenCalledTimes(1)
    })

    it('fires when the window is focused again after another window had the focus', () => {
        const onFocus = vi.fn()
        render(<Probe onFocus={onFocus} />)

        window.dispatchEvent(new Event('blur'))
        window.dispatchEvent(new Event('focus'))
        window.dispatchEvent(new Event('blur'))
        window.dispatchEvent(new Event('focus'))

        expect(onFocus).toHaveBeenCalledTimes(2)
    })

    it('fires when a tab opened in the background is shown', () => {
        vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden')
        const onFocus = vi.fn()
        render(<Probe onFocus={onFocus} />)

        showDocument('visible')

        expect(onFocus).toHaveBeenCalledTimes(1)
    })

    it('stays quiet while the tab has not been left, or is hidden', () => {
        const onFocus = vi.fn()
        render(<Probe onFocus={onFocus} />)

        window.dispatchEvent(new Event('focus'))
        showDocument('hidden')
        window.dispatchEvent(new Event('focus'))

        expect(onFocus).not.toHaveBeenCalled()
    })

    it('stops listening after unmount', () => {
        const onFocus = vi.fn()
        const { unmount } = render(<Probe onFocus={onFocus} />)
        unmount()

        window.dispatchEvent(new Event('blur'))
        window.dispatchEvent(new Event('focus'))

        expect(onFocus).not.toHaveBeenCalled()
    })
})
