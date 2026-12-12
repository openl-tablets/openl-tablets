type DiffKind = 'context' | 'add' | 'remove'

export interface DiffLine {
    kind: DiffKind
    /** Line number in the old text (null for added lines). */
    oldNumber: number | null
    /** Line number in the new text (null for removed lines). */
    newNumber: number | null
    text: string
}

export const MAX_DIFF_LINES = 4_000
export const MAX_DIFF_MATRIX_CELLS = 2_000_000

export class DiffInputTooLargeError extends Error {
    constructor() {
        super('Line diff input is too large')
        this.name = 'DiffInputTooLargeError'
    }
}

/** The lengths of the longest common subsequences: `lcs[i][j]` is the one of `a[i:]` and `b[j:]`. */
const lcsTable = (a: string[], b: string[]): number[][] => {
    const lcs: number[][] = Array.from({ length: a.length + 1 }, () => new Array<number>(b.length + 1).fill(0))
    for (let i = a.length - 1; i >= 0; i--) {
        for (let j = b.length - 1; j >= 0; j--) {
            lcs[i]![j] = a[i] === b[j] ? lcs[i + 1]![j + 1]! + 1 : Math.max(lcs[i + 1]![j]!, lcs[i]![j + 1]!)
        }
    }
    return lcs
}

/** The number of lines both texts start with, and of the lines after them both texts end with. */
function commonEnds(a: string[], b: string[]): { start: number; end: number } {
    const n = a.length
    const m = b.length
    let start = 0
    while (start < n && start < m && a[start] === b[start]) {
        start++
    }
    let end = 0
    while (end < n - start && end < m - start && a[n - 1 - end] === b[m - 1 - end]) {
        end++
    }
    return { start, end }
}

/**
 * Compute a line-level diff between two texts using a longest-common-subsequence backtrace.
 *
 * Unchanged lines are emitted as `context`, lines only in the old text as `remove`, and lines only in
 * the new text as `add`. The result preserves reading order.
 *
 * The lines both texts start and end with are unchanged, so only the lines between them are compared with each
 * other: two long versions of a file that differ in a few lines are compared at once. Too many lines to show, or
 * too many lines between the unchanged ones to compare, are refused with {@link DiffInputTooLargeError}.
 */
export function diffLines(oldText: string, newText: string): DiffLine[] {
    const a = oldText.length === 0 ? [] : oldText.split('\n')
    const b = newText.length === 0 ? [] : newText.split('\n')
    const n = a.length
    const m = b.length
    if (n + m > MAX_DIFF_LINES) {
        throw new DiffInputTooLargeError()
    }
    const { start, end } = commonEnds(a, b)
    if ((n - start - end) * (m - start - end) > MAX_DIFF_MATRIX_CELLS) {
        throw new DiffInputTooLargeError()
    }

    const context = (i: number, j: number): DiffLine =>
        ({ kind: 'context', oldNumber: i + 1, newNumber: j + 1, text: a[i]! })
    const remove = (i: number): DiffLine => ({ kind: 'remove', oldNumber: i + 1, newNumber: null, text: a[i]! })
    const add = (j: number): DiffLine => ({ kind: 'add', oldNumber: null, newNumber: j + 1, text: b[j]! })
    const result: DiffLine[] = []
    for (let line = 0; line < start; line++) {
        result.push(context(line, line))
    }
    const lcs = lcsTable(a.slice(start, n - end), b.slice(start, m - end))
    let i = start
    let j = start
    while (i < n - end && j < m - end) {
        if (a[i] === b[j]) {
            result.push(context(i++, j++))
        } else if (lcs[i - start + 1]![j - start]! >= lcs[i - start]![j - start + 1]!) {
            result.push(remove(i++))
        } else {
            result.push(add(j++))
        }
    }
    while (i < n - end) {
        result.push(remove(i++))
    }
    while (j < m - end) {
        result.push(add(j++))
    }
    while (i < n) {
        result.push(context(i++, j++))
    }
    return result
}
