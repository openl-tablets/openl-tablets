import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    badge: css`
        margin: 0;
        border-radius: ${token.borderRadiusSM}px;
        font-size: 10px;
    `,
    actions: css`
        margin-left: auto;
        flex: none;
    `,
    /** The file path fills the header and clips, so the actions beside it never leave the pane. */
    path: css`
        flex: 1 1 auto;
        min-width: 0;
    `,
    body: css`
        flex: 1;
        min-width: 0;
        min-height: 0;
        overflow: auto;
    `,
    error: css`
        margin: 12px;
    `,
    /** A picture drawn whole in the middle of the pane, over a chequered ground that shows where it is transparent. */
    image: css`
        display: flex;
        flex: 1;
        align-items: center;
        justify-content: center;
        min-height: 0;
        padding: ${token.padding}px;
        overflow: auto;

        img {
            max-width: 100%;
            max-height: 100%;
            object-fit: contain;
            background: repeating-conic-gradient(${token.colorFillSecondary} 0 25%, transparent 0 50%) 0 0 / 16px 16px;
        }
    `,
}))
