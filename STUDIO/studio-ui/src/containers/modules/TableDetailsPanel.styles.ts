import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    panel: css`
        position: relative;
        display: flex;
        flex: none;
        flex-direction: column;
        min-height: 0;
        border-left: 1px solid ${token.colorBorderSecondary};
        background: ${token.colorBgContainer};
    `,
    header: css`
        display: flex;
        flex: none;
        align-items: center;
        gap: ${token.marginXXS}px;
        padding: ${token.paddingXXS}px ${token.paddingXXS}px ${token.paddingXXS}px ${token.paddingSM}px;
        border-bottom: 1px solid ${token.colorBorderSecondary};
    `,
    title: css`
        flex: 1;
        overflow: hidden;
        font-size: ${token.fontSizeSM}px;
        font-weight: 600;
        color: ${token.colorTextSecondary};
        text-overflow: ellipsis;
        white-space: nowrap;
    `,
    body: css`
        flex: 1;
        min-height: 0;
        overflow: auto;
        padding: ${token.paddingSM}px;
    `,
    group: css`
        margin-bottom: ${token.marginSM}px;
    `,
    /** An inherited value is not the table's own, and reads as the old Editor greyed it. */
    inherited: css`
        color: ${token.colorTextTertiary};
    `,
    value: css`
        display: flex;
        align-items: flex-start;
        justify-content: space-between;
        gap: ${token.marginXXS}px;
    `,
    source: css`
        flex: none;
        min-width: 0;
    `,
    /** What is being written stands at the foot of the panel, where the old Editor kept it. */
    actions: css`
        display: flex;
        flex: none;
        justify-content: flex-end;
        gap: ${token.marginXXS}px;
        padding: ${token.paddingXS}px ${token.paddingSM}px;
        border-top: 1px solid ${token.colorBorderSecondary};
    `,
    /** The property to add is picked under the ones the table already carries. */
    add: css`
        width: 100%;
        margin-top: ${token.marginXS}px;
    `,
}))
