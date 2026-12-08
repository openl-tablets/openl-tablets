import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    marks: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;

        .anticon {
            flex: none;
            font-size: 13px;
        }
    `,
    /** The repository main branch: its name and its house in blue. */
    defaultBranch: css`
        && {
            color: ${token.blue};
        }
    `,
    /** A branch closed to direct commits: its name and its shield in orange. */
    protectedBranch: css`
        && {
            color: ${token.orange};
        }
    `,
}))
