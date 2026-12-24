import type { Core } from 'cytoscape'
import type { ApiCallOptions } from '../services'
import type { graphPalette } from './tableGraphTheme'

/**
 * Cytoscape with its dagre layout. The two are loaded with the graph, from the server only the first time, so the entry
 * chunk of the application carries neither.
 */
export const loadCytoscape = async () => {
    const [{ default: cytoscape }, { default: dagre }] = await Promise.all([import('cytoscape'), import('cytoscape-dagre')])
    cytoscape.use(dagre)
    return cytoscape
}

export type Cytoscape = Awaited<ReturnType<typeof loadCytoscape>>

/**
 * Draws the graph once more after every change of style, so no box stays blurred.
 *
 * Cytoscape may draw a restyled box from a smaller picture it kept. Since 3.34.5 it loses the redraw with the sharp
 * one. Remove this once Cytoscape makes that redraw itself.
 */
export const redrawAfterRestyle = (cy: Core) => {
    let restyled = false
    cy.on('style', () => {
        restyled = true
    })
    cy.on('render', () => {
        if (restyled) {
            restyled = false
            cy.forceRender()
        }
    })
}

/** A graph that cannot be read is told where it would be drawn, not on an error page. */
export const GRAPH_API_OPTIONS: ApiCallOptions = { throwError: true, suppressErrorPages: true }

/**
 * The board a graph is drawn on: a faint blueprint dot-grid, so nodes read as placed on it rather than floating in a
 * void.
 *
 * The colour is the longhand on purpose: the `background` shorthand resets the image and its size, and a theme switch
 * rewrites the colour alone, which would leave the board without its dot grid.
 */
export const graphBoard = (palette: ReturnType<typeof graphPalette>) => ({
    width: '100%',
    height: '100%',
    backgroundColor: palette.canvas,
    backgroundImage: `radial-gradient(circle, ${palette.dot} 1.1px, transparent 1.2px)`,
    backgroundSize: '18px 18px',
})

/** Zooms a graph around the middle of its canvas. */
export const zoomBy = (cy: Core | null, factor: number): void => {
    cy?.zoom({ level: cy.zoom() * factor, renderedPosition: { x: cy.width() / 2, y: cy.height() / 2 } })
}
