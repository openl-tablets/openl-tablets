import type { ReactNode } from 'react'
import { Button } from 'antd'
import { SplashCard } from '../components/SplashCard'
import { useStyles } from '../styles/splashCard.styles'

interface ErrorPageProps {
    /** The HTTP status the page stands for. */
    code: number
    /** Where the button leads, from the address of the application. */
    href: string
    /** What the button says. */
    action: string
    /** What went wrong and what to do about it. */
    children: ReactNode
}

/** A page shown in place of a screen that could not be: the status, what it means, and the way out. */
export const ErrorPage = ({ code, href, action, children }: ErrorPageProps) => {
    const { styles } = useStyles()
    return (
        <SplashCard>
            <div className={styles.code}>{code}</div>
            <div className={styles.message}>{children}</div>
            <Button href={href} size="large" type="primary">{action}</Button>
        </SplashCard>
    )
}
