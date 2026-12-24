import React, { useMemo } from 'react'
import { Typography } from 'antd'
import { useTranslation } from 'react-i18next'
import { ListTable, type ListTableColumn } from 'components/ListTable'
import type { SpreadsheetResultView } from 'types/execution'
import { useValueStyles, ValueCell } from './ParameterValues'

const { Text } = Typography

/** One row of the grid: the name of the step and the value of every column of that step. */
interface SpreadsheetRow {
    key: string
    step: string
    cells: unknown[]
    /** The columns the author left empty in this step. */
    emptyColumns: number[]
}

interface SpreadsheetValueProps {
    spreadsheet: SpreadsheetResultView
    /** Prefix of the value keys, unique on the screen. */
    keyPrefix: string
}

/**
 * A calculated spreadsheet, shown as the table its author wrote.
 *
 * Every step of the spreadsheet is a row and every column of it a column, so the result reads the way the
 * source table does. A cell holding a value with inner structure expands it field by field, the way the trace
 * shows the value of a cell. A cell the author left empty stays blank, while a formula that returned nothing
 * shows `null`.
 */
export const SpreadsheetValue: React.FC<SpreadsheetValueProps> = ({ spreadsheet, keyPrefix }) => {
    const { t } = useTranslation('execution')
    const valueStyles = useValueStyles()

    const columns: ListTableColumn<SpreadsheetRow>[] = useMemo(() => [
        {
            key: 'step',
            fit: true,
            title: t('run.step'),
            render: (row: SpreadsheetRow) => <Text strong>{row.step}</Text>,
        },
        ...spreadsheet.columns.map((column, index): ListTableColumn<SpreadsheetRow> => ({
            key: `column-${index}`,
            title: column ?? '',
            render: (row: SpreadsheetRow) => (row.emptyColumns.includes(index)
                ? null
                : <ValueCell path={`${keyPrefix}-${row.key}-${index}`} styles={valueStyles} value={row.cells[index]} />
            ),
        })),
    ], [spreadsheet.columns, keyPrefix, t, valueStyles])

    const rows: SpreadsheetRow[] = useMemo(() => {
        const emptyColumns = spreadsheet.rows.map((): number[] => [])
        spreadsheet.emptyCells?.forEach(({ row, column }) => emptyColumns[row]?.push(column))
        return spreadsheet.rows.map((row, index) => ({
            key: `row-${index}`,
            step: row ?? '',
            cells: spreadsheet.cells[index] ?? [],
            emptyColumns: emptyColumns[index] ?? [],
        }))
    }, [spreadsheet.rows, spreadsheet.cells, spreadsheet.emptyCells])

    return (
        <ListTable<SpreadsheetRow>
            columns={columns}
            data-testid={`spreadsheet-${keyPrefix}`}
            rowKey={row => row.key}
            rows={rows}
        />
    )
}

export default SpreadsheetValue
