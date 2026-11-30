import React, { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { useVirtualizer, type VirtualItem, type Virtualizer } from '@tanstack/react-virtual'
import { useLaidOut } from 'hooks/useLaidOut'
import { keepDrawn, useNoScrollAnchoring } from 'hooks/useNoScrollAnchoring'
import { useScrollMargin, windowRect } from 'hooks/useScrollMargin'
import type { TraceTreeStyles } from './TraceTree.styles'

/** How tall a row is taken to be before it is drawn and measured. */
const ROW_ESTIMATE = 30
/** How many rows are drawn past each end of those in sight, so a scroll or a key finds them drawn already. */
const ROWS_AHEAD = 10

/** A row of a tree, known by a key unique in the tree. */
interface KeyedRow {
    key: string
}

/** The rows of a tree as {@link useRowsInSight} draws them, handed to {@link RowsInSight}. */
export interface RowsView<R extends KeyedRow> {
    rows: R[]
    /** Whether the element the tree scrolls in is laid out, so only the rows in sight are drawn. */
    laidOut: boolean
    /** Where the rows begin in what the element scrolls: under the heading of the tree. */
    margin: number
    list: React.RefObject<HTMLDivElement | null>
    virtualizer: Virtualizer<HTMLElement, HTMLDivElement>
    /** The rows drawn, where they stand. */
    items: VirtualItem[]
    /** Tells which row holds the focus, by its key, or that none does. */
    setFocused: (key: string | null) => void
}

/** The index of the row of a key among the rows, or -1 when no row has it. */
const indexOf = (rows: KeyedRow[], key: string | null): number =>
    (key === null ? -1 : rows.findIndex(row => row.key === key))

/**
 * Draws the rows of a tree a screenful at a time: the rows in sight of the element the tree scrolls in, and a few
 * around them. A tree can hold thousands of rows, as a step that failed deep in a loop opens with every call before
 * the failed one.
 *
 * The rows left out keep their room, so the tree scrolls as far as it would drawn whole. The row holding the focus is
 * drawn wherever the tree is scrolled, so the keyboard goes on from it. The rows are as wide as the widest row drawn
 * since they last changed, so they do not move sideways as the reader scrolls. Where the element has no layout to
 * measure, every row is drawn.
 *
 * `scrollToRow` brings a row into sight, in the middle of the tree: at once, or gliding there when the reader asked
 * for the row, so the eye follows. A row asked for before the element is drawn and
 * laid out is brought into sight once it is. A key no row has is let go of: the tree never scrolls later to a row
 * that comes only then.
 *
 * While only the rows in sight are drawn, the browser does not anchor the scroll of the element: the tree keeps the
 * place the reader scrolled to itself as the rows above it are measured.
 *
 * @param rows     the rows of the tree, in the order they are shown
 * @param scroller the element the tree scrolls in, null while it is not drawn yet
 */
export const useRowsInSight = <R extends KeyedRow>(rows: R[], scroller: HTMLElement | null): {
    view: RowsView<R>
    scrollToRow: (key: string, glide?: boolean) => void
} => {
    const laidOut = useLaidOut(scroller, 'height')
    const list = useRef<HTMLDivElement>(null)
    const margin = useScrollMargin(list, scroller, laidOut)
    const [focused, setFocused] = useState<string | null>(null)
    const pinned = useMemo(() => indexOf(rows, focused), [focused, rows])
    const getItemKey = useCallback((index: number) => rows[index]?.key ?? index, [rows])
    const rangeExtractor = useMemo(() => keepDrawn(pinned), [pinned])
    const virtualizer = useVirtualizer<HTMLElement, HTMLDivElement>({
        count: rows.length,
        enabled: laidOut,
        estimateSize: () => ROW_ESTIMATE,
        getItemKey,
        getScrollElement: () => scroller,
        // Before the element is there to measure, it is taken to be as tall as the window: the first drawing already
        // holds the rows in sight rather than none.
        initialRect: windowRect(),
        overscan: ROWS_AHEAD,
        rangeExtractor,
        scrollMargin: margin,
        // The rows come into sight with the next frame rather than inside the scroll itself.
        useFlushSync: false,
    })

    useNoScrollAnchoring(scroller, laidOut)

    // The row to bring into sight once the element is drawn and laid out.
    const wanted = useRef<{ key: string, glide: boolean } | null>(null)
    const bringIntoSight = useCallback((): void => {
        const index = indexOf(rows, wanted.current?.key ?? null)
        if (index < 0) {
            wanted.current = null
            return
        }
        if (scroller !== null && laidOut) {
            const glide = wanted.current?.glide
            wanted.current = null
            virtualizer.scrollToIndex(index, { align: 'center', behavior: glide ? 'smooth' : 'auto' })
        }
    }, [laidOut, rows, scroller, virtualizer])
    useEffect(bringIntoSight, [bringIntoSight])
    const scrollToRow = useCallback((key: string, glide = false): void => {
        wanted.current = { key, glide }
        bringIntoSight()
    }, [bringIntoSight])

    // The rows are as wide as the widest drawn since they last changed. A row is drawn at least as wide as the rows, so
    // only one drawn wider widens them, and the rows overflow by it: the width is written only then, and taken back only
    // when the rows change. The rows are measured only when other rows are drawn, not on every frame of a scroll.
    const widthOf = useRef(rows)
    const items = virtualizer.getVirtualItems()
    const first = items[0]?.index
    const last = items.at(-1)?.index
    useLayoutEffect(() => {
        const element = list.current
        if (!laidOut || element === null) {
            return
        }
        if (widthOf.current !== rows) {
            widthOf.current = rows
            element.style.width = ''
        }
        const drawn = element.scrollWidth
        if (drawn > element.clientWidth) {
            element.style.width = `${drawn}px`
        }
    }, [first, last, laidOut, pinned, rows])

    // The focus leaves with its row when the row goes away, which tells no blur: the key is let go of then, so a row
    // given the same key later is not kept drawn.
    useEffect(() => {
        if (focused !== null && !list.current?.contains(document.activeElement)) {
            setFocused(null)
        }
    }, [focused, rows])

    return { view: { rows, laidOut, margin, list, virtualizer, items, setFocused }, scrollToRow }
}

interface RowsInSightProps<R extends KeyedRow> extends Omit<React.HTMLAttributes<HTMLDivElement>, 'children'> {
    view: RowsView<R>
    /** Draws a row, keyed by the key of the row. */
    render: (row: R) => React.ReactNode
    /** The tree's styles, read once by the tree: a row reads none of its own. */
    treeStyles: TraceTreeStyles
}

/** The rows of a tree that {@link useRowsInSight} draws: those in sight, or every row where nothing is laid out. */
export const RowsInSight = <R extends KeyedRow>({
    view,
    render,
    treeStyles,
    className,
    ...attributes
}: RowsInSightProps<R>): React.ReactElement => {
    const { rows, laidOut, margin, list, virtualizer, items, setFocused } = view
    const { styles, cx } = treeStyles
    const onFocus = (event: React.FocusEvent<HTMLDivElement>): void => {
        setFocused((event.target as HTMLElement).closest('[data-rowkey]')?.getAttribute('data-rowkey') ?? null)
    }
    const onBlur = (event: React.FocusEvent<HTMLDivElement>): void => {
        if (!event.currentTarget.contains(event.relatedTarget)) {
            setFocused(null)
        }
    }
    return (
        <div
            ref={list}
            className={cx(styles.rows, laidOut && styles.rowsInSight, className)}
            // Only a tree drawn a screenful at a time follows the focus, to keep its row drawn.
            onBlur={laidOut ? onBlur : undefined}
            onFocus={laidOut ? onFocus : undefined}
            style={laidOut ? { height: virtualizer.getTotalSize() } : undefined}
            {...attributes}
        >
            {laidOut
                ? items.map(item => {
                    const row = rows[item.index]
                    return row && (
                        <div
                            key={row.key}
                            ref={virtualizer.measureElement}
                            className={styles.rowInSight}
                            data-index={item.index}
                            data-rowkey={row.key}
                            style={{ transform: `translateY(${item.start - margin}px)` }}
                        >
                            {render(row)}
                        </div>
                    )
                })
                : rows.map(render)}
        </div>
    )
}
