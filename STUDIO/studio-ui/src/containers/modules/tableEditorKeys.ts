import { type TableCellEditor, type TableEditors } from '../../services/modules'
import type { RawTableCell } from 'types/tables'
import {
    type CellAt,
    columnAsRead,
    columnDrawnFrom,
    type EditedTable,
    rowAsRead,
    rowDrawnFrom,
} from './tableEdits'

/**
 * The kinds of table that read their structure from the indent: the level of a step of a TBasic table, the tree of
 * conditions of a ColumnMatch table. Their indent is offered whatever the formatting.
 */
export const INDENTED_KINDS: ReadonlySet<string> = new Set(['TBasic', 'Column Match'])

/**
 * What every cell of the part of the table this one stands in is written with.
 *
 * <p>A Data or a Test table, a decision table, a lookup — each declares what a part of it holds and holds it
 * for however many lines follow, so the answer stands for a cell nobody has written in yet as much as for one
 * that holds a value.
 *
 * <p>A part left open along an axis runs on past the table's edge. A line the reader has laid down stood
 * nowhere in the table that was read, so it belongs to such a part by where it is drawn; a part of a fixed
 * size takes no laid-down line at all, being only what the table declared.
 */
export const areaAt = (asked: TableEditors | null, edited: EditedTable, at: CellAt): TableCellEditor | undefined => {
    if (asked?.kind !== 'declared') {
        return undefined
    }
    const row = rowAsRead(edited, at.row)
    const column = columnAsRead(edited, at.column)
    const found = asked.areas.find(area =>
        covers(area.row, area.rows, row, at.row, () => rowDrawnFrom(edited, area.row))
        && covers(area.column, area.columns, column, at.column, () => columnDrawnFrom(edited, area.column)))
    return found === undefined ? undefined : asked.editors[found.editor]
}

/**
 * Whether a part beginning at `from` and running `size` lines covers the line, along one axis.
 *
 * @param read  where the line stood in the table that was read, or null when the reader laid it down
 * @param drawn where the line is drawn now
 * @param begins where the part begins on screen, asked for only when the line was laid down
 */
const covers = (from: number, size: number | null, read: number | null, drawn: number,
    begins: () => number): boolean =>
    read === null ? size === null && drawn >= begins() : read >= from && (size === null || read < from + size)

/**
 * How long a value has to be before its cell is taken to run over more than one line.
 *
 * <p>Used where the cell cannot be measured — it is not drawn yet, or the screen has no layout to measure.
 */
const LONG_ENOUGH_TO_WRAP = 60

/**
 * Whether the cell drawn at the given address takes more than one line to show what it holds.
 *
 * <p>Measured off the cell itself rather than guessed from the value: a short value in a narrow column wraps
 * just as a long one does, and either way the reader wants the room to write in without asking for it.
 */
export const takesSeveralLines = (address: string | undefined, value: string): boolean => {
    const drawn = address === undefined
        ? null
        : document.querySelector<HTMLElement>(`td[data-cell="${CSS.escape(address)}"]`)
    if (drawn === null) {
        return value.length > LONG_ENOUGH_TO_WRAP
    }
    // Element rectangles can cover all the lines of a linked usage. Measure text fragments so their positions
    // show whether the value wraps.
    const shown = document.createRange()
    const fragments = document.createTreeWalker(drawn, NodeFilter.SHOW_TEXT)
    const rectangles: DOMRect[] = []
    while (fragments.nextNode() !== null) {
        shown.selectNodeContents(fragments.currentNode)
        if (typeof shown.getClientRects === 'function') {
            rectangles.push(...Array.from(shown.getClientRects()))
        }
    }
    // A screen with no layout to measure — a test, a cell not drawn yet — is answered from the value alone.
    const first = rectangles[0]
    return first === undefined
        ? value.length > LONG_ENOUGH_TO_WRAP
        : rectangles.some(rectangle => rectangle.top > first.top + first.height / 2)
}

/**
 * What a cell holds, as the reader writes it.
 *
 * <p>A cell written with a formula holds the formula, not the value it computed: opening it as that value
 * would write the value back over the formula the moment the reader saves.
 */
export const heldBy = (cell: RawTableCell | undefined): string =>
    cell?.formula ?? (cell?.value == null ? '' : String(cell.value))

/** The key that takes the reader back the way they came, so pressing it returns to the cell they left. */
export const BACK: Record<string, string> = {
    ArrowUp: 'ArrowDown',
    ArrowDown: 'ArrowUp',
    ArrowLeft: 'ArrowRight',
    ArrowRight: 'ArrowLeft',
}

/** How far back the way a reader came is remembered, as the old editor remembered it. */
export const STEPS_REMEMBERED = 10

/**
 * How far a key moves the reader along one direction of the table: past the whole span of the cell they
 * leave going forward, one place going back, and nowhere for a key that moves along the other direction.
 */
export const stride = (key: string, forward: string, back: string, span: number | undefined): number => {
    if (key === forward) {
        return span ?? 1
    }
    return key === back ? -1 : 0
}

/**
 * The cases of a table as far as the given number of its lines: the lines each case takes, the last case cut where the
 * lines end.
 */
export const casesWithin = (caseLines: number[], lines: number): number[] => {
    const within: number[] = []
    let left = lines
    for (const taken of caseLines) {
        if (left <= 0) {
            break
        }
        within.push(Math.min(taken, left))
        left -= taken
    }
    return within
}

/** The editors this screen draws; a cell asking for anything else is written as plain text. */
export const DRAWN: ReadonlySet<string> = new Set([
    'combo',
    'multiselect',
    'numeric',
    'date',
    'boolean',
    'array',
    'range',
])
