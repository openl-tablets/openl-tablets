import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    rail: css`
        position: relative;
        flex: none;
    `,
    /** The row the panel is folded and unfolded from, above whatever the panel shows. */
    top: css`
        padding: 8px 12px 0;
    `,
    segmented: css`
        width: 100%;
    `,
    /** The edge the rail is dragged by; it widens on hover so it can be grabbed without aiming. */
    resizer: css`
        position: absolute;
        top: 0;
        right: -3px;
        bottom: 0;
        width: 6px;
        height: auto;
        margin: 0;
        border: none;
        background: transparent;
        cursor: col-resize;
        touch-action: none;
        z-index: 2;

        &:hover,
        &:active {
            background: ${token.colorPrimaryBorder};
        }
    `,
}))
