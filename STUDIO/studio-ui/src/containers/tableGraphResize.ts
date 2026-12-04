import type { NodeSingular, Position } from 'cytoscape'
import {
    DATATYPE_KIND,
    ENTITY_FONT_SIZE,
    entityLabel,
    type EntityRoom,
    type GraphNode,
    MONO_CHAR_WIDTH,
} from './tableGraph'

/** How large the text of an entity box is drawn, in px of the graph: a character of a line, and a line. */
export interface TextScale {
    charWidth: number
    lineHeight: number
}

/** The scale of the text of an entity box until it is measured: the widest monospaced font, so no line wraps. */
const WIDEST_SCALE: TextScale = { charWidth: MONO_CHAR_WIDTH * ENTITY_FONT_SIZE, lineHeight: ENTITY_FONT_SIZE }

/**
 * The size a reader gave a box of the graph, in px of the graph: the room inside its padding. An entity box keeps the
 * scale its text was measured at, so it lists the same text at the same size however often it is drawn.
 */
export interface NodeSize {
    width: number
    height: number
    scale?: TextScale
}

/** The smallest a reader can make a box, in px of the graph: three lines, the name, the rule and a member of an entity. */
export const MIN_NODE_SIZE = 3 * ENTITY_FONT_SIZE

/** Which edge along one axis a handle moves: -1 the left or the top one, 1 the right or the bottom one, 0 neither. */
type HandleSide = -1 | 0 | 1

/** Which edges of a box a handle moves. A corner moves two edges at once. */
export interface ResizeHandle {
    x: HandleSide
    y: HandleSide
}

/** The handles of an entity box: its corners and the middles of its edges. */
const ENTITY_HANDLES: ResizeHandle[] = [
    { x: -1, y: -1 },
    { x: 0, y: -1 },
    { x: 1, y: -1 },
    { x: 1, y: 0 },
    { x: 1, y: 1 },
    { x: 0, y: 1 },
    { x: -1, y: 1 },
    { x: -1, y: 0 },
]

/** The handles of a table block: the middles of its sides. */
const TABLE_HANDLES: ResizeHandle[] = [
    { x: -1, y: 0 },
    { x: 1, y: 0 },
]

/**
 * The handles a box is resized by.
 *
 * An entity box takes any size, and lists as much of its datatype as fits. A table block takes a width, and is as tall
 * as the name of its table wrapped in that width, so the name always fits in it.
 */
export const handlesOf = (node: GraphNode): ResizeHandle[] =>
    (node.kind === DATATYPE_KIND ? ENTITY_HANDLES : TABLE_HANDLES)

/** A box of the graph: its centre and its size, in px of the graph. */
export interface NodeBox extends NodeSize, Position {}

/** The new extent of a box along one axis, with the edge across from the moved one kept in place. */
const stretch = (centre: number, size: number, side: HandleSide, shift: number): [number, number] => {
    if (side === 0) {
        return [centre, size]
    }
    // a box already smaller than the least size can still grow, but never shrinks
    const next = Math.max(size + side * shift, Math.min(size, MIN_NODE_SIZE))
    return [centre + side * (next - size) / 2, next]
}

/**
 * The box a handle leaves once its edges are moved by a shift: the edges the handle moves follow the shift, and the
 * edges across from them stay in place.
 *
 * A resize never makes a box smaller than {@link MIN_NODE_SIZE}; a box smaller than that already keeps its size until
 * it is made larger. The size along an edge the handle does not move stays as it was.
 */
export const resizedBox = (start: NodeBox, handle: ResizeHandle, dx: number, dy: number): NodeBox => {
    const [x, width] = stretch(start.x, start.width, handle.x, dx)
    const [y, height] = stretch(start.y, start.height, handle.y, dy)
    return { x, y, width, height }
}

/** Tolerance for a size that holds a whole number of characters or lines, give or take the rounding of a division. */
const EPSILON = 1e-6

/**
 * What an entity box of this size has room for: the characters of a line, and the member lines under the name.
 *
 * The text is taken at the scale of the size, or at the scale of the widest monospaced font while it has none.
 */
export const entityRoom = (size: NodeSize): EntityRoom => {
    const scale = size.scale ?? WIDEST_SCALE
    return {
        lineChars: Math.max(Math.floor(size.width / scale.charWidth + EPSILON), 2),
        // the name and the rule under it take two lines
        memberLines: Math.max(Math.floor(size.height / scale.lineHeight + EPSILON) - 2, 1),
    }
}

/**
 * The scale the text of an entity box of its own size is drawn at, read off the box: it is as wide as its longest line
 * and as tall as its lines, in the font the browser drew them in.
 *
 * A box with no size of its own measured gives the scale of the widest monospaced font.
 */
export const measuredScale = (element: NodeSingular): TextScale => {
    const lines = String(element.data('label') ?? '').split('\n')
    const chars = Math.max(1, ...lines.map(line => line.length))
    const charWidth = element.width() / chars
    const lineHeight = element.height() / lines.length
    return charWidth > 0 && lineHeight > 0 ? { charWidth, lineHeight } : WIDEST_SCALE
}

/** The style properties a resized box overrides. */
const SIZE_STYLE = 'width height text-max-width text-wrap text-overflow-wrap'

/**
 * Gives a box of the graph the size the reader resized it to.
 *
 * A table block takes the width alone: the name of its table wraps within it, breaking a long name with no spaces
 * anywhere, and the block is as tall as the wrapped name. An entity box takes the width and the height, and lists as
 * much of its datatype as fits in them.
 */
export const sizeNode = (element: NodeSingular, node: GraphNode, size: NodeSize): void => {
    const entity = node.kind === DATATYPE_KIND
    const width = { 'width': size.width, 'text-max-width': `${size.width}px` }
    element.style(entity
        ? { ...width, height: size.height }
        : { ...width, 'text-wrap': 'wrap', 'text-overflow-wrap': 'anywhere' })
    if (entity) {
        // the label changes only as a whole character or line more fits, and a drag sizes the box at every move
        const label = entityLabel(node, entityRoom(size))
        if (element.data('label') !== label) {
            element.data('label', label)
        }
    }
}

/** Gives a resized box of the graph its own size back. */
export const unsizeNode = (element: NodeSingular, node: GraphNode): void => {
    element.removeStyle(SIZE_STYLE)
    if (node.kind === DATATYPE_KIND) {
        element.data('label', entityLabel(node))
    }
}
