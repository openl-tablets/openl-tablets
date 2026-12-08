import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    table: css`
        table-layout: auto;
    `,
    /* Author, Modified at and actions shrink to their content; the name column (no width) absorbs the rest. */
    branchCell: css`
        max-width: 280px;
        overflow: hidden;
        font-size: 12px;

        /* A box of its own rather than a word on the line, which would sit it on the text baseline above the centre. */
        & > * {
            display: flex;
        }
    `,
    fit: css`
        width: 1px;
        white-space: nowrap;
    `,
    /** A header is a plain button styled as the header text, with the sort arrow beside it when active. */
    sortHeader: css`
        display: inline-flex;
        align-items: center;
        gap: 4px;
        padding: 0;
        border: 0;
        background: transparent;
        color: inherit;
        cursor: pointer;
        font: inherit;
        text-transform: inherit;
        letter-spacing: inherit;

        &:hover {
            color: ${token.colorText};
        }

        .anticon {
            font-size: 10px;
        }
    `,
    row: css`
        cursor: pointer;
        transition: background 0.15s ease;

        /* Every value sits on one line, centred on the row the action buttons set the height of. */
        && td {
            padding-block: ${token.paddingXXS}px;
            vertical-align: middle;
        }

        &:focus-visible {
            outline: 2px solid ${token.colorPrimaryBorder};
            outline-offset: -2px;
        }

        @media (prefers-reduced-motion: reduce) {
            transition: none;
        }
    `,
    /*
     * The name asks the table for no width of its own, or the column would never be narrower than the whole name and
     * its ellipsis would never show: it takes what the other columns leave, down to its minimum.
     */
    nameRow: css`
        contain: inline-size;
        display: flex;
        align-items: center;
        gap: 8px;
        min-width: 200px;
    `,
    name: css`
        min-width: 0;
        font-weight: 600;
    `,
    nameMuted: css`
        text-decoration: line-through;
        color: ${token.colorTextTertiary};
        font-weight: 500;
    `,
    lock: css`
        flex: none;
        color: ${token.colorWarning};
    `,
    /* Capped, so an unusually long author name can't crowd out the project name. */
    author: css`
        max-width: 260px;
        font-size: 13px;
    `,
    date: css`
        color: ${token.colorTextTertiary};
        font-size: 12px;
        white-space: nowrap;
    `,
}))
