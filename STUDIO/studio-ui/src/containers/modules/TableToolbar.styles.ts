import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    /** What exercises the table, named beside the actions as the old toolbar named it. */
    tests: css`
        display: flex;
        flex-direction: column;
        /* Each name starts where the one above it starts: a button fills the column and centres its own
           label, which leaves a list of names of different lengths wandering from line to line. */
        align-items: flex-start;
        gap: 2px;
        /* It stands beside the actions and takes the rest of the band, and a long name is cut short to fit.
           It goes under the actions only where less than a short name would fit beside them. */
        flex: 1 1 200px;
        min-width: 200px;
        max-width: calc(100% - ${token.marginLG}px);
        margin-left: ${token.marginLG}px;
        line-height: 1.2;
    `,
    testsTitle: css`
        font-size: ${token.fontSizeSM}px;
        font-weight: 600;
    `,
    /** The one that is named, and the way to the rest, side by side. */
    testsLine: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXXS}px;
        max-width: 100%;
    `,
    /** A name too long for the band is cut short, so the way to the rest stays in view. */
    testLink: css`
        min-width: 0;
        height: auto;
        padding: 0;
        font-size: ${token.fontSizeSM}px;
        & > span {
            overflow: hidden;
            text-overflow: ellipsis;
            white-space: nowrap;
        }
    `,
    testsMore: css`
        width: 18px;
        height: 18px;
        min-width: 18px;
        padding: 0;
        color: ${token.colorTextSecondary};
    `,
}))
