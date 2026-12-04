import React, { useEffect, useEffectEvent, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Core, Position } from 'cytoscape'
import { ENTITY_FONT_SIZE, type GraphNode } from './tableGraph'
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
 * A resize of a box under way: the graph and the box it is made on, the box it started from, the scale of the text of
 * an entity box, and the size reached.
 */
interface Resize {
    cy: Core
    id: string
    start: NodeBox
    scale: TextScale
    size?: NodeSize
}

/** A drag of a handle under way: the handle, the pointer that drags it, and where that pointer started on the graph. */
interface Drag extends Resize {
    handle: ResizeHandle
    pointerId: number
    from: Position
}

/** How far an arrow key moves the edges of a handle, in px of the graph: a line of text. */
const KEY_STEP = ENTITY_FONT_SIZE

/** The direction each arrow key moves an edge in. */
const ARROWS: Readonly<Partial<Record<string, Position>>> = {
    ArrowLeft: { x: -1, y: 0 },
    ArrowRight: { x: 1, y: 0 },
    ArrowUp: { x: 0, y: -1 },
    ArrowDown: { x: 0, y: 1 },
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

/** The key a handle is known by: where it sits along the width, then along the height. */
const keyOf = (handle: ResizeHandle): string => `${handle.x}:${handle.y}`

/** How far to pan a spot of the canvas past its edge back into sight, a handle's size inside it; 0 for a spot in it. */
const backInto = (at: number, extent: number): number => {
    if (at < 0) {
        return HANDLE_SIZE - at
    }
    return at > extent ? extent - HANDLE_SIZE - at : 0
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
    /** Called once a resize ends, with the size the box was given and the centre it had before. */
    onResize: (id: string, size: NodeSize, from: Position) => void
}

/**
 * The handles a reader resizes a box of the table graph by: on the corners and the middles of the edges of an entity
 * box, on the sides of a table block.
 *
 * Dragging a handle moves the edges it sits on and keeps the edges across from them in place. The box follows the
 * pointer that started the drag, the graph panned or zoomed meanwhile included; other pointers leave it be. The size
 * it ends at is handed to {@link TableGraphResizeHandlesProps.onResize}. A focused handle moves its edges a line of
 * text at a time with the arrow keys along them; an arrow pressed with a modifier key is left to the browser, and one
 * that cannot change the size changes nothing. A handle the keyboard is on is kept in sight: the graph is panned to
 * bring one past the edge of the canvas back.
 *
 * The handles follow the box as the graph is panned, zoomed or laid out, and are not drawn while the box is hidden.
 * A drag the handles leave unfinished — the box hidden or no longer selected under it — keeps the size it reached, as
 * long as the graph it was made on is still drawn.
 */
export const TableGraphResizeHandles: React.FC<TableGraphResizeHandlesProps> = ({ cy, node, scale, onResize }) => {
    const { t } = useTranslation('graph')
    const { styles } = useStyles()
    const [box, setBox] = useState<ScreenBox | null>(null)
    const dragRef = useRef<Drag | null>(null)

    const finish = (resize: Resize | null) => {
        // a resize left unfinished belongs to the graph and the box it was made on, which may be drawn no more
        if (resize?.size && !resize.cy.destroyed()) {
            onResize(resize.id, resize.size, { x: resize.start.x, y: resize.start.y })
        }
    }
    const finishDrag = () => {
        const current = dragRef.current
        dragRef.current = null
        finish(current)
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

    /** Starts a resize of the box, from the box as it is drawn now. */
    const grab = (): Resize => {
        const element = cy.getElementById(node.id)
        const { x, y } = element.position()
        return {
            cy,
            id: node.id,
            start: { x, y, width: element.width(), height: element.height() },
            // the text is measured once, as drawn before the box was ever resized; a table block makes no use of it
            scale: scale ?? measuredScale(element),
        }
    }

    /**
     * Gives the box of a resize the place and the size it reached, in px of the graph. A step that leaves the size as it
     * was drawn changes nothing, so a box at its least size is not taken for resized by a step that shrinks it.
     */
    const place = (resize: Resize, next: NodeBox) => {
        const drawn = resize.size ?? resize.start
        if (next.width === drawn.width && next.height === drawn.height) {
            return
        }
        const element = cy.getElementById(node.id)
        resize.size = { width: next.width, height: next.height, scale: resize.scale }
        element.position({ x: next.x, y: next.y })
        sizeNode(element, node, resize.size)
    }

    const begin = (handle: ResizeHandle) => (event: React.PointerEvent<HTMLElement>) => {
        // a drag under way keeps the box, even against a pointer of another kind
        if (!event.isPrimary || event.button !== 0 || dragRef.current) {
            return
        }
        event.preventDefault()
        event.stopPropagation()
        event.currentTarget.setPointerCapture(event.pointerId)
        dragRef.current = { ...grab(), handle, pointerId: event.pointerId, from: graphPoint(cy, event) }
    }

    const drag = (event: React.PointerEvent<HTMLElement>) => {
        const current = dragRef.current
        if (current?.pointerId !== event.pointerId) {
            return
        }
        const point = graphPoint(cy, event)
        place(current, resizedBox(current.start, current.handle, point.x - current.from.x, point.y - current.from.y))
    }

    const end = (event: React.PointerEvent<HTMLElement>) => {
        if (dragRef.current?.pointerId === event.pointerId) {
            finishDrag()
        }
    }

    /** Pans the graph so that a handle past the edge of the canvas, which cuts it off, comes back into sight. */
    const reveal = (handle: ResizeHandle) => {
        const element = cy.getElementById(node.id)
        const centre = element.renderedPosition()
        const x = backInto(centre.x + handle.x * element.renderedOuterWidth() / 2, cy.width())
        const y = backInto(centre.y + handle.y * element.renderedOuterHeight() / 2, cy.height())
        if (x !== 0 || y !== 0) {
            cy.panBy({ x, y })
        }
    }

    const nudge = (handle: ResizeHandle) => (event: React.KeyboardEvent<HTMLElement>) => {
        const arrow = ARROWS[event.key]
        const modified = event.altKey || event.ctrlKey || event.metaKey || event.shiftKey
        const moves = !!arrow && ((arrow.x !== 0 && handle.x !== 0) || (arrow.y !== 0 && handle.y !== 0))
        if (!moves || modified || dragRef.current) {
            return
        }
        event.preventDefault()
        const resize = grab()
        place(resize, resizedBox(resize.start, handle, arrow.x * KEY_STEP, arrow.y * KEY_STEP))
        finish(resize)
        reveal(handle)
    }

    // each label is looked up by its own key, so a missing one is found by the test of the lookups
    const labels: Readonly<Record<string, string>> = {
        '-1:-1': t('resize.top_left'),
        '0:-1': t('resize.top'),
        '1:-1': t('resize.top_right'),
        '1:0': t('resize.right'),
        '1:1': t('resize.bottom_right'),
        '0:1': t('resize.bottom'),
        '-1:1': t('resize.bottom_left'),
        '-1:0': t('resize.left'),
    }

    return (
        <>
            {handlesOf(node).map(handle => {
                const key = keyOf(handle)
                return (
                    <button
                        key={key}
                        aria-label={labels[key]}
                        aria-roledescription={t('resize.handle')}
                        className={styles.handle}
                        data-testid={`table-graph-resize-${key}`}
                        onFocus={() => reveal(handle)}
                        onKeyDown={nudge(handle)}
                        onLostPointerCapture={end}
                        onPointerDown={begin(handle)}
                        onPointerMove={drag}
                        onPointerUp={end}
                        type="button"
                        style={{
                            left: box.left + (handle.x + 1) * box.width / 2 - HANDLE_SIZE / 2,
                            top: box.top + (handle.y + 1) * box.height / 2 - HANDLE_SIZE / 2,
                            cursor: cursorOf(handle),
                        }}
                    />
                )
            })}
        </>
    )
}
