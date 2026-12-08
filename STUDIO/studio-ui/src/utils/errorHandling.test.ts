import { errorHandler, setupGlobalErrorHandling } from './errorHandling'

describe('setupGlobalErrorHandling', () => {
    const onerror = window.onerror
    const onunhandledrejection = window.onunhandledrejection

    afterEach(() => {
        window.onerror = onerror
        window.onunhandledrejection = onunhandledrejection
    })

    it('logs an error nothing caught, and hands it on to the handler that was there', () => {
        const logError = vi.spyOn(errorHandler, 'logError')
        const previous = vi.fn()
        window.onerror = previous
        setupGlobalErrorHandling()
        const error = new Error('boom')

        window.onerror?.('boom', 'app.js', 1, 2, error)

        expect(logError).toHaveBeenCalledExactlyOnceWith(error, { message: 'Global Error: boom', url: 'app.js' })
        expect(previous).toHaveBeenCalledExactlyOnceWith('boom', 'app.js', 1, 2, error)
    })

    it('logs a rejection nothing handled, whatever it was rejected with', () => {
        const logError = vi.spyOn(errorHandler, 'logError')
        const previous = vi.fn()
        window.onunhandledrejection = previous
        setupGlobalErrorHandling()
        const event = { reason: 'no answer' } as PromiseRejectionEvent

        window.onunhandledrejection?.(event)

        expect(logError).toHaveBeenCalledExactlyOnceWith(new Error('no answer'), {
            message: 'Unhandled Promise Rejection: no answer',
        })
        expect(previous).toHaveBeenCalledExactlyOnceWith(event)
    })
})
