import { createStyles } from 'antd-style'

/** The look of the overview of a project: its sections, the rows of its modules and the fields they are edited in. */
export const useStyles = createStyles(({ css, token }) => ({
    panel: css`
        display: grid;
        grid-template-columns: 2fr 1fr;
        gap: 24px;
        padding: 16px;

        @media (max-width: 1100px) {
            grid-template-columns: 1fr;
        }
    `,
    left: css`
        display: flex;
        flex-direction: column;
        gap: 16px;
        min-width: 0;
    `,
    right: css`
        display: flex;
        flex-direction: column;
        gap: 20px;
        min-width: 0;
    `,
    lockBanner: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        padding: ${token.paddingXS}px ${token.paddingSM}px;
        border: 1px solid ${token.colorWarningBorder};
        border-radius: ${token.borderRadius}px;
        background: ${token.colorWarningBg};
        font-size: 14px;

        .anticon-lock {
            color: ${token.colorWarning};
        }
    `,
    lockUnlock: css`
        margin-left: auto;
    `,
    sectionTitle: css`
        display: flex;
        align-items: center;
        margin: 0 0 ${token.marginXS}px;
    `,
    sectionTitleText: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
        min-width: 0;

        .anticon {
            font-size: 13px;
        }
    `,
    /** A small info mark by the heading, its tooltip anchored to it rather than the whole block. */
    sectionHint: css`
        color: ${token.colorTextTertiary};

        &.anticon {
            font-size: 12px;
        }
    `,
    /** The help mark reads exactly like the info marks, but it is clickable — it opens a dialog. */
    sectionHelp: css`
        color: ${token.colorTextTertiary};
        cursor: pointer;

        &.anticon {
            font-size: 12px;
        }

        &:hover {
            color: ${token.colorText};
        }
    `,
    /** A section hint keeps the line breaks it is written with, so a multi-line note reads as written. */
    hintText: css`
        white-space: pre-line;
    `,
    /** What a section holds is stepped in, so it reads as part of the heading above it. */
    sectionBody: css`
        padding-left: 20px;
    `,
    /** The switcher ends the heading line, after whatever the section itself offers. */
    sectionSwitcher: css`
        display: inline-flex;
        align-items: center;
        flex: none;
        padding: 0;
        border: none;
        background: transparent;
        color: ${token.colorTextTertiary};
        cursor: pointer;

        .anticon {
            font-size: 10px;
        }
    `,
    /** Depends-on, used-by and the libraries stand one under the other in one column. */
    dependencyGroups: css`
        display: flex;
        flex-direction: column;
        gap: 12px;
    `,
    description: css`
        margin: 0;
        font-size: 14px;
        line-height: 1.6;
        color: ${token.colorTextSecondary};
    `,
    /** The modules stand on their own, so they are spaced instead of framed. */
    moduleRows: css`
        list-style: none;
        margin: 0;
        padding: 0;
        display: flex;
        flex-direction: column;
        gap: 12px;
    `,
    /**
     * A module reads in columns — its name, the path beside it, the switcher at the end — so a list of
     * them lines up like a table however long a single name or path is. It carries neither an icon nor a
     * frame: a list of framed rows is mostly lines, and the names are what is read.
     */
    moduleRow: css`
        display: flex;
        align-items: center;
        gap: 12px;
        min-width: 0;
    `,
    moduleName: css`
        flex: 1;
        min-width: 0;
    `,
    /** The path ends the row, and is cut rather than allowed to push the name out of the row. */
    modulePath: css`
        flex: none;
        max-width: 55%;
        color: ${token.colorTextTertiary};
        font-size: 12px;
        text-align: right;
    `,
    /** The switcher opens the row it stands before, as it does in a tree. */
    moduleToggle: css`
        flex: none;
        width: 20px;
        min-width: 20px;
        color: ${token.colorTextTertiary};

        .anticon {
            font-size: 9px;
        }
    `,
    moduleSwitcherSpace: css`
        flex: none;
        width: 20px;
    `,
    /** A matched module keeps the columns of the list and is stepped in, as a child row is. */
    matchedModule: css`
        padding-left: 16px;
    `,
    meta: css`
        margin: 0;
    `,
    metaRow: css`
        padding: ${token.paddingSM}px 0;
        border-top: 1px solid ${token.colorBorderSecondary};

        &:first-of-type {
            border-top: none;
            padding-top: 0;
        }
    `,
    copyAction: css`
        /* The copy affordance reads like the other row actions, not like a link. */
        .ant-typography-copy {
            color: ${token.colorTextTertiary};

            &:hover {
                color: ${token.colorText};
            }
        }
    `,
    metaLabelRow: css`
        display: flex;
        align-items: center;
        gap: 4px;
        min-height: 22px;
    `,
    metaValue: css`
        margin-top: 4px;
        font-size: 14px;
    `,
    metaSub: css`
        color: ${token.colorTextTertiary};
        font-size: 12px;
    `,
    /** Muted metadata value at the row's own size (repository, commit message) — colour only, size inherited. */
    metaMuted: css`
        color: ${token.colorTextTertiary};
    `,
    pattern: css`
        padding: ${token.paddingXXS}px ${token.paddingXS}px;
        border: 1px solid ${token.colorBorderSecondary};
        border-radius: ${token.borderRadiusSM}px;
        background: ${token.colorFillQuaternary};
        /* The value sits in a <code>, so drop its user-agent monospace and keep the tab's font. */
        font-family: inherit;
        word-break: break-all;
    `,
    /** Includes and excludes read as two columns of text — no box, just the two lists side by side. */
    filterPanel: css`
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: 16px;

        @media (max-width: 640px) {
            grid-template-columns: 1fr;
        }
    `,
    filterPanelCompact: css`
        flex: 1;
        min-width: 0;
    `,
    filterColumn: css`
        display: flex;
        flex-direction: column;
        gap: 4px;
        min-width: 0;
    `,
    /** One group of the Dependencies section: depends-on, used-by or the libraries, under its label. */
    dependencyColumn: css`
        display: flex;
        flex-direction: column;
        gap: ${token.marginXS}px;
        min-width: 0;
    `,
    dependencyLabel: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;

        .anticon {
            font-size: 12px;
        }
    `,
    moduleFields: css`
        display: flex;
        align-items: center;
        gap: 8px;
        min-width: 0;
    `,
    moduleNameField: css`
        flex: none;
        width: 40%;
    `,
    /** The flag ends the row and keeps its label on one line, whatever the fields before it take. */
    moduleCompileOnly: css`
        flex: none;
        white-space: nowrap;
    `,
    dependencyFields: css`
        display: flex;
        align-items: center;
        gap: 12px;
        min-width: 0;
    `,
    dependencySelect: css`
        flex: 1;
        min-width: 0;
    `,
    filterEditLabel: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
        margin-bottom: 4px;
        color: ${token.colorTextTertiary};
        font-size: 12px;

        .anticon {
            font-size: 12px;
        }
    `,
    /** The edit controls sit at the top of the tab, not hidden below the content. */
    editBar: css`
        display: flex;
        justify-content: flex-end;
        gap: 8px;
    `,
    /** Values of a labelled column (include/exclude, depends-on, used-by) step in under their label,
     * so the line sits under the label text — past its icon — rather than directly under the icon. */
    filterValues: css`
        margin-left: ${12 + token.marginXS}px;
    `,
    moduleFilter: css`
        display: flex;
        align-items: stretch;
    `,
    openapi: css`
        margin: 0;
        display: flex;
        flex-direction: column;
        gap: 8px;
    `,
    openapiRow: css`
        display: flex;
        flex-direction: column;
        gap: 2px;
        min-width: 0;
    `,
    openapiValue: css`
        min-width: 0;
        word-break: break-all;
    `,
    /** The file picker fills the row, with the upload beside it. */
    openapiFileRow: css`
        display: flex;
        align-items: center;
        gap: 8px;
        min-width: 0;
    `,
    openapiFileSelect: css`
        flex: 1;
        min-width: 0;
    `,
    /** A mode of the toggle with its info mark beside the caption. */
    openapiModeOption: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
    `,
    /** In the editing view the label and its field share one line. */
    openapiEditRow: css`
        display: flex;
        align-items: center;
        gap: 12px;
        min-width: 0;
    `,
    openapiEditLabel: css`
        flex: none;
        width: 140px;
    `,
    openapiEditValue: css`
        flex: 1;
        min-width: 0;
        margin: 0;
    `,
}))
