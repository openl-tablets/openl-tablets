import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    /** The panel hangs under the cell, so it is sized by what it holds rather than by the cell. */
    panel: css`
        display: flex;
        flex-direction: column;
        min-width: 240px;
    `,
    /** The shapes stand in a column beside the bounds, the way the old editor stacked them. */
    shapes: css`
        display: flex;
        gap: ${token.margin}px;
        align-items: flex-start;
    `,
    bounds: css`
        flex: 1;
        width: 100%;
    `,
    /** What the cell will hold, read back in the wording OpenL prints. */
    result: css`
        text-align: center;
        font-weight: 600;
    `,
    done: css`
        display: flex;
        justify-content: center;
        margin-top: ${token.marginXS}px;
    `,
}))
