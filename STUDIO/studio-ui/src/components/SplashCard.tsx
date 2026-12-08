import type { ReactNode } from 'react'
import Logo from './Logo'
import { useStyles } from '../styles/splashCard.styles'

/** The card of a screen that stands alone in the middle of the page, such as the sign-in or an error, under the logo. */
export const SplashCard = ({ children }: { children: ReactNode }) => {
    const { styles } = useStyles()
    return (
        <div className={styles.container}>
            <div className={styles.card}>
                <Logo height={72} width={72} />
                {children}
            </div>
        </div>
    )
}
