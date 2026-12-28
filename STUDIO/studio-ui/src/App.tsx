import { Suspense, useEffect } from 'react'
import { router } from './routes'
import { App as AntApp, Skeleton } from 'antd'
import { useAppStore, useNotificationStore, useUserStore } from 'store'
import { RouterProvider } from 'react-router/dom'
import { SecurityProvider } from './providers/SecurityProvider'
import { CONFIG } from './services'
import ErrorBoundary from './components/ErrorBoundary'
import { errorHandler, setupGlobalErrorHandling } from './utils/errorHandling'
import { AppStyles } from './App.styles.ts'
import { PopupsBridge } from './services/popups'
import { AppThemeProvider } from './providers/AppThemeProvider'
import { UserProfileCompletionModal } from './containers/users/UserProfileCompletionModal'
import { isUserProfileComplete } from './utils/userProfile'
import { readStored, removeStored, writeStored } from './utils/localStore'
import { EXECUTION_EDITOR_NAVIGATION } from './services/executionWindow'
import { startTelemetry } from './services/telemetry'

/** Where the tab remembers the page it reloaded for the sign-in. */
const RELOADED_PAGE_KEY = 'openl.signIn.reloadedPage'

/**
 * Takes a signed-out user to the sign-in.
 *
 * The page is reloaded, the context root included, so that the server answers its address with the sign-in it is
 * configured for: the login form or an identity provider (SAML, OAuth2). The server brings the user back to the page
 * afterwards.
 *
 * A page that comes back from that reload still signed out opens the login page instead of reloading again: its
 * server guards no page, as the Vite dev server does not. The login page replaces the page in the history, as a
 * redirect of the server does.
 *
 * The tab remembers the reloaded page until the login page is opened for it or the user signs in.
 */
const goToSignIn = (loginPage: string) => {
    if (readStored(RELOADED_PAGE_KEY, 'sessionStorage') === location.href) {
        removeStored(RELOADED_PAGE_KEY, 'sessionStorage')
        location.replace(loginPage)
    } else {
        writeStored(RELOADED_PAGE_KEY, location.href, 'sessionStorage')
        location.reload()
    }
}

function App() {
    // Each part is read on its own: the root drawn on a whole store would be drawn again, and every screen with it, on
    // each change of the loading overlay or of the notification.
    const showLogin = useAppStore(state => state.showLogin)
    const fetchUserProfile = useUserStore(state => state.fetchUserProfile)
    const isLoggedIn = useUserStore(state => state.isLoggedIn)
    const userProfile = useUserStore(state => state.userProfile)
    const initializeWebSocket = useNotificationStore(state => state.initializeWebSocket)
    const cleanupWebSocket = useNotificationStore(state => state.cleanupWebSocket)

    const loginPage = `${CONFIG.CONTEXT}/login`
    const leavesForSignIn = showLogin && location.pathname !== loginPage
    const incompleteProfile = userProfile && !isUserProfileComplete(userProfile) ? userProfile : undefined

    useEffect(() => {
        // Set up global error handling
        setupGlobalErrorHandling()

        void fetchUserProfile()
    }, [fetchUserProfile])

    useEffect(() => {
        const navigateFromResults = (event: Event) => {
            const href: unknown = (event as CustomEvent<unknown>).detail
            if (typeof href !== 'string') return
            const destination = new URL(href, location.href)
            if (destination.origin !== location.origin || !destination.pathname.startsWith(`${CONFIG.CONTEXT}/`)) return
            // Tells the window that asks that the editor takes the address
            event.preventDefault()
            void router.navigate(`${destination.pathname.slice(CONFIG.CONTEXT.length)}${destination.search}${destination.hash}`)
        }
        window.addEventListener(EXECUTION_EDITOR_NAVIGATION, navigateFromResults)
        return () => window.removeEventListener(EXECUTION_EDITOR_NAVIGATION, navigateFromResults)
    }, [])

    useEffect(() => {
        if (isLoggedIn) {
            // Initialize WebSocket connection for real-time notifications
            initializeWebSocket()
            // The telemetry settings are read signed in: the server passes the data of a signed-in user on only
            void startTelemetry()
        }

        return () => {
            // Clean up WebSocket connection when component unmounts or user logs out
            cleanupWebSocket()
        }
    }, [isLoggedIn, initializeWebSocket, cleanupWebSocket])

    // Not in the render: a page drawn again before it unloads would take its own reload for one that came back.
    useEffect(() => {
        if (leavesForSignIn) {
            goToSignIn(loginPage)
        } else if (isLoggedIn) {
            // Signed in through the server: a session lost later is reloaded through it again.
            removeStored(RELOADED_PAGE_KEY, 'sessionStorage')
        }
    }, [leavesForSignIn, isLoggedIn, loginPage])

    if (leavesForSignIn) {
        return null
    }

    // The surface is painted at once; the screens wait for the user profile behind it.
    return (
        <AppThemeProvider>
            <AppStyles />
            {(showLogin || isLoggedIn) && (
                <ErrorBoundary
                    onError={(error, errorInfo) => {
                        errorHandler.logError(error, {
                            componentStack: errorInfo?.componentStack || undefined,
                            message: `App Level Error: ${error.message}`,
                        })
                    }}
                >
                    <Suspense fallback={<Skeleton active style={{ padding: 24 }} />}>
                        <AntApp>
                            <PopupsBridge />
                            {/* The server refuses what a screen reads until the profile is complete. */}
                            {incompleteProfile ? (
                                <UserProfileCompletionModal
                                    open
                                    required
                                    onSave={fetchUserProfile}
                                    profile={incompleteProfile}
                                />
                            ) : (
                                <SecurityProvider>
                                    <RouterProvider router={router} />
                                </SecurityProvider>
                            )}
                        </AntApp>
                    </Suspense>
                </ErrorBoundary>
            )}
        </AppThemeProvider>
    )
}

export default App
