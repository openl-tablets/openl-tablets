import { createStyles } from 'antd-style'

export const useStyles = createStyles(({ css, token }) => ({
    panel: css`
        padding: 16px;
    `,
    filters: css`
        display: flex;
        align-items: center;
        gap: 16px;
        min-height: ${token.controlHeight}px;
        margin-bottom: 16px;
        flex-wrap: wrap;
    `,
    selection: css`
        margin-left: auto;
    `,
    search: css`
        max-width: 360px;
    `,
    techToggle: css`
        display: inline-flex;
        align-items: center;
        gap: 8px;
        color: ${token.colorTextSecondary};
        font-size: 13px;
    `,
    timeline: css`
        margin: 0;
        padding: 0;
        list-style: none;
    `,
    item: css`
        display: flex;
        gap: 12px;
    `,
    rail: css`
        display: flex;
        flex-direction: column;
        align-items: center;
    `,
    // The marker is a check box of its own, drawn as the dot of the timeline: the box lies over the dot unseen.
    marker: css`
        position: relative;
        display: flex;
        align-items: center;
        justify-content: center;
        margin-top: 2px;
        width: 18px;
        height: 18px;
        border-radius: 50%;
        cursor: pointer;
        z-index: 1;

        &:hover:not(:has([aria-disabled='true'])) > [data-dot],
        &:has(:focus-visible) > [data-dot] {
            transform: scale(1.4);
        }

        &:hover:not(:has([aria-disabled='true'])) > [data-dot]:not([data-current]),
        &:has(:focus-visible) > [data-dot]:not([data-current]) {
            background: ${token.colorPrimaryBorderHover};
        }

        &:has([aria-disabled='true']) {
            cursor: default;
        }
    `,
    markerBox: css`
        position: absolute;
        inset: 0;
        margin: 0;
        opacity: 0;
        cursor: inherit;
    `,
    dot: css`
        width: 10px;
        height: 10px;
        border-radius: 50%;
        background: ${token.colorBorder};
        box-shadow: 0 0 0 4px ${token.colorBgContainer};
    `,
    picked: css`
        color: ${token.colorPrimary};
        font-size: 16px;
        background: ${token.colorBgContainer};
        border-radius: 50%;
    `,
    dotCurrent: css`
        background: ${token.colorPrimary};
    `,
    line: css`
        flex: 1;
        width: 1px;
        background: ${token.colorBorderSecondary};
    `,
    card: css`
        flex: 1;
        margin-bottom: 12px;
        padding: 12px;
        border: 1px solid ${token.colorBorderSecondary};
        border-radius: ${token.borderRadius}px;
    `,
    // The arrow is the one control that expands the revision, stretched over the whole head; the controls the head
    // holds besides it lie above it.
    cardHead: css`
        position: relative;
        display: flex;
        align-items: flex-start;
        justify-content: space-between;
        gap: 12px;

        & :is(button, a):not([data-expand]) {
            position: relative;
            z-index: 1;
        }
    `,
    headMain: css`
        display: flex;
        align-items: flex-start;
        gap: 8px;
        min-width: 0;
    `,
    expand: css`
        display: inline-flex;
        flex: none;
        margin-top: 6px;
        padding: 0;
        border: 0;
        background: none;
        color: ${token.colorTextTertiary};
        font-size: 10px;
        line-height: 1;
        cursor: pointer;

        &::after {
            content: '';
            position: absolute;
            inset: 0;
            border-radius: ${token.borderRadiusSM}px;
        }

        &:focus-visible {
            outline: none;
        }

        &:focus-visible::after {
            outline: 2px solid ${token.colorPrimaryBorder};
            outline-offset: 2px;
        }
    `,
    changes: css`
        margin-top: 12px;
        padding-top: 12px;
        border-top: 1px solid ${token.colorBorderSecondary};
    `,
    msgRow: css`
        display: flex;
        align-items: center;
        gap: 8px;
    `,
    msg: css`
        font-size: 14px;
    `,
    tag: css`
        border-radius: ${token.borderRadiusSM}px;
    `,
    meta: css`
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 4px 12px;
        margin-top: 4px;
        color: ${token.colorTextTertiary};
        font-size: 12px;
    `,
    actions: css`
        display: flex;
        gap: 4px;
        flex: none;
    `,
    loadMore: css`
        display: flex;
        justify-content: center;
        margin-top: 4px;
    `,
}))
