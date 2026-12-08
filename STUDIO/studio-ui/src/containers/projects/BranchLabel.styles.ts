import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    label: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
        min-width: 0;
        max-width: 100%;
        color: ${token.colorTextTertiary};

        .anticon {
            flex: none;
            font-size: 13px;
        }
    `,
    /**
     * The branch as the subject of the screen rather than a note about one: the name reads in the normal
     * text colour and is shown in full unless its context requests truncation.
     */
    prominent: css`
        color: ${token.colorText};
        flex-wrap: wrap;
    `,
    prominentName: css`
        color: ${token.colorText};
    `,
    singleLine: css`
        flex-wrap: nowrap;
    `,
    /** Breadcrumb tone: the branch reads like the other breadcrumb links, not as faint metadata. */
    secondary: css`
        color: ${token.colorTextSecondary};
    `,
}))
