import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    row: css`
        display: flex;
        align-items: center;
        flex-wrap: wrap;
        gap: 6px;
    `,
    /** The tag type the value belongs to. */
    type: css`
        color: ${token.colorTextTertiary};
    `,
    /** White — the value is configured and will be assigned. */
    assign: css`
        background: ${token.colorBgContainer};
        border-color: ${token.colorBorder};
        color: ${token.colorText};
    `,
    /** Green — the value will be created for its extensible tag type and assigned. */
    create: css`
        background: ${token.colorSuccessBg};
        border-color: ${token.colorSuccessBorder};
        color: ${token.colorSuccessText};
    `,
    /** Red — the value is not configured and its tag type does not take new values. */
    rejected: css`
        background: ${token.colorErrorBg};
        border-color: ${token.colorErrorBorder};
        color: ${token.colorErrorText};
    `,
    /** Grey — the project already carries the value, nothing changes. */
    keep: css`
        background: ${token.colorFillTertiary};
        border-color: ${token.colorBorderSecondary};
        color: ${token.colorTextTertiary};
    `,
    /** A project name stays on one line, however long the result next to it is. */
    project: css`
        white-space: nowrap;
    `,
    /** The values a project got or could not get, above why it was left alone. */
    result: css`
        display: flex;
        flex-direction: column;
        gap: 4px;
    `,
}))
