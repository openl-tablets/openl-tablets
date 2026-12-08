import { createStyles } from 'antd-style'
import { fillColumn } from '../styles/fillColumn'

export const useStyles = createStyles(({ css, token }) => ({
    /** The table and, beside it, what the table says about itself. */
    withDetails: css`
        display: flex;
        flex: 1;
        min-width: 0;
        min-height: 0;
    `,
    main: css`
        ${fillColumn}
    `,
    /**
     * The table is drawn at the width its own text needs, and the canvas scrolls around it.
     *
     * The canvas is the plain ground of the theme, and the frame around the table sets it apart from the page.
     */
    canvas: css`
        flex: 1;
        min-width: 0;
        min-height: 0;
        overflow: auto;
        padding: ${token.padding}px;
        background: ${token.colorBgBase};
    `,
    /** The invitation to read further, under the rows already drawn. */
    more: css`
        display: flex;
        justify-content: center;
        padding: ${token.paddingSM}px 0;
    `,
}))
