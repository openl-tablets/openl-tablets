import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    body: css`
        font-size: 13px;
        line-height: 1.6;

        p {
            margin: 0 0 12px;
        }

        ul {
            margin: 0 0 12px;
            padding-left: 20px;
        }

        li {
            margin-bottom: 8px;
        }

        code {
            font-family: ${token.fontFamilyCode};
            font-size: 12px;
        }

        pre {
            margin: 6px 0 0;
            padding: 8px 10px;
            border-radius: ${token.borderRadiusSM}px;
            background: ${token.colorFillQuaternary};
            font-family: ${token.fontFamilyCode};
            font-size: 12px;
            white-space: pre-wrap;
        }
    `,
}))
