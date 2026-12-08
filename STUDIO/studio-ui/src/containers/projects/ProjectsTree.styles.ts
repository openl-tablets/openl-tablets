import { createStyles } from 'antd-style'

/** The space between the rows and the sides of the panel. */
const BODY_SIDE_PADDING = 8

export const useStyles = createStyles(({ css, token }) => ({
    /**
     * The tree keeps to the width of the rail: a name too long for it ends in an ellipsis, and names itself in full in
     * its tooltip. The rail is widened to read more of it.
     */
    body: css`
        box-sizing: border-box;
        /* The room of the rail, which the tree is drawn a screenful at a time in. */
        height: 100%;
        padding: 4px ${BODY_SIDE_PADDING}px 12px;
        overflow-x: hidden;
    `,
    current: css`
        font-weight: 600;
        color: ${token.colorPrimary};
    `,
    /** A file or folder row: its name, and the size of a file on the right. */
    file: css`
        display: flex;
        align-items: baseline;
        gap: ${token.marginXS}px;
        min-width: 0;
        white-space: nowrap;
    `,
    fileName: css`
        flex: 1;
        min-width: 0;
        overflow: hidden;
        text-overflow: ellipsis;
    `,
    /** The icon of a changed file, or of a folder holding one, with the dot of the change at its corner. */
    markedIcon: css`
        position: relative;
        display: inline-flex;
    `,
    changeDot: css`
        position: absolute;
        right: -2px;
        bottom: 0;
        width: 6px;
        height: 6px;
        border-radius: 50%;
        box-shadow: 0 0 0 1px ${token.colorBgLayout};
    `,
    addedDot: css`
        background: ${token.colorSuccess};
    `,
    modifiedDot: css`
        background: ${token.colorWarning};
    `,
    folderDot: css`
        background: ${token.colorWarning};
    `,
    deletedDot: css`
        background: ${token.colorError};
    `,
    /** What tells a project from another of its name: secondary to the name it follows. */
    qualifier: css`
        margin-left: ${token.marginXS}px;
        color: ${token.colorTextTertiary};
        font-weight: normal;
    `,
    /** The size of a file, at the right end of its row: the name gives way to it. */
    size: css`
        flex: none;
        padding-right: ${token.paddingXXS}px;
        color: ${token.colorTextTertiary};
        font-size: ${token.fontSizeSM}px;
    `,
    state: css`
        padding: 12px 16px;
    `,
}))
