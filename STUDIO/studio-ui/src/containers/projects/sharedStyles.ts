import { createStyles } from 'antd-style'
import { captionSize, useListPageStyles } from '../../styles/listPageStyles'
import { LIST_PAGE_COLORS } from '../../styles/listPageTheme'
import { APP_HEADER_HEIGHT } from '../../constants/ui'

/**
 * The recurring looks of the Projects tab, as real style hooks rather than snippets pasted into each
 * component: a value label, a pane header, a chip, a state dot, a selectable card.
 *
 * Compose them with the component's own styles and override whatever differs — the later class wins:
 *
 * ```tsx
 * const { styles: shared } = useSharedStyles()
 * const { styles, cx } = useStyles()
 * <span className={cx(shared.chipTag, styles.tag)} />
 * ```
 */
const useProjectSharedStyles = createStyles(({ css, token }) => ({
    /** A plain list read the way exposed methods are: values on their own lines, a line down the left. */
    linedList: css`
        list-style: none;
        margin: 0;
        padding: 0 0 0 ${token.paddingSM}px;
        display: flex;
        flex-direction: column;
        gap: ${token.marginXXS}px;
        min-width: 0;
        border-left: 2px solid ${token.colorBorderSecondary};
    `,
    linedItem: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        min-width: 0;
        word-break: break-word;
    `,
    /**
     * The explicitly smaller value size, for the few places that opt into it directly (module cells,
     * patterns, source paths, the rail count). `ValueText` itself inherits its context size instead.
     */
    valueText: css`
        font-size: ${token.fontSizeSM}px;
        line-height: ${token.lineHeightSM};
    `,
    /** Single-line clipping. */
    ellipsis: css`
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    `,
    /**
     * The header strip of a Files-tab pane. One rule keeps the tree toolbar and the file header at the
     * same height, and with them their bottom borders and their buttons, whatever controls each carries.
     */
    paneHeader: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        min-height: ${token.controlHeight + token.padding + token.paddingXS}px;
        padding: ${token.paddingSM}px;
        border-bottom: 1px solid ${token.colorBorderSecondary};
    `,
    /** A column that fills its parent and clips instead of stretching it — the body of a pane. */
    paneColumn: css`
        flex: 1;
        min-width: 0;
        min-height: 0;
        display: flex;
        flex-direction: column;
    `,
    /** The centred "nothing here yet" body of a pane, with its oversized icon. */
    panePlaceholder: css`
        flex: 1;
        min-width: 0;
        min-height: 0;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: ${token.marginXS}px;
        text-align: center;
        color: ${token.colorTextTertiary};

        /* The large icon of the placeholder, not the icon of a button it offers. */
        > .anticon {
            font-size: ${token.fontSizeHeading2}px;
            color: ${token.colorTextQuaternary};
        }
    `,
    /** A compact tag: no margin, chip-sized text, so several fit on one row without stretching it. */
    chipTag: css`
        margin: 0;
        font-size: ${captionSize(token.fontSizeSM)}px;
        line-height: ${captionSize(token.fontSizeSM) + 7}px;
    `,
    /**
     * A full-width compact pair — a text control with the button hanging off its end. The control
     * shrinks with the form and scrolls its long value inside itself; without this a value-sized
     * control (an AutoComplete measures its text) pushes the button past the edge of the dialog.
     */
    compactField: css`
        min-width: 0;

        /*
         * The control grows and the button hanging off its end does not. The control is not addressed by its
         * position: while a Select or an AutoComplete has the focus, it is preceded by a hidden element that
         * reads the chosen value out to a screen reader, and addressing the first child would leave the control
         * itself sized by its text — shrinking as the value changes, and springing back when the focus leaves.
         * That element is positioned out of the flow, so growing it moves nothing.
         */
        > * {
            flex: 1 1 auto;
            min-width: 0;
        }

        > :last-child:not(:only-child) {
            flex: none;
        }
    `,
    /** A round state dot (compile state, deployment state); the caller fills it with the state colour. */
    stateDot: css`
        width: 8px;
        height: 8px;
        border-radius: 50%;
        flex: none;
    `,
    /** A dashed box standing in for a list that has nothing in it yet. */
    dashedEmpty: css`
        padding: ${token.paddingLG}px;
        border: 1px dashed ${token.colorBorder};
        border-radius: ${token.borderRadiusLG}px;
        text-align: center;
        color: ${token.colorTextTertiary};
    `,
    /** The frame of a browse screen: a fixed rail on the left, the list filling the rest down to the window's edge. */
    page: css`
        display: flex;
        height: calc(100vh - ${APP_HEADER_HEIGHT}px);
        overflow: hidden;
        background: ${token.colorBgContainer};
    `,
    /** The left rail carrying the facets of the list — repositories, statuses, tags. */
    rail: css`
        display: flex;
        flex-direction: column;
        width: 256px;
        flex: none;
        border-right: 1px solid ${token.colorBorderSecondary};
        background: ${token.colorBgLayout};
        overflow: hidden;
    `,
    /** The rail's own header, above the scrolling facets. */
    railHead: css`
        display: flex;
        align-items: center;
        padding: ${token.paddingSM}px ${token.padding}px;
        font-size: ${token.fontSize}px;
        font-weight: 600;
    `,
    /** The actions of the rail's header: they keep to its end, also while nothing comes before them. */
    railHeadEnd: css`
        display: inline-flex;
        flex: none;
        align-items: center;
        margin-left: auto;
    `,
    /** The scrolling body of the rail. */
    railScroll: css`
        flex: 1;
        min-height: 0;
        overflow: auto;
        padding-bottom: ${token.paddingSM}px;
    `,
    /** One selectable line of the rail: a facet value, a repository. */
    railRow: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        width: 100%;
        margin: 0;
        padding: ${token.paddingXXS}px ${token.paddingXS}px;
        border: none;
        border-radius: ${token.borderRadiusSM}px;
        background: transparent;
        cursor: pointer;
        /* A native <button> does not inherit the font family; without this its text drops to the
           browser's control font, since the app loads no CSS reset. */
        font-family: inherit;
        font-size: ${token.fontSize}px;
        text-align: left;

        &:hover {
            background: ${token.colorPrimaryBg};
        }
    `,
    /** The picked line of the rail. */
    railRowActive: css`
        background: ${token.colorPrimaryBg};
        color: ${LIST_PAGE_COLORS.brand};
    `,
    /**
     * The frame of a workspace screen: a head across the top and, under it, everything the screen shows.
     *
     * The project, a module opened from it and a deployment wear the same frame, so the height under the
     * application header is reckoned in one place rather than in each of them.
     */
    workspacePage: css`
        display: flex;
        flex-direction: column;
        height: calc(100vh - ${APP_HEADER_HEIGHT}px);
        overflow: hidden;
        background: ${token.colorBgContainer};
    `,
    /** What a workspace shows under its head: a rail on the left, the screen filling the rest. */
    workspaceBody: css`
        display: flex;
        flex: 1;
        min-width: 0;
        min-height: 0;
    `,
    /** What stands beside the rail of a workspace: its header, what it shows, and the problems under them. */
    workspaceMain: css`
        position: relative;
        flex: 1;
        min-width: 0;
        min-height: 0;
        display: flex;
        flex-direction: column;
    `,
    /** A word in the middle of a workspace, with what can be done about it under it. */
    workspaceCentered: css`
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: ${token.marginSM}px;
        flex: 1;
        padding: ${token.paddingXL}px;
        text-align: center;
    `,
    /**
     * A tree read in a rail: rows one line high, a small indent per step, and a name read in full.
     *
     * The rail is narrow, so every step of the hierarchy costs width; a name is never wrapped. Alone, it is never
     * clipped either and the rail scrolls sideways; with {@link railTreeFit} it ends in an ellipsis instead.
     */
    railTree: css`
        background: transparent;

        .ant-tree-treenode {
            padding-bottom: 0;
            white-space: nowrap;
            align-items: center;
        }

        .ant-tree-indent-unit {
            width: ${token.paddingSM}px;
        }

        .ant-tree-switcher {
            width: ${token.controlHeightSM - 6}px;
            line-height: ${token.controlHeightSM}px;
        }

        .ant-tree-node-content-wrapper {
            display: inline-flex;
            align-items: center;
            gap: ${token.marginXXS}px;
            min-height: ${token.controlHeightSM}px;
            line-height: ${token.controlHeightSM}px;
            padding: 0 ${token.paddingXXS}px;
            overflow: visible;
        }

        .ant-tree-title,
        .ant-tree-node-content-wrapper .ant-tree-title {
            overflow: visible;
            text-overflow: clip;
            white-space: nowrap;
        }

        .ant-tree-iconEle {
            width: auto;
            line-height: ${token.controlHeightSM}px;
        }
    `,
    /**
     * A {@link railTree} kept to the width of the rail: a row takes the whole width, and a name too long for it ends in
     * an ellipsis rather than scrolling the rail sideways. The rail is widened to read more of it.
     */
    railTreeFit: css`
        width: 100%;

        && .ant-tree-node-content-wrapper {
            flex: auto;
            min-width: 0;
            overflow: hidden;
        }

        && .ant-tree-title {
            flex: 1;
            min-width: 0;
            overflow: hidden;
        }

        .ant-tree-iconEle {
            flex: none;
        }
    `,
    /** A row of a {@link railTreeFit}: its name gives way first, what follows it keeps its width. */
    railNode: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        min-width: 0;
        white-space: nowrap;

        & > * {
            flex: none;
        }
    `,
    /** The name of a {@link railNode}, ending in an ellipsis where the rail ends. */
    railLabel: css`
        && {
            flex: 0 1 auto;
        }
        min-width: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    `,
    /** Everything to the right of the rail. */
    main: css`
        display: flex;
        flex-direction: column;
        flex: 1;
        min-width: 0;
    `,
    /** A card the user picks from a set — a creation method, an access-subject kind. */
    selectableCard: css`
        border: 1px solid ${token.colorBorder};
        border-radius: ${token.borderRadiusLG}px;
        cursor: pointer;
        transition: border-color 0.15s ease, background 0.15s ease;

        &:hover {
            border-color: ${token.colorPrimaryBorder};
            background: ${token.colorFillQuaternary};
        }
    `,
    /** The picked state of {@link selectableCard}, applied next to it. */
    selectedCard: css`
        border-color: ${token.colorPrimary};
        background: ${token.colorPrimaryBg};
    `,
    /** The grip a draggable row or group is picked up by; the pointer turns to a grab hand over it. */
    dragHandle: css`
        flex: none;
        display: inline-flex;
        align-items: center;
        color: ${token.colorTextQuaternary};
        cursor: grab;

        &:active {
            cursor: grabbing;
        }
    `,
    /** A row faded while it is being dragged. */
    dragging: css`
        opacity: 0.6;
    `,
    /** A section heading that folds its section: the whole line is a borderless button. */
    sectionToggle: css`
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: ${token.marginXS}px;
        flex: 1;
        min-width: 0;
        padding: 0;
        border: none;
        background: transparent;
        color: inherit;
        cursor: pointer;
        font: inherit;
        letter-spacing: inherit;
        text-align: left;
        text-transform: inherit;
    `,
    /**
     * The name of a changed file not saved yet, in the colour of the change: added, modified, or deleted and so
     * struck through and faint. A project the default branch lacks takes the look of an added or a modified file.
     */
    added: css`
        color: ${token.colorSuccessText};
    `,
    modified: css`
        color: ${token.colorWarningText};
    `,
    deleted: css`
        color: ${token.colorTextQuaternary};
        text-decoration: line-through;
    `,
}))

/** Project-specific primitives plus the common list-screen structure used by Projects and Deployments. */
export const useSharedStyles = () => {
    const common = useListPageStyles()
    const project = useProjectSharedStyles()
    return {
        ...project,
        styles: { ...common.styles, ...project.styles },
    }
}
