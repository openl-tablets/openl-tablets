import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    /** The tags read as a table: the type on the left, what the project is tagged with on the right. */
    table: css`
        display: grid;
        grid-template-columns: minmax(0, auto) minmax(0, 1fr);
        /* A warning below a value adds a line, so the type keeps to the first one. */
        align-items: baseline;
        column-gap: 12px;
        row-gap: ${token.marginXS}px;
    `,
    type: css`
        color: ${token.colorTextTertiary};
        font-size: 12px;
    `,
    /** A tag type no administrator configured: the project carries it, the database does not know it. */
    unconfigured: css`
        color: ${token.colorWarningText};
    `,
    value: css`
        min-width: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    `,
    unset: css`
        color: ${token.colorTextQuaternary};
    `,
    actions: css`
        display: inline-flex;
        align-items: center;
        gap: 2px;
    `,
    /** One editable tag: its key and its value side by side, sharing the row. */
    entry: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        min-width: 0;
    `,
    entryKey: css`
        flex: 1;
        min-width: 0;
    `,
    entryValue: css`
        flex: 1;
        min-width: 0;
    `,
    /** A tag and, below it, what is wrong with it, if anything. */
    flagged: css`
        display: flex;
        flex-direction: column;
        min-width: 0;
    `,
    warning: css`
        font-size: 12px;
    `,
    error: css`
        margin-top: 8px;
    `,
}))
