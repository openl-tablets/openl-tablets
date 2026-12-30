import React, { useId, useMemo, useRef } from 'react'
import { Button, Checkbox, DatePicker, Flex, Input, InputNumber, Select } from 'antd'
import dayjs from 'dayjs'
import { useTranslation } from 'react-i18next'
// A date typed into a cell is read by the format the workbook writes, and nothing else: without this dayjs
// falls back to guessing, and 13/01/2024 is taken for a date rather than refused.
import customParseFormat from 'dayjs/plugin/customParseFormat'
import type { TableCellEditor } from '../../services/modules'
import { joinValues, splitValues } from './multiValue'
import { numberOnly } from './numberOnly'
import { formatDateValue } from '../tableModals/dateValue'
import { datePickerFormat, useDateFormats } from '../../utils/dateFormat'

/** How a value is being written, which is not always the way the cell asks for it. */
export type EditorKind =
    | 'text'
    | 'multiline'
    | 'combo'
    | 'multiselect'
    | 'numeric'
    | 'date'
    | 'boolean'
    | 'array'
    /** Entered in the panel under the cell rather than typed into it. */
    | 'range'
    /** An OpenL formula, a text starting with `=`: `= $Base * 2`. */
    | 'formula'
    /** The Excel formula the cell is written with, entered as Excel writes it: `=B2*C2`. */
    | 'excelFormula'

interface CellValueEditorProps {
    /** The way the value is being written. */
    kind: EditorKind
    /** What the cell asks for, with the values to choose from and the bounds to stay within. */
    asked: TableCellEditor | undefined
    value: string
    onChange: (value: string) => void
    /**
     * Keeps what was written and closes the cell.
     *
     * <p>A value given here is what is kept, for an editor that writes and closes in one gesture — picking a
     * date from the calendar — where what the field reported a moment ago has not reached the screen yet.
     */
    onCommit: (value?: string) => void
    /** Leaves the cell as it was. */
    onCancel: () => void
    /** Asked for another way of writing the value, which Alt+Enter asks for from a one-line field. */
    onSwitch?: ((kind: EditorKind) => void) | undefined
    /** What a one-line field shows at its end, such as a button that gives the value up. */
    suffix?: React.ReactNode
    className?: string
}

dayjs.extend(customParseFormat)

/**
 * The formats a date cell is read in, in the order OpenL reads them (`String2DateConvertor`).
 *
 * <p>Tried longest first, so a value carrying a time is not cut down to its day by a shorter pattern matching
 * the head of it. A date the reader picks is sent in ISO 8601, which the server stores as a date.
 */
const DATE_SHAPES = [
    'M/D/YYYY h:mm A',
    'M/D/YYYY H:mm:ss',
    'M/D/YYYY H:mm',
    'M/D/YYYY',
    'YYYY-M-D[T]H:mm:ss.SSS',
    'YYYY-M-D[T]H:mm:ss',
    'YYYY-M-D[T]H:mm',
    'YYYY-M-D',
    'M/D/YY',
]

/**
 * The same shapes with the month, day and hour written out in two digits.
 *
 * <p>Java reads `3` and `03` under one pattern; dayjs matches a token's width exactly, so `2024-03-07` is
 * refused by the pattern that reads `2024-3-7`. Each shape is therefore tried both ways.
 */
const widened = (shape: string) => shape.replace(/(?<![MDHh])([MDHh])(?![MDHh])/g, '$1$1')

const DATE_FORMATS = DATE_SHAPES.flatMap(shape => [shape, widened(shape)])

/** The date the cell holds and whether it carries a time of day, or nothing where it holds no date. */
const dateOf = (text: string) => {
    // The table API omits trailing zeros in fractional seconds. Strict SSS parsing needs all three digits.
    const normalized = text.replace(/\.\d{1,2}$/, fraction => fraction.padEnd(4, '0'))
    for (const format of DATE_FORMATS) {
        const read = dayjs(normalized, format, true)
        if (read.isValid()) {
            return { read, timed: format.includes('H') || format.includes('h') }
        }
    }
    return null
}

/**
 * What a cell holding a yes-or-no value is read as ticked.
 *
 * <p>The wording is the one the Editor read: a workbook written by hand carries `yes` or `y` as readily as
 * `true`, and a cell holding one of them opens ticked rather than blank. Anything else, blank included, is not.
 */
const TRUE_VALUES = new Set(['true', 'on', 'yes', 't', 'y'])

const ticked = (text: string) => TRUE_VALUES.has(text.trim().toLowerCase())

/** Whether a yes-or-no cell holds nothing, which is neither yes nor no: a condition left empty matches any value. */
const blank = (text: string) => text.trim() === ''

/**
 * What a click on the check box of a yes-or-no cell writes: `true` after an empty cell, `false` after `true`, and an
 * empty cell after anything else, so the three values come round in turn.
 */
const nextBoolean = (text: string) => {
    if (blank(text)) {
        return 'true'
    }
    return ticked(text) ? 'false' : ''
}

/** The values to choose from, shown by whatever wording the domain gives them. */
const choicesOf = (asked: TableCellEditor | undefined) =>
    (asked?.choices ?? []).map((choice, index) => ({
        value: choice,
        label: asked?.displayValues?.[index] ?? choice,
    }))

/**
 * A choice standing for none of them, which the Editor offered first in every list it drew.
 *
 * <p>It is how a cell is emptied: a cross over the list's own arrow would say the same thing twice, in the
 * one corner the arrow already stands in.
 */
const NO_CHOICE = { value: '', label: '\u00a0' }

/**
 * What the reader writes into a cell with.
 *
 * <p>A cell that holds one of a known set of values is chosen from that set, a number is entered within the
 * bounds of its type, a date from a calendar — as the legacy editor offered them. Whatever the cell asks for,
 * the reader can always switch to writing it as plain text, and this draws that too.
 *
 * <p>Opening a cell opens the field alone. What the field offers — a list, a calendar — is opened by asking
 * for it, as the Editor did: a reader who opened a cell to read it, or to move on from it, is not made to
 * dismiss a panel they never asked for.
 */
export const CellValueEditor: React.FC<CellValueEditorProps> = ({
    kind,
    asked,
    value,
    onChange,
    onCommit,
    onCancel,
    onSwitch,
    suffix,
    className,
}) => {
    const { t } = useTranslation('repository')
    useDateFormats()
    // Whether the calendar a date cell drops stands open, so the focus it takes is not read as the reader
    // leaving the cell. Nothing is drawn from it, so it is not worth a render of its own.
    const calendar = useRef(false)
    // Calendar clicks also redraw the table. A new value object resets the panel to the selected month.
    const date = useMemo(() => kind === 'date' ? dateOf(value) : null, [kind, value])
    const choices = useMemo(() => choicesOf(asked), [asked])
    // The values a cell is chosen from, headed by the choice standing for none of them.
    const listed = useMemo(() => [NO_CHOICE, ...choices], [choices])
    const separator = asked?.separator ?? ','
    const numeric = useMemo(() => numberOnly(asked?.intOnly), [asked?.intOnly])
    const constantsListId = useId()

    /**
     * Enter keeps what was written and Escape leaves the cell as it was, wherever the reader is writing.
     *
     * <p>A field that holds several lines takes Enter for a line of its own, so there Ctrl+Enter is what keeps
     * what was written; and Alt+Enter is what asks a one-line field for the room to write several, as the old
     * editor did. F2 and F3 put the caret at the two ends of what is already there.
     */
    const keys = (event: React.KeyboardEvent) => {
        const several = kind === 'multiline'
        if (event.key === 'Enter' && event.altKey && !several) {
            event.preventDefault()
            onSwitch?.('multiline')
        } else if (event.key === 'Enter' && (several ? event.ctrlKey || event.metaKey : true)) {
            // A formula wraps over the lines of its field, and Enter keeps it rather than breaking it in two.
            event.preventDefault()
            onCommit()
        } else if (event.key === 'Escape') {
            onCancel()
        } else if (event.key === 'F2' || event.key === 'F3') {
            // The two ends of what the cell already holds, which is where the old editor put the caret.
            const field = event.currentTarget
            if (field instanceof HTMLInputElement || field instanceof HTMLTextAreaElement) {
                event.preventDefault()
                const at = event.key === 'F2' ? 0 : field.value.length
                field.setSelectionRange(at, at)
            }
        }
    }

    /** The keys of a field that is not typed into: Backspace and Delete empty the cell, the others act as anywhere. */
    const emptying = (event: React.KeyboardEvent) => {
        if (event.key === 'Backspace' || event.key === 'Delete') {
            event.preventDefault()
            onChange('')
        } else {
            keys(event)
        }
    }

    const shared = {
        autoFocus: true,
        className: className ?? '',
        'data-testid': 'table-cell-input',
        size: 'small',
    } as const

    switch (kind) {
        case 'multiline':
            return (
                <Input.TextArea
                    {...shared}
                    autoSize={{ minRows: 2, maxRows: 10 }}
                    onBlur={() => onCommit()}
                    onChange={event => onChange(event.target.value)}
                    onKeyDown={keys}
                    value={value}
                />
            )
        case 'combo':
            return (
                <Select
                    {...shared}
                    showSearch
                    onBlur={() => onCommit()}
                    onChange={chosen => onChange(chosen ?? '')}
                    onInputKeyDown={keys}
                    options={listed}
                    popupMatchSelectWidth={false}
                    style={{ minWidth: 140 }}
                    value={value === '' ? undefined : value}
                />
            )
        case 'multiselect': {
            const chosen = splitValues(value, separator, asked?.separatorEscaper)
            const every = choices.map(choice => choice.value)
            const all = every.length > 0 && every.every(one => chosen.includes(one))
            const write = (values: string[]) => onChange(joinValues(values, separator, asked?.separatorEscaper))
            const renderPopup = (menu: React.ReactElement) => (
                <>
                    {/* Taking the whole list at once and saying when the choosing is over, as the
                        Editor offered them. The press must not take the focus off the field: losing
                        it closes the cell, and the click would land on a list already gone. */}
                    <Flex gap="small" onMouseDown={event => event.preventDefault()} style={{ padding: 8 }}>
                        <Button onClick={() => write(all ? [] : every)} size="small">
                            {t(all ? 'browser.module.edit_deselect_all' : 'browser.module.edit_select_all')}
                        </Button>
                        <Button onClick={() => onCommit()} size="small" type="primary">
                            {t('browser.module.edit_done')}
                        </Button>
                    </Flex>
                    {menu}
                </>
            )
            return (
                <Select
                    {...shared}
                    mode="multiple"
                    onBlur={() => onCommit()}
                    onChange={write}
                    onInputKeyDown={keys}
                    options={choices}
                    popupMatchSelectWidth={false}
                    popupRender={renderPopup}
                    style={{ minWidth: 180 }}
                    value={chosen}
                />
            )
        }
        case 'boolean':
            // Ticked or not, as the Editor asked it — a cell holding one of two values is not worth a list. The
            // class of a field is not given to it: a box as wide as the cell, filled white, is no field to write
            // in, and would lie beside the tick over the colour of the cell (EPBDS-17251). An empty cell is a third
            // value, shown partly ticked, which the clicks come round to; Backspace and Delete empty the cell at once,
            // as they empty a date (EPBDS-2254).
            return (
                <Checkbox
                    autoFocus
                    checked={ticked(value)}
                    data-testid="table-cell-input"
                    indeterminate={blank(value)}
                    onBlur={() => onCommit()}
                    onChange={() => onChange(nextBoolean(value))}
                    onKeyDown={emptying}
                />
            )
        case 'numeric':
            if (asked?.constants?.length) {
                // A module with constants of the type of the cell lets the cell hold the name of one as well as a
                // number, so it is written as text, and the names are offered as the reader types.
                return (
                    <>
                        <Input
                            {...shared}
                            list={constantsListId}
                            onBlur={() => onCommit()}
                            onChange={event => onChange(event.target.value)}
                            onKeyDown={keys}
                            value={value}
                        />
                        <datalist data-testid="table-cell-constants" id={constantsListId}>
                            {asked.constants.map(name => <option key={name} value={name} />)}
                        </datalist>
                    </>
                )
            }
            return (
                <InputNumber
                    {...shared}
                    {...(asked?.max === undefined ? {} : { max: String(asked.max) })}
                    {...(asked?.min === undefined ? {} : { min: String(asked.min) })}
                    {...(asked?.intOnly ? { precision: 0 } : {})}
                    stringMode
                    onBlur={() => onCommit()}
                    onChange={entered => onChange(entered == null ? '' : String(entered))}
                    onPaste={numeric.onPaste}
                    value={value === '' ? null : value}
                    // A cell that holds a number takes nothing but a number: a key that cannot stand in one
                    // never reaches the field.
                    onKeyDown={event => {
                        numeric.onKeyDown(event)
                        keys(event)
                    }}
                />
            )
        case 'date': {
            const shown = datePickerFormat(date?.timed)
            return (
                <DatePicker
                    {...shared}
                    // The date is the calendar's to give: the Editor took no typing into the field, and a
                    // half-typed date is a value the cell would have to refuse anyway.
                    inputReadOnly
                    // Shown in the formats of the reader, and read from anything OpenL would read, so a date
                    // typed in another of its formats is understood rather than thrown away.
                    format={[shown, ...DATE_FORMATS]}
                    // Backspace and Delete empty the cell, which is how the Editor cleared a date.
                    onKeyDown={emptying}
                    // A time is offered only where the cell already carries one: picking a day must neither
                    // invent a time nor drop the one its author wrote.
                    showTime={date?.timed ?? false}
                    value={date?.read ?? null}
                    // Leaving the field leaves the cell, as it does wherever the reader is writing. Going to
                    // the calendar takes the focus off the field too, and that is not leaving the cell: what
                    // closes it then is the calendar closing, below.
                    onBlur={() => {
                        if (!calendar.current) {
                            onCommit()
                        }
                    }}
                    onChange={picked => {
                        const written = picked ? formatDateValue(picked) : ''
                        onChange(written)
                        onCommit(written)
                    }}
                    // The calendar closes when a date is picked and when the reader clicks away from it; both
                    // leave the cell, as leaving the field did in the old editor.
                    onOpenChange={opened => {
                        calendar.current = opened
                        if (!opened) {
                            onCommit()
                        }
                    }}
                />
            )
        }
        case 'range':
            // The bounds are entered in the panel under the cell, so the cell itself only shows what they
            // come to — as the old editor did, where the field could not be typed into either.
            return <Input {...shared} readOnly onKeyDown={keys} value={value} />
        case 'array': {
            // A cell holding several numbers is written as they are read: the numbers with the separator
            // between them. Only what can stand in one reaches the field, the separator included.
            const entries = numberOnly(asked?.intOnly, separator)
            return (
                <Input
                    {...shared}
                    onBlur={() => onCommit()}
                    onChange={event => onChange(event.target.value)}
                    onPaste={entries.onPaste}
                    value={value}
                    onKeyDown={event => {
                        entries.onKeyDown(event)
                        keys(event)
                    }}
                />
            )
        }
        case 'formula':
        case 'excelFormula':
            // A formula is written on one line, but a long one wraps over as many as it takes, as the cell shows it
            // when it is read: the reader sees all of it while writing it.
            return (
                <Input.TextArea
                    {...shared}
                    autoSize={{ minRows: 1, maxRows: 10 }}
                    onBlur={() => onCommit()}
                    onChange={event => onChange(event.target.value)}
                    onKeyDown={keys}
                    value={value}
                />
            )
        case 'text':
        default:
            return (
                <Input
                    {...shared}
                    onBlur={() => onCommit()}
                    onChange={event => onChange(event.target.value)}
                    onKeyDown={keys}
                    suffix={suffix}
                    value={value}
                />
            )
    }
}

export default CellValueEditor
