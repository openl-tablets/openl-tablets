import { createStyles } from 'antd-style'
import { compileColorsOf } from './projectsTheme'

export const useStyles = createStyles(({ css, token }) => ({
    /** The panel docks to the bottom of the project screen, under whatever tab is open. */
    panel: css`
        position: relative;
        flex: none;
        display: flex;
        flex-direction: column;
        border-top: 1px solid ${token.colorBorderSecondary};
        background: ${token.colorBgLayout};
    `,
    /** The whole header folds the panel; the counts stay in view either way. */
    header: css`
        width: 100%;
        display: flex;
        align-items: center;
        gap: ${token.marginSM}px;
        padding: ${token.paddingXS}px ${token.paddingSM}px;
        border: 0;
        background: transparent;
        color: ${token.colorText};
        cursor: pointer;
        font: inherit;
    `,
    count: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
        font-variant-numeric: tabular-nums;
        font-weight: 600;
    `,
    errorIcon: css`
        color: ${compileColorsOf(token).errors};
    `,
    warningIcon: css`
        color: ${compileColorsOf(token).warnings};
    `,
    infoIcon: css`
        color: ${compileColorsOf(token).infos};
    `,
    toggle: css`
        margin-left: auto;
        flex: none;
        color: ${token.colorTextTertiary};
        font-size: 12px;
    `,
    /** The messages scroll inside the panel, so the panel keeps the height the user gave it. */
    body: css`
        flex: 1;
        min-height: 0;
        overflow-y: auto;
        padding: 0 12px 12px;
        border-top: 1px solid ${token.colorBorderSecondary};
    `,
}))
