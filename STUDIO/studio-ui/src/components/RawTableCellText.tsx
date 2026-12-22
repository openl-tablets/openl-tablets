import React from 'react'
import { Tooltip } from 'antd'
import type { RawTableCell, RawTableCellUsage, RawTableTextRun } from 'types/tables'
import type { RawTableGridStyles } from './RawTableGrid.styles'
import { runStyle, type RunPlace } from './rawTableStyle'
import { withPathBreaks } from './pathBreaks'
import { onActivate } from '../utils/keyboardActivate'
import { joinClasses } from '../utils/joinClasses'
import { isColouredUsage } from '../styles/usageInks'

/** Where a usage leads — a table, or the key of a message — when the screen showing the table can follow it. */
export type OpenUsage = (usage: RawTableCellUsage) => void

interface RawTableCellTextProps {
    /** The text of the cell as it is shown — what the ranges of the usages are measured over. */
    text: string
    /** What the compiler knows about the cell; without it the text is shown as it stands. */
    metaInfo: RawTableCell['metaInfo']
    /** The table's styles, read once by the table: a cell of a long table reads none of its own. */
    styles: RawTableGridStyles
    /** Follows a usage to the table it names; absent when this screen cannot go there. */
    onOpenUsage?: OpenUsage | undefined
    /** The pieces of the text formatted with fonts of their own; absent when the text has one font. */
    runs?: RawTableTextRun[] | undefined
    /** The ink of the paper the table is written on, which a run that names no colour is drawn in. */
    ink: string
}

/** A run and where it stands in the text shown. */
interface PlacedRun {
    start: number
    end: number
    run: RawTableTextRun
}

/**
 * Where each run stands in the text shown, or undefined when the runs do not spell that text.
 *
 * The text shown is the value of the cell, which leaves out the spaces around it, while the runs carry the text
 * as the workbook writes it.
 */
const placeRuns = (text: string, runs: RawTableTextRun[] | undefined): PlacedRun[] | undefined => {
    if (!runs?.length) {
        return undefined
    }
    const offset = runs.map(run => run.text).join('').indexOf(text)
    if (offset < 0) {
        return undefined
    }
    let at = -offset
    return runs.map(run => {
        const placed = { start: at, end: at + run.text.length, run }
        at = placed.end
        return placed
    })
}

/** A slice of the text, drawn in the fonts of the runs it crosses, and breaking a path where the whole text would. */
const styledSlice = (text: string, start: number, end: number, placed: PlacedRun[] | undefined,
    place: RunPlace): React.ReactNode => {
    if (placed === undefined) {
        return withPathBreaks(text, start, end)
    }
    return placed
        .filter(({ start: from, end: to }) => from < end && to > start)
        .map(({ start: from, end: to, run }) => (
            <span key={from} style={runStyle(run, place)}>
                {withPathBreaks(text, Math.max(from, start), Math.min(to, end))}
            </span>
        ))
}

/** How a piece that leads somewhere is drawn: as a guess, as the key of a record, or as a link. */
const linkClass = (styles: RawTableGridStyles, possible: boolean, key: boolean): string => {
    if (possible) {
        return styles.possibleLink
    }
    return key ? styles.keyLink : styles.usageLink
}

/**
 * The text of a cell, with the pieces the compiler resolved marked as the Editor marks them.
 *
 * Each piece says what it stands for in a tooltip, and one that names a table is a way into that table. A piece
 * naming a rule, a datatype or a field is drawn in the colour of its kind, which the paper of the table gives.
 * The cell a decision table returns carries the star the Editor drew for it.
 */
export const RawTableCellText: React.FC<RawTableCellTextProps> = ({
    text,
    metaInfo,
    styles,
    onOpenUsage,
    runs,
    ink,
}) => {
    const usages = metaInfo?.usages ?? []
    const placed = placeRuns(text, runs)
    const slice = (start: number, end: number, linked = false) =>
        styledSlice(text, start, end, placed, { linked, ink })

    if (usages.length === 0 && !metaInfo?.returnCell) {
        return <>{slice(0, text.length)}</>
    }

    const pieces: React.ReactNode[] = []
    let read = 0
    usages.forEach((usage, index) => {
        const start = Math.max(read, Math.min(usage.start, text.length))
        const end = Math.max(start, Math.min(usage.end, text.length))
        if (start > read) {
            pieces.push(<React.Fragment key={`text-${read}`}>{slice(read, start)}</React.Fragment>)
        }
        // A piece leads to the table it names, or to the texts of the message whose key it is.
        const leads = Boolean(((usage.tableId && usage.module) || usage.messageKey) && onOpenUsage)
        // A piece that only may stand for something keeps its colour and gets a dotted line: it is a guess.
        const possible = usage.soft === true
        // The key of a record keeps its colour too: it is a value of the data, which leads to its record on a click.
        const key = usage.cell !== undefined
        // A piece that names a rule, a datatype or a field is drawn in the colour of its kind, whatever colour the
        // workbook gives its text; any other piece that leads somewhere is drawn as a link.
        const kindClass = isColouredUsage(usage.kind) ? styles[`${usage.kind}Usage`] : undefined
        const covered = slice(start, end, (leads && !possible && !key) || kindClass !== undefined)
        // A link is a piece of the text acting as a button rather than a <button>: a browser lays a button out as a
        // box of its own, which drops whole to the next line and keeps the text after it off its last line.
        const open = () => onOpenUsage?.(usage)
        const link = leads ? {
            className: joinClasses(linkClass(styles, possible, key), kindClass),
            onClick: open,
            onKeyDown: onActivate(open),
            role: 'button',
            tabIndex: 0,
        } : { className: kindClass }
        pieces.push(
            <Tooltip key={`${usage.start}-${index}`} title={usage.description}>
                <span data-testid={`cell-usage-${index}`} {...link}>{covered}</span>
            </Tooltip>
        )
        read = end
    })
    if (read < text.length) {
        pieces.push(<React.Fragment key={`text-${read}`}>{slice(read, text.length)}</React.Fragment>)
    }
    if (metaInfo?.returnCell) {
        pieces.push(
            <Tooltip key="return" title="RETURN">
                <span data-testid="cell-return"> ★</span>
            </Tooltip>
        )
    }

    return <>{pieces}</>
}

export default RawTableCellText
