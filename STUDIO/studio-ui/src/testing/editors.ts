import type { TableEditors } from '../services/modules'

/** The answer of a table nothing is known about: every cell of it is written as plain text. */
export const NO_EDITORS: TableEditors = { cells: [], editors: [], kind: 'raw' }
