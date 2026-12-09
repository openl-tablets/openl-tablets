// Error handling utilities for consistent error management across the application

/** What the caller knows of an error besides the error itself. */
interface ErrorContext {
    message?: string
    componentStack?: string | undefined
    url?: string | undefined
}

export const errorHandler = {
    /**
     * Writes an error to the console of the browser with the page and the browser it happened in, and with
     * whatever else the caller knows of it. Anything thrown that is not an error is written as its text.
     *
     * Nothing is written in tests, where any output to the console fails the test.
     */
    logError(error: unknown, context?: ErrorContext): void {
        if (import.meta.env.MODE !== 'test') {
            const known = error instanceof Error ? error : new Error(String(error))
            console.error('Error logged:', {
                message: known.message,
                stack: known.stack,
                timestamp: new Date(),
                url: window.location.href,
                userAgent: navigator.userAgent,
                ...context,
            })
        }
    },
}

// Global error event handlers
export const setupGlobalErrorHandling = (): void => {
    const originalOnError = window.onerror
    const originalOnUnhandledRejection = window.onunhandledrejection

    window.onerror = (message, source, lineno, colno, error) => {
        if (error) {
            errorHandler.logError(error, {
                // An error event hands over its message; any other event is named by its type.
                message: `Global Error: ${typeof message === 'string' ? message : message.type}`,
                url: source,
            })
        }

        if (originalOnError) {
            return originalOnError(message, source, lineno, colno, error)
        }
    }

    window.onunhandledrejection = (event) => {
        const error = event.reason instanceof Error ? event.reason : new Error(String(event.reason))
        errorHandler.logError(error, {
            message: `Unhandled Promise Rejection: ${event.reason}`,
        })

        if (originalOnUnhandledRejection) {
            return originalOnUnhandledRejection.call(window, event)
        }
    }
}
