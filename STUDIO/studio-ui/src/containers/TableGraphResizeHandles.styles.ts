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
        padding: 0;
        background: ${token.colorBgContainer};
        border: 1px solid ${token.colorPrimary};
        border-radius: 2px;
        touch-action: none;

        // the text colour stands out on the canvas in every theme, where the primary one of a light theme may not
        &:focus-visible {
            outline: 2px solid ${token.colorText};
            outline-offset: 1px;
        }
    `,
}))
