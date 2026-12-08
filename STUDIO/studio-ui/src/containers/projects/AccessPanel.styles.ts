import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    panel: css`
        padding: 16px;
    `,
    head: css`
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        margin-bottom: 12px;
    `,
    hint: css`
        color: ${token.colorTextTertiary};
        font-size: 14px;
    `,
    table: css`
        width: 100%;
        border-collapse: collapse;
        border: 1px solid ${token.colorBorderSecondary};
        border-radius: ${token.borderRadiusLG}px;
        overflow: hidden;
        font-size: 14px;

        th {
            padding: 10px 12px;
            border-bottom: 1px solid ${token.colorBorderSecondary};
            background: ${token.colorFillQuaternary};
            text-align: left;
        }

        td {
            padding: 10px 12px;
            border-bottom: 1px solid ${token.colorFillQuaternary};
        }

        tr:last-child td {
            border-bottom: none;
        }
    `,
    subject: css`
        display: inline-flex;
        align-items: center;
        gap: 8px;
        font-weight: 500;

        .anticon {
            color: ${token.colorTextTertiary};
        }
    `,
    kind: css`
        color: ${token.colorTextTertiary};
    `,
    roleCell: css`
        width: 200px;
    `,
    sourceCell: css`
        width: 160px;
    `,
    actionsCell: css`
        width: 56px;
        text-align: right;
    `,
}))
