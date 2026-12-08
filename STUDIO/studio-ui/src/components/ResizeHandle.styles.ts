import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    /** The grip widens on hover, so the edge can be grabbed without aiming at it. */
    handle: css`
        position: absolute;
        margin: 0;
        border: none;
        background: transparent;
        touch-action: none;
        z-index: 2;

        &:hover,
        &:active {
            background: ${token.colorPrimaryBorder};
        }
    `,
    top: css`
        top: -3px;
        right: 0;
        left: 0;
        height: 6px;
        cursor: row-resize;
    `,
    bottom: css`
        right: 0;
        bottom: -3px;
        left: 0;
        height: 6px;
        cursor: row-resize;
    `,
    left: css`
        top: 0;
        bottom: 0;
        left: -3px;
        width: 6px;
        height: auto;
        cursor: col-resize;
    `,
    right: css`
        top: 0;
        right: 0;
        bottom: 0;
        width: 6px;
        height: auto;
        cursor: col-resize;
    `,
}))
