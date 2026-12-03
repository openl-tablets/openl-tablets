import { createStyles } from 'antd-style'

/** How big a handle is drawn, in px of the screen. */
export const HANDLE_SIZE = 8

export const useStyles = createStyles(({ css, token }) => ({
    handle: css`
        position: absolute;
        z-index: 1;
        width: ${HANDLE_SIZE}px;
        height: ${HANDLE_SIZE}px;
        box-sizing: border-box;
        background: ${token.colorBgContainer};
        border: 1px solid ${token.colorPrimary};
        border-radius: 2px;
        touch-action: none;
    `,
}))
