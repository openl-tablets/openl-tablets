// jest-dom adds custom jest matchers for asserting on DOM nodes.
// allows you to do things like:
// expect(element).toHaveTextContent(/react/i)
// learn more: https://github.com/testing-library/jest-dom
import '@testing-library/jest-dom/vitest'
import failOnConsole from 'vitest-fail-on-console'
import { vi } from 'vitest'
import { notifyManager } from '@tanstack/react-query'

failOnConsole()

// TanStack Query tells a screen of an answer a macrotask later (setTimeout(0)), so a test that settles a read with
// `await act(async () => {})` would look before the answer is drawn. Told in a microtask, an answer of a query reaches
// the screen within that act, as the answer of a plain promise does.
notifyManager.setScheduler(queueMicrotask)

// jsdom doesn't implement MessageChannel — React's scheduler uses it to commit async work.
// Route through setTimeout(0) (owned by jsdom and drained before env teardown), so any pending
// React work either runs before teardown or is silently abandoned with the timers — instead of
// firing post-teardown on Node's setImmediate fallback and raising "ReferenceError: window is
// not defined" from react-dom-client.
class JsdomMessageChannel {
    port1: { onmessage: ((ev: MessageEvent) => void) | null } = { onmessage: null }
    port2 = {
        postMessage: (data: unknown) => {
            setTimeout(() => {
                this.port1.onmessage?.({ data } as MessageEvent)
            }, 0)
        },
    }
}
globalThis.MessageChannel = JsdomMessageChannel as unknown as typeof MessageChannel

// jsdom doesn't implement ResizeObserver (used by @rc-component/resize-observer via Ant Design)
globalThis.ResizeObserver = class {
    observe = vi.fn()
    unobserve = vi.fn()
    disconnect = vi.fn()
}

// jsdom doesn't implement matchMedia (used by Ant Design responsiveObserver)
window.matchMedia = vi.fn((query: string) => ({
    addListener: vi.fn(),
    addEventListener: vi.fn(),
    dispatchEvent: vi.fn(),
    matches: false,
    media: query,
    onchange: null,
    removeListener: vi.fn(),
    removeEventListener: vi.fn(),
})) as typeof window.matchMedia

// jsdom doesn't implement getComputedStyle with pseudoElt (used by Ant Design Modal for scrollbar)
const originalGetComputedStyle = window.getComputedStyle
window.getComputedStyle = (elt: Element, pseudoElt?: string | null) =>
    pseudoElt
        ? ({ getPropertyValue: () => '', getPropertyPriority: () => '', cssText: '', length: 0, parentRule: null } as unknown as CSSStyleDeclaration)
        : originalGetComputedStyle.call(window, elt)
