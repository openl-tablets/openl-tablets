import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    list: css`
        display: flex;
        flex-direction: column;
        gap: ${token.marginXS}px;
    `,
    item: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        min-width: 0;
    `,
    field: css`
        flex: 1;
        min-width: 0;
    `,
    add: css`
        align-self: flex-start;
        padding: 0;
    `,
}))
