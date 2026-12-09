import { QueryClient } from '@tanstack/react-query'

/**
 * How long a read is trusted with no change told of.
 *
 * Changes normally arrive as server pings or as actions of this tab, and either drops the reads. The age limit catches
 * what those miss: a lost ping, a laptop waking up.
 */
export const READ_TRUST_MS = 5 * 60_000

/**
 * The reads of the screens, kept for the next screen that asks for the same.
 *
 * Screens asking for the same thing at the same moment share one request. A read is trusted for
 * {@link READ_TRUST_MS}, and forgotten that long after the last screen that showed it went away.
 *
 * A failed read is not tried again: the screen says why it failed, and the next screen asks again. A read made offline
 * fails at once rather than waiting for the network, and coming back to the window reads nothing again unless the
 * screen asks for it.
 *
 * A screen reads through the hooks of TanStack Query given this client, rather than one put in the React context, so
 * it is drawn the same with or without the screens around it.
 *
 * @author Yury Molchan
 */
export const queryClient = new QueryClient({
    defaultOptions: {
        queries: {
            staleTime: READ_TRUST_MS,
            gcTime: READ_TRUST_MS,
            retry: false,
            networkMode: 'always',
            refetchOnWindowFocus: false,
        },
    },
})
