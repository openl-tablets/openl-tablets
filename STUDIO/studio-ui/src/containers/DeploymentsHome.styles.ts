import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    /** The repository entry of the rail carries the badge across the whole line. */
    repoBadge: css`
        flex: 1;
    `,
    /**
     * The deployment name is the way into the deployment, so the button owns the cell: it carries the
     * padding the row would have given it, and the whole height of the line opens the deployment.
     */
    nameCell: css`
        && {
            padding: 0;
        }
    `,
    nameButton: css`
        display: flex;
        align-items: center;
        width: 100%;
        min-height: 46px;
        padding: ${token.paddingSM}px ${token.padding}px;
        border: none;
        background: none;
        cursor: pointer;
        color: inherit;

        &:hover {
            color: ${token.colorPrimary};
        }
    `,
    name: css`
        min-width: 0;
        max-width: 460px;
        font-weight: 600;
    `,
}))
