/**
 * The one shape of a table the table tools read and write: its rows of plain values, and the merged cells, the Excel
 * formulas, the notes and the styles of its cells listed apart by their positions in the table. Studio reads and
 * writes a matrix of cell objects instead, which spends most of a table on wrapping each value.
 *
 * A position is `[row, column]` from 0 in the whole table, the header row and the label column included, also in a
 * slice of its rows: the positions the edit actions take.
 */

import { ProtocolError, ProtocolErrorCode } from '@modelcontextprotocol/server'

import type * as Types from './types.js'

/** A value of a cell: a scalar, a one-dimensional array of scalars, or null for an empty or covered cell. */
export type GridValue = string | number | boolean | null | Array<string | number | boolean | null>

/** A merged cell: its first row and column, and how many rows and columns it spans. */
type GridMerge = [row: number, column: number, rowspan: number, columns: number]

/** Something a cell holds beside its value, such as its Excel formula, by the position of the cell. */
type GridEntry<T> = [row: number, column: number, entry: T]

/** The cells of a table, as the table tools read and write them. */
interface Grid {
    /** Every row the answer holds, one value per column; a row ends at its last value that is not null. */
    rows: GridValue[][]
    merges?: GridMerge[]
    /** The Excel formulas of the cells whose value they compute. */
    formulas?: Array<GridEntry<string>>
    /** The Excel notes of the cells, which a write keeps. */
    notes?: Array<GridEntry<string>>
    /** The Excel styles of the cells, read when asked for; a write keeps them. */
    styles?: Array<GridEntry<Types.RawTableCellStyle>>
}

/** What a grid lists of its cells beside their values. */
type Entries = Omit<Grid, 'rows'>

/** The lists of entries that hold any: an empty one tells nothing. */
function nonEmpty(entries: Entries): Entries {
    return Object.fromEntries(Object.entries(entries).filter(([, list]) => (list?.length ?? 0) > 0)) as Entries
}

/** The formulas, notes and styles of a grid in the rows `keep` keeps. */
function entriesIn(grid: Grid, keep: (row: number) => boolean): Entries {
    return {
        formulas: grid.formulas?.filter(([row]) => keep(row)),
        notes: grid.notes?.filter(([row]) => keep(row)),
        styles: grid.styles?.filter(([row]) => keep(row)),
    }
}

/** The cells of a table in the shape of the table tools, from the rows of Studio's matrix starting at row `offset`. */
export function gridOf(source: Types.RawTableCell[][], offset: number, pos: string | undefined): Grid {
    const origin = pos === undefined ? undefined : firstCellOf(pos)
    const merges: GridMerge[] = []
    const formulas: Array<GridEntry<string>> = []
    const notes: Array<GridEntry<string>> = []
    const styles: Array<GridEntry<Types.RawTableCellStyle>> = []
    const rows = source.map((cells, index) => {
        const row = offset + index
        const values = cells.map((cell, column): GridValue => {
            const area = cell.mergedArea && origin ? areaIn(cell.mergedArea, origin) : undefined
            if (area) {
                merges.push(area)
            } else if ((cell.rowspan ?? 1) > 1 || (cell.colspan ?? 1) > 1) {
                merges.push([row, column, cell.rowspan ?? 1, cell.colspan ?? 1])
            }
            if (cell.formula !== undefined) formulas.push([row, column, cell.formula])
            if (cell.comment !== undefined) notes.push([row, column, cell.comment])
            if (cell.style !== undefined && Object.keys(cell.style).length > 0) styles.push([row, column, cell.style])
            return cell.covered ? null : cell.value ?? null
        })
        // The trailing empty cells of a row tell nothing the position of the table does not
        let length = values.length
        while (length > 0 && values[length - 1] === null) length--
        return values.slice(0, length)
    })
    return { rows, ...nonEmpty({ merges, formulas, notes, styles }) }
}

/**
 * The first rows of a grid read from row `offset`: what the merges, formulas, notes and styles of the rows left out
 * say is left out with them, while a merge reaching past the last row kept keeps its whole area.
 */
export function leadingRows(grid: Grid, offset: number, count: number): Grid {
    const kept = (row: number): boolean => row < offset + count
    return {
        rows: grid.rows.slice(0, count),
        ...nonEmpty({ merges: grid.merges?.filter(([row]) => kept(row)), ...entriesIn(grid, kept) }),
    }
}

/** Values looked up in some columns of a table: a row holds any of them, as a whole cell, in any of the columns. */
export interface ColumnSearch {
    columns: number[]
    values: Array<string | number | boolean>
}

/** The texts a cell is found by, ignoring case: its own, or each element of an array and the whole list. */
function textsOf(value: GridValue): string[] {
    const items = (Array.isArray(value) ? value : [value]).filter((item) => item !== null)
    return [...items, ...(items.length > 1 ? [items.join(',')] : [])].map(comparable)
}

/** A value as it is compared: its text in small letters, a run of spaces being one and none standing at a comma. */
function comparable(value: string | number | boolean): string {
    return String(value).trim().replaceAll(/\s+/g, ' ').replaceAll(/ ?, ?/g, ',').toLowerCase()
}

/** The rows of a whole grid as Excel shows them: every cell a merged cell covers holds the value of that cell. */
export function shownRows(grid: Grid): GridValue[][] {
    // Not spread into Math.max, which a table of 100,000 rows overflows the stack with
    const width = grid.rows.reduce((widest, row) => Math.max(widest, row.length), 0)
    const shown = grid.rows.map((row) => Array.from({ length: width }, (_, column) => row[column] ?? null))
    for (const [row, column, rowspan, colspan] of grid.merges ?? []) {
        for (const covered of shown.slice(row, row + rowspan)) {
            covered.fill(grid.rows[row]?.[column] ?? null, column, column + colspan)
        }
    }
    return shown
}

/**
 * The columns headed by `title`, case-insensitive, among the {@link shownRows} of a table, in the last of its `titleRows`
 * that holds it. A title merged over several columns heads each of them. Empty when no row holds it.
 */
export function columnsTitled(shown: GridValue[][], titleRows: number[], title: string): number[] {
    const wanted = comparable(title)
    return titleRows
        .map((row) => (shown[row] ?? []).flatMap((value, column) => (textsOf(value).includes(wanted) ? [column] : [])))
        .findLast((columns) => columns.length > 0) ?? []
}

/** Whether a row, as Excel shows it, has a cell containing a text, or holds the values of every column looked up. */
function rowMatcher(search: string | ColumnSearch[]): (row: GridValue[]) => boolean {
    if (typeof search === 'string') {
        const wanted = comparable(search)
        return (row) => row.some((value) => textsOf(value).some((text) => text.includes(wanted)))
    }
    const wanted = search.map(({ columns, values }) => ({ columns, texts: new Set(values.map(comparable)) }))
    return (row) => wanted.every(({ columns, texts }) =>
        columns.some((column) => textsOf(row[column] ?? null).some((text) => texts.has(text))))
}

/**
 * The positions of the rows that `search` finds among the {@link shownRows} of a table, case-insensitive, and of the
 * header rows before them. A text is found in any cell containing it; the values of columns are found as whole cells, in
 * every column named. A merged cell is found in every row it covers.
 */
export function findRows(shown: GridValue[][], search: string | ColumnSearch[], headerRows: number): number[] {
    const matches = rowMatcher(search)
    return shown.flatMap((row, index) => (index < headerRows || matches(row) ? [index] : []))
}

/** Rows of a grid keyed by their positions in the whole table, with what the grid lists of their cells. */
export type KeyedRows = Entries & { rows: Record<number, GridValue[]> }

/** The first of the rows a merged cell spans from `row` that is among the rows `kept`. */
function firstKept(row: number, rowspan: number, kept: ReadonlySet<number>): number | undefined {
    for (let at = row; at < row + rowspan; at++) {
        if (kept.has(at)) return at
    }
    return undefined
}

/**
 * The rows of a whole grid at `rowIndexes`, keyed by their positions, with their merges, formulas, notes and styles. A
 * merged cell goes with every row it spans, its area whole. When its first row is left out, its value, formula, note
 * and style are in the first row there is, as in a slice that cuts it.
 */
export function rowsAt(grid: Grid, rowIndexes: number[]): KeyedRows {
    const kept = new Set(rowIndexes)
    const rows = Object.fromEntries(rowIndexes.map((index) => [index, grid.rows[index]]))
    const moved = new Map<string, number>()
    const merges = grid.merges?.filter(([row, column, rowspan]) => {
        const first = firstKept(row, rowspan, kept)
        if (first !== undefined && first !== row) {
            moved.set(`${row},${column}`, first)
            rows[first] = withValueAt(rows[first], column, grid.rows[row]?.[column] ?? null)
        }
        return first !== undefined
    })
    const carried = <T>(entries: Array<GridEntry<T>> | undefined): Array<GridEntry<T>> | undefined =>
        entries?.map(([row, column, entry]) => [moved.get(`${row},${column}`) ?? row, column, entry])
    const entries = { rows: [], formulas: carried(grid.formulas), notes: carried(grid.notes), styles: carried(grid.styles) }
    return { rows, ...nonEmpty({ merges, ...entriesIn(entries, (row) => kept.has(row)) }) }
}

/** A row with a value in a column, which may be past its end; a null leaves the row as it is. */
function withValueAt(row: GridValue[], column: number, value: GridValue): GridValue[] {
    return value === null
        ? row
        : Array.from({ length: Math.max(row.length, column + 1) }, (_, at) => (at === column ? value : row[at] ?? null))
}

/**
 * Studio's matrix of a whole table from its grid, `width` columns wide at least: a merged cell names its span on its
 * first cell and covers the others, and a cell with a formula is written as the formula. Notes and styles are not
 * written: Studio keeps them. A formula outside the table is refused: it names no cell to write.
 */
export function sourceOf(grid: Pick<Grid, 'rows' | 'merges' | 'formulas'>, width = 0): Types.RawCellInput[][] {
    const merges = grid.merges ?? []
    const height = Math.max(grid.rows.length, ...merges.map(([row, , rowspan]) => row + rowspan))
    const columns = Math.max(width, ...grid.rows.map((row) => row.length), ...merges.map(([, column, , colspan]) => column + colspan))
    const source: Types.RawCellInput[][] = Array.from({ length: height }, (_, row) =>
        Array.from({ length: columns }, (_, column) => ({ value: grid.rows[row]?.[column] ?? null })))
    for (const [row, column, rowspan, colspan] of merges) {
        for (let r = row; r < row + rowspan; r++) {
            for (let c = column; c < column + colspan; c++) {
                source[r][c] = { covered: true }
            }
        }
        source[row][column] = {
            value: grid.rows[row]?.[column] ?? null,
            ...(rowspan > 1 ? { rowspan } : {}),
            ...(colspan > 1 ? { colspan } : {}),
        }
    }
    for (const [row, column, formula] of grid.formulas ?? []) {
        if (row >= height || column >= columns) {
            throw new ProtocolError(ProtocolErrorCode.InvalidParams, `The formula at [${row}, ${column}] lies outside the table ` +
                `of ${height} rows and ${columns} columns: place it at a cell of rows or of a merge.`)
        }
        const { value: _, ...cell } = source[row][column]
        source[row][column] = { ...cell, formula }
    }
    return source
}

/** The number of columns of a table at an A1 position such as `B2:E920`, or 0 when it cannot be read. */
export function widthOf(pos: string | undefined): number {
    const range = pos === undefined ? undefined : rangeOf(pos)
    return range ? range.lastColumn - range.firstColumn + 1 : 0
}

/**
 * The row and the column of the cell at an A1 `address` in the table at `pos`, counted from 0 in the table, such as
 * row 826 and column 2 of D828 in B2:E920.
 */
export function placeIn(address: string, pos: string): { row: number, column: number } | undefined {
    const cell = firstCellOf(address)
    const origin = firstCellOf(pos)
    return cell && origin && { row: cell.row - origin.row, column: cell.column - origin.column }
}

/** The column and the row of the first cell of an A1 position, such as `B2` of `B2:E920`, from 1. */
export function firstCellOf(pos: string): { column: number, row: number } | undefined {
    const match = /^([A-Z]+)(\d+)/.exec(pos)
    return match ? { column: columnIndex(match[1]), row: Number(match[2]) } : undefined
}

/** A merged area in A1 notation, such as `B4:B299`, as a merge at its position in the table that starts at `origin`. */
function areaIn(area: string, origin: { column: number, row: number }): GridMerge | undefined {
    const range = rangeOf(area)
    return range && [
        range.firstRow - origin.row,
        range.firstColumn - origin.column,
        range.lastRow - range.firstRow + 1,
        range.lastColumn - range.firstColumn + 1,
    ]
}

/** The first and the last row and column of an A1 range such as `B4:B299`, or of one cell such as `B4`, from 1. */
function rangeOf(range: string): { firstColumn: number, firstRow: number, lastColumn: number, lastRow: number } | undefined {
    const match = /^([A-Z]+)(\d+)(?::([A-Z]+)(\d+))?$/.exec(range)
    return match
        ? {
            firstColumn: columnIndex(match[1]),
            firstRow: Number(match[2]),
            lastColumn: columnIndex(match[3] ?? match[1]),
            lastRow: Number(match[4] ?? match[2]),
        }
        : undefined
}

/** The index of an Excel column from its letters, from 1: A is 1, Z 26, AA 27. */
function columnIndex(letters: string): number {
    return [...letters].reduce((index, letter) => index * 26 + (letter.codePointAt(0) ?? 64) - 64, 0)
}
