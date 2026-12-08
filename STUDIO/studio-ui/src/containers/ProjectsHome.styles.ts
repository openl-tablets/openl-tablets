import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    compileStrip: css`
        display: inline-flex;
        flex-wrap: wrap;
        align-items: center;
        gap: ${token.marginXXS}px ${token.marginSM}px;
    `,
    compileItem: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXXS}px;
        color: ${token.colorTextSecondary};
    `,
    compileNum: css`
        color: ${token.colorText};
        font-weight: 600;
        font-variant-numeric: tabular-nums;
    `,
    /** The indexing note sits in the summary line, so it reads as part of it rather than as a button. */
    indexingToggle: css`
        height: auto;
        padding: 0;
        font-size: ${token.fontSizeSM}px;
    `,
    /** The indexing notice opens above the summary line that offers it. */
    indexingBanner: css`
        margin: ${token.marginXS}px ${token.margin}px;
    `,
    content: css`
        position: relative;
        overflow: hidden;
    `,
    scroll: css`
        height: 100%;
        overflow: auto;
    `,
}))
