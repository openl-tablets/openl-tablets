import { useCallback, useEffect, useMemo, useRef, useState, type PointerEvent as ReactPointerEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { numberBetween, storedSetting } from '../utils/localStore'
import { useStyles } from './ResizeHandle.styles'

/** The edge of a panel the reader drags. The opposite edge stands still, and the panel grows towards this one. */
type ResizeEdge = 'top' | 'bottom' | 'left' | 'right'

/** How far a panel may be dragged, and the size it takes when it has not been dragged yet. */
interface DragBounds {
    min: number
    max: number
    fallback: number
}

/** The size the pointer asks for: the distance from the edge that stands still to the pointer itself. */
const sizeAt = (edge: ResizeEdge, panel: DOMRect, pointer: PointerEvent): number => {
    if (edge === 'bottom') {
        return pointer.clientY - panel.top
    }
    if (edge === 'top') {
        return panel.bottom - pointer.clientY
    }
    return edge === 'right' ? pointer.clientX - panel.left : panel.right - pointer.clientX
}

/**
 * The size a panel was last dragged to, and the drag that changes it.
 *
 * The size is kept in this browser under the given key, so a panel opens where the reader left it rather than
 * at its default every time; a panel dragged back to its default stores nothing. A stored size outside the bounds
 * is ignored, which is what happens when the bounds themselves change.
 */
export const useDragSize = (storageKey: string, edge: ResizeEdge, { min, max, fallback }: DragBounds) => {
    const stored = useMemo(() => storedSetting(storageKey, fallback, numberBetween(min, max)), [fallback, max, min, storageKey])
    const [size, setSize] = useState(stored.read)

    // A drag is followed on the window, so it survives the pointer leaving the grip. It must not survive the
    // panel itself: a screen that goes away mid-drag would leave the window listening for good.
    const endDrag = useRef(() => {})
    useEffect(() => () => endDrag.current(), [])

    const startResize = useCallback((event: ReactPointerEvent<HTMLHRElement>) => {
        event.preventDefault()
        // A drag whose pointerup never arrived is still listening on the window; it ends here rather than
        // being left bound for the life of the page, resizing the panel on every move of the mouse.
        endDrag.current()
        const panel = (event.currentTarget.parentElement ?? event.currentTarget).getBoundingClientRect()
        const bounded = (moved: PointerEvent) => Math.min(max, Math.max(min, Math.round(sizeAt(edge, panel, moved))))
        let taken: number | null = null
        const resize = (moved: PointerEvent) => {
            taken = bounded(moved)
            setSize(taken)
        }
        const stop = (moved: PointerEvent) => {
            resize(moved)
            endDrag.current()
            stored.write(bounded(moved))
        }
        // A drag the browser takes over, such as a touch it turns into a scroll, ends where it was taken last:
        // followed on, the panel would take the size of wherever the next pointer is lifted.
        const cancel = () => {
            endDrag.current()
            if (taken !== null) {
                stored.write(taken)
            }
        }
        endDrag.current = () => {
            window.removeEventListener('pointermove', resize)
            window.removeEventListener('pointerup', stop)
            window.removeEventListener('pointercancel', cancel)
        }
        window.addEventListener('pointermove', resize)
        window.addEventListener('pointerup', stop)
        window.addEventListener('pointercancel', cancel)
    }, [edge, max, min, stored])

    return { size, startResize }
}

interface ResizeHandleProps {
    /** Which edge of the panel this grip is; the panel itself must be positioned. */
    edge: ResizeEdge
    onPointerDown: (event: ReactPointerEvent<HTMLHRElement>) => void
    testId: string
}

/** The edge of a panel, drawn as something to take hold of. */
export const ResizeHandle = ({ edge, onPointerDown, testId }: ResizeHandleProps) => {
    const { t } = useTranslation('repository')
    const { styles, cx } = useStyles()

    return (
        <hr
            aria-label={t('browser.compile.resize')}
            className={cx(styles.handle, styles[edge])}
            data-testid={testId}
            onPointerDown={onPointerDown}
        />
    )
}
