import type { ReactNode } from 'react'
import { createStyles } from 'antd-style'
import { useSharedStyles } from './sharedStyles'

const useStyles = createStyles(({ css, token }) => ({
    /** Inherits the surrounding font-size so each context sets the value size it needs. */
    base: css`
        line-height: 18px;
    `,
    muted: css`
        color: ${token.colorTextTertiary};
    `,
    ellipsis: css`
        display: inline-block;
        max-width: 100%;
        /* Lets the chip shrink inside a flex row instead of forcing it wider than its cell. */
        min-width: 0;
        vertical-align: middle;
    `,
}))

interface ValueTextProps {
    children: ReactNode
    /** Truncate with an ellipsis instead of wrapping. */
    ellipsis?: boolean
    className?: string
    title?: string
    'data-testid'?: string
}

/**
 * Muted inline value text (repository names, branches, paths, revisions, service names). The font-size is
 * inherited from the surrounding context, so the same value reads at the size that context uses.
 */
export const ValueText = ({ children, ellipsis, className, title, 'data-testid': testId }: ValueTextProps) => {
    const { styles: shared } = useSharedStyles()
    const { styles, cx } = useStyles()
    return (
        <span
            data-testid={testId}
            title={title}
            className={cx(
                styles.base,
                styles.muted,
                ellipsis && shared.ellipsis,
                ellipsis && styles.ellipsis,
                className
            )}
        >
            {children}
        </span>
    )
}
