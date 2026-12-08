import type { GlobalToken } from 'antd'

/**
 * The look of a card that holds one section of the trace details: a low header with a small caption in capitals and
 * a tight body.
 */
export const sectionCard = (token: Pick<GlobalToken, 'paddingSM' | 'paddingXS' | 'fontSizeSM' | 'colorTextTertiary'>): string => `
    .ant-card-head {
        min-height: 36px;
        padding: 0 ${token.paddingSM}px;
    }

    .ant-card-head .ant-card-head-title {
        padding: ${token.paddingXS}px 0;
        font-size: ${token.fontSizeSM}px;
        font-weight: 600;
        text-transform: uppercase;
        letter-spacing: 0.05em;
        color: ${token.colorTextTertiary};
    }

    .ant-card-body {
        padding: ${token.paddingSM}px;
    }
`
