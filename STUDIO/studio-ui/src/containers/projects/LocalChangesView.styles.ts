import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    root: css`
        min-height: 100%;
        background: ${token.colorBgContainer};
    `,
    table: css`
        table-layout: auto;
    `,
    fit: css`
        width: 1px;
        white-space: nowrap;
    `,
    compareCell: css`
        text-align: center !important;
    `,
    actionCell: css`
        text-align: right !important;
    `,
    actionText: css`
        display: inline-block;
        margin: 0;
        padding: 0;
        color: ${token.colorPrimary};
        font-family: inherit;
        font-size: 14px;
        font-weight: 400;
        line-height: 22px;
    `,
    selectedRow: css`
        td {
            background: ${token.colorPrimaryBg};
        }

        &:hover td {
            background: ${token.colorPrimaryBg};
        }
    `,
    actions: css`
        display: flex;
        justify-content: flex-end;
        padding: 0 ${token.padding}px ${token.padding}px;
    `,
    state: css`
        padding: ${token.padding}px;
    `,
}))
