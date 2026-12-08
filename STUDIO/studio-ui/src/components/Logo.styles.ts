import { createStyles } from 'antd-style'
import { LIST_PAGE_COLORS } from '../styles/listPageTheme'

/**
 * The colours of the mark, taken from the palette in force so the logo turns with the theme and the appearance.
 *
 * The three faces of the cube step from the primary colour to the brand colour; the outline is the brand
 * colour, and the edges between the faces are drawn in the colour that reads on the primary one — light in the
 * light appearance, dark in the dark one.
 */
export const useStyles = createStyles(({ css, token }) => ({
    outline: css`
        stroke: ${LIST_PAGE_COLORS.brand};
    `,
    lit: css`
        fill: ${token.colorPrimary};
    `,
    shaded: css`
        fill: color-mix(in srgb, ${token.colorPrimary} 55%, ${LIST_PAGE_COLORS.brand});
    `,
    dark: css`
        fill: ${LIST_PAGE_COLORS.brand};
    `,
    edges: css`
        stroke: ${token.colorTextLightSolid};
    `,
}))
