import type { DatatypeField, ProjectType, RawTableCellInput, SummaryTable } from 'types/tables'
import {
    type BodyProblem,
    ENVIRONMENT_KEYS,
    isLookup,
    isTargeted,
    SIGNATURE_PRESETS,
    SIMPLE_TYPES,
    type TableArgument,
    type TableCellValue,
    type TablePreset,
} from './tableSkeletons'
import { type FieldsOfType, type TargetStructure } from './testSkeleton'
import { asOptions, IDENTIFIER, isValidSheetName, withTrailingBlank } from '../tableModals/shared'

export const COMPACT_DATATYPE_COLUMNS = new Set(['default', 'mandatory', 'example'])
export const DEFAULT_VOCABULARY_TYPE = 'String'
/** The type a Spreadsheet returns. Offered in a signature only, never as a cell type. */
export const SPREADSHEET_RESULT = 'SpreadsheetResult'
export const EMPTY_ARGUMENT: TableArgument = { type: '', name: '' }

/** An argument of the signature being written, with the id that tells its row apart while it is edited. */
export interface ArgumentRow extends TableArgument {
    id: number
}

/** The next argument row's id: a row keyed by its place in the list would carry its neighbour's state when one goes. */
let nextArgumentId = 0

export const blankArgument = (): ArgumentRow => ({ ...EMPTY_ARGUMENT, id: nextArgumentId++ })

/**
 * The rows of the grid, with a key for each that stays with the row while rows are put in or taken out before it,
 * and the key the next new row takes, so that no two rows ever share one.
 */
export interface Grid {
    rows: TableCellValue[][]
    keys: number[]
    nextKey: number
}

/** The grid of the given rows: each keeps the key at its place among the given keys, a row past them gets a new one. */
export const regrid = (rows: TableCellValue[][], keys: number[], nextKey: number): Grid => {
    const added = Math.max(0, rows.length - keys.length)
    return {
        rows,
        keys: [...keys.slice(0, rows.length), ...Array.from({ length: added }, (_, index) => nextKey + index)],
        nextKey: nextKey + added,
    }
}

// Built from frozen module constants, so the arrays are created once instead of on every render.
export const SIMPLE_TYPE_OPTIONS = asOptions(SIMPLE_TYPES)
export const ENVIRONMENT_KEY_OPTIONS = asOptions(ENVIRONMENT_KEYS)

export interface CreateTableModalDetail {
    projectId: string
    /** The branch the project stands on: the modules the editor read on it answer the dialog's list. */
    branch?: string | null | undefined
    currentModuleName?: string
    sourceTableId?: string
    onSuccess?: (table: SummaryTable, moduleName: string) => void
}

/** Both are written with the `Datatype` keyword; what they declare is what tells a vocabulary from a datatype. */
export const namesOf = (types: ProjectType[], kind: ProjectType['kind']): string[] =>
    types.filter(type => type.kind === kind).map(type => type.name)

/** What a table is built from: the fields of each datatype, and every value each vocabulary offers. */
interface TypeIndex {
    fieldsOf: FieldsOfType
    vocabularyValues: Record<string, string[]>
}

/**
 * Indexes the types by the name the rules write them with.
 *
 * <p>The server answers each name once, for the type the rules mean by it, its dependencies' types included. A name
 * it does not know — a simple type, an array, a half-typed one — has no fields, and a value of it stays one cell. The
 * first value of a vocabulary seeds an example cell, and the whole set restricts its editor.
 */
export const indexTypes = (types: ProjectType[]): TypeIndex => {
    const byName = new Map(types.map(type => [type.name, type]))
    return {
        fieldsOf: typeName => byName.get(typeName.trim())?.fields ?? null,
        vocabularyValues: Object.fromEntries(types
            .filter(type => type.kind === 'vocabulary')
            .map(type => [type.name, type.values])),
    }
}

const rawCellValue = (value: TableCellValue | undefined): TableCellValue | null =>
    value === undefined || value === '' ? null : value

/**
 * The corner a lookup merges its argument titles into: `rows` tall and `columns` wide, starting right below the
 * table header. Its height is what tells OpenL how many arguments run across the top.
 */
interface MergedCorner {
    rows: number
    columns: number
}

export const toRawSource = (
    grid: TableCellValue[][],
    options: { header: boolean, corner?: MergedCorner }
): RawTableCellInput[][] => {
    const width = Math.max(1, ...grid.map(row => row.length))
    const headerRows = options.header ? 1 : 0
    const cornerRows = options.corner?.rows ?? 0
    const cornerColumns = options.corner?.columns ?? 0
    return grid.map((row, rowIndex) => Array.from({ length: width }, (_, columnIndex) => {
        const value = rawCellValue(row[columnIndex])
        // The header is one cell merged across the table, the way OpenL writes it.
        if (options.header && rowIndex === 0 && width > 1) {
            return columnIndex === 0 ? { value, colspan: width } : { value: null, covered: true }
        }
        // The band opens on the row after the header, and every title in it is merged down to the band's last row.
        if (rowIndex >= headerRows && rowIndex < headerRows + cornerRows && columnIndex < cornerColumns) {
            return rowIndex === headerRows ? { value, rowspan: cornerRows } : { value: null, covered: true }
        }
        return { value }
    }))
}

export const isEmptyArgument = (argument: TableArgument): boolean => !argument.type.trim() && !argument.name.trim()
export const isCompleteArgument = (argument: TableArgument): boolean => Boolean(argument.type.trim() && argument.name.trim())

export const normalizeArguments = (argumentsValue: ArgumentRow[]): ArgumentRow[] =>
    withTrailingBlank(argumentsValue, isCompleteArgument, blankArgument)

/** Whether every argument is named as an identifier, and no two of them share a name. */
export const argumentNamesAreValid = (declaredArguments: TableArgument[]): boolean =>
    declaredArguments.every(argument => IDENTIFIER.test(argument.name.trim()))
        && new Set(declaredArguments.map(argument => argument.name.trim())).size === declaredArguments.length

/** The table as the author has written it so far, as far as what may keep it from being written. */
interface TableDraft {
    preset: TablePreset
    moduleName: string
    tableNameValid: boolean
    sheetName: string
    resultType: string
    partialArgument: boolean
    argumentNamesValid: boolean
    declaredArguments: TableArgument[]
    vocabularyType: string
    datatypeName: string
    dataFields: DatatypeField[]
    target: TargetStructure | null
    bodyProblem: BodyProblem | undefined
    submittedName: string
    typedValuesValid: boolean
    propertyValuesValid: boolean
}

/**
 * Why the table cannot be written yet, or `undefined` when it can.
 *
 * <p>The one list the dialog gates on: `valid` is read off it, so a rule can never disable Create without
 * naming itself, or name itself while Create stays enabled. Ordered the way the fields are laid out, so the
 * first thing the author reads is the first thing to fix.
 */
export const blockingOf = (draft: TableDraft) => ([
    [!draft.moduleName, 'module'],
    [!draft.tableNameValid, 'table_name'],
    [!isValidSheetName(draft.sheetName), 'sheet'],
    [SIGNATURE_PRESETS.has(draft.preset) && !draft.resultType.trim(), 'result_type'],
    [draft.partialArgument, 'partial_argument'],
    [!draft.argumentNamesValid, 'argument_names'],
    // A lookup looks a value up by its arguments, so it takes at least one. One is enough: OpenL then reads
    // the table as rules, which is what the geometry above builds — see EPBDS-16417.
    [isLookup(draft.preset) && !draft.declaredArguments.length, 'lookup_arguments'],
    [draft.preset === 'vocabulary' && !draft.vocabularyType, 'vocabulary_type'],
    [draft.preset === 'data' && !(draft.datatypeName && draft.dataFields.length), 'datatype'],
    [isTargeted(draft.preset) && !draft.target?.columns.length, 'target'],
    [!!draft.bodyProblem, draft.bodyProblem],
    // A Free Form table is named after its first cell, so an empty grid leaves it nameless.
    [!draft.submittedName, 'body'],
    [!draft.typedValuesValid, 'values'],
    [!draft.propertyValuesValid, 'property_values'],
] as const).find(([blocked]) => blocked)?.[1]
