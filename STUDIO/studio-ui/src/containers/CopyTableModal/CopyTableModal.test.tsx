import React from 'react'
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import type { Dayjs } from 'dayjs'
import userEvent from '@testing-library/user-event'
import type { MockedFunction } from 'vitest'
import { readModules } from 'services/keptReads'
import { listModules } from 'services/modules'
import { getModuleSheets, getProjectProperties } from 'services/projects'
import { queryClient } from 'services/queryClient'
import { copyTable, getTableCopyInfo } from 'services/tables'
import type { TableCopyInfo } from 'types/tables'
import { property } from '../tableModals/propertyFixture'
import { withMarkdownTables } from 'testing/markdownTables'
import { CopyTableModal, type CopyTableModalDetail } from './CopyTableModal'

vi.mock('services/modules', async importOriginal => ({
    ...await importOriginal<typeof import('services/modules')>(),
    listModules: vi.fn(),
}))

vi.mock('services/projects', () => ({
    getModuleSheets: vi.fn(),
    getProjectProperties: vi.fn(),
}))

vi.mock('services/tables', () => ({
    copyTable: vi.fn(),
    getTableCopyInfo: vi.fn(),
}))

vi.mock('antd', async () => {
    const actual = await vi.importActual<typeof import('antd')>('antd')
    const MockModal = ({
        open,
        title,
        children,
        cancelText,
        onCancel,
        footer,
    }: {
        open?: boolean
        title?: React.ReactNode
        children?: React.ReactNode
        cancelText?: React.ReactNode
        onCancel?: () => void
        footer: (origin: React.ReactNode, extra: { CancelBtn: React.FC }) => React.ReactNode
    }) => open ? (
        <div role="dialog">
            <div>{title}</div>
            {children}
            {footer(null, { CancelBtn: () => <button onClick={onCancel}>{cancelText}</button> })}
        </div>
    ) : null
    const MockAutoComplete = ({
        id,
        value,
        options,
        onChange,
        ...props
    }: {
        id?: string
        value?: string
        options?: { value: string }[]
        onChange?: (value: string) => void
        'data-testid'?: string
    }) => (
        <>
            <input
                data-testid={props['data-testid']}
                id={id}
                onChange={event => onChange?.(event.target.value)}
                value={value ?? ''}
            />
            <datalist>
                {options?.map(option => <option key={option.value} value={option.value} />)}
            </datalist>
        </>
    )
    const MockSelect = ({
        value,
        options,
        mode,
        onChange,
        showSearch,
        ...props
    }: {
        value?: string | string[]
        options?: ({ label: React.ReactNode, value: string } | { label: string, options: { label: React.ReactNode, value: string }[] })[]
        mode?: 'multiple'
        onChange?: (value: string | string[]) => void
        showSearch?: boolean
        'data-testid'?: string
    }) => (
        <select
            data-searchable={String(Boolean(showSearch))}
            data-testid={props['data-testid']}
            multiple={mode === 'multiple'}
            value={value ?? (mode === 'multiple' ? [] : '')}
            onChange={event => onChange?.(mode === 'multiple'
                ? [...event.target.selectedOptions].map(option => option.value)
                : event.target.value)}
        >
            {mode !== 'multiple' && !value ? <option value="" /> : null}
            {options?.map(option => 'options' in option ? (
                <optgroup key={option.label} label={option.label}>
                    {option.options.map(item => (
                        <option key={item.value} value={item.value}>{item.label}</option>
                    ))}
                </optgroup>
            ) : (
                <option key={option.value} value={option.value}>{option.label}</option>
            ))}
        </select>
    )
    // A real dayjs value: the editor reads the day out of it and carries over the time the value it replaces held.
    const dayjs = (await import('dayjs')).default
    const MockDatePicker = ({
        value,
        onChange,
        ...props
    }: {
        value?: Dayjs | null
        onChange?: (date: Dayjs | null) => void
        'data-testid'?: string
    }) => (
        <input
            data-testid={props['data-testid']}
            onChange={event => onChange?.(event.target.value ? dayjs(event.target.value) : null)}
            type="date"
            value={value ? value.format('YYYY-MM-DD') : ''}
        />
    )
    const MockInputNumber = ({
        value,
        onChange,
        ...props
    }: {
        value?: number
        onChange?: (value: number | null) => void
        'data-testid'?: string
        'aria-label'?: string
    }) => (
        <input
            aria-label={props['aria-label']}
            data-testid={props['data-testid']}
            onChange={event => onChange?.(event.target.value === '' ? null : Number(event.target.value))}
            type="number"
            value={value ?? ''}
        />
    )
    const { withStaticApp } = await import('testing/staticAntdApp')
    return withStaticApp({
        ...actual,
        AutoComplete: MockAutoComplete,
        DatePicker: MockDatePicker,
        InputNumber: MockInputNumber,
        Modal: MockModal,
        Select: MockSelect,
        Spin: ({ children }: { children?: React.ReactNode }) => <>{children}</>,
        notification: { error: vi.fn() },
    })
})

vi.mock('react-i18next', () => ({
    useTranslation: () => ({
        t: (key: string, values?: Record<string, unknown>) =>
            values?.['table'] ? `${key}:${values['table']}` : key,
    }),
}))

const sourceInfo: TableCopyInfo = {
    name: 'Eligibility',
    kind: 'Rules',
    properties: [
        { name: 'version', value: '1.2.3' },
        { name: 'lob', value: 'Auto' },
    ],
    versions: { current: '1.2.3', next: '1.2.4', taken: ['1.2.2', '1.2.3'] },
}

const mockGetInfo = getTableCopyInfo as MockedFunction<typeof getTableCopyInfo>
const mockGetModules = listModules as MockedFunction<typeof listModules>
const mockGetProperties = getProjectProperties as MockedFunction<typeof getProjectProperties>
const mockGetSheets = getModuleSheets as MockedFunction<typeof getModuleSheets>
const mockCopy = copyTable as MockedFunction<typeof copyTable>

const openModal = async (overrides: Partial<CopyTableModalDetail> = {}) => {
    const onSuccess = overrides.onSuccess ?? vi.fn()
    await act(async () => {
        window.dispatchEvent(new CustomEvent<CopyTableModalDetail>('openCopyTableModal', {
            detail: {
                projectId: 'project-id',
                currentModuleName: 'Main',
                sourceTableId: 'source-id',
                ...overrides,
                onSuccess,
            },
        }))
    })
    return onSuccess
}

describe('CopyTableModal', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        queryClient.clear()
        mockGetInfo.mockResolvedValue(sourceInfo)
        mockGetModules.mockResolvedValue([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'Pricing', path: 'rules/Pricing.xlsx' },
        ])
        mockGetProperties.mockResolvedValue([
            property({
                name: 'version',
                displayName: 'Version',
                group: 'Version',
                pattern: '(\\d+\\.\\d+\\.\\d+)',
            }),
            property({ name: 'lob', displayName: 'LOB', group: 'Business Dimension', dimensional: true }),
            property({ name: 'region', displayName: 'Region', group: 'Business Dimension', dimensional: true }),
            property({
                name: 'state',
                displayName: 'US States',
                group: 'Business Dimension',
                dimensional: true,
                type: 'enum',
                multiple: true,
                values: [
                    { code: 'AL', value: 'Alabama' },
                    { code: 'AK', value: 'Alaska' },
                ],
            }),
        ])
        mockGetSheets.mockResolvedValue(['Rules', 'Archive'])
        mockCopy.mockResolvedValue({
            id: 'copy-id',
            tableType: 'SimpleRules',
            kind: 'Rules',
            name: 'EligibilityCopy',
        })
    })

    it('lists the modules the editor read on the branch without asking for them again', async () => {
        await readModules('project-id', 'main')
        render(<CopyTableModal />)
        await openModal({ branch: 'main', currentModuleName: 'Pricing' })

        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Pricing'))
        expect(mockGetModules).toHaveBeenCalledTimes(1)
    })

    it('prefills a date property with the date the source declares', async () => {
        const user = userEvent.setup({ delay: null })
        mockGetInfo.mockResolvedValue({
            ...sourceInfo,
            properties: [
                { name: 'effectiveDate', value: '2009-01-01' },
                { name: 'expirationDate', value: '2009-12-31T23:59' },
            ],
        })
        mockGetProperties.mockResolvedValue([
            property({
                name: 'effectiveDate',
                displayName: 'Effective Date',
                group: 'Business Dimension',
                dimensional: true,
                type: 'date',
            }),
            property({
                name: 'expirationDate',
                displayName: 'Expiration Date',
                group: 'Business Dimension',
                dimensional: true,
                type: 'date',
            }),
        ])
        render(<CopyTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))

        // An author who cannot see the date cannot tell it is there, and picking one silently replaces it.
        expect(screen.getByTestId('copy-table-property-value-0')).toHaveValue('2009-01-01')
        // A date naming a moment of the day is shown as the day it falls on.
        expect(screen.getByTestId('copy-table-property-value-1')).toHaveValue('2009-12-31')

        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'EligibilityCopy')
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy.mock.calls[0]![2].properties).toEqual([
            { name: 'effectiveDate', value: '2009-01-01' },
            { name: 'expirationDate', value: '2009-12-31T23:59' },
        ])
    })

    it('keeps the time of day a date carries when another day is picked', async () => {
        const user = userEvent.setup({ delay: null })
        mockGetInfo.mockResolvedValue({
            ...sourceInfo,
            properties: [{ name: 'expirationDate', value: '2009-12-31T23:59' }],
        })
        mockGetProperties.mockResolvedValue([
            property({
                name: 'expirationDate',
                displayName: 'Expiration Date',
                group: 'Business Dimension',
                dimensional: true,
                type: 'date',
            }),
        ])
        render(<CopyTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))

        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'EligibilityCopy')
        // The picker chooses a day; the moment the value names is not the author's to lose by touching the field.
        fireEvent.change(screen.getByTestId('copy-table-property-value-0'), { target: { value: '2010-06-30' } })
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy.mock.calls[0]![2].properties)
            .toEqual([{ name: 'expirationDate', value: '2010-06-30T23:59' }])
    })

    it('asks for a name when the header of the table names none', async () => {
        const user = userEvent.setup({ delay: null })
        // The server leaves an empty name out of its answer, as it does for a Constants table headed by its keyword.
        mockGetInfo.mockResolvedValue({ kind: 'Constants' })
        render(<CopyTableModal />)
        await openModal()

        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))
        // The dialog is titled by the kind, and the name is left for the author to give.
        expect(screen.getByRole('dialog')).toHaveTextContent('project:copy_table_modal.title:Constants')
        expect(screen.getByTestId('copy-table-name')).toHaveValue('')
        expect(screen.getByRole('button', { name: 'project:copy_table_modal.copy' })).toBeDisabled()

        await user.type(screen.getByTestId('copy-table-name'), 'Rates')
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledWith('project-id', 'source-id', {
            moduleName: 'Main',
            sheetName: 'Rules',
            name: 'Rates',
            properties: [],
        }))
    })

    it('copies a Test table without a name, its header naming only the table it calls', async () => {
        const user = userEvent.setup({ delay: null })
        mockGetInfo.mockResolvedValue({ kind: 'Test', properties: [{ name: 'lob', value: 'Auto' }] })
        mockGetSheets.mockResolvedValue([])
        render(<CopyTableModal />)
        await openModal({ currentModuleName: 'Pricing' })

        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Pricing'))
        expect(screen.getByRole('dialog')).toHaveTextContent('project:copy_table_modal.title:Test')
        expect(screen.getByTestId('copy-table-name')).toHaveValue('')
        // A copy without a name, into a module of no sheet yet, is written to a sheet named after its kind.
        expect(screen.getByTestId('copy-table-sheet')).toHaveValue('Test')
        expect(screen.getByText('project:copy_table_modal.table_name')).not.toHaveClass(/required/)
        // A name given still has to be one OpenL compiles.
        await user.type(screen.getByTestId('copy-table-name'), '1st')
        expect(screen.getByRole('button', { name: 'project:copy_table_modal.copy' })).toBeDisabled()
        await user.clear(screen.getByTestId('copy-table-name'))
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledWith('project-id', 'source-id', {
            moduleName: 'Pricing',
            sheetName: 'Test',
            properties: [{ name: 'lob', value: 'Auto' }],
        }))
    })

    it('keeps a sheet to write to when the name of a Test table is cleared', async () => {
        const user = userEvent.setup({ delay: null })
        mockGetInfo.mockResolvedValue({ name: 'helloChecks', kind: 'Test' })
        mockGetSheets.mockResolvedValue([])
        render(<CopyTableModal />)
        await openModal({ currentModuleName: 'Pricing' })

        await waitFor(() => expect(screen.getByTestId('copy-table-sheet')).toHaveValue('helloChecks'))
        await user.clear(screen.getByTestId('copy-table-name'))

        // Without a name the copy goes by its kind, so the sheet stays one Copy can write to.
        expect(screen.getByTestId('copy-table-sheet')).toHaveValue('Test')
        await user.type(screen.getByTestId('copy-table-name'), 'smoke')
        expect(screen.getByTestId('copy-table-sheet')).toHaveValue('smoke')
        await user.clear(screen.getByTestId('copy-table-name'))
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledWith('project-id', 'source-id', {
            moduleName: 'Pricing',
            sheetName: 'Test',
            properties: [],
        }))
    })

    it('copies a Properties table as it stands, with no properties to give', async () => {
        const user = userEvent.setup({ delay: null })
        mockGetInfo.mockResolvedValue({ kind: 'Properties', properties: [{ name: 'lob', value: 'Auto' }] })
        render(<CopyTableModal />)
        await openModal({ currentSheetName: 'Rules' })

        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))
        expect(screen.queryByTestId('copy-table-property-row-0')).toBeNull()
        await user.type(screen.getByTestId('copy-table-name'), 'Shared')
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledWith('project-id', 'source-id', {
            moduleName: 'Main',
            sheetName: 'Rules',
            name: 'Shared',
        }))
    })

    it('reads the properties and copies the table on the server by its id', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        const onSuccess = await openModal()

        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))
        expect(mockGetInfo).toHaveBeenCalledWith('project-id', 'source-id')
        expect(mockGetProperties).toHaveBeenCalledWith('project-id', 'Rules')
        expect(screen.getByRole('dialog')).toHaveTextContent('project:copy_table_modal.title:Eligibility')
        expect(screen.getByTestId('copy-table-sheet')).toHaveValue('Rules')
        expect(screen.getByTestId('copy-table-property-name-0')).toHaveValue('version')
        expect(screen.getByTestId('copy-table-property-value-1')).toHaveValue('Auto')

        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'EligibilityCopy')
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy).toHaveBeenCalledWith('project-id', 'source-id', {
            moduleName: 'Main',
            sheetName: 'Rules',
            name: 'EligibilityCopy',
            properties: [
                { name: 'version', value: '1.2.4' },
                { name: 'lob', value: 'Auto' },
            ],
        })
        expect(onSuccess).toHaveBeenCalledWith(expect.objectContaining({ id: 'copy-id' }), 'Main')
    })

    it('copies into the sheet the table is written on, not the first sheet of its module', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal({ currentSheetName: 'Archive' })

        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))
        expect(screen.getByTestId('copy-table-sheet')).toHaveValue('Archive')

        // Renaming the copy does not move it off the table's sheet.
        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'EligibilityCopy')
        expect(screen.getByTestId('copy-table-sheet')).toHaveValue('Archive')
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledWith('project-id', 'source-id', expect.objectContaining({
            moduleName: 'Main',
            sheetName: 'Archive',
        })))
    })

    it('copies into a sheet of the destination module when the copy goes to another module', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal({ currentSheetName: 'Archive' })
        await waitFor(() => expect(screen.getByTestId('copy-table-sheet')).toHaveValue('Archive'))

        mockGetSheets.mockResolvedValue(['Pricing', 'Discounts'])
        await user.clear(screen.getByTestId('copy-table-module'))
        await user.type(screen.getByTestId('copy-table-module'), 'Pricing')

        // The table's sheet belongs to its own module: the other module offers one of its own.
        await waitFor(() => expect(screen.getByTestId('copy-table-sheet')).toHaveValue('Pricing'))
    })

    it('allows a copy to keep the source table name', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('copy-table-name')).toHaveValue('Eligibility'))

        const copyButton = screen.getByRole('button', { name: 'project:copy_table_modal.copy' })
        expect(copyButton).toBeEnabled()
        await user.click(copyButton)

        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy.mock.calls[0]![2].name).toBe('Eligibility')
    })

    it('keeps Copy enabled for a long name, clipping the mirrored sheet to Excel\'s limit', async () => {
        mockGetInfo.mockResolvedValueOnce({ name: 'E'.repeat(40), kind: 'Rules' })
        // No worksheet pins the sheet field, so it mirrors the name the way a fresh module's does.
        mockGetSheets.mockResolvedValue([])
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()

        // A source name past the 31-character worksheet limit mirrors into a sheet clipped to fit.
        await waitFor(() => expect(screen.getByTestId('copy-table-sheet')).toHaveValue('E'.repeat(31)))
        expect(screen.getByRole('button', { name: 'project:copy_table_modal.copy' })).toBeEnabled()

        // Renaming the copy to another long name keeps the mirror clipped, so Copy stays enabled.
        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'N'.repeat(40))
        expect(screen.getByTestId('copy-table-sheet')).toHaveValue('N'.repeat(31))
        expect(screen.getByRole('button', { name: 'project:copy_table_modal.copy' })).toBeEnabled()

        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy.mock.calls[0]![2]).toMatchObject({ name: 'N'.repeat(40), sheetName: 'N'.repeat(31) })
    })

    it('copies a source that declares no properties', async () => {
        mockGetInfo.mockResolvedValue({ name: 'Eligibility', kind: 'Rules' })
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))

        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'EligibilityCopy')
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy.mock.calls[0]![2].properties).toEqual([])
    })

    it('shows enum values but sends their codes', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await screen.findByTestId('copy-table-property-row-2')

        await user.selectOptions(screen.getByTestId('copy-table-property-name-2'), 'state')
        const value = screen.getByTestId('copy-table-property-value-2')
        expect(value).toHaveAttribute('data-searchable', 'true')
        expect(within(value).getByRole('option', { name: 'Alabama' })).toHaveValue('AL')
        await user.selectOptions(value, 'AL')
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy.mock.calls[0]![2].properties).toContainEqual({ name: 'state', value: 'AL' })
    })

    it('offers the properties by display name under their groups', async () => {
        render(<CopyTableModal />)
        await openModal()
        await screen.findByTestId('copy-table-property-row-2')

        // The row holding the source's version: it keeps offering its own property, beside the ones no row took.
        const names = screen.getByTestId('copy-table-property-name-0')
        // Grouped the way Table Properties groups them, so the dimensional properties are presented, not guessed.
        expect([...names.querySelectorAll('optgroup')].map(group => group.label))
            .toEqual(['Business Dimension', 'Version'])
        expect(within(names).getByRole('option', { name: 'US States' })).toHaveValue('state')
        expect(within(names).getByRole('option', { name: 'Region' })).toHaveValue('region')
    })

    it('adds properties with the same trailing-row behavior as Spreadsheet arguments', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await screen.findByTestId('copy-table-property-row-2')

        await user.selectOptions(screen.getByTestId('copy-table-property-name-2'), 'region')
        expect(screen.queryByTestId('copy-table-property-row-3')).not.toBeInTheDocument()
        await user.type(screen.getByTestId('copy-table-property-value-2'), 'EU')
        expect(screen.getByTestId('copy-table-property-row-3')).toBeInTheDocument()

        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'EligibilityEurope')
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy.mock.calls[0]![2].properties).toEqual([
            { name: 'version', value: '1.2.4' },
            { name: 'lob', value: 'Auto' },
            { name: 'region', value: 'EU' },
        ])
    })

    it('uses the Create Table module and sheet behavior for a new module', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))

        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'EligibilityCopy')
        await user.clear(screen.getByTestId('copy-table-module'))
        await user.type(screen.getByTestId('copy-table-module'), 'New Pricing')
        await user.clear(screen.getByTestId('copy-table-sheet'))
        await user.type(screen.getByTestId('copy-table-sheet'), 'Eligibility')
        await user.click(screen.getByRole('button', { name: 'project:copy_table_modal.copy' }))

        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy.mock.calls[0]![2]).toMatchObject({
            moduleName: 'New Pricing',
            modulePath: 'rules/New Pricing.xlsx',
            sheetName: 'Eligibility',
        })
        expect(mockGetSheets).toHaveBeenCalledTimes(1)
    })

    it('copies into a new workbook only while the experimental Markdown tables are off', async () => {
        mockGetModules.mockResolvedValueOnce([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'Rating', path: 'rules/Rating' },
        ])
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))

        await user.clear(screen.getByTestId('copy-table-module'))
        await user.type(screen.getByTestId('copy-table-module'), 'Eligibility')

        // No arrow offers a Markdown module, and a folder of Markdown files is no destination
        expect(screen.getByRole('button', { name: 'project:copy_table_modal.copy' })).toBeInTheDocument()
        expect(screen.queryByTestId('copy-table-more')).toBeNull()
        expect(screen.queryByRole('option', { name: 'Rating' })).toBeNull()
    })

    it('copies into a new module of Markdown files from the arrow of the Copy button', async () => {
        const user = userEvent.setup({ delay: null })
        render(withMarkdownTables(<CopyTableModal />))
        await openModal()
        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))

        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'EligibilityCopy')
        await user.clear(screen.getByTestId('copy-table-module'))
        await user.type(screen.getByTestId('copy-table-module'), 'Eligibility')
        await user.clear(screen.getByTestId('copy-table-sheet'))
        await user.type(screen.getByTestId('copy-table-sheet'), 'rates')
        await user.click(screen.getByTestId('copy-table-more'))
        await user.click(await screen.findByTestId('copy-table-markdown'))

        // The sheet is the folder of the file in the module
        await waitFor(() => expect(mockCopy).toHaveBeenCalledTimes(1))
        expect(mockCopy.mock.calls[0]![2]).toMatchObject({
            moduleName: 'Eligibility',
            sheetName: 'rates',
            modulePath: 'rules/Eligibility',
        })
    })

    it('stands the split Copy button of a new module right after Cancel (EPBDS-17404)', async () => {
        const user = userEvent.setup({ delay: null })
        render(withMarkdownTables(<CopyTableModal />))
        await openModal()
        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))

        await user.clear(screen.getByTestId('copy-table-module'))
        await user.type(screen.getByTestId('copy-table-module'), 'New Module')

        // The split button keeps its gap after Cancel itself, as the next button of a dialog footer
        const pair = screen.getByTestId('copy-table-more').closest('.ant-space-compact')
        expect(pair?.previousElementSibling?.tagName).toBe('BUTTON')
    })

    it('copies into a folder of Markdown files, its sheets being its folders', async () => {
        mockGetModules.mockResolvedValueOnce([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'Rating', path: 'rules/Rating' },
        ])
        const user = userEvent.setup({ delay: null })
        render(withMarkdownTables(<CopyTableModal />))
        await openModal()
        await waitFor(() => expect(screen.getByTestId('copy-table-module')).toHaveValue('Main'))

        mockGetSheets.mockResolvedValue(['Rating', 'Factors'])
        await user.clear(screen.getByTestId('copy-table-module'))
        await user.type(screen.getByTestId('copy-table-module'), 'Rating')

        // The copy goes into the folder of the module unless the author names another
        await waitFor(() => expect(screen.getByTestId('copy-table-sheet')).toHaveValue('Rating'))
        // The module is there already: its format is its own, which the button names
        expect(screen.getByRole('button', { name: 'project:copy_table_modal.copy_markdown' })).toBeInTheDocument()
        expect(screen.queryByTestId('copy-table-more')).toBeNull()
    })

    it('does not submit an incomplete or duplicated property row', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await screen.findByTestId('copy-table-property-row-2')
        const copyButton = screen.getByRole('button', { name: 'project:copy_table_modal.copy' })

        await user.clear(screen.getByTestId('copy-table-name'))
        await user.type(screen.getByTestId('copy-table-name'), 'EligibilityCopy')
        // A named row with no value yet is half-written, so the copy waits for it.
        await user.selectOptions(screen.getByTestId('copy-table-property-name-2'), 'region')
        expect(copyButton).toBeDisabled()
        await user.type(screen.getByTestId('copy-table-property-value-2'), 'EU')
        expect(copyButton).toBeEnabled()
    })

    it('does not offer a property the copy already carries', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await screen.findByTestId('copy-table-property-row-2')

        // The same property twice would say two things about one property: the source's `version` and `lob`
        // stand in the rows above, so a new row picks from the rest.
        const names = screen.getByTestId('copy-table-property-name-2')
        expect(within(names).queryByRole('option', { name: 'LOB' })).not.toBeInTheDocument()
        expect(within(names).getByRole('option', { name: 'Region' })).toHaveValue('region')

        // A row keeps offering what it holds itself; the row that follows does not.
        await user.selectOptions(names, 'region')
        await user.type(screen.getByTestId('copy-table-property-value-2'), 'EU')
        expect(within(screen.getByTestId('copy-table-property-name-2')).getByRole('option', { name: 'Region' }))
            .toBeInTheDocument()
        expect(within(screen.getByTestId('copy-table-property-name-3')).queryByRole('option', { name: 'Region' }))
            .not.toBeInTheDocument()
    })

    it('offers the next free version and shows the one the table stands for', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await screen.findByTestId('copy-table-property-row-2')

        // The window opens on the first version the table's versions leave free — 1.2.3 is the source's own and
        // 1.2.2 belongs to the version that stepped aside — with the current one named beside the editor.
        expect(screen.getByTestId('copy-table-property-value-0-current'))
            .toHaveTextContent('project:copy_table_modal.version_current')
        expect(screen.getByTestId('copy-table-property-value-0-0')).toHaveValue(1)
        expect(screen.getByTestId('copy-table-property-value-0-1')).toHaveValue(2)
        expect(screen.getByTestId('copy-table-property-value-0-2')).toHaveValue(4)

        // A property chosen anew opens on that same free version — once the row carrying it is given up, since
        // a row does not offer what another row holds.
        await user.click(within(screen.getByTestId('copy-table-property-row-0'))
            .getByRole('button', { name: 'project:copy_table_modal.delete_property' }))
        await user.selectOptions(screen.getByTestId('copy-table-property-name-1'), 'version')
        expect(screen.getByTestId('copy-table-property-value-1-2')).toHaveValue(4)
    })

    it('keeps each property row its own when a row above it is given up', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        const lob = await screen.findByTestId('copy-table-property-row-1')

        await user.click(within(screen.getByTestId('copy-table-property-row-0'))
            .getByRole('button', { name: 'project:copy_table_modal.delete_property' }))

        // The row that held lob is the very one now first, not the one given up drawn over with lob's values.
        expect(screen.getByTestId('copy-table-property-row-0')).toBe(lob)
        expect(screen.getByTestId('copy-table-property-name-0')).toHaveValue('lob')
    })

    it('does not submit a version another version of the table already carries', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CopyTableModal />)
        await openModal()
        await screen.findByTestId('copy-table-property-row-2')
        const copyButton = screen.getByRole('button', { name: 'project:copy_table_modal.copy' })

        // The offered 1.2.4 is free, so the copy starts submittable.
        expect(copyButton).toBeEnabled()

        // 1.2.2 belongs to a version that stepped aside: two versions under one number cannot be ordered.
        await user.clear(screen.getByTestId('copy-table-property-value-0-2'))
        await user.type(screen.getByTestId('copy-table-property-value-0-2'), '2')
        expect(copyButton).toBeDisabled()

        // And so does 1.2.3, the one the source itself stands for — carrying it over is no excuse.
        await user.clear(screen.getByTestId('copy-table-property-value-0-2'))
        await user.type(screen.getByTestId('copy-table-property-value-0-2'), '3')
        expect(copyButton).toBeDisabled()
    })

    it('offers a readable version even when the one the source carries is not', async () => {
        // A table written when a shorter version was documented as valid: the copy must still be writable.
        mockGetInfo.mockResolvedValueOnce({
            name: 'Eligibility',
            kind: 'Rules',
            properties: [{ name: 'version', value: '1.0' }],
            versions: { current: '1.0', next: '0.0.1', taken: ['1.0'] },
        })
        render(<CopyTableModal />)
        await openModal()
        await screen.findByTestId('copy-table-property-row-1')

        expect(screen.getByTestId('copy-table-property-value-0-0')).toHaveValue(0)
        expect(screen.getByTestId('copy-table-property-value-0-2')).toHaveValue(1)
        expect(screen.getByRole('button', { name: 'project:copy_table_modal.copy' })).toBeEnabled()
    })
})
