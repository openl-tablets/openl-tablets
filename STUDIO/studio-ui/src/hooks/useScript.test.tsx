import { renderHook } from '@testing-library/react'
import { useScript } from './useScript'

const scripts = () => Array.from(document.body.querySelectorAll('script'))
const sources = () => scripts().map(script => script.getAttribute('src'))

describe('useScript', () => {
    it('adds the scripts to the page and takes them away once unmounted', () => {
        const { unmount } = renderHook(() => useScript(['/extra/one.js', '/extra/two.js']))

        expect(sources()).toEqual(['/extra/one.js', '/extra/two.js'])

        unmount()

        expect(sources()).toEqual([])
    })

    it('keeps the scripts loaded when the same addresses come again in a new list', () => {
        const { rerender, unmount } = renderHook(({ src }) => useScript(src), { initialProps: { src: ['/extra/one.js'] } })
        const [loaded] = scripts()

        rerender({ src: ['/extra/one.js'] })

        expect(scripts()).toHaveLength(1)
        expect(scripts()[0]).toBe(loaded)

        rerender({ src: ['/extra/two.js'] })

        expect(sources()).toEqual(['/extra/two.js'])
        unmount()
    })

    it('adds a single script and none for no address', () => {
        const { rerender, unmount } = renderHook<void, { src: string | undefined }>(({ src }) => useScript(src), {
            initialProps: { src: '/extra/one.js' },
        })

        expect(sources()).toEqual(['/extra/one.js'])

        rerender({ src: undefined })

        expect(sources()).toEqual([])
        unmount()
    })
})
