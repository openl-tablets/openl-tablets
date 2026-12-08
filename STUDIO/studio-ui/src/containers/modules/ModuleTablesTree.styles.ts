import { createStyles } from 'antd-style'
import { compileColorsOf } from '../projects/projectsTheme'
import { LIST_PAGE_COLORS } from '../../styles/listPageTheme'

export const useStyles = createStyles(({ css, token }) => ({
    /**
     * A table switched off by its `active` property is written in the module but takes no part in the rules.
     * The Editor drew it faint, and the rail keeps that: the row is read as present but out of play.
     */
    inactive: css`
        opacity: 0.45;
    `,
    state: css`
        padding: ${token.paddingSM}px ${token.padding}px;
    `,
    /** The note telling how many tables the type filter hides from the search. */
    hidden: css`
        padding: ${token.paddingXXS}px ${token.padding}px;
    `,
    /** A row with errors under it, named the way the Editor named it: in the error colour. */
    broken: css`
        color: ${compileColorsOf(token).errors};
    `,
    /** How many errors the row stands for, as the badge the Editor put at the end of the row. */
    errors: css`
        display: inline-block;
        min-width: 17px;
        padding: 0 ${token.paddingXXS}px;
        border-radius: ${token.borderRadiusSM}px;
        /* The fill of a solid badge: deepened until its white count reads at 4.5:1 in every theme. */
        background: ${LIST_PAGE_COLORS.statusFailed};
        color: ${token.colorTextLightSolid};
        font-size: ${token.fontSizeSM}px;
        line-height: ${token.fontSizeSM + 5}px;
        text-align: center;
    `,
    /** Holds the mark over the table's own icon, which the tree draws in a box of its own width. */
    marked: css`
        position: relative;
    `,
    /**
     * The mark on a table some test exercises, in the corner of that table's icon, as the Editor drew it.
     * It sits over the icon rather than beside it: the tree gives a row one icon's width, and a second glyph
     * on that line would push the name out of place.
     */
    tested: css`
        position: absolute;
        right: -2px;
        bottom: 0;
        color: ${compileColorsOf(token).ok};
        font-size: ${token.fontSizeSM - 3}px;
    `,
}))
