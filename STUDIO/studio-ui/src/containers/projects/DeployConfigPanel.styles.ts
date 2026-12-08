import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    /** The whole descriptor block: its own header above the framed body, like the overview tab. */
    root: css`
        min-width: 0;
    `,
    /** The header row: the descriptor's name on the left, its edit controls on the right. */
    header: css`
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        margin: 0 0 12px;
    `,
    /** The descriptor's name, with the file it is kept in as a muted hint. */
    title: css`
        display: flex;
        align-items: center;
        gap: 8px;
        margin: 0;
        font-size: 14px;
        font-weight: 600;
    `,
    titleHint: css`
        color: ${token.colorTextTertiary};
        font-size: 11px;
        font-weight: 400;
    `,
    /** The framed body the fields sit in. */
    box: css`
        border: 1px solid ${token.colorBorderSecondary};
        border-radius: ${token.borderRadiusLG}px;
        overflow: hidden;
    `,
    panel: css`
        padding: 16px;
    `,
    /**
     * A value the descriptor carries, read the way the fields that set it are laid out. It stands as
     * tall as the input that replaces it on edit, so turning to the editing view moves nothing.
     */
    value: css`
        display: flex;
        align-items: center;
        min-height: ${token.controlHeight}px;
        min-width: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    `,
    empty: css`
        color: ${token.colorTextQuaternary};
    `,
    tags: css`
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 4px;
        min-height: ${token.controlHeight}px;
    `,
    /** The raw XML block, framed like an input. It turns editable with the rest of the form. */
    xml: css`
        width: 100%;
        height: 180px;
        border: 1px solid ${token.colorBorder};
        border-radius: ${token.borderRadius}px;
        overflow: hidden;
    `,
}))
