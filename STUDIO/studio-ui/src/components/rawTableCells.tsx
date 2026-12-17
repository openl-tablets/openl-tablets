import React from 'react'
import type {
    RawTableCell,
    RawTableCellBorder,
    RawTableCellStyle,
    RawTableSignaturePart,
    RawTableSignaturePiece,
    RawTableTextRun,
} from 'types/tables'
import { RawTableCellText, type OpenUsage } from './RawTableCellText'
import { withPathBreaks } from './pathBreaks'
import { type MarkInks, markedRuns, marksOf } from './textMarks'
import { type RawTableGridStyles } from './RawTableGrid.styles'
import { borders, indentOf, textDecoration } from './rawTableStyle'
import { type CodeHighlighter } from '../hooks/useCodeHighlighter'
import type { CodePiece } from '../utils/codeHighlight'
import { formatLocalDateTime } from '../utils/dateFormat'
import { type CellRole, holdsCode, type TableRoles } from './tableRoles'

const EXCEL_SIGNIFICANT_DIGITS = 15

const formatNumber = (value: number): string =>
    Number.isInteger(value) ? String(value) : String(Number(value.toPrecision(EXCEL_SIGNIFICANT_DIGITS)))

/**
 * The text of a value. A value the compiler types as a date, which the read sends with no time zone, is written in the
 * formats of the reader; a text that only looks like a date is written as it is.
 *
 * An array, which the read sends for a cell of an array type, is written as its elements, each as a value of its own,
 * separated by commas as a cell writes them.
 */
const formatValue = (value: RawTableCell['value'] | RawTableCell['value'][], date = false): string => {
    if (value == null) {
        return ''
    }
    if (Array.isArray(value)) {
        return value.map(element => formatValue(element, date)).join(',')
    }
    if (typeof value === 'number') {
        return formatNumber(value)
    }
    return date && typeof value === 'string' ? formatLocalDateTime(value) : String(value)
}

/** Given to every cell the workbook styled in no way at all, rather than a fresh object each. */
const PLAIN: React.CSSProperties = {}

/**
 * How CSS lines a cell up from top to bottom, for the alignment the workbook gives it. CSS calls the middle of a
 * cell `middle`, where the workbook says `center`. A cell aligned to the bottom, Excel's default, has no alignment
 * of its own and keeps the top of the grid.
 */
const verticalAlignOf = (valign: string | undefined): React.CSSProperties['verticalAlign'] =>
    valign === 'center' ? 'middle' : valign

/**
 * The cell's Excel styling. A cell the screen paints keeps its font and alignment but not its own
 * background, which would otherwise sit over the paint.
 *
 * A side of the cell a border is drawn on, as the table collapses the lines its cells name
 * ({@link collapsedBorders}), is drawn with that border; any other side keeps the line of the grid, which the cell
 * above or on the left draws where there is one. The text is written in the font of the application, whatever font
 * the workbook names. An indented cell leaves the room of its indent beside its text.
 */
export const cellStyle = (style: RawTableCell['style'], border: RawTableCellBorder | undefined, painted: boolean,
    ink: string): React.CSSProperties => {
    // Most cells of a workbook are written in no style at all, and a table holds thousands of them.
    if (style === undefined && border === undefined && !painted) {
        return PLAIN
    }
    return {
        background: painted ? undefined : style?.background,
        color: style?.color,
        textAlign: style?.align as React.CSSProperties['textAlign'],
        verticalAlign: verticalAlignOf(style?.valign),
        fontWeight: style?.bold ? 'bold' : undefined,
        fontStyle: style?.italic ? 'italic' : undefined,
        textDecoration: textDecoration(style),
        ...indentOf(style),
        ...borders(border, ink),
    }
}

/**
 * How a cell of the Studio look lines up across its width: a title and a heading in the middle, a number or a date on
 * the right as Excel lines up a value by its type, and everything else on the left. An indented cell stays on the
 * side of its indent whatever its role: its indent carries the structure of the table.
 *
 * A cell the workbook aligns right is indented from the right, so it stays on the right. Any other indented cell
 * stays on the left.
 */
const roleAlignOf = (role: CellRole | undefined, style: RawTableCell['style']): React.CSSProperties['textAlign'] => {
    if (style?.indent) {
        return style.align === 'right' ? 'right' : undefined
    }
    const name = role?.region.role
    if (name === 'inputTitle' || name === 'outputTitle' || name === 'section') {
        return 'center'
    }
    const valued = name === 'value' || name === 'output' || name === 'result'
    return valued && (role?.type === 'number' || role?.type === 'date') ? 'right' : undefined
}

/**
 * A cell drawn in the Studio look: lined up by its role, keeping the indent of the workbook, which carries the
 * structure of a TBasic and a ColumnMatch table, with the lines the look draws around it. Nothing else of the
 * formatting of the workbook is drawn.
 */
export const studioCellStyle = (role: CellRole | undefined, style: RawTableCell['style'], border: RawTableCellBorder | undefined,
    ink: string): React.CSSProperties => ({
    textAlign: roleAlignOf(role, style),
    ...indentOf(style),
    ...borders(border, ink),
})

/** The roles that hold the values of a table, which the Studio look colours by their type. */
const VALUED: ReadonlySet<string> = new Set(['value', 'output', 'result'])

/**
 * The class a value takes in the Studio look by its type: a number and a date in the hue of a number, a boolean and a
 * text in their own. Code is highlighted piece by piece instead, and a cell of no role or no type keeps the colour of
 * its role, as a local value does.
 */
const typeClassOf = (role: CellRole | undefined, styles: RawTableGridStyles): string | false => {
    if (role === undefined || !VALUED.has(role.region.role) || role.region.local === true) {
        return false
    }
    switch (role.type) {
        case 'number':
        case 'date':
            return styles.numberValue
        case 'boolean':
            return styles.booleanValue
        case 'string':
            return styles.stringValue
        default:
            return false
    }
}

/**
 * The classes a cell takes from its role in the Studio look: its text, and its fill unless the screen paints it. A cell
 * the table returns among others, such as one a SpreadsheetResult marks, keeps the fill of its role, bold. A cell of a
 * local value, such as one of a step a Spreadsheet marks ~, keeps the fill of its role, italic in the secondary colour.
 */
export const roleClassesOf = (role: CellRole | undefined, styles: RawTableGridStyles,
    painted: boolean): Array<string | false> => {
    const name = role?.region.role
    const text = {
        signature: styles.signature,
        properties: styles.muted,
        code: styles.muted,
        fieldType: styles.muted,
        inputTitle: styles.inputTitle,
        section: styles.inputTitle,
        outputTitle: styles.outputTitle,
        key: styles.strong,
        result: styles.strong,
        value: false as const,
        output: false as const,
    }
    const fill = {
        inputTitle: styles.inputTitleFill,
        section: styles.inputTitleFill,
        outputTitle: styles.outputTitleFill,
        output: styles.outputFill,
    }
    return [
        styles.studioCell,
        name !== undefined && text[name],
        role?.region.returned === true && styles.strong,
        role?.region.local === true && styles.local,
        typeClassOf(role, styles),
        !painted && name !== undefined && name in fill && fill[name as keyof typeof fill],
    ]
}

/** The pieces of the header text the Studio look draws in a colour of their own. */
const MUTED_PIECES: ReadonlySet<RawTableSignaturePart> = new Set(['keyword', 'type', 'punctuation', 'parameterType'])

/**
 * The header text in the pieces of its signature: the name of the table bold, the names of the parameters in the
 * colour of the text, and the keyword, the types and the punctuation in a fainter one.
 */
const signatureRuns = (text: string, pieces: RawTableSignaturePiece[], faint: string): RawTableTextRun[] => {
    const name: RawTableCellStyle = { bold: true }
    const muted: RawTableCellStyle = { color: faint }
    let from = 0
    return pieces.map(piece => {
        const run: RawTableTextRun = { text: text.slice(from, piece.to) }
        if (piece.part === 'name') {
            run.style = name
        } else if (MUTED_PIECES.has(piece.part)) {
            run.style = muted
        }
        from = piece.to
        return run
    })
}

/** A piece of highlighted code as a piece of the text of a cell, in the colour and the font the highlighter gives it. */
const codeRunOf = ({ text, style }: CodePiece, bold: boolean): RawTableTextRun => {
    if (style === undefined) {
        return { text }
    }
    const decoration = String(style.textDecoration ?? style.textDecorationLine ?? '')
    const font: RawTableCellStyle = {
        ...(typeof style.color === 'string' && { color: style.color }),
        ...((bold || style.fontWeight === 'bold') && { bold: true }),
        ...(style.fontStyle === 'italic' && { italic: true }),
        ...(decoration.includes('underline') && { underline: true }),
        ...(decoration.includes('line-through') && { strikeout: true }),
    }
    return { text, style: font }
}

/**
 * The pieces of the code a cell holds, as the code editor of the theme highlights them, or undefined for a cell that
 * holds no code. A piece takes the weight of the cell, which a result is drawn in. The code of a local value is not
 * highlighted: it is drawn in the secondary colour of the cell.
 */
export const codeRunsOf = (cell: RawTableCell, role: CellRole | undefined, roles: TableRoles, highlighter: CodeHighlighter,
    theme: { name: Parameters<CodeHighlighter['highlight']>[2], dark: boolean }): RawTableTextRun[] | undefined => {
    if (role === undefined || !holdsCode(role) || role.region.local === true || typeof cell.value !== 'string') {
        return undefined
    }
    const bold = role.region.role === 'result' || role.region.returned === true
    return highlighter.highlight(cell.value, roles.language, theme.name, theme.dark)?.map(piece => codeRunOf(piece, bold))
}

/**
 * A cell as the Studio look writes its text: the header in the pieces of its signature, code in the pieces the code
 * editor highlights, any other text in the font of the cell. Of the pieces the workbook formats the text in, only the
 * marks are kept, drawn over the code in the inks of the theme.
 */
export const studioTextOf = (cell: RawTableCell, role: CellRole | undefined, roles: TableRoles | undefined,
    faint: string, code: RawTableTextRun[] | undefined, inks: MarkInks): RawTableCell => {
    const { runs, ...plain } = cell
    const header = role?.region.role === 'signature' && role.place.row === 0 && role.place.column === 0
    if (header && roles !== undefined && roles.signature.length > 0 && typeof cell.value === 'string') {
        return { ...plain, runs: signatureRuns(cell.value, roles.signature, faint) }
    }
    const marks = marksOf(runs)
    if (marks.length > 0 && typeof cell.value === 'string') {
        return { ...plain, runs: markedRuns(cell.value, code, marks, inks) }
    }
    if (code !== undefined) {
        return { ...plain, runs: code }
    }
    return runs === undefined ? cell : plain
}

/** What the compiler knows about a cell, but the links to the tables its text names. */
const withoutUsages = (metaInfo: RawTableCell['metaInfo']): RawTableCell['metaInfo'] => {
    if (metaInfo === undefined) {
        return undefined
    }
    const { usages: _usages, ...rest } = metaInfo
    return rest
}

/**
 * What the compiler knows about a cell, as far as it applies to the text the cell is shown in.
 *
 * A formula is another text than the value, and a date is shown in another text than the one it is stored as: the
 * links to the tables a text names, measured over the stored text, apply to neither. A date still keeps the mark of
 * the cell a table returns, which marks the cell whole.
 */
const shownMetaInfo = (cell: RawTableCell, asFormula: boolean, asDate: boolean): RawTableCell['metaInfo'] => {
    if (asFormula) {
        return undefined
    }
    return asDate ? withoutUsages(cell.metaInfo) : cell.metaInfo
}

/**
 * The text of one cell, marked with what the compiler knows about it.
 *
 * What it knows describes the value the cell holds, and the ranges it marks are measured over that text. A
 * cell shown as the formula it was written with is another text altogether, so it is drawn plain — which is
 * what the legacy editor did, where the formula replaced the marked content.
 */
export const cellText = (cell: RawTableCell, formulas: boolean, styles: RawTableGridStyles, ink: string,
    onOpenUsage?: OpenUsage, date = false) => {
    const asFormula = formulas && Boolean(cell.formula)
    const asDate = date && !asFormula
    const text = formatValue(asFormula ? cell.formula : cell.value, asDate)
    const metaInfo = shownMetaInfo(cell, asFormula, asDate)
    // The pieces of the text are measured over the stored text, so they apply to neither a formula nor a date.
    const runs = asFormula || asDate ? undefined : cell.runs
    // Most cells have nothing marked — what the compiler knows about them is the type behind them and the
    // editor they ask for. Those are drawn as the text they are, rather than through a component of their own.
    if (!metaInfo?.usages?.length && !metaInfo?.returnCell && !runs?.length) {
        return withPathBreaks(text)
    }
    return (
        <RawTableCellText
            ink={ink}
            metaInfo={metaInfo}
            onOpenUsage={onOpenUsage}
            runs={runs}
            styles={styles}
            text={text}
        />
    )
}
