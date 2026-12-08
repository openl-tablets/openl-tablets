import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    mark: css`
        /* Fixed size and no growing: the icon sits on the name row whatever the heading size around it. */
        flex: none;
        display: inline-flex;
        align-items: center;
        font-size: 16px;
        line-height: 1;
    `,
    pill: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
        padding: 1px 8px;
        border: 1px solid ${token.colorBorderSecondary};
        border-radius: ${token.borderRadiusSM}px;
        background: ${token.colorFillQuaternary};
        color: ${token.colorText};
        font-size: 12px;
        font-weight: 500;
        line-height: 20px;
        white-space: nowrap;

        .anticon {
            font-size: 13px;
        }
    `,
}))
