import { createStyles } from 'antd-style'
import { FONT_MONO } from './projectsTheme'

export const useStyles = createStyles(({ css, token }) => ({
    editor: css`
        height: 100%;

        .cm-editor {
            height: 100%;
            font-family: ${FONT_MONO};
            font-size: 13px;
        }

        .cm-editor.cm-focused {
            outline: none;
        }

        .cm-scroller {
            font-family: ${FONT_MONO};
        }
    `,
    /** The surfaces of the page, laid over CodeMirror's own light theme and One Dark for the standard theme. */
    pageSurfaces: css`
        .cm-editor {
            background: ${token.colorBgContainer};
        }

        .cm-gutters {
            /* A long line scrolled sideways runs under the line numbers, so the fill lies on a solid surface. */
            background: linear-gradient(${token.colorFillQuaternary}, ${token.colorFillQuaternary}),
                ${token.colorBgContainer};
            border-right: 1px solid ${token.colorBorderSecondary};
            color: ${token.colorTextQuaternary};
        }

        .cm-activeLine,
        .cm-activeLineGutter {
            background: ${token.colorFillTertiary};
        }
    `,
}))
