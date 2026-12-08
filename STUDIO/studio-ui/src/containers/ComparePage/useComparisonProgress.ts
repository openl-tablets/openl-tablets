import { useEffect } from 'react'
import { useExecutionProgress } from 'containers/execution/useExecutionProgress'
import { comparisonStatusTopic } from 'services/compare'
import type { ComparisonStatus } from 'types/compare'

export { isFinished } from 'services/executionStatus'

export interface ComparisonProgress {
    status: ComparisonStatus | null
    error: string | null
    /** Whether the screen is listening. Until it is, the comparison may have ended unheard. */
    subscribed: boolean
}

/**
 * Follows one comparison as the server reports it.
 *
 * The comparison is watched from the moment it is named until it is dropped, so a screen that starts
 * another comparison sees the progress of that one and nothing of the previous.
 *
 * A topic carries only what happens while it is listened to, and the connection is opened when the
 * comparison is started, so the progress says whether the screen is listening yet. A comparison that
 * ends before that has to be asked about.
 */
export const useComparisonProgress = (comparisonId: string | null): ComparisonProgress => {
    const { status, error, subscribed, reset } = useExecutionProgress(
        comparisonId ? comparisonStatusTopic(comparisonId) : null
    )

    // What the previous comparison reported is forgotten, and only when another one is named: a
    // connection that drops and comes back says nothing about the comparison itself.
    useEffect(reset, [comparisonId, reset])

    // A reason that says nothing is no reason: the screen then says what happened in words of its own.
    return { status, error: error || null, subscribed }
}
