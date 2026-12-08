import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    grid: css`
        display: grid;
        grid-template-columns: repeat(3, 1fr);
        gap: 8px;

        @media (max-width: 640px) {
            grid-template-columns: repeat(2, 1fr);
        }
    `,
    card: css`
        display: flex;
        flex-direction: column;
        gap: 4px;
        padding: 12px;
        background: ${token.colorBgContainer};
        text-align: left;

        .anticon {
            font-size: 18px;
            color: ${token.colorTextTertiary};
        }
    `,
    cardActive: css`
        .anticon {
            color: ${token.colorPrimary};
        }
    `,
    cardHead: css`
        display: flex;
        align-items: center;
        gap: 8px;
    `,
    cardLabel: css`
        font-size: 13px;
        font-weight: 600;
        line-height: 1.25;
    `,
    cardDesc: css`
        color: ${token.colorTextTertiary};
        font-size: 11px;
        line-height: 1.3;
    `,
    cardCount: css`
        margin-left: auto;
        color: ${token.colorTextTertiary};
        font-size: 11px;
    `,
    configHead: css`
        display: flex;
        align-items: center;
        gap: ${token.marginXS}px;
        margin-bottom: ${token.marginXXS}px;
        color: ${token.colorPrimary};

        .anticon {
            font-size: 16px;
        }
    `,
    configTitle: css`
        color: ${token.colorText};
        font-size: 15px;
        font-weight: 600;
    `,
    configDesc: css`
        margin: 0 0 ${token.marginSM}px;
        color: ${token.colorTextTertiary};
        font-size: 12px;
    `,
    field: css`
        margin-bottom: 12px;
    `,
    templateGrid: css`
        display: grid;
        grid-template-columns: repeat(2, 1fr);
        gap: 8px;
        margin-bottom: 12px;

        @media (max-width: 560px) {
            grid-template-columns: 1fr;
        }
    `,
    cardScroll: css`
        max-height: 400px;
        overflow-y: auto;
        margin-bottom: 12px;
        padding-right: 4px;
    `,
    customBadge: css`
        padding: 0 6px;
        border-radius: ${token.borderRadiusSM}px;
        background: ${token.colorFillTertiary};
        color: ${token.colorTextTertiary};
        font-size: 10px;
        line-height: 18px;
    `,
    backLink: css`
        display: inline-flex;
        align-items: center;
        gap: ${token.marginXS}px;
        margin-bottom: 8px;
        padding: 0;
        border: none;
        background: none;
        color: ${token.colorTextSecondary};
        font-size: 13px;
        cursor: pointer;

        &:hover {
            color: ${token.colorPrimary};
        }
    `,
    footer: css`
        display: flex;
        align-items: center;
        justify-content: space-between;
    `,
    footerRight: css`
        display: flex;
        gap: ${token.marginXS}px;
    `,
}))
