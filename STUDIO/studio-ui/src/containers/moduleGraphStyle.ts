import type { GlobalToken } from 'antd'
import type { StylesheetCSS } from 'cytoscape'
import { buildStyle } from './tableGraphStyle'
import { graphPalette } from './tableGraphTheme'

/** The colours the boxes of the module graph are filled with. */
export const moduleGraphFills = (token: GlobalToken) => ({ module: token.blue6, project: token.cyan7 })

/** The style of the table graph, with the marks of modules and projects laid over it. */
export const buildModuleStyle = (maxWeight: number, token: GlobalToken): StylesheetCSS[] => {
    const palette = graphPalette(token)
    const fills = moduleGraphFills(token)
    const boxes = [
        { selector: 'node.module', style: { 'background-color': fills.module } },
        { selector: 'node.project', style: { 'background-color': fills.project } },
        {
            selector: 'node.problem',
            style: { 'border-width': 3, 'border-style': 'dashed', 'border-color': palette.problem, 'border-opacity': 1 },
        },
    ]
    return [
        ...buildStyle(maxWeight, token, boxes),
        {
            selector: 'edge.link',
            style: { 'line-color': palette.dataModel, 'target-arrow-color': palette.dataModel, 'line-style': 'dashed' },
        },
        { selector: 'edge.link.auto', style: { 'line-style': 'solid', 'width': 2.4 } },
        { selector: 'edge.link.cycle', style: { 'line-color': palette.problem, 'target-arrow-color': palette.problem } },
    ] as unknown as StylesheetCSS[]
}
