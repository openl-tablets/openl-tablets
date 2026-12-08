import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    panel: css`
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: 24px;
        padding: 16px;

        @media (max-width: 1000px) {
            grid-template-columns: 1fr;
        }
    `,
    col: css`
        min-width: 0;
    `,
    title: css`
        display: flex;
        align-items: center;
        gap: 8px;
        margin: 0 0 12px;
        font-size: 14px;
        font-weight: 600;
    `,
    cards: css`
        display: flex;
        flex-direction: column;
        gap: 8px;
    `,
    card: css`
        padding: 12px;
        border: 1px solid ${token.colorBorderSecondary};
        border-radius: ${token.borderRadius}px;
    `,
    cardTop: css`
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        font-size: 12px;
    `,
    envTag: css`
        border-radius: ${token.borderRadiusSM}px;
    `,
    /** Label beside value, so the revision the deployment carries never reads as the date it was deployed. */
    cardMeta: css`
        display: grid;
        grid-template-columns: auto 1fr;
        align-items: start;
        gap: 4px 8px;
        margin-top: 8px;
        font-size: 12px;
    `,
    metaLabel: css`
        padding-top: 1px;
        white-space: nowrap;
    `,
    deployedAt: css`
        color: ${token.colorTextTertiary};
        white-space: nowrap;
    `,
}))
