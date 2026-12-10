import { useCallback, useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { Button, Spin } from 'antd'
import { SplashCard } from '../components/SplashCard'
import { apiCall } from '../services'
import { LOCAL_LOAD_API_OPTIONS } from '../services/apiCall'
import { useResendVerification } from './users/useResendVerification'
import { useUserStore } from 'store'
import { useTranslation } from 'react-i18next'
import { useStyles } from '../styles/splashCard.styles'

export const EmailVerification = () => {
    const location = useLocation()
    const navigate = useNavigate()
    const [loading, setLoading] = useState(false)
    const [status, setStatus] = useState<'success' | 'error' | null>(null)
    const { userProfile } = useUserStore()
    const { sending, cooldown, resend } = useResendVerification(userProfile?.username)
    const [redirectCountdown, setRedirectCountdown] = useState(10)
    const { t } = useTranslation()
    const { cx, styles } = useStyles()

    // Opens the home page afresh, so the session reads the verified user again.
    const reloadHome = useCallback(() => {
        void navigate('/')
        window.location.reload()
    }, [navigate])
    // Handle verification on mount
    useEffect(() => {
        const queryParams = new URLSearchParams(location.search)
        const token = queryParams.get('token')
        if (!token) {
            reloadHome()
            return
        }
        setLoading(true)
        // The token comes from the address the reader followed, so it stays one segment of the path whatever it holds.
        // A token refused shows on this page, not as an error page in its place.
        apiCall(`/mail/verify/${encodeURIComponent(token)}`, undefined, LOCAL_LOAD_API_OPTIONS)
            .then(() => setStatus('success'))
            .catch(() => setStatus('error'))
            .finally(() => setLoading(false))
    }, [location.search, reloadHome])

    // Count down after success, and open the home page once the countdown is over
    useEffect(() => {
        if (status !== 'success') {
            return undefined
        }
        setRedirectCountdown(10)
        const timer = setInterval(() => setRedirectCountdown(prev => Math.max(prev - 1, 0)), 1000)
        return () => clearInterval(timer)
    }, [status])

    useEffect(() => {
        if (status === 'success' && redirectCountdown === 0) {
            reloadHome()
        }
    }, [status, redirectCountdown, reloadHome])

    if (loading) {
        return (
            <div className={styles.container}>
                <Spin size="large" />
            </div>
        )
    }

    if (status === 'success') {
        return (
            <SplashCard>
                <div className={styles.title}>{t('users:email_verified_title')}</div>
                <div className={styles.subTitle}>
                    {t('users:email_verified_message')}<br /><br />
                    <span className={styles.note}>
                        {t('users:email_verified_redirect', { seconds: redirectCountdown })}
                    </span>
                </div>
                <Button block onClick={() => reloadHome()} size="large" type="primary">
                    {t('users:go_to_main_page')}
                </Button>
            </SplashCard>
        )
    }
    if (status === 'error') {
        return (
            <SplashCard>
                <div className={cx(styles.title, styles.titleError)}>{t('users:verification_failed_title')}</div>
                <div className={styles.subTitle}>
                    {t('users:verification_failed_message_1')}<br /><br />
                    {t('users:verification_failed_message_2')}
                </div>
                <div className={styles.note} style={{ textAlign: 'center', width: '100%' }}>
                    {t('users:verification_failed_resend_prompt')}
                    <Button
                        block
                        disabled={!userProfile?.username || cooldown > 0}
                        loading={sending}
                        onClick={resend}
                        style={{ marginTop: 12 }}
                        type="primary"
                    >
                        {t('users:send_verification_email')}
                    </Button>
                    {cooldown > 0 && (
                        <div style={{ marginTop: 8 }}>
                            {t('users:resend_verification_email_timer', { seconds: cooldown })}
                        </div>
                    )}
                </div>
            </SplashCard>
        )
    }
    return null
}
