import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    /** The rail is dragged by its right edge, which the grip is laid along. */
    resizable: css`
        position: relative;
    `,
    /** Whatever narrows the list, spaced as the header of the projects rail, and the handle that folds the rail. */
    top: css`
        flex: none;
        display: flex;
        align-items: center;
        gap: ${token.marginXXS}px;
        padding: ${token.paddingSM}px ${token.padding}px;

        & > :first-child {
            flex: 1;
            min-width: 0;
        }
    `,
    /**
     * The list scrolls inside itself: it draws the rows in sight and no more, so a list of thousands of rows scrolls
     * as fast as one of ten.
     */
    body: css`
        flex: 1;
        min-height: 0;
        overflow: hidden;
        padding: 4px 8px 12px;
    `,
}))
