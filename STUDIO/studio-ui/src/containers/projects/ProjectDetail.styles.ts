import { createStyles } from 'antd-style'
import { fillColumn } from '../../styles/fillColumn'

export const useStyles = createStyles(({ css, token }) => ({
    root: css`
        ${fillColumn}
        overflow: hidden;
        background: ${token.colorBgContainer};
    `,
    empty: css`
        margin: auto;
        padding: ${token.paddingXL}px;
    `,
    /** The row of the tabs, whether their content or a file is shown under it. */
    tabsNav: css`
        .ant-tabs-nav {
            flex: none;
            padding: 0 16px;
            margin: 0;
        }
    `,
    tabs: css`
        ${fillColumn}

        /* Bound the tabs body to the available height as a flex column. Target only the body
           wrappers here, never the panes: each pane is itself an '.ant-tabs-content', and a rule on
           that class out-specifies AntD's '.ant-tabs-content-hidden { display: none }', which would
           un-hide inactive panes and stack them. */
        .ant-tabs-body-holder,
        .ant-tabs-body {
            ${fillColumn}
        }

        /* The active pane fills the body and owns its scroll: taller panes (e.g. Deploy Configuration)
           scroll here. */
        .ant-tabs-content-active {
            ${fillColumn}
            overflow: auto;
        }
    `,
    /** The tabs above a file or a folder: only their row is shown, none of them picked. */
    tabsRow: css`
        flex: none;
    `,
    /** A file or a folder picked in the projects tree, in place of the content of a tab. */
    filePane: css`
        display: flex;
        flex: 1;
        min-width: 0;
        min-height: 0;
        overflow: hidden;
    `,
    filePlaceholder: css`
        flex: 1;
        min-width: 0;
        padding: 16px;
    `,
}))
