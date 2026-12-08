import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    /** The rows step in from the heading they belong to, like every other list on the tab. */
    indent: css`
        margin-left: ${12 + token.marginXS}px;
    `,
    /** The name keeps room for a few letters however many marks follow it, and is cut short past that. */
    rowName: css`
        flex: 1;
        min-width: 5em;
    `,
    rowLink: css`
        flex: 1;
        min-width: 5em;
        color: ${token.colorLink};

        &:hover {
            color: ${token.colorLinkHover};
        }
    `,
    rowMeta: css`
        flex: none;
        font-size: 12px;
    `,
    /** A dependency the workspace cannot show is marked, so an empty row does not read as a broken link. */
    missingTag: css`
        flex: none;
        margin: 0;
        color: ${token.colorErrorText};
        background: ${token.colorErrorBg};
        border-color: ${token.colorErrorBorder};
    `,
    /**
     * A dependency another dependency brings in is not part of what this rules.xml declares, so it reads
     * as an aside rather than as an error.
     */
    transitiveTag: css`
        flex: none;
        margin: 0;
        color: ${token.colorTextTertiary};
        background: ${token.colorFillQuaternary};
        border-color: ${token.colorBorderSecondary};
    `,
    /** The project compiles with its Maven archive: a fact about where it comes from, not an error. */
    mavenTag: css`
        flex: none;
        margin: 0;
        color: ${token.colorInfoText};
        background: ${token.colorInfoBg};
        border-color: ${token.colorInfoBorder};
    `,
    /** Another version of the project is asked for and left out: worth a look, not an error of its own. */
    conflictTag: css`
        flex: none;
        margin: 0;
        color: ${token.colorWarningText};
        background: ${token.colorWarningBg};
        border-color: ${token.colorWarningBorder};
    `,
    /** Coordinates the dependency names while the open project is used instead. */
    mavenDeclared: css`
        flex: none;
        font-size: 12px;
        color: ${token.colorTextTertiary};
    `,
}))
