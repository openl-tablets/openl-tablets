import { createStyles, keyframes } from 'antd-style'
import { compileColorsOf } from './projectsTheme'

/**
 * Only the compiling state animates: a soft pulse on its dot — the one state-driven motion moment.
 *
 * It beats with a ring that grows and fades rather than with a shadow that is redrawn. A shadow is painted by
 * the page, so a shadow that beats makes the page recalculate and repaint on every frame — which, while a
 * reader is scrolling a large table, is exactly the work that leaves the screen blank behind the scroll. A ring
 * moved by transform and opacity is the compositor's own work and costs the page nothing.
 */
const pulse = keyframes`
    0% { transform: scale(1); opacity: 0.55; }
    70%, 100% { transform: scale(2.6); opacity: 0; }
`

export const useStyles = createStyles(({ css, token }) => ({
    bare: css`
        display: inline-flex;
        align-items: center;
    `,
    // State chip: a coloured dot (state hue) plus a label in a fully rounded pill.
    chip: css`
        display: inline-flex;
        align-items: center;
        gap: 7px;
        padding: 1px 10px 1px 9px;
        border: 1px solid ${token.colorBorderSecondary};
        border-radius: 999px;
        background: ${token.colorFillQuaternary};
        color: ${token.colorText};
        font-size: 12px;
        line-height: 20px;
        white-space: nowrap;
    `,
    dotPulse: css`
        position: relative;

        &::after {
            content: '';
            position: absolute;
            inset: 0;
            border-radius: 50%;
            background: ${compileColorsOf(token).compiling};
            animation: ${pulse} 1.4s ease-out infinite;
            will-change: transform, opacity;
            pointer-events: none;
        }

        @media (prefers-reduced-motion: reduce) {
            box-shadow: 0 0 0 3px color-mix(in srgb, ${compileColorsOf(token).compiling} 30%, transparent);

            &::after {
                animation: none;
                opacity: 0;
            }
        }
    `,
}))
