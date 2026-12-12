import { useEffect, useState } from 'react'
import { App } from 'antd'
import { useTranslation } from 'react-i18next'
import { apiCall } from '../../services'
import { EmptyError, LOCAL_LOAD_API_OPTIONS } from '../../services/apiCall'
import { errorHandler } from '../../utils/errorHandling'

/** How long a user waits before the verification email can be sent once more, in seconds. */
const COOLDOWN = 60

/**
 * Sends the email a user verifies the address with, and holds the next one back for a minute.
 *
 * The outcome is told in a notification, except for an expired session, which the sign-in prompt answers. Nothing is
 * sent while the user is not known.
 *
 * @param username the user the email is sent to
 * @returns whether an email is being sent, the seconds left before the next one may be, and what sends it
 */
export const useResendVerification = (username: string | undefined) => {
    const { notification } = App.useApp()
    const { t } = useTranslation()
    const [sending, setSending] = useState(false)
    const [cooldown, setCooldown] = useState(0)

    useEffect(() => {
        if (cooldown <= 0) {
            return undefined
        }
        const timer = setInterval(() => setCooldown(left => (left > 0 ? left - 1 : 0)), 1000)
        return () => clearInterval(timer)
    }, [cooldown])

    const resend = async () => {
        if (!username) {
            notification.error({ title: t('users:cannot_determine_current_user') })
            return
        }
        setSending(true)
        try {
            await apiCall(`/mail/send/${encodeURIComponent(username)}`, { method: 'POST' }, LOCAL_LOAD_API_OPTIONS)
            notification.success({ title: t('users:verification_email_sent') })
            setCooldown(COOLDOWN)
        } catch (error) {
            errorHandler.logError(error)
            // An expired session is answered by the sign-in prompt; a toast would only cover it.
            if (!(error instanceof EmptyError)) {
                notification.error({ title: t('users:failed_to_send_verification_email') })
            }
        } finally {
            setSending(false)
        }
    }

    return { sending, cooldown, resend }
}
