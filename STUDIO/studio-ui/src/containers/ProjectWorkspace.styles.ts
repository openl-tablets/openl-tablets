import { createStyles } from 'antd-style'
import { fillColumn } from '../styles/fillColumn'

export const useStyles = createStyles(({ css, token }) => ({
    /** The page beside the rail of the Projects screen: the project, and the dialogs over it. */
    page: css`
        display: flex;
        flex: 1;
        min-width: 0;
        min-height: 0;
        background: ${token.colorBgContainer};
    `,
    body: css`
        position: relative;
        ${fillColumn}
    `,
    centered: css`
        display: flex;
        align-items: center;
        justify-content: center;
        flex: 1;
        padding: ${token.paddingXL}px;
    `,
    skeleton: css`
        width: 480px;
        max-width: 100%;
    `,
}))
