import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    section: css`
        padding: ${token.paddingXXS}px ${token.padding}px ${token.paddingXS}px;
    `,
    /** A branch facet row: the name reads in the rail's own colour and size, only the marks are borrowed. */
    branchFacet: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXXS}px;
        min-width: 0;
    `,
    /** The group caption row; its type comes from {@link useSharedStyles.microLabel}. */
    sectionHead: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXXS}px;
        margin: 0 0 ${token.marginXXS}px;
    `,
    /** The place of the check box that picks every value of a group: centred over the check boxes of its values. */
    pickAll: css`
        display: inline-flex;
        justify-content: center;
        box-sizing: content-box;
        width: ${token.controlInteractiveSize}px;
        padding-left: ${token.paddingXS}px;
        margin-right: ${token.marginXXS}px;
    `,
    /** The fold chevron of the group head, sized down; the rest is {@link useSharedStyles.sectionToggle}. */
    sectionToggle: css`
        gap: ${token.marginXXS}px;

        .anticon {
            font-size: ${token.fontSizeIcon - 2}px;
        }
    `,
    /** The drag handle of a group being arranged; a touch on it drags the group instead of scrolling the rail. */
    handle: css`
        display: flex;
        flex: 1;
        align-items: center;
        align-self: stretch;
        gap: ${token.marginXXS}px;
        min-width: 0;
        cursor: grab;
        touch-action: none;

        &:active {
            cursor: grabbing;
        }
    `,
    divider: css`
        margin: 0 ${token.margin}px;
        border-top: 1px solid ${token.colorBorderSecondary};
    `,
    headActions: css`
        gap: ${token.marginXXS}px;
    `,
    hidden: css`
        padding: ${token.paddingXXS}px ${token.paddingSM}px ${token.padding}px;
    `,
    /** The caption above the put-away groups; its type comes from {@link useSharedStyles.microLabel}. */
    hiddenHead: css`
        padding: 0 ${token.paddingXXS}px ${token.paddingXXS / 2}px;
    `,
    hiddenRow: css`
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: ${token.marginXS}px;
        padding: ${token.paddingXXS / 2}px ${token.paddingXXS}px;
        color: ${token.colorTextTertiary};
        font-size: ${token.fontSizeSM}px;
    `,
    label: css`
        flex: 1;
        min-width: 0;
    `,
    count: css`
        flex: none;
        color: ${token.colorTextTertiary};
    `,
}))
