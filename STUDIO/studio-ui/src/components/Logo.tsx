import type { FC } from 'react'
import { useStyles } from './Logo.styles'

interface LogoProps {
    width?: number | string
    height?: number | string
}

/** The OpenL cube, drawn in the colours of the theme and appearance in force. */
const Logo: FC<LogoProps> = ({ width = 24, height = 24 }) => {
    const { styles } = useStyles()
    return (
        <svg fill="none" height={height} viewBox="-1066 -1200 2132 2400" width={width} xmlns="http://www.w3.org/2000/svg">
            <path className={styles.outline} d="M0 1000 866 500 866-500 0-1000-866-500-866 500Z" strokeLinejoin="round" strokeWidth="400" />
            <path className={styles.lit} d="M0 1000 l866-500 0-500-866 500-866-500 0 500z" />
            <path className={styles.shaded} d="M0 500 l866-500 0-500-866 500-866-500 0 500z" />
            <path className={styles.dark} d="M0-1000-866-500 0 0 866-500Z" />
            <path
                className={styles.edges}
                d="M0 500 433 250 433-250 0-500-433-250-433 250Z M0 1000 866 500 866-500 0-1000-866-500-866 500Z M0 1000 L0 0-866-500M866-500 0 0"
                strokeLinejoin="round"
                strokeWidth="75"
            />
        </svg>
    )
}

export default Logo
