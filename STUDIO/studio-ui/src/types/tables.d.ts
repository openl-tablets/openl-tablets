import type { ProjectStatusDetailedMessage } from '../services/projectStatus'

import type { TraceParameterValue } from './trace'

/** What a cell of a table means, which the cell takes its look from in the Studio look. */
export type RawTableRole =
    | 'signature'
    | 'properties'
    | 'code'
    | 'fieldType'
    | 'inputTitle'
    | 'outputTitle'
    | 'key'
    | 'value'
    | 'output'
    | 'section'
    | 'result'

/** The type of a value of the body of a table, as the compiler reads it. */
export type RawTableValueType = 'code' | 'number' | 'date' | 'boolean' | 'string'

/**
 * A rectangle of the cells of a table that take one role, in table coordinates: the header row is row 0 and the first
 * column of the table is column 0. The regions of a table do not overlap and cover it.
 */
export interface RawTableRegion {
    role: RawTableRole
    /** The type of the values of the cells, when they all have one; a cell of another type names its own. */
    type?: RawTableValueType
    top: number
    left: number
    bottom: number
    right: number
    /** Whether the table returns the cells among others, such as the cells a SpreadsheetResult marks: they are bold. */
    returned?: boolean
    /**
     * Whether the cells hold a local value, such as the cells of a step or a column a Spreadsheet marks `~`: they are
     * italic in the secondary colour. Never set together with `returned`.
     */
    local?: boolean
}

/** The lines of the body of a table that start a group, in table coordinates. */
export interface RawTableGroups {
    /** The rows that start a group: a line is drawn above each. */
    rows?: number[]
    /** The columns that start a group: a line is drawn on the left of each, from the titles down. */
    columns?: number[]
}

/** A part of the header text of a table. */
export type RawTableSignaturePart = 'keyword' | 'type' | 'name' | 'punctuation' | 'parameterType' | 'parameterName'

/** A piece of the header text: it ends at `to`, starts where the piece before it ends, and takes the spaces before it. */
export interface RawTableSignaturePiece {
    part: RawTableSignaturePart
    to: number
}

/** Excel cell style read from the workbook; every field is optional and absent when it is the default. */
export interface RawTableCellStyle {
    /** Background colour as #rrggbb (absent when white) */
    background?: string
    /** Font colour as #rrggbb (absent when black) */
    color?: string
    /** Horizontal alignment */
    align?: string
    /** Vertical alignment */
    valign?: string
    bold?: boolean
    italic?: boolean
    underline?: boolean
    strikeout?: boolean
    indent?: number
    /** The cell borders per side; a side is absent where the cell has no border */
    border?: RawTableCellBorder
}

/** One side of a cell border. */
export interface RawTableCellBorderSide {
    style?: 'solid' | 'dashed' | 'dotted' | 'double'
    /** Line width in pixels */
    width?: number
    /** Line colour as #rrggbb (absent when black) */
    color?: string
}

/** The cell borders, one entry per side. */
export interface RawTableCellBorder {
    top?: RawTableCellBorderSide
    right?: RawTableCellBorderSide
    bottom?: RawTableCellBorderSide
    left?: RawTableCellBorderSide
}

/**
 * A piece of a cell text formatted with a font of its own.
 *
 * A run with a style draws its text with that style alone: an attribute absent from it is at its default. A run
 * without a style takes the font of the cell.
 */
export interface RawTableTextRun {
    text: string
    style?: RawTableCellStyle
    /** The mark the piece is drawn in, which a link keeps the colour of; set on the screen, never read */
    mark?: RawTextMarkColor
}

/** One cell of a raw table grid (Tables API `?raw=true`). */
export interface RawTableCell {
    /** Cell address in A1 notation; absent on covered cells */
    cell?: string
    /** Typed cell value (number, string, boolean), or absent when empty */
    value?: string | number | boolean | null
    /** The Excel formula the cell was written with (`=B2*C2`); absent for a plain value */
    formula?: string
    /** The note a reader left on the cell in Excel; absent when the cell carries none */
    comment?: string
    /** Number of columns this cell spans (>= 2), when merged */
    colspan?: number
    /** Number of rows this cell spans (>= 2), when merged */
    rowspan?: number
    /** True for a cell masked by another cell's span */
    covered?: boolean
    /** Excel cell style, present only when the raw table was requested with `styles=true` */
    style?: RawTableCellStyle
    /** What the compiler knows about the cell, present only when the read asked with `metaInfo=true` */
    metaInfo?: RawTableCellMetaInfo
    /** Pieces of the text formatted with fonts of their own; read with the styles, absent for the cell font */
    runs?: RawTableTextRun[]
    /** The type of the value, when it differs from the type of the region of the cell; read with the styles */
    type?: RawTableValueType
}

/**
 * A piece of a cell text as the Tables API sends it: where it ends in the text of the cell, the run before it ending
 * where it starts, and its font as an index into the styles of the read. The text itself is not repeated.
 */
export interface RawTableTextRunData {
    to: number
    style?: number
}

/**
 * One cell of a raw table as the Tables API sends it: its style and the fonts of the pieces of its text are indexes
 * into the styles of the read, each style sent once ({@link RawTableViewData}).
 */
export interface RawTableCellData extends Omit<RawTableCell, 'style' | 'runs'> {
    style?: number
    runs?: RawTableTextRunData[]
}

/** What a piece of a cell's text refers to, as the compiler read it. */
type RawTableUsageKind = 'rule' | 'datatype' | 'data' | 'field' | 'underlined' | 'message' | 'other'

/** One piece of a cell's text the compiler resolved to something. */
export interface RawTableCellUsage {
    /** Index of the first character of the cell's text the usage covers */
    start: number
    /** Index after the last character it covers */
    end: number
    /** What the compiler says about it, shown as a tooltip */
    description: string
    /** The table it refers to, as the Tables API addresses it; absent when it refers to no table */
    tableId?: string
    /** The cell of that table it leads to, as the workbook names it — 'B7'; absent when it leads to the table */
    cell?: string
    /** The module that table is read through; absent when no module of the workspace holds it */
    module?: string
    /**
     * The project that module belongs to, which for a table of a dependency is not the one being read. For the key of
     * a message, the project it depends on that gives the key while the project read writes it in no language.
     */
    projectId?: string
    /** The key of the localized message it names; absent for a usage of another kind */
    messageKey?: string
    kind: RawTableUsageKind
    /** True when the text only may stand for what the kind says, as a text that equals the key of a message */
    soft?: boolean
}

/** What the compiler knows about one cell, beside what the cell says. */
interface RawTableCellMetaInfo {
    /** The pieces of the cell's text that refer to something, in the order they appear */
    usages?: RawTableCellUsage[]
    /** The type the cell holds, as the compiler names it */
    type?: string
    /** True when this is the cell a decision table returns */
    returnCell?: boolean
    /** The editor the cell asks for */
    editor?: string
}

/** The styling to set on cells; an attribute left out is not touched. */
/** One of the ten theme colours of Excel: the first and the second background and text, and the six accents. */
export type ExcelThemeColorName = 'lt1' | 'dk1' | 'lt2' | 'dk2'
    | 'accent1' | 'accent2' | 'accent3' | 'accent4' | 'accent5' | 'accent6'

/**
 * A colour of the palette of Excel: a theme colour of the workbook, made lighter (tint above 0) or darker (below 0),
 * or one of the ten standard colours as #rrggbb.
 */
export type RawCellColor = { theme: ExcelThemeColorName, tint?: number } | { rgb: string }

export interface RawCellStyleInput {
    /** Background colour */
    background?: RawCellColor
    /** Font colour */
    color?: RawCellColor
    /** Horizontal alignment; `left` puts the cells back to the default */
    align?: 'left' | 'center' | 'right' | 'justify'
    bold?: boolean
    italic?: boolean
    underline?: boolean
    /** Left indent in Excel indent units; 0 takes the indent away */
    indent?: number
}

/** The colour of a mark on a piece of a cell text: a functional colour of the Studio theme. */
export type RawTextMarkColor = 'error' | 'warning' | 'success' | 'info'

/** A mark on a piece of a cell text, from the index of its first character to the index after its last one. */
export interface RawTextMark {
    from: number
    to: number
    color: RawTextMarkColor
}

/**
 * One edit of a table's raw source, as the Tables API takes it.
 *
 * <p>`operation` selects the edit and the target's `type` the resource it acts on. A sequence of these is sent
 * together, each addressing the table as the previous one left it, and the table is written once.
 */
export type TableEdit =
    | {
        operation: 'update'
        target: {
            type: 'cell'
            row: number
            column: number
            /** The value the cell is written with; absent when the cell is written with an Excel formula. */
            value?: string | number | boolean | null
            marks?: RawTextMark[]
            /** The Excel formula the cell is written with (`=B2*C2`), sent without a value. */
            formula?: string
        }
    }
    | { operation: 'insert', target: { type: 'rows', position: number, cells: RawTableCellInput[][] } }
    | { operation: 'insert', target: { type: 'columns', position: number, cells: RawTableCellInput[][] } }
    | { operation: 'delete', target: { type: 'rows', position: number, count: number } }
    | { operation: 'delete', target: { type: 'columns', position: number, count: number } }
    | { operation: 'merge', target: { type: 'cells', row: number, column: number, rowspan: number, colspan: number } }
    | { operation: 'unmerge', target: { type: 'cells', row: number, column: number } }
    | {
        operation: 'style'
        target: {
            type: 'cells'
            row: number
            column: number
            rowspan: number
            colspan: number
            style: RawCellStyleInput
        }
    }

/** A cell to write into a table: its value or its Excel formula, and how far it reaches. */
export interface RawTableCellInput {
    /** The value of the cell; absent when the cell is written with an Excel formula. */
    value?: string | number | boolean | null
    colspan?: number
    rowspan?: number
    covered?: boolean
    /** The Excel formula the cell is written with (`=B2*C2`), sent without a value. */
    formula?: string
}

interface RawTable {
    tableType: 'RawSource'
    kind: string
    name: string
    source: RawTableCellInput[][]
}

export interface CreateTableRequest {
    moduleName: string
    sheetName?: string
    modulePath?: string
    table: RawTable
    /** The roles of the cells of the table as the builder wrote it, which OpenL Studio formats it in. */
    regions?: RawTableRegion[]
}

/** A table property in display string form; a blank value removes the property from a copy. */
export interface TableProperty {
    name: string
    value: string | null
}

/** The versions of one table: the one it stands for, the one offered next, and the ones already taken. */
export interface TableVersions {
    /** Version the table stands for; `0.0.1` while it declares none. */
    current: string
    /** First free version after the current one. */
    next: string
    /** Versions already carried by the table's versions, the current one included. */
    taken: string[]
}

/** A table's name, kind and its own properties — read cheaply for the copy dialog, without the body. */
export interface TableCopyInfo {
    /**
     * Absent when the header leaves the name out, such as a Conditions table headed by its keyword alone or a Test
     * table naming only the table it calls (the backend omits an empty name).
     */
    name?: string
    kind: string
    /** Absent when the table declares no properties (the backend omits an empty list). */
    properties?: TableProperty[]
    /** Absent for a kind of table that carries no versions, such as a Datatype or a Data table. */
    versions?: TableVersions
}

/** Copy an existing table (named by its id in the path) into a module of the same project. */
export interface CopyTableRequest {
    moduleName: string
    sheetName?: string
    modulePath?: string
    /** Left out to copy a Test, a Run, a Properties or an Environment table without a name. */
    name?: string
    /** Left out to keep the source's; a Properties or an Environment table takes none. */
    properties?: TableProperty[]
}

export interface SummaryTable {
    id: string
    tableType: string
    kind: string
    name: string
}

/** A table of the project, as its list reports it. */
export interface ProjectTable {
    id: string
    /** The keyword the table is written with: `Datatype`, `Vocabulary`, `SimpleRules`, ... */
    tableType: string
    name: string
    /** What the table returns, absent unless its header declares a method. `void` for a table returning nothing. */
    returnType?: string
    /** The header text after the return type, as the compiler reads it: `Premium(Policy policy, Integer age)`. */
    signature?: string
}

/**
 * A table of one module, as the editor's tree reads it.
 *
 * The tree is grouped in the browser, so the list carries everything a grouping can be built from rather than a
 * shape the server chose.
 */
export interface ModuleTable extends ProjectTable {
    /** The family the table belongs to: `Rules`, `Spreadsheet`, `Datatype`, `Test`, ... */
    kind: string
    /** Workbook the table is written in, relative to the workspace. */
    file?: string
    /** Excel sheet the table is written on — what the tree groups by when it opens. */
    sheet?: string
    /** Where the table sits in the workbook, in A1 notation: `B3:D8`. */
    pos?: string
    /** The properties the table declares, `category` among them. */
    properties?: Record<string, unknown>
    /**
     * The values of the dimension properties that tell this version of the table from the others, inherited ones
     * included, by the technical name of the property: `{ effectiveDate: '2020-01-01T00:00:00.000', state: ['AR'] }`.
     * A date is written with no time zone. Absent unless the table is written in more than one version.
     */
    dimensions?: Record<string, unknown>
    /** What the versions of one table share, and no other table carries. Absent unless there is more than one. */
    overloadGroup?: string
    /** `false` on a table switched off by the `active` property, which takes no part in the rules. */
    active?: boolean
    /** The category the table is filed under: its own, or the one it inherits, such as from the file name of its module. */
    category?: string
    /** How many errors the compilation raised about this table; absent when it raised none. */
    errors?: number
    /** `true` when a test table exercises this one; absent when nothing tests it. */
    hasTests?: boolean
    /** Module the table is written in; answered by a search that spans more than the module it was asked through. */
    module?: string
    /**
     * Name of the project that module belongs to, answered only for a table of a project the searched one depends on.
     */
    project?: string
    /** Identifier of that project, as the Projects API addresses it. */
    projectId?: string
}

/**
 * Whether the table can be run as it stands, and how far a run of it may reach.
 *
 * A table the compiler could not build runs nothing, and neither does a test whose rules failed; where only
 * the open module is built, or what is built beyond it has errors, a run stays inside that module.
 */
export type TableRunState = 'can-run' | 'can-run-module' | 'cannot-run'

/** A table in raw tabular form: a 2D matrix of cells with merge geometry. */
export interface RawTableView {
    id: string
    name: string
    /** The kind of the table: `Rules`, `Spreadsheet`, `TBasic`, `Other`, ... */
    kind?: string
    /** Where the table sits on its sheet, in A1 notation: `B3:D8`. The roles of its cells are found by it. */
    pos?: string
    /** The table body as a 2D matrix indexed source[row][col] */
    source: RawTableCell[][]
    /** Full row count when the response was truncated by maxRows; absent when the whole table is returned */
    totalRows?: number
    /** How many rows at the top of the table its header takes, which a screen hiding the header leaves out */
    headerHeight?: number
    /** What the compiler said about this table — the errors and warnings it raised, if any */
    messages?: ProjectStatusDetailedMessage[]
    /**
     * The version of the table read, as the `ETag` header of the read named it. A write of the table names it, so a
     * write over a table changed since the read — on disk or through another client — is refused rather than
     * overwriting that change.
     */
    version?: string
    /** Whether the table can be run, and how far; absent while the read that carries it is on its way. */
    runState?: TableRunState
    /**
     * `true` when the table is written as several partial tables gathered from more than one place in the
     * workbook. Such a table is read here but not written — only Excel can edit the cells it is drawn from.
     */
    partial?: boolean
    /** How the table is laid out on its sheet; absent on a table nothing asks this about. */
    layout?: TableLayout
    /** The roles of the cells of the whole table; read with the styles, for a table of any kind but Other. */
    regions?: RawTableRegion[]
    /** The lines of the body that start a group; absent when the table has none. */
    groups?: RawTableGroups
    /** The pieces of the header text; absent when the header has no keyword. */
    signature?: RawTableSignaturePiece[]
}

/**
 * A raw table as the Tables API sends it: the cells name their styles by index into `styles`, which holds each style
 * the cells of the read use once. A screen reads it expanded ({@link RawTableView}).
 */
export interface RawTableViewData extends Omit<RawTableView, 'source'> {
    source: RawTableCellData[][]
    /** The styles the cells of the read use, each once; absent for a read of the values alone. */
    styles?: RawTableCellStyle[]
}

/** Which way round a table is written, and where its data begins. */
export interface TableLayout {
    /** `true` when a line of the table's data is a column rather than a row. */
    transposed?: boolean
    /**
     * The line the data begins on, counted from the table's own first row — or first column, where the table
     * is transposed. Everything before it is the table's headings.
     */
    firstDataLine: number
    /**
     * The number of lines each case takes, in the order of the cases; absent when every case takes one line. A case
     * takes several lines where it defines the elements of a collection one per line.
     */
    caseLines?: number[]
}

/** One field a Datatype table declares. */
export interface DatatypeField {
    name: string
    type: string
}

/** A field of a type, as the compiler resolved it. */
export interface ProjectTypeField extends DatatypeField {
    /** Whether the field is an array. */
    collection: boolean
}

/**
 * A type the rules of a project may name, as the compiler resolved it — a type of a project it depends on included.
 */
export interface ProjectType {
    name: string
    /** A datatype declares fields; a vocabulary, written with the same keyword, declares the values it accepts. */
    kind: 'datatype' | 'vocabulary'
    /** The project declaring the type: this one or one it depends on. */
    project?: string
    projectId?: string
    module?: string
    /** Every field of a datatype, the inherited ones first. Empty for a vocabulary. */
    fields: ProjectTypeField[]
    /** The values a vocabulary accepts, written as text. Empty for a datatype. */
    values: string[]
}

/** A property a table may declare, and what a value for it looks like. */
interface ProjectPropertyValue {
    /** Value written to the table. */
    code: string
    /** Value shown to the author. */
    value: string
}

export interface ProjectProperty {
    name: string
    /** Name a business user reads the property by, the way Table Properties names it. */
    displayName: string
    /** Group the property is listed under: Info, Business Dimension, Version or Dev. */
    group: string
    type: 'text' | 'date' | 'boolean' | 'enum'
    /** Several values, written separated by commas. */
    multiple: boolean
    /** Whether the engine dispatches on the property. */
    dimensional: boolean
    /** Value the property stands for while a table declares none. */
    defaultValue: string | null
    /** Regular expression a value must match, when the property states one. */
    pattern: string | null
    /** Values the property accepts, empty unless the type is an enum. */
    values: ProjectPropertyValue[]
}

/** One case of a test table. Its id, its description and the values of its columns. */
export interface TableInputTestCase {
    id: string
    description?: string | null
    /**
     * The context columns first, then the input columns of the tested rule. Each is named by its column.
     *
     * In a page of cases a value with inner structure is lazy and left out. A case read on its own carries every
     * value. Absent when the case has none, as every empty list of the API is.
     */
    parameters?: TraceParameterValue[]
}

/**
 * The input a table takes to be executed.
 *
 * A rule table declares parameters, each with the JSON schema of the values it accepts. A test table carries
 * cases instead, which are read a page at a time.
 */
export interface TableInput {
    tableId: string
    name: string
    /** Declared parameters of a rule table. Absent when there are none, as every empty list of the API is. */
    parameters?: TraceParameterValue[]
    /** Schema of the runtime context, present when the project provides one to its rules. */
    runtimeContext?: TraceParameterValue | null
}

/** One page of the cases of a test table, with the number of cases the table holds. */
export interface TableInputCasesPage {
    content: TableInputTestCase[]
    pageNumber?: number
    pageSize?: number
    numberOfElements?: number
    total: number
}
