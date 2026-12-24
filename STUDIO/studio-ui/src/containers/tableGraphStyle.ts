import type { GlobalToken } from 'antd'
import type { StylesheetCSS } from 'cytoscape'
import { ENTITY_FONT_SIZE, ENTITY_LINE_CHARS, MONO_CHAR_WIDTH } from './tableGraph'
import { graphPalette, kindColor, kindRules } from './tableGraphTheme'

// IDs, cells and signatures are code, so they are set in a monospace utility face.
export const MONO = 'ui-monospace, SFMono-Regular, "SF Mono", Menlo, Consolas, "Liberation Mono", monospace'
// Crow's foot cardinality, read from the line towards the entity: a ring for optional, then a bar for one value and a
// crow's foot for many. Every datatype field is optional, so the ring is on both.
export const ERD_ZERO_OR_ONE = '○|'
export const ERD_ZERO_OR_MANY = '○≺'

/**
 * The widest a table block grows to fit the name of its table; a longer name ends in an ellipsis, and the panel of the
 * table shows it in full. A block the reader resized wraps the name within its width instead.
 */
const TABLE_LABEL_MAX_WIDTH = 240

/**
 * The widest an entity box grows: room for the longest line it holds, cut at {@link ENTITY_LINE_CHARS} characters, so
 * no line is ever wrapped. It follows the cut, so the two cannot drift apart.
 */
const ENTITY_LABEL_MAX_WIDTH = Math.ceil(ENTITY_LINE_CHARS * MONO_CHAR_WIDTH * ENTITY_FONT_SIZE)

/**
 * The style of a graph. The fills of its boxes stand before the marks, so a picked or a faded box still shows as one.
 *
 * @param fills the rules that paint a box by what it is, the kind of a table by default
 */
export const buildStyle = (maxWeight: number, token: GlobalToken, fills: object[] = kindRules(token)) => {
    const palette = graphPalette(token)
    return [
        {
            selector: 'node',
            style: {
                'background-color': kindColor(token),
                'label': 'data(label)',
                'color': palette.label,
                'font-size': 11,
                'font-weight': 500,
                // a dark halo keeps the white label readable on light kind fills (e.g. Properties grey)
                'text-outline-color': palette.labelHalo,
                'text-outline-width': 1.4,
                'text-valign': 'center',
                'text-halign': 'center',
                'text-wrap': 'ellipsis',
                'text-max-width': `${TABLE_LABEL_MAX_WIDTH}px`,
                'shape': 'round-rectangle',
                'width': 'label',
                'height': 'label',
                'padding': '6px',
                'border-color': palette.weight,
                'border-opacity': 0.35,
                'border-width': `mapData(weight, 0, ${Math.max(maxWeight, 1)}, 0, 7)`,
            },
        },
        // Each kind is painted by its own rule rather than by a colour carried in the node data, so the graph
        // repaints when the appearance changes instead of keeping the hues it was built with.
        ...fills,
        {
            // a datatype is an ER entity box: the type on top, a rule, and the members it declares under it — so the data
            // model reads as a diagram of types rather than as named dots
            selector: 'node.entity',
            style: {
                'background-color': palette.entityBg,
                'shape': 'round-rectangle',
                'color': palette.entityText,
                'font-family': MONO,
                'font-size': ENTITY_FONT_SIZE,
                'font-weight': 400,
                'text-outline-width': 0,
                'text-valign': 'center',
                'text-halign': 'center',
                'text-wrap': 'wrap',
                'text-justification': 'left',
                'text-max-width': `${ENTITY_LABEL_MAX_WIDTH}px`,
                'padding': '9px',
                'border-width': 1.5,
                'border-color': palette.dataModel,
                'border-opacity': 1,
            },
        },
        {
            // the subject area a data model belongs to: a titled frame around the entities of one project
            selector: 'node.area',
            style: {
                'background-color': palette.areaBg,
                'background-opacity': 0.6,
                'shape': 'round-rectangle',
                'label': 'data(label)',
                'color': palette.areaText,
                'font-size': 13,
                'font-weight': 600,
                'text-outline-width': 0,
                'text-valign': 'top',
                'text-halign': 'center',
                'text-margin-y': -4,
                'padding': '22px',
                'border-width': 1,
                'border-style': 'dashed',
                'border-color': palette.dataModel,
                'border-opacity': 0.7,
            },
        },
        {
            selector: 'node.isolated',
            style: { 'border-width': 3, 'border-style': 'dashed', 'border-color': palette.problem, 'border-opacity': 1 },
        },
        {
            // the technical dispatcher table that selects one overloaded version: a distinct cut-rectangle with a gold frame
            selector: 'node.dispatcher',
            style: { 'shape': 'cut-rectangle', 'border-width': 3, 'border-color': palette.dispatcher, 'border-opacity': 1 },
        },
        {
            // selection is a detached ring (elevation), not a fill colour — so it never collides with a table kind
            selector: 'node.highlighted',
            style: {
                'outline-width': 3,
                'outline-color': palette.select,
                'outline-offset': 3,
                'outline-opacity': 1,
                'border-color': palette.selectBorder,
                'border-width': 2,
                'border-opacity': 1,
            },
        },
        { selector: '.faded', style: { 'opacity': 0.12 } },
        { selector: '.hidden', style: { 'display': 'none' } },
        {
            selector: 'edge',
            style: {
                'width': 1.3,
                'line-color': palette.edge,
                'target-arrow-color': palette.edge,
                'target-arrow-shape': 'triangle',
                'curve-style': 'bezier',
                'arrow-scale': 0.8,
            },
        },
        {
            // UML generalization: a hollow closed triangle pointing at the datatype being extended
            selector: 'edge.extends',
            style: {
                'line-color': palette.dataModel,
                'target-arrow-color': palette.dataModel,
                'target-arrow-fill': 'hollow',
                'arrow-scale': 1.1,
                'width': 1.6,
            },
        },
        {
            // A relationship between two entities, in crow's foot (information engineering) notation. Cytoscape's arrow
            // shapes all point their tip into the node, so the symbol is drawn as an autorotated end label instead: it
            // turns with the line and reads the same whichever way the edge runs.
            selector: 'edge.field',
            style: {
                'line-color': palette.dataModel,
                'target-arrow-shape': 'none',
                'target-text-rotation': 'autorotate',
                'target-text-offset': 14,
                'font-size': 18,
                'font-family': MONO,
                'color': palette.dataModel,
            },
        },
        // The ring is the optional half of the symbol — a datatype field never has to be filled in — and the bar or the
        // crow's foot next to the entity is how many of it the field holds.
        { selector: 'edge.field.one', style: { 'target-label': ERD_ZERO_OR_ONE } },
        { selector: 'edge.field.many', style: { 'target-label': ERD_ZERO_OR_MANY } },
        {
            selector: 'edge.cycle',
            style: { 'line-color': palette.problem, 'target-arrow-color': palette.problem, 'line-style': 'dashed', 'width': 2 },
        },
        {
            // self-loops (a table that calls itself): dagre ignores them for ranking, so give them an explicit, compact
            // loop on top of the node. A tight sweep keeps both ends anchored near the top-centre — otherwise the target
            // endpoint lands on the node side and, on a wide node, the arrowhead is flung far past the box.
            selector: 'edge:loop',
            style: {
                'curve-style': 'bezier',
                'control-point-step-size': 36,
                'loop-direction': '0deg',
                'loop-sweep': '-28deg',
                'line-color': palette.problem,
                'target-arrow-color': palette.problem,
                'line-style': 'dashed',
                'width': 2,
            },
        },
        {
            // a datatype with a field of its own type is a plain self-association, not recursion: keep the loop geometry
            // above but restore the data model's own notation on top of it
            selector: 'edge:loop.field',
            style: {
                'line-color': palette.dataModel,
                'target-arrow-color': palette.dataModel,
                'line-style': 'solid',
                'width': 1.3,
            },
        },
        // @types/cytoscape's StylesheetCSS types each property narrowly and omits several used here (mapData() expressions,
        // text/loop/underlay properties, the :loop selector), so the stylesheet is cast rather than fought field by field.
    ] as unknown as StylesheetCSS[]
}
