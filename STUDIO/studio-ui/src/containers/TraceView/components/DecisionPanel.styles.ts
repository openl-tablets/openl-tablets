import { createStyles } from 'antd-style'
import { sectionCard } from './sectionCard.styles'

export const useStyles = createStyles(({ css, token }) => ({
    card: css`
        margin-top: ${token.marginSM}px;

        ${sectionCard(token)}
    `,
    summary: css`
        font-weight: 600;
        margin-bottom: ${token.marginXS}px;
    `,
    showAll: css`
        padding-inline: 0;
    `,
    rule: css`
        display: flex;
        align-items: baseline;
        gap: ${token.marginXS}px;
        padding: ${token.paddingXXS}px ${token.paddingXS}px;
        border-radius: ${token.borderRadiusSM}px;
    `,
    firedRule: css`
        background: ${token.colorSuccessBg};
    `,
    ruleName: css`
        min-width: 90px;
        font-weight: 600;
    `,
    conditions: css`
        display: flex;
        flex-wrap: wrap;
        gap: ${token.marginXXS}px;
    `,
    // A native button, stripped of its own chrome so only the round mark shows.
    gutter: css`
        align-self: center;
        box-sizing: content-box;
        width: 10px;
        height: 10px;
        margin: 0;
        padding: 0;
        border-radius: 50%;
        border: 1px solid ${token.colorBorder};
        background: none;
        flex: 0 0 auto;
        cursor: pointer;
        &:hover {
            border-color: ${token.colorError};
        }
    `,
    gutterActive: css`
        background: ${token.colorError};
        border-color: ${token.colorError};
    `,
    rulePicker: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        margin-bottom: ${token.marginSM}px;
    `,
    rulePickerLabel: css`
        color: ${token.colorTextTertiary};
        white-space: nowrap;
    `,
    ruleSelect: css`
        flex: 1;
        min-width: 0;
    `,
}))
