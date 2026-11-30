import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    // The details of a frame scroll as one, the traced table with them.
    scroller: css`
        height: 100%;
        overflow: auto;
    `,
    // The details, one under another. Held in one box inside the scroller of a frame, so where the traced table
    // begins follows everything above it as it grows or shrinks.
    body: css`
        display: flex;
        flex-direction: column;
        gap: ${token.marginSM}px;
    `,
    detailsCentered: css`
        align-items: center;
        justify-content: center;
    `,
    frameTitle: css`
        font-weight: 600;
        font-size: ${token.fontSizeLG}px;
        color: ${token.colorText};
    `,
    errorsCard: css`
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
    `,
    errorLocation: css`
        margin-top: ${token.marginXXS}px;
        font-size: ${token.fontSizeSM}px;
        color: ${token.colorTextTertiary};
        font-family: ${token.fontFamilyCode};
    `,
}))
