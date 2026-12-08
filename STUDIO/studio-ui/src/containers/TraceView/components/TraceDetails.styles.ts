import { createStyles } from 'antd-style'
import { sectionCard } from './sectionCard.styles'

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
        ${sectionCard(token)}
    `,
    errorLocation: css`
        margin-top: ${token.marginXXS}px;
        font-size: ${token.fontSizeSM}px;
        color: ${token.colorTextTertiary};
        font-family: ${token.fontFamilyCode};
    `,
}))
