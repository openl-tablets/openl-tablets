import React, { useEffect, useEffectEvent, useRef, useState } from 'react'
import type { Core, Position } from 'cytoscape'
import type { GraphNode } from './tableGraph'
import {
    handlesOf,
    measuredScale,
    type NodeBox,
    type NodeSize,
    type ResizeHandle,
    resizedBox,
    sizeNode,
    type TextScale,
} from './tableGraphResize'
import { HANDLE_SIZE, useStyles } from './TableGraphResizeHandles.styles'

/** Where a box is drawn on the screen, in px from the top left of the canvas. */
interface ScreenBox {
    left: number
    top: number
    width: number
    height: number
}

const sameBox = (a: ScreenBox | null, b: ScreenBox | null): boolean =>
    a === b || (!!a && !!b && a.left === b.left && a.top === b.top && a.width === b.width && a.height === b.height)

/**
 * A drag of a handle under way: the graph and the box it is made on, the pointer that drags it and where it started on
 * the graph, the box it started from, the scale of the text of an entity box, and the size reached.
 */
interface Drag {
    cy: Core
    id: string
    handle: ResizeHandle
    pointerId: number
    from: Position
    start: NodeBox
    scale: TextScale
    size?: NodeSize
}

/** The cursor a handle shows: the arrows along the edges it moves. */
const cursorOf = (handle: ResizeHandle): string => {
    if (handle.x === 0) {
        return 'ns-resize'
    }
    if (handle.y === 0) {
        return 'ew-resize'
    }
    return handle.x === handle.y ? 'nwse-resize' : 'nesw-resize'
}

/** Where the pointer is on the graph, in px of the graph, as the graph is panned and zoomed right now. */
const graphPoint = (cy: Core, event: React.PointerEvent): Position => {
    const canvas = cy.container()?.getBoundingClientRect()
    const pan = cy.pan()
    const zoom = cy.zoom()
    return {
        x: (event.clientX - (canvas?.left ?? 0) - pan.x) / zoom,
        y: (event.clientY - (canvas?.top ?? 0) - pan.y) / zoom,
    }
}

interface TableGraphResizeHandlesProps {
    cy: Core
    node: GraphNode
    /** The scale the text of the box was measured at when it was resized before, if it was. */
    scale?: TextScale | undefined
    /** Called once a drag ends, with the size the box was dragged to and the centre it had before the drag. */
    onResize: (id: string, size: NodeSize, from: Position) => void
}

/**
 * The handles a reader resizes a box of the table graph by: on the corners and the middles of the edges of an entity
 * box, on the sides of a table block.
 *
 * Dragging a handle moves the edges it sits on and keeps the edges across from them in place. The box follows the
 * pointer that started the drag, the graph panned or zoomed meanwhile included; other pointers leave it be. The size
 * it ends at is handed to {@link TableGraphResizeHandlesProps.onResize}.
 *
 * The handles follow the box as the graph is panned, zoomed or laid out, and are not drawn while the box is hidden.
 * A drag the handles leave unfinished — the box hidden or no longer selected under it — keeps the size it reached, as
 * long as the graph it was made on is still drawn.
 */
export const TableGraphResizeHandles: React.FC<TableGraphResizeHandlesProps> = ({ cy, node, scale, onResize }) => {
    const { styles } = useStyles()
    const [box, setBox] = useState<ScreenBox | null>(null)
    const dragRef = useRef<Drag | null>(null)

    const finishDrag = () => {
        const current = dragRef.current
        dragRef.current = null
        // a drag left unfinished belongs to the graph and the box it was made on, which may be drawn no more
        if (current?.size && !current.cy.destroyed()) {
            onResize(current.id, current.size, { x: current.start.x, y: current.start.y })
        }
    }
    const endOnLeave = useEffectEvent(finishDrag)

    useEffect(() => {
        const element = cy.getElementById(node.id)
        const follow = () => {
            const centre = element.renderedPosition()
            const width = element.renderedOuterWidth()
            const height = element.renderedOuterHeight()
            const next = element.nonempty() && element.visible()
                ? {
                    left: centre.x - width / 2,
                    top: centre.y - height / 2,
                    width,
                    height,
                }
                : null
            if (!next) {
                // the handles go with the box, and a pointer released away from them would never end their drag
                endOnLeave()
            }
            setBox(previous => (sameBox(previous, next) ? previous : next))
        }
        follow()
        cy.on('render', follow)
        return () => {
            cy.off('render', follow)
            endOnLeave()
        }
    }, [cy, node.id])

    if (!box) {
        return null
    }

    const begin = (handle: ResizeHandle) => (event: React.PointerEvent<HTMLElement>) => {
        // a drag under way keeps the box, even against a pointer of another kind
        if (!event.isPrimary || event.button !== 0 || dragRef.current) {
            return
        }
        event.preventDefault()
        event.stopPropagation()
        event.currentTarget.setPointerCapture(event.pointerId)
        const element = cy.getElementById(node.id)
        const { x, y } = element.position()
        dragRef.current = {
            cy,
            id: node.id,
            handle,
            pointerId: event.pointerId,
            from: graphPoint(cy, event),
            start: { x, y, width: element.width(), height: element.height() },
            // the text is measured once, as drawn before the box was ever resized; a table block makes no use of it
            scale: scale ?? measuredScale(element),
        }
    }

    const drag = (event: React.PointerEvent<HTMLElement>) => {
        const current = dragRef.current
        if (current?.pointerId !== event.pointerId) {
            return
        }
        const point = graphPoint(cy, event)
        const next = resizedBox(current.start, current.handle, point.x - current.from.x, point.y - current.from.y)
        const element = cy.getElementById(node.id)
        current.size = { width: next.width, height: next.height, scale: current.scale }
        element.position({ x: next.x, y: next.y })
        sizeNode(element, node, current.size)
    }

    const end = (event: React.PointerEvent<HTMLElement>) => {
        if (dragRef.current?.pointerId === event.pointerId) {
            finishDrag()
        }
    }

    return (
        <>
            {handlesOf(node).map(handle => (
                <span
                    key={`${handle.x}:${handle.y}`}
                    className={styles.handle}
                    data-testid={`table-graph-resize-${handle.x}:${handle.y}`}
                    onLostPointerCapture={end}
                    onPointerDown={begin(handle)}
                    onPointerMove={drag}
                    onPointerUp={end}
                    style={{
                        left: box.left + (handle.x + 1) * box.width / 2 - HANDLE_SIZE / 2,
                        top: box.top + (handle.y + 1) * box.height / 2 - HANDLE_SIZE / 2,
                        cursor: cursorOf(handle),
                    }}
                />
            ))}
        </>
    )
}
