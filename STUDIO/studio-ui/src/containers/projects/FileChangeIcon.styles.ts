import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    icon: css`
        display: inline-flex;
        flex: none;
        align-items: center;
        justify-content: center;
        width: 16px;
        height: 16px;
        border-radius: ${token.borderRadiusSM}px;
        font-size: 11px;
        line-height: 1;
    `,
    added: css`
        color: ${token.colorSuccess};
        background: ${token.colorSuccessBg};
    `,
    modified: css`
        color: ${token.colorWarning};
        background: ${token.colorWarningBg};
    `,
    deleted: css`
        color: ${token.colorError};
        background: ${token.colorErrorBg};
    `,
}))
