import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css }) => ({
    root: css`
        min-width: 0;
    `,
    text: css`
        white-space: pre-wrap;
        overflow-wrap: anywhere;
        line-height: 1.45;
    `,
    strong: css`
        font-weight: 500;
    `,
    toggle: css`
        display: inline-flex;
        height: auto;
        margin-top: 2px;
        padding: 0;
        font-size: 12px;
        line-height: 1.4;
    `,
}))
