import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    header: css`
        padding: ${token.paddingSM}px ${token.padding}px;
        border-bottom: 1px solid ${token.colorBorderSecondary};
    `,
    crumb: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        color: ${token.colorTextTertiary};
        font-size: 14px;

        a {
            color: ${token.colorTextSecondary};

            &:hover {
                color: ${token.colorPrimary};
            }
        }
    `,
    titleRow: css`
        display: flex;
        align-items: center;
        gap: ${token.marginSM}px;
        min-width: 0;
        margin-top: ${token.marginXS}px;
    `,
    title: css`
        && {
            margin: 0;
        }
        min-width: 0;
        font-size: 22px;
        font-weight: 600;
        letter-spacing: -0.01em;
    `,
    tabs: css`
        flex: 1;
        min-height: 0;
        display: flex;
        flex-direction: column;

        .ant-tabs-nav {
            flex: none;
            padding: 0 ${token.padding}px;
            margin: 0;
        }

        .ant-tabs-body-holder,
        .ant-tabs-body {
            display: flex;
            flex-direction: column;
            flex: 1;
            min-height: 0;
        }

        .ant-tabs-content-active {
            display: flex;
            flex-direction: column;
            flex: 1;
            min-height: 0;
            overflow: auto;
        }
    `,
    projectName: css`
        max-width: 460px;
        font-weight: 500;
    `,
    pagination: css`
        padding: 0 ${token.padding}px ${token.padding}px;
    `,
    centered: css`
        display: flex;
        align-items: center;
        justify-content: center;
        flex: 1;
        padding: ${token.paddingXL}px;
    `,
    hideMd: css`
        @media (max-width: 768px) {
            display: none;
        }
    `,
    hideLg: css`
        @media (max-width: 992px) {
            display: none;
        }
    `,
}))
