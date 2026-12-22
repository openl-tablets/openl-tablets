import { createStyles } from 'antd-style'
import { LIST_PAGE_COLORS } from '../../styles/listPageTheme'

/** The longest word, in letters, that a text shows on one line. A text with a longer word wraps at this width. */
export const LONGEST_WORD = 60

/**
 * The look of a parameter value: a `name (type) = value` line, coloured the way a debugger colours it.
 *
 * Shared by every screen that shows the values an execution reads or produces, so a value reads the same in the
 * trace window and in the panels that start a run.
 */
export const useStyles = createStyles(({ css, token }) => ({
    list: css`
        display: block;
    `,
    item: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXXS}px;
        padding: 2px 0;
        padding-left: 24px;
    `,
    paramTree: css`
        .ant-tree {
            font-family: ${token.fontFamilyCode};
            font-size: ${token.fontSizeSM}px;
            background: transparent;
        }

        .ant-tree .ant-tree-treenode {
            padding: 0;
            align-items: center;
        }

        .ant-tree .ant-tree-treenode:hover {
            background-color: transparent;
        }

        .ant-tree .ant-tree-indent-unit {
            width: 16px;
        }

        .ant-tree .ant-tree-indent-unit::before,
        .ant-tree .ant-tree-switcher-leaf-line::before,
        .ant-tree .ant-tree-switcher-leaf-line::after {
            display: none !important;
        }

        .ant-tree .ant-tree-switcher {
            width: 16px;
            height: 22px;
            line-height: 22px;
            display: flex;
            align-items: center;
            justify-content: center;
            color: ${token.colorTextTertiary};
            flex-shrink: 0;
        }

        .ant-tree .ant-tree-switcher:hover {
            color: ${token.colorPrimary};
        }

        .ant-tree .ant-tree-switcher .ant-tree-switcher-line-icon {
            font-size: 10px;
        }

        .ant-tree .ant-tree-switcher-leaf-line {
            width: 16px;
        }

        .ant-tree .ant-tree-node-content-wrapper {
            padding: 0 4px;
            min-height: 22px;
            line-height: 22px;
            display: flex;
            align-items: center;
        }

        .ant-tree .ant-tree-node-content-wrapper:hover {
            background-color: ${token.colorFillTertiary};
        }

        .ant-tree .ant-tree-node-content-wrapper.ant-tree-node-selected {
            background-color: transparent;
        }
    `,
    /* The name of a value stands on the first line of a text that wraps. */
    treeTitle: css`
        display: inline-flex;
        align-items: baseline;
        gap: 4px;
    `,
    /* Syntax palette below mirrors a code editor (name / string / number / boolean). These hues have no
       design-token equivalent, so they come from the OpenL palette and follow the appearance. Neutral
       chrome uses tokens. */
    valueName: css`
        color: ${LIST_PAGE_COLORS.syntaxName};
        font-weight: 500;
    `,
    valueType: css`
        color: ${token.colorTextTertiary};
        font-style: italic;
        margin-left: 4px;

        &::before {
            content: '(';
        }

        &::after {
            content: ')';
        }
    `,
    valueEquals: css`
        color: ${token.colorText};
        margin: 0 4px;
    `,
    valueString: css`
        color: ${LIST_PAGE_COLORS.syntaxString};
        // A text of several lines is shown in its lines, as the cell of a table shows it.
        white-space: pre-wrap;
    `,
    /*
     * A text with a word too long for a line wraps within the word, rather than push the values beside it out of
     * sight. A width in letters keeps its column from shrinking to a letter, as "anywhere" would.
     */
    valueLongWord: css`
        display: inline-block;
        max-width: ${LONGEST_WORD}ch;
        overflow-wrap: break-word;
    `,
    valueNumber: css`
        color: ${LIST_PAGE_COLORS.syntaxNumber};
    `,
    valueBoolean: css`
        color: ${LIST_PAGE_COLORS.syntaxBoolean};
        font-weight: 600;
    `,
    valueNull: css`
        color: ${token.colorTextTertiary};
        font-style: italic;
    `,
    valueDefault: css`
        color: ${token.colorText};
    `,
    valueSummary: css`
        color: ${token.colorTextTertiary};
        font-style: italic;
    `,
    valueLazy: css`
        padding: 0;
        border: none;
        background: none;
        font: inherit;
        color: ${token.colorPrimary};
        cursor: pointer;
        text-decoration: underline;

        &:hover {
            color: ${token.colorPrimaryHover};
        }
    `,
    valueError: css`
        color: ${token.colorError};
    `,
    valueEmpty: css`
        color: ${token.colorTextTertiary};
        font-style: italic;
    `,
}))
