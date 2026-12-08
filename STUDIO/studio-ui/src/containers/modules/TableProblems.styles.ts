import { createStyles } from 'antd-style'
import { compileColorsOf } from '../projects/projectsTheme'

export const useStyles = createStyles(({ css, token }) => ({
    section: css`
        position: relative;
        flex: none;
        border-bottom: 1px solid ${token.colorBorderSecondary};
        background: ${token.colorBgContainer};
    `,
    /** The heading folds the panel, so it is a button — the frame of one is not what a heading reads as. */
    header: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        width: 100%;
        padding: ${token.paddingXXS}px ${token.padding}px;
        border: none;
        background: none;
        cursor: pointer;
        user-select: none;
    `,
    /** The mark that says which way the heading folds, sitting where the button used to. */
    fold: css`
        margin-left: auto;
        color: ${token.colorTextTertiary};
    `,
    title: css`
        font-size: ${token.fontSizeSM}px;
        font-weight: 600;
        color: ${token.colorTextSecondary};
    `,
    count: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXXS}px;
        font-size: ${token.fontSizeSM}px;
        color: ${token.colorTextSecondary};
    `,
    errorMark: css`
        color: ${compileColorsOf(token).errors};
    `,
    warningMark: css`
        color: ${compileColorsOf(token).warnings};
    `,
    infoMark: css`
        color: ${compileColorsOf(token).infos};
    `,
    /** The notice on a table nothing here can write — the one the Editor put at the top of its Problems. */
    partial: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        padding: ${token.paddingXXS}px ${token.padding}px;
        font-size: ${token.fontSizeSM}px;
        color: ${token.colorTextSecondary};
    `,
    /** Holds the messages and the grip that sizes them, so the grip is measured against what it sizes. */
    resizable: css`
        position: relative;
    `,
    /**
     * The messages take the room they need, up to the height the section was dragged to, and scroll inside it, so a
     * table with few of them is not pushed down under the problems panel at the foot of the screen (EPBDS-17076).
     */
    body: css`
        overflow: auto;
        padding: 0 ${token.padding}px ${token.paddingSM}px;
    `,
}))
