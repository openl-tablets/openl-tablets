import React from 'react'
import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent, { type UserEvent } from '@testing-library/user-event'
import type { Dayjs } from 'dayjs'
import { notification } from 'antd'
import type { MockedFunction } from 'vitest'
import { readModules } from 'services/keptReads'
import { listModules } from 'services/modules'
import { getModuleSheets, getProjectProperties } from 'services/projects'
import { queryClient } from 'services/queryClient'
import { createTable, getProjectTables, getProjectTypes } from 'services/tables'
import type { CreateTableRequest, ProjectProperty, ProjectTable, ProjectType } from 'types/tables'
import { property } from '../tableModals/propertyFixture'
import { defaultModulePath } from '../tableModals/shared'
import { CreateTableModal } from './CreateTableModal'
import type { CreateTableModalDetail } from './tableDraft'
import { SIMPLE_TYPES } from './tableSkeletons'

vi.mock('services/modules', async importOriginal => ({
    ...await importOriginal<typeof import('services/modules')>(),
    listModules: vi.fn(),
}))

vi.mock('services/projects', () => ({
    getProjectProperties: vi.fn(),
    getModuleSheets: vi.fn(),
}))

vi.mock('services/tables', () => ({
    createTable: vi.fn(),
    getProjectTables: vi.fn(),
    getProjectTypes: vi.fn(),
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
    const MockSelect = ({
        id,
        value,
        options,
        onChange,
        onOpenChange,
        allowClear,
        mode,
        showSearch,
        ...props
    }: {
        id?: string
        value?: string | string[] | null
        options?: { label: React.ReactNode, value: string }[]
        onChange?: (value: string | string[]) => void
        onOpenChange?: (open: boolean) => void
        allowClear?: boolean
        mode?: 'multiple'
        showSearch?: boolean | { optionFilterProp?: string }
        'aria-label'?: string
        'data-testid'?: string
    }) => (
        <select
            aria-label={props['aria-label']}
            className={mode === 'multiple' ? 'ant-select ant-select-multiple' : 'ant-select'}
            data-mode={mode ?? 'single'}
            data-search-by={typeof showSearch === 'object' ? showSearch.optionFilterProp : undefined}
            data-searchable={String(Boolean(showSearch))}
            data-testid={props['data-testid']}
            id={id}
            multiple={mode === 'multiple'}
            // A native select shows its options as soon as it is reached, which is what the real one reports here.
            onFocus={() => onOpenChange?.(true)}
            value={value ?? ''}
            onChange={event => onChange?.(mode === 'multiple'
                ? Array.from(event.target.selectedOptions, option => option.value)
                : event.target.value)}
        >
            {allowClear || !value ? <option value="" /> : null}
            {options?.map(option => (
                <option key={option.value} value={option.value}>{option.label}</option>
            ))}
        </select>
    )
    const MockAutoComplete = ({
        id,
        value,
        options,
        onChange,
        placeholder,
        ...props
    }: {
        id?: string
        value?: string
        options?: { label?: React.ReactNode, value?: string, options?: { value: string }[] }[]
        onChange?: (value: string) => void
        placeholder?: string
        'data-testid'?: string
        'aria-label'?: string
    }) => (
        <>
            <input
                aria-label={props['aria-label']}
                data-testid={props['data-testid']}
                id={id}
                list={`${id}-options`}
                onChange={event => onChange?.(event.target.value)}
                placeholder={placeholder}
                value={value ?? ''}
            />
            <datalist data-testid={`${props['data-testid']}-options`} id={`${id}-options`}>
                {options?.flatMap(option => option.options ?? [option]).map(option => (
                    <option key={option.value} value={option.value} />
                ))}
            </datalist>
        </>
    )
    const MockSpin = ({ children }: { children?: React.ReactNode }) => <>{children}</>
    const MockTooltip = ({ children }: { children?: React.ReactNode }) => <>{children}</>
    // A real dayjs value: the editors read the day out of it and carry over the time the value they replace held.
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
        onChange,
        value,
        ...props
    }: {
        onChange?: (value: string | null) => void
        value?: string | null
        'data-testid'?: string
        'aria-label'?: string
    }) => (
        <input
            aria-label={props['aria-label']}
            data-testid={props['data-testid']}
            onChange={event => onChange?.(event.target.value || null)}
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
        Spin: MockSpin,
        Tooltip: MockTooltip,
        // The static API renders through a portal of its own and warns that it sees no theme context.
        notification: { error: vi.fn() },
    })
})

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en' } }) }
})

const field = (name: string, type: string, collection = false) => ({ name, type, collection })

const datatype = (name: string, fields: ProjectType['fields'], project = 'Project'): ProjectType =>
    ({ name, kind: 'datatype', project, fields, values: [] })

// What the compiler made of the project: a vocabulary and a datatype, each with everything it declares.
const projectTypes: ProjectType[] = [
    { name: 'Country', kind: 'vocabulary', project: 'Project', fields: [], values: ['USA', 'Canada'] },
    datatype('Customer', [field('name', 'String'), field('age', 'Integer')]),
]

// What a test can call. The signature is what a Test or Run table is generated from, so the list carries it.
const executableTables: ProjectTable[] = [{
    id: 'source-table-id',
    tableType: 'SimpleRules',
    name: 'Eligibility',
    returnType: 'Boolean',
    signature: 'Eligibility(Integer age, String country)',
}]

const projectProperties: ProjectProperty[] = [
    property({ name: 'active', displayName: 'Active', group: 'Version', type: 'boolean' }),
    property({ name: 'category', displayName: 'Category', group: 'Info' }),
    property({ name: 'scope', displayName: 'Scope' }),
    property({
        name: 'datatypePackage',
        displayName: 'Datatype Package',
        pattern: String.raw`(?!(?:enum|class)\b)[a-z]+(?:\.(?!(?:enum|class)\b)[a-z]+)*`,
    }),
    property({
        name: 'state',
        displayName: 'US States',
        group: 'Business Dimension',
        dimensional: true,
        type: 'enum',
        values: [{ code: 'AL', value: 'Alabama' }, { code: 'AK', value: 'Alaska' }],
    }),
    property({
        name: 'effectiveDate',
        displayName: 'Effective Date',
        group: 'Business Dimension',
        dimensional: true,
        type: 'date',
    }),
    property({
        name: 'country',
        displayName: 'Countries',
        group: 'Business Dimension',
        dimensional: true,
        type: 'enum',
        multiple: true,
        values: [
            { code: 'AE', value: 'United Arab Emirates' },
            { code: 'AL', value: 'Albania' },
            { code: 'AR', value: 'Argentina' },
        ],
    }),
]

const mockGetModules = listModules as MockedFunction<typeof listModules>
const mockGetTables = getProjectTables as MockedFunction<typeof getProjectTables>
const mockGetTypes = getProjectTypes as MockedFunction<typeof getProjectTypes>
const mockGetProperties = getProjectProperties as MockedFunction<typeof getProjectProperties>
const mockGetSheets = getModuleSheets as MockedFunction<typeof getModuleSheets>
const mockCreateTable = createTable as MockedFunction<typeof createTable>
const mockNotifyError = notification.error as MockedFunction<typeof notification.error>

const openModal = async (detail: Partial<CreateTableModalDetail> = {}) => {
    const onSuccess = detail.onSuccess ?? vi.fn()
    await act(async () => {
        window.dispatchEvent(new CustomEvent<CreateTableModalDetail>('openCreateTableModal', {
            detail: {
                projectId: 'project-id',
                currentModuleName: 'Main',
                ...detail,
                onSuccess,
            },
        }))
    })
    return onSuccess
}

const createButton = () => screen.getByRole('button', { name: 'project:create_table_modal.create' })
const enterTableName = (user: UserEvent, name = 'NewTable') =>
    user.type(screen.getByTestId('create-table-name'), name)

describe('CreateTableModal', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        queryClient.clear()
        mockGetModules.mockResolvedValue([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'Pricing', path: 'rules/Pricing.xlsx' },
        ])
        // The tables list is read for what a test can call; the types come whole in a request of their own.
        mockGetTables.mockResolvedValue(executableTables)
        mockGetTypes.mockResolvedValue(projectTypes)
        mockGetProperties.mockResolvedValue(projectProperties)
        mockGetSheets.mockResolvedValue(['Main', 'Rates'])
        mockCreateTable.mockResolvedValue({
            id: 'table-id',
            tableType: 'Datatype',
            kind: 'Datatype',
            name: 'NewTable',
        })
    })

    it('offers only the supported table types and renders Datatype immediately', async () => {
        render(<CreateTableModal />)
        await openModal()

        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))
        const typeSelector = screen.getByTestId('create-table-type')
        expect(within(typeSelector).getAllByRole('option').map(option => option.getAttribute('value'))).toEqual([
            'datatype',
            'vocabulary',
            'constants',
            'spreadsheet',
            'smartRules',
            'simpleRules',
            'smartLookup',
            'simpleLookup',
            'rules',
            'test',
            'run',
            'data',
            'environment',
            'properties',
            'freeForm',
        ])
        expect(screen.getByTestId('create-table-name')).toHaveValue('')
        expect(screen.getByTestId('create-table-header')).toHaveTextContent('Datatype')
        expect(screen.getByTestId('create-table-header')).not.toHaveTextContent('NewTable')
        expect(createButton()).toBeDisabled()
        expect(screen.getByTestId('create-table-extends')).toHaveValue('')
        expect(screen.getByTestId('create-table-skeleton'))
            .toHaveTextContent('TypeNameDefault ValueMandatoryDescriptionExamples')
        expect(getComputedStyle(screen.getByTestId('create-table-cell-0-1').closest('td')!).minWidth).toBe('150px')
        expect(getComputedStyle(screen.getByTestId('create-table-cell-0-2').closest('td')!).minWidth).toBe('110px')
        expect(screen.getByTestId('create-table-cell-0-3')).toHaveAttribute('type', 'checkbox')
        expect(screen.getByTestId('create-table-cell-0-3')).not.toBeChecked()
        expect(getComputedStyle(screen.getByTestId('create-table-cell-0-5').closest('td')!).minWidth).toBe('110px')
    })

    it('adds an empty row automatically and creates the edited Datatype', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        const onSuccess = await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        // The grid opens on an example row, and the row below it is already waiting.
        expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue('String')
        expect(screen.getByTestId('create-table-cell-1-0')).toBeInTheDocument()
        await user.clear(screen.getByTestId('create-table-cell-0-1'))
        await user.type(screen.getByTestId('create-table-cell-0-1'), 'customerName')
        await user.click(screen.getByTestId('create-table-cell-0-3'))
        await user.type(screen.getByTestId('create-table-cell-1-0'), 'String')
        await user.type(screen.getByTestId('create-table-cell-1-1'), 'optionalName')
        await user.clear(screen.getByTestId('create-table-name'))
        await user.type(screen.getByTestId('create-table-name'), 'Customer')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        const request = mockCreateTable.mock.calls[0]![1]
        expect(request).toMatchObject({
            moduleName: 'Main',
            // The table goes into a sheet the module already has, not into one named after itself.
            sheetName: 'Main',
            table: {
                tableType: 'RawSource',
                kind: 'Datatype',
                name: 'Customer',
            },
        })
        expect(request).not.toHaveProperty('modulePath')
        expect(request.table.source[0]).toEqual([
            { value: 'Datatype Customer', colspan: 6 },
            { value: null, covered: true },
            { value: null, covered: true },
            { value: null, covered: true },
            { value: null, covered: true },
            { value: null, covered: true },
        ])
        expect(request.table.source[1]?.map(cell => cell.value))
            .toEqual(['Type', 'Name', 'Default', 'Mandatory', 'Description', 'Example'])
        expect(request.table.source[2]?.map(cell => cell.value))
            .toEqual(['String', 'customerName', null, true, null, null])
        expect(request.table.source[3]?.map(cell => cell.value))
            .toEqual(['String', 'optionalName', null, null, null, null])
        expect(onSuccess).toHaveBeenCalledWith(expect.objectContaining({ id: 'table-id' }), 'Main')
    })

    it('keeps each grid row its own when a row is put in or taken out above it', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))
        await user.type(screen.getByTestId('create-table-cell-1-1'), 'second')
        const second = screen.getByTestId('create-table-cell-1-1').closest('tr')

        // The row that held the second field is the very one moved, not another one drawn over with its values.
        await user.click(within(screen.getByTestId('create-table-cell-0-0').closest('tr')!)
            .getByRole('button', { name: 'project:create_table_modal.delete_row' }))
        expect(screen.getByTestId('create-table-cell-0-1').closest('tr')).toBe(second)
        expect(screen.getByTestId('create-table-cell-0-1')).toHaveValue('second')

        await user.click(within(second!).getByRole('button', { name: 'project:create_table_modal.insert_row_above' }))
        expect(screen.getByTestId('create-table-cell-1-1').closest('tr')).toBe(second)
        expect(screen.getByTestId('create-table-cell-0-1')).toHaveValue('')
    })

    it('keeps each argument row its own when an argument above it is taken out', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))
        await user.selectOptions(screen.getByTestId('create-table-type'), 'smartRules')
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'Integer')
        await user.type(screen.getByTestId('create-table-argument-name-0'), 'age')
        await user.type(screen.getByTestId('create-table-argument-type-1'), 'String')
        await user.type(screen.getByTestId('create-table-argument-name-1'), 'state')
        const state = screen.getByTestId('create-table-argument-row-1')

        await user.click(within(screen.getByTestId('create-table-argument-row-0'))
            .getByRole('button', { name: 'project:create_table_modal.delete_argument' }))

        expect(screen.getByTestId('create-table-argument-row-0')).toBe(state)
        expect(screen.getByTestId('create-table-argument-name-0')).toHaveValue('state')
    })

    it('extends a Datatype from a suggested complex type only', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        const options = within(screen.getByTestId('create-table-extends-options'))
            .getAllByRole('option', { hidden: true })
            .map(option => option.getAttribute('value'))
        expect(options).toEqual(['Customer'])
        expect(options).not.toContain('Country')
        expect(options).not.toContain('SpreadsheetResult')

        await enterTableName(user)
        await user.type(screen.getByTestId('create-table-extends'), 'Customer')
        expect(screen.getByTestId('create-table-header')).toHaveTextContent('Datatype NewTable extends Customer')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source[0]?.[0]?.value)
            .toBe('Datatype NewTable extends Customer')
    })

    it('offers an empty, TRUE, or FALSE default for Boolean Datatype and Constants fields', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.clear(screen.getByTestId('create-table-cell-0-0'))
        await user.type(screen.getByTestId('create-table-cell-0-0'), 'Boolean')
        expect(within(screen.getByTestId('create-table-cell-0-2')).getAllByRole('option')
            .map(option => option.getAttribute('value'))).toEqual(['', 'TRUE', 'FALSE'])
        await user.selectOptions(screen.getByTestId('create-table-cell-0-2'), 'FALSE')

        await user.selectOptions(screen.getByTestId('create-table-type'), 'constants')
        await user.clear(screen.getByTestId('create-table-cell-0-0'))
        await user.type(screen.getByTestId('create-table-cell-0-0'), 'Boolean')
        expect(within(screen.getByTestId('create-table-cell-0-2')).getAllByRole('option')
            .map(option => option.getAttribute('value'))).toEqual(['', 'TRUE', 'FALSE'])
        await user.selectOptions(screen.getByTestId('create-table-cell-0-2'), 'FALSE')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value))).toEqual([
            ['Constants', null, null],
            ['Boolean', 'CONSTANT1', 'FALSE'],
        ])
    })

    it('restricts Vocabulary values to the selected Base Type', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'vocabulary')
        const baseType = screen.getByTestId('create-table-vocabulary-type')
        expect(within(baseType).getAllByRole('option').map(option => option.getAttribute('value')))
            .toEqual(SIMPLE_TYPES)
        await user.selectOptions(baseType, 'Boolean')

        const value = screen.getByTestId('create-table-cell-0-0')
        expect(value).toHaveValue('TRUE')
        expect(within(value).getAllByRole('option').map(option => option.getAttribute('value')))
            .toEqual(['', 'TRUE', 'FALSE'])
    })

    it('builds Smart Rules columns from input arguments and result type', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'smartRules')
        expect(getComputedStyle(screen.getByTestId('create-table-result-type-row')).gridTemplateColumns)
            .toBe(getComputedStyle(screen.getByTestId('create-table-argument-row-0')).gridTemplateColumns)
        await user.clear(screen.getByTestId('create-table-result-type'))
        await user.type(screen.getByTestId('create-table-result-type'), 'Integer')
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'Integer')
        await user.type(screen.getByTestId('create-table-argument-name-0'), 'age')

        expect(screen.getByTestId('create-table-argument-type-1')).toBeInTheDocument()
        expect(screen.getByTestId('create-table-header'))
            .toHaveTextContent('SmartRules Integer NewTable(Integer age)')
        expect(screen.getByTestId('create-table-skeleton')).toHaveTextContent('ageOutput')

        await user.clear(screen.getByTestId('create-table-result-type'))
        await user.type(screen.getByTestId('create-table-result-type'), 'Customer')
        expect(screen.getByTestId('create-table-cell-0-2')).toBeInTheDocument()

        await user.type(screen.getByTestId('create-table-cell-0-0'), '18')
        expect(screen.getByTestId('create-table-cell-1-0')).toBeInTheDocument()
    })

    it('offers the values of a vocabulary a complete Smart Rules argument changes to', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'smartRules')
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'String')
        await user.type(screen.getByTestId('create-table-argument-name-0'), 'country')
        await user.clear(screen.getByTestId('create-table-argument-type-0'))
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'Country')

        const country = screen.getByTestId('create-table-cell-0-0')
        expect(within(country).getAllByRole('option').map(option => option.getAttribute('value')))
            .toEqual(['', 'USA', 'Canada'])
        // The untouched example takes a value of the new type.
        expect(country).toHaveValue('USA')
        expect(createButton()).toBeEnabled()
    })
    it('offers the values of a vocabulary selected as the Rules result type', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'rules')
        await user.clear(screen.getByTestId('create-table-result-type'))
        await user.type(screen.getByTestId('create-table-result-type'), 'Country')

        expect(within(screen.getByTestId('create-table-cell-0-1')).getAllByRole('option')
            .map(option => option.getAttribute('value')))
            .toEqual(['', 'USA', 'Canada'])
        expect(createButton()).toBeDisabled()
    })
    it('does not submit stale cells hidden by a free-text result type', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'smartRules')
        await user.clear(screen.getByTestId('create-table-result-type'))
        await user.type(screen.getByTestId('create-table-result-type'), 'Customer')
        expect(await screen.findByTestId('create-table-cell-0-1')).toBeInTheDocument()
        await user.type(screen.getByTestId('create-table-cell-0-0'), 'Mine')

        await user.clear(screen.getByTestId('create-table-result-type'))
        await user.type(screen.getByTestId('create-table-result-type'), 'ExternalResult')
        expect(screen.queryByTestId('create-table-cell-0-1')).not.toBeInTheDocument()
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value))).toEqual([
            ['SmartRules ExternalResult NewTable()'],
            ['Output'],
            ['Text1Mine'],
        ])
    })
    // The value of the previous type does not compile, or keeps Create disabled. See EPBDS-17593.
    it.each(['rules', 'simpleRules', 'simpleLookup'])(
        'lets the untouched example of a %s table follow the Result Type', async preset => {
            const user = userEvent.setup({ delay: null })
            render(<CreateTableModal />)
            await openModal()
            await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

            await enterTableName(user)
            await user.selectOptions(screen.getByTestId('create-table-type'), preset)
            await user.type(screen.getByTestId('create-table-argument-type-0'), 'String')
            await user.type(screen.getByTestId('create-table-argument-name-0'), 'code')
            const output = () => screen.getByTestId('create-table-cell-0-1')
            expect(output()).toHaveValue('TRUE')

            await user.clear(screen.getByTestId('create-table-result-type'))
            await user.type(screen.getByTestId('create-table-result-type'), 'Integer')
            expect(output()).toHaveValue(1)
            expect(createButton()).toBeEnabled()

            await user.type(screen.getByTestId('create-table-result-type'), '[[]')
            expect(output()).toHaveValue('')
            expect(createButton()).toBeEnabled()
        }
    )
    it('keeps the values the author entered when the Result Type changes', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'rules')
        await user.selectOptions(screen.getByTestId('create-table-cell-0-1'), 'FALSE')
        await user.clear(screen.getByTestId('create-table-result-type'))
        await user.type(screen.getByTestId('create-table-result-type'), 'String')

        expect(screen.getByTestId('create-table-cell-0-1')).toHaveValue('FALSE')
    })

    it('spreads Lookup arguments over both axes and merges the corner they meet in', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'simpleLookup')
        await user.clear(screen.getByTestId('create-table-result-type'))
        await user.type(screen.getByTestId('create-table-result-type'), 'Integer')
        for (const [index, name] of ['make', 'year', 'area'].entries()) {
            await user.type(screen.getByTestId(`create-table-argument-type-${index}`), 'String')
            await user.type(screen.getByTestId(`create-table-argument-name-${index}`), name)
        }

        // Three arguments: the leading one titles the single key column, the other two take a row across the top.
        expect(within(screen.getByTestId('create-table-skeleton')).getByText('make'))
            .toHaveAttribute('rowspan', '2')
        expect(screen.queryByTestId('create-table-cell-0-0')).not.toBeInTheDocument()
        for (const [testid, value] of [
            ['create-table-cell-0-1', '2024'],
            ['create-table-cell-1-1', 'North'],
            ['create-table-cell-2-0', 'Audi'],
            ['create-table-cell-2-1', '10'],
        ]) {
            await user.clear(screen.getByTestId(testid!))
            await user.type(screen.getByTestId(testid!), value!)
        }

        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source).toEqual([
            [
                { value: 'SimpleLookup Integer NewTable(String make, String year, String area)', colspan: 2 },
                { value: null, covered: true }
            ],
            // The title is merged down the whole band, which is how OpenL counts the arguments across the top.
            [{ value: 'make', rowspan: 2 }, { value: '2024' }],
            [{ value: null, covered: true }, { value: 'North' }],
            [{ value: 'Audi' }, { value: '10' }],
        ])
    })

    // A greyed-out button with a dozen fields above it leaves the author guessing which one it means.
    it('names the reason while Create is unavailable, and drops it once it is not', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        // Nothing typed yet: the name is what stands between the author and the table.
        expect(createButton()).toBeDisabled()
        expect(screen.getByTestId('create-table-blocked'))
            .toHaveTextContent('project:create_table_modal.blocked.table_name')

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'simpleRules')

        // The signature is next, and it is named as soon as it is what blocks.
        await user.clear(screen.getByTestId('create-table-result-type'))
        await waitFor(() => expect(screen.getByTestId('create-table-blocked'))
            .toHaveTextContent('project:create_table_modal.blocked.result_type'))

        await user.type(screen.getByTestId('create-table-result-type'), 'Integer')

        // A type with no name beside it is not an argument yet, and the dialog says which half is missing.
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'String')
        await waitFor(() => expect(screen.getByTestId('create-table-blocked'))
            .toHaveTextContent('project:create_table_modal.blocked.partial_argument'))

        await user.type(screen.getByTestId('create-table-argument-name-0'), 'a')
        await waitFor(() => expect(createButton()).toBeEnabled())
        expect(screen.queryByTestId('create-table-blocked')).not.toBeInTheDocument()
    })

    // What reaches the server is the shape OpenL reads back: no title row, every row a rule from the first.
    it('submits a one-argument Lookup without a row of column titles', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'simpleLookup')
        await user.clear(screen.getByTestId('create-table-result-type'))
        await user.type(screen.getByTestId('create-table-result-type'), 'Integer')
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'String')
        await user.type(screen.getByTestId('create-table-argument-name-0'), 'dd')

        for (const [testid, value] of [['create-table-cell-0-0', 'Text1'], ['create-table-cell-0-1', '1']]) {
            await user.clear(screen.getByTestId(testid!))
            await user.type(screen.getByTestId(testid!), value!)
        }
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source).toEqual([
            [{ value: 'SimpleLookup Integer NewTable(String dd)', colspan: 2 }, { value: null, covered: true }],
            [{ value: 'Text1' }, { value: '1' }],
        ])
    })

    // The row of values is there, so asking for one would send the author to the wrong place.
    it('names the empty top row of a Lookup whose argument across the top has no example value', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'smartLookup')
        for (const [index, [type, name]] of [['String', 'code'], ['int', 'age']].entries()) {
            await user.type(screen.getByTestId(`create-table-argument-type-${index}`), type!)
            await user.type(screen.getByTestId(`create-table-argument-name-${index}`), name!)
        }

        expect(screen.getByTestId('create-table-cell-0-1')).toHaveValue('')
        expect(screen.getByTestId('create-table-cell-1-0')).toHaveValue('Text1')
        expect(createButton()).toBeDisabled()
        expect(screen.getByTestId('create-table-blocked'))
            .toHaveTextContent('project:create_table_modal.blocked.lookup_top_rows')

        await user.type(screen.getByTestId('create-table-cell-0-1'), '18')
        expect(createButton()).toBeEnabled()
    })

    // A lookup looks its result up by its arguments; with none there is nothing to look up by at all.
    it('refuses a Lookup with no arguments, and says so', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'simpleLookup')

        expect(createButton()).toBeDisabled()
        await waitFor(() => expect(screen.getByTestId('create-table-blocked'))
            .toHaveTextContent('project:create_table_modal.blocked.lookup_arguments'))

        await user.type(screen.getByTestId('create-table-argument-type-0'), 'String')
        await user.type(screen.getByTestId('create-table-argument-name-0'), 'a')
        await waitFor(() => expect(createButton()).toBeEnabled())
    })

    it('refuses a Lookup whose band has nothing to look up by', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'simpleLookup')
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'String')
        await user.type(screen.getByTestId('create-table-argument-name-0'), 'make')

        // A second argument spreads the table over both axes, and the band appears with it.
        await user.type(screen.getByTestId('create-table-argument-type-1'), 'String')
        await user.type(screen.getByTestId('create-table-argument-name-1'), 'year')
        expect(createButton()).toBeEnabled()

        // Nothing across the top: the row would be dropped as blank and shorten the merged corner.
        await user.clear(screen.getByTestId('create-table-cell-0-1'))
        expect(createButton()).toBeDisabled()
        await user.type(screen.getByTestId('create-table-cell-0-1'), '2024')
        expect(createButton()).toBeEnabled()

        // Values across the top, but nothing to look them up by.
        await user.clear(screen.getByTestId('create-table-cell-1-0'))
        await user.selectOptions(screen.getByTestId('create-table-cell-1-1'), '')
        expect(createButton()).toBeDisabled()
    })

    it('builds a Data table on the fields of its datatype without asking the server again', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'data')

        expect(screen.getByTestId('create-table-skeleton')).toHaveTextContent('NameAge')
        // The types came whole when the dialog opened; nothing else describes them.
        expect(mockGetTypes).toHaveBeenCalledTimes(1)
        expect(mockGetTables).not.toHaveBeenCalled()
    })
    it('sizes a Data table to the datatype picked for it', async () => {
        mockGetTypes.mockResolvedValue([...projectTypes, datatype('Policy', [field('approved', 'Boolean')])])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'data')
        await user.selectOptions(screen.getByTestId('create-table-datatype'), 'Policy')

        expect(screen.getByTestId('create-table-skeleton')).toHaveTextContent('Approved')
        expect(screen.getByTestId('create-table-skeleton')).not.toHaveTextContent('Name')
        await user.selectOptions(screen.getByTestId('create-table-cell-0-0'), 'FALSE')
        expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue('FALSE')
    })
    it('fills a Data table with example values of whichever datatype is picked for it', async () => {
        mockGetTypes.mockResolvedValue([...projectTypes, datatype('Policy', [field('approved', 'Boolean')])])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'data')
        const datatypeName = screen.getByTestId<HTMLSelectElement>('create-table-datatype').value
        const firstRow = () => Array.from({ length: 2 }, (_, column) =>
            screen.getByTestId<HTMLInputElement>(`create-table-cell-0-${column}`).value)
        const example = firstRow()
        expect(example.every(value => value !== '')).toBe(true)

        await user.selectOptions(screen.getByTestId('create-table-datatype'), 'Policy')
        expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue('TRUE')

        // Back on the first datatype, its example comes back rather than an empty row.
        await user.selectOptions(screen.getByTestId('create-table-datatype'), datatypeName)
        expect(firstRow()).toEqual(example)
    })
    // A made-up reference to a row of a Data table does not compile. See EPBDS-17589.
    it('creates an untouched Data table with the cells of datatypes and arrays empty', async () => {
        mockGetTypes.mockResolvedValue([
            ...projectTypes,
            datatype('Policy', [field('number', 'String'), field('holder', 'Customer'), field('claims', 'Claim[]')]),
        ])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'data')
        await user.selectOptions(screen.getByTestId('create-table-datatype'), 'Policy')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value))).toEqual([
            ['Data Policy NewTable', null, null],
            ['number', 'holder', 'claims'],
            ['Number', 'Holder', 'Claims'],
            ['Text1', null, null],
        ])
    })
    it('creates an untouched Test table that has no example value to show', async () => {
        mockGetTables.mockResolvedValue([{
            id: 'calc-id',
            tableType: 'Spreadsheet',
            name: 'calc',
            returnType: 'SpreadsheetResult',
            signature: 'calc()',
        }])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal({ sourceTableId: 'calc-id' })
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('test'))

        expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue('')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value))).toEqual([
            ['Test calc calcTest'],
            ['_res_'],
            ['Result'],
        ])
    })
    it('lets a Spreadsheet name its own columns and add more of them', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'spreadsheet')

        // The column names are the first row of the table, so they are cells the author writes, not fixed titles.
        expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue('Steps')
        expect(screen.getByTestId('create-table-cell-0-1')).toHaveValue('Formula')
        await user.type(screen.getByTestId('create-table-cell-0-2'), 'Comment')
        expect(screen.getByTestId('create-table-cell-0-3')).toBeInTheDocument()

        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value))).toEqual([
            ['Spreadsheet SpreadsheetResult NewTable()', null, null],
            ['Steps', 'Formula', 'Comment'],
            ['Step1', '= 1', null],
        ])
    })

    it('adds a Free Form column automatically and allows explicit column insertion', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'freeForm')
        await user.clear(screen.getByTestId('create-table-cell-0-0'))
        await user.type(screen.getByTestId('create-table-cell-0-0'), 'A')

        expect(screen.getByTestId('create-table-cell-0-2')).toBeInTheDocument()
        await user.click(screen.getAllByRole('button', {
            name: 'project:create_table_modal.insert_column_right',
        })[0]!)
        expect(screen.getByTestId('create-table-cell-0-3')).toBeInTheDocument()
    })

    it('writes a Free Form table exactly as it stands, with no header of its own', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'freeForm')

        // A plain grid: no header cell, no name, and the columns named the way a sheet names them.
        expect(screen.queryByTestId('create-table-header')).not.toBeInTheDocument()
        expect(screen.queryByTestId('create-table-name')).not.toBeInTheDocument()
        const skeleton = screen.getByTestId('create-table-skeleton')
        expect(within(skeleton).getByText('A')).toBeInTheDocument()
        expect(within(skeleton).getByText('B')).toBeInTheDocument()
        expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue('Cell 1')
        expect(createButton()).toBeEnabled()

        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table).toMatchObject({
            tableType: 'RawSource',
            kind: 'Other',
            // OpenL names an unrecognized table after its first cell, so that is the name it is created under.
            name: 'Cell 1',
        })
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value)))
            .toEqual([['Cell 1', 'Cell 2']])
    })

    it('refuses a Free Form table whose first cell is blank', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'freeForm')
        // OpenL reads a table from its first cell; blank, there is nothing to read.
        await user.clear(screen.getByTestId('create-table-cell-0-0'))

        expect(createButton()).toBeDisabled()
    })

    it('opens Create Test with columns generated from the selected executable table', async () => {
        render(<CreateTableModal />)

        await openModal({ sourceTableId: 'source-table-id' })

        // A Test table opens named the way OpenL would name it, and the author is free to rename it.
        await waitFor(() => expect(screen.getByTestId('create-table-header'))
            .toHaveTextContent('Test Eligibility EligibilityTest'))
        expect(screen.getByTestId('create-table-name')).toHaveValue('EligibilityTest')
        expect(screen.getByTestId('create-table-type')).toHaveValue('test')
        // One column per argument the tested table declares, then the one its result is compared against.
        expect(screen.getByTestId('create-table-skeleton')).toHaveTextContent('AgeCountryResult')
        expect(screen.getByTestId('create-table-cell-0-2')).toBeInTheDocument()
        // Each of them opens on a value of its own type, the result included.
        expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue(1)
        expect(screen.getByTestId('create-table-cell-0-1')).toHaveValue('Text1')
        expect(screen.getByTestId('create-table-cell-0-2')).toHaveValue('TRUE')
    })

    it('renders and writes Test tables in vertical format when Transposed is selected', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal({ sourceTableId: 'source-table-id' })
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('test'))

        await user.click(screen.getByTestId('create-table-transposed'))

        const skeleton = screen.getByTestId('create-table-skeleton')
        expect(skeleton).toHaveTextContent('project:create_table_modal.field')
        expect(skeleton).toHaveTextContent('ageAge')
        expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue(1)
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value))).toEqual([
            ['Test Eligibility EligibilityTest', null, null],
            ['age', 'Age', '1'],
            ['country', 'Country', 'Text1'],
            ['_res_', 'Result', 'TRUE'],
        ])
    })

    it('keeps each record of a transposed table its own when a record is put in before it', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal({ sourceTableId: 'source-table-id' })
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('test'))
        await user.click(screen.getByTestId('create-table-transposed'))
        const first = screen.getByTestId('create-table-cell-0-0').closest('td')

        await user.click(screen.getAllByRole('button', { name: 'project:create_table_modal.insert_record_before' })[0]!)

        // The record put in takes a column of its own; the one that was first keeps its cells, now second.
        expect(screen.getByTestId('create-table-cell-1-0').closest('td')).toBe(first)
        expect(screen.getByTestId('create-table-cell-1-0')).toHaveValue(1)
    })

    it('opens a vocabulary column on a value that vocabulary accepts', async () => {
        mockGetTables.mockResolvedValue([{
            id: 'rate-id',
            tableType: 'SimpleRules',
            name: 'Rate',
            returnType: 'Double',
            signature: 'Rate(Country origin)',
        }])
        render(<CreateTableModal />)

        await openModal({ sourceTableId: 'rate-id' })

        // A vocabulary declares values rather than fields, so its column is one cell — holding one of those values.
        await waitFor(() => expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue('USA'))
        expect(screen.getByTestId('create-table-skeleton')).toHaveTextContent('OriginResult')
    })

    it('opens a Test table on the columns a datatype argument expands into', async () => {
        mockGetTables.mockResolvedValue([{
            id: 'premium-id',
            tableType: 'SimpleRules',
            name: 'Premium',
            returnType: 'Double',
            signature: 'Premium(Customer customer)',
        }])
        render(<CreateTableModal />)

        await openModal({ sourceTableId: 'premium-id' })

        // A datatype argument is opened into one column per field, addressed by the path OpenL reads it back with.
        await waitFor(() => expect(screen.getByTestId('create-table-skeleton'))
            .toHaveTextContent('Customer NameCustomer AgeResult'))
        expect(screen.getByTestId('create-table-cell-0-0')).toHaveValue('Text1')
        expect(screen.getByTestId('create-table-cell-0-1')).toHaveValue(1)
        expect(screen.getByTestId('create-table-cell-0-2')).toHaveValue(1)
    })

    it('opens a Test table on the fields of a datatype a dependency declares, nested ones included', async () => {
        // `Policy` and the `Address` it nests come from a project this one depends on; the inherited `id` comes
        // first, as the compiler resolved it.
        mockGetTypes.mockResolvedValue([
            ...projectTypes,
            datatype('Address', [field('zip', 'Integer')], 'Provider'),
            datatype('Policy', [field('id', 'String'), field('address', 'Address'), field('drivers', 'Customer[]', true)],
                'Provider'),
        ])
        mockGetTables.mockResolvedValue([{
            id: 'quote-id',
            tableType: 'SimpleRules',
            name: 'Quote',
            returnType: 'Double',
            signature: 'Quote(Policy policy)',
        }])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)

        await openModal({ sourceTableId: 'quote-id' })

        // A collection stays one column, filled from several rows of the same test case.
        await waitFor(() => expect(screen.getByTestId('create-table-skeleton'))
            .toHaveTextContent('Policy IdPolicy Address ZipPolicy DriversResult'))
        // A type of a dependency is offered beside the project's own.
        await user.selectOptions(screen.getByTestId('create-table-type'), 'data')
        expect(within(screen.getByTestId('create-table-datatype')).getAllByRole('option')
            .map(option => option.textContent).filter(Boolean))
            .toEqual(['Customer', 'Address', 'Policy'])
        expect(mockGetTypes).toHaveBeenCalledTimes(1)
    })
    it('lists the modules the editor read on the branch without asking for them again', async () => {
        await readModules('project-id', 'main')
        render(<CreateTableModal />)
        await openModal({ branch: 'main', currentModuleName: 'Pricing' })

        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Pricing'))
        expect(mockGetModules).toHaveBeenCalledTimes(1)
    })

    it('creates the first module when the project has no modules', async () => {
        mockGetModules.mockResolvedValueOnce([])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()

        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue(''))
        await enterTableName(user)
        await user.type(screen.getByTestId('create-table-module'), 'Pricing')

        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1]).toMatchObject({
            moduleName: 'Pricing',
            modulePath: defaultModulePath('Pricing'),
        } satisfies Partial<CreateTableRequest>)
    })

    it('creates a module of Markdown files from the arrow of the Create button', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))
        await enterTableName(user)
        await user.clear(screen.getByTestId('create-table-module'))
        await user.type(screen.getByTestId('create-table-module'), 'Greetings')
        await user.clear(screen.getByTestId('create-table-sheet'))
        await user.type(screen.getByTestId('create-table-sheet'), 'rates')

        await user.click(screen.getByTestId('create-table-more'))
        await user.click(await screen.findByTestId('create-table-markdown'))

        // The sheet is the folder of the file in the module
        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1]).toMatchObject({
            moduleName: 'Greetings',
            sheetName: 'rates',
            modulePath: 'rules/Greetings',
        } satisfies Partial<CreateTableRequest>)
    })

    it('writes into a folder of Markdown files, its sheets being its folders', async () => {
        mockGetModules.mockResolvedValueOnce([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'Greetings', path: 'rules/Greetings' },
        ])
        mockGetSheets.mockResolvedValue(['Greetings', 'rates'])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal({ currentModuleName: 'Greetings' })

        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Greetings'))
        expect(screen.getByTestId('create-table-sheet')).toHaveValue('Greetings')
        // The module is there already: its format is its own, which the button names
        await enterTableName(user)
        expect(screen.queryByTestId('create-table-more')).toBeNull()
        await user.click(screen.getByRole('button', { name: 'project:create_table_modal.create_markdown' }))
        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1]).toMatchObject({ moduleName: 'Greetings', sheetName: 'Greetings' })
        expect(mockCreateTable.mock.calls[0]![1]).not.toHaveProperty('modulePath')
    })

    it('keeps the modal open when creation fails', async () => {
        mockCreateTable.mockResolvedValueOnce(null)
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        const onSuccess = await openModal()
        await enterTableName(user)
        await waitFor(() => expect(createButton()).toBeEnabled())

        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(screen.getByRole('dialog')).toBeInTheDocument()
        expect(onSuccess).not.toHaveBeenCalled()
    })

    it('never submits a blank row, which the write API rejects', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await enterTableName(user)
        await user.type(screen.getByTestId('create-table-cell-0-0'), 'String')
        await user.type(screen.getByTestId('create-table-cell-0-1'), 'name')
        // The editor keeps an empty row below the last filled one; it must not reach the server.
        expect(screen.getByTestId('create-table-cell-1-0')).toBeInTheDocument()
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        const source = mockCreateTable.mock.calls[0]![1].table.source
        expect(source).toHaveLength(3)
        expect(source.every(row => row.some(cell => cell.value !== null || cell.covered))).toBe(true)
    })

    it('seeds a Properties table with the scope OpenL requires', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'properties')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value))).toEqual([
            ['Properties', null],
            ['scope', 'Module'],
        ])
    })

    it('keeps a cell value the suggestion list does not offer', async () => {
        // The dropdowns are a shortcut, not a whitelist: a restricting Select would discard this value silently.
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'properties')
        await user.type(screen.getByTestId('create-table-cell-1-0'), 'myCustomProperty')
        await user.type(screen.getByTestId('create-table-cell-1-1'), 'on')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value))).toEqual([
            ['Properties', null],
            ['scope', 'Module'],
            ['myCustomProperty', 'on'],
        ])
    })

    it('writes no property value its property does not accept', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'properties')
        await user.type(screen.getByTestId('create-table-cell-1-0'), 'datatypePackage')
        const value = screen.getByTestId('create-table-cell-1-1')
        await user.type(value, 'org.enum.beans')

        expect(value).toHaveClass('ant-input-status-error')
        expect(createButton()).toBeDisabled()
        expect(screen.getByTestId('create-table-blocked'))
            .toHaveTextContent('project:create_table_modal.blocked.property_values')

        await user.clear(value)
        await user.type(value, 'org.enumeration')
        await waitFor(() => expect(createButton()).toBeEnabled())
        expect(value).not.toHaveClass('ant-input-status-error')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source[2]?.map(cell => cell.value))
            .toEqual(['datatypePackage', 'org.enumeration'])
    })

    it('uses typed property editors and writes enum codes in a Properties table', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'properties')
        await user.type(screen.getByTestId('create-table-cell-1-0'), 'state')
        const enumValue = screen.getByTestId('create-table-cell-1-1')
        expect(enumValue).toHaveAttribute('data-searchable', 'false')
        expect(within(enumValue).getByRole('option', { name: 'Alabama' })).toHaveValue('AL')
        await user.selectOptions(enumValue, 'AL')
        await user.type(screen.getByTestId('create-table-cell-2-0'), 'effectiveDate')
        const dateValue = screen.getByTestId('create-table-cell-2-1')
        expect(dateValue).toHaveAttribute('type', 'date')
        await user.type(dateValue, '2026-01-02')
        await user.type(screen.getByTestId('create-table-cell-3-0'), 'active')
        const checkbox = screen.getByTestId('create-table-cell-3-1')
        expect(checkbox).toHaveAttribute('type', 'checkbox')
        expect(getComputedStyle(screen.getByTestId('create-table-cell-3-1-wrapper')).paddingLeft).toBe('8px')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source[2]?.map(cell => cell.value)).toEqual(['state', 'AL'])
        expect(mockCreateTable.mock.calls[0]![1].table.source[3]?.map(cell => cell.value))
            .toEqual(['effectiveDate', '2026-01-02'])
    })

    it('wraps multiple property values in a bounded column', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'properties')
        await user.type(screen.getByTestId('create-table-cell-1-0'), 'country')

        const value = screen.getByTestId('create-table-cell-1-1')
        const valueCell = value.closest('td')
        expect(value).toHaveAccessibleName('project:create_table_modal.cell')
        expect(value).toHaveAttribute('data-mode', 'multiple')
        expect(getComputedStyle(valueCell!)).toMatchObject({
            minWidth: '320px',
            maxWidth: '480px',
        })
        expect(getComputedStyle(value).height).toBe('auto')
    })

    it('omits a named wildcard declaration, which resolves to no module', async () => {
        mockGetModules.mockResolvedValueOnce([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'Pricing', path: 'rules/Pricing.xlsx' },
        ])
        render(<CreateTableModal />)
        await openModal()

        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))
        // A datalist is invisible by design, so its entries are read as hidden.
        const options = within(screen.getByTestId('create-table-module-options'))
            .getAllByRole('option', { hidden: true })
        expect(options.map(option => option.getAttribute('value'))).not.toContain('All')
        expect(options.map(option => option.getAttribute('value'))).toContain('Pricing')
    })

    it('defaults to the first declared module, the one the options were loaded from', async () => {
        // The backend resolves an omitted module to the first the descriptor declares, so an alphabetical default
        // would describe a different module than the one whose types are offered.
        mockGetModules.mockResolvedValueOnce([
            { name: 'Policy', path: 'rules/Policy.xlsx' },
            { name: 'Auto', path: 'rules/Auto.xlsx' },
        ])
        render(<CreateTableModal />)
        await openModal({ currentModuleName: '' })

        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Policy'))
        expect(mockGetSheets).toHaveBeenCalledWith('project-id', 'Policy')
    })

    it('puts a Test table in the tests folder and picks a tests module', async () => {
        mockGetModules.mockResolvedValueOnce([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'AutoPolicyTests', path: 'tests/AutoPolicyTests.xlsx' },
        ])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'test')

        // A Test table belongs with the project's tests, so the destination follows the table type.
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('AutoPolicyTests'))
    })

    it('defaults a new module for a Test table to the tests folder', async () => {
        expect(defaultModulePath('Regression', 'Test')).toBe('tests/Regression.xlsx')
        expect(defaultModulePath('Regression', 'Run')).toBe('tests/Regression.xlsx')
        expect(defaultModulePath('Pricing', 'Datatype')).toBe('rules/Pricing.xlsx')
    })

    it('lists the sheets of the module that is selected', async () => {
        mockGetModules.mockResolvedValueOnce([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'Other', path: 'rules/Other.xlsx' },
        ])
        mockGetSheets.mockImplementation(async (_projectId, moduleName) =>
            moduleName === 'Other' ? ['Rates', 'Factors'] : ['Main'])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-sheet')).toHaveValue('Main'))

        await user.clear(screen.getByTestId('create-table-module'))
        await user.type(screen.getByTestId('create-table-module'), 'Other')

        // The sheets belong to the module: both the suggestions and the sheet chosen follow it.
        await waitFor(() => expect(screen.getByTestId('create-table-sheet')).toHaveValue('Rates'))
        const sheets = within(screen.getByTestId('create-table-sheet-options'))
            .getAllByRole('option', { hidden: true })
        expect(sheets.map(option => option.getAttribute('value'))).toEqual(['Rates', 'Factors'])
    })

    it('suggests the sheets the module already has and takes a new one', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await enterTableName(user)
        await user.clear(screen.getByTestId('create-table-sheet'))
        await user.type(screen.getByTestId('create-table-sheet'), 'Rates')
        expect(screen.getByTestId('create-table-sheet')).toHaveValue('Rates')

        // The list is a shortcut, not a whitelist: a sheet that does not exist yet is accepted.
        await user.clear(screen.getByTestId('create-table-sheet'))
        await user.type(screen.getByTestId('create-table-sheet'), 'BrandNewSheet')
        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].sheetName).toBe('BrandNewSheet')
    })

    it('keeps the tested table when the destination module changes', async () => {
        mockGetModules.mockResolvedValueOnce([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'Other', path: 'rules/Other.xlsx' },
        ])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'test')
        await waitFor(() => expect(screen.getByTestId('create-table-target')).toHaveValue('source-table-id'))

        // The module is only where the test is written; it must not disturb the table under test.
        await user.clear(screen.getByTestId('create-table-module'))
        await user.type(screen.getByTestId('create-table-module'), 'Other')

        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Other'))
        expect(screen.getByTestId('create-table-target')).toHaveValue('source-table-id')
        expect(screen.getByTestId('create-table-header')).toHaveTextContent('Test Eligibility EligibilityTest')
    })

    it('refuses a table name that is not a legal OpenL identifier', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.clear(screen.getByTestId('create-table-name'))
        await user.type(screen.getByTestId('create-table-name'), 'New Table')
        expect(createButton()).toBeDisabled()

        await user.clear(screen.getByTestId('create-table-name'))
        await user.type(screen.getByTestId('create-table-name'), 'NewTable')
        expect(createButton()).toBeEnabled()
    })

    it('keeps Create enabled for a long name, clipping the mirrored sheet to Excel\'s limit', async () => {
        mockGetModules.mockResolvedValueOnce([])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue(''))

        // A name past the 31-character worksheet limit is still a table OpenL compiles; only the sheet must be clipped.
        const longName = 'N'.repeat(40)
        await user.type(screen.getByTestId('create-table-name'), longName)
        await user.type(screen.getByTestId('create-table-module'), 'Pricing')

        expect(screen.getByTestId('create-table-name')).toHaveValue(longName)
        expect(screen.getByTestId('create-table-sheet')).toHaveValue('N'.repeat(31))
        expect(createButton()).toBeEnabled()

        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].sheetName).toBe('N'.repeat(31))
    })

    it('requires a name for a Test table too', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal({ sourceTableId: 'source-table-id' })
        await waitFor(() => expect(screen.getByTestId('create-table-name')).toHaveValue('EligibilityTest'))

        await user.clear(screen.getByTestId('create-table-name'))

        expect(createButton()).toBeDisabled()
    })

    it('refuses an argument name OpenL cannot bind as a parameter', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await enterTableName(user)
        await user.selectOptions(screen.getByTestId('create-table-type'), 'smartRules')
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'Integer')
        await user.type(screen.getByTestId('create-table-argument-name-0'), '9 age')

        expect(createButton()).toBeDisabled()

        await user.clear(screen.getByTestId('create-table-argument-name-0'))
        await user.type(screen.getByTestId('create-table-argument-name-0'), 'age')

        expect(createButton()).toBeEnabled()
    })

    it('refuses two arguments sharing a name, which no signature can declare', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'smartRules')
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'Integer')
        await user.type(screen.getByTestId('create-table-argument-name-0'), 'age')
        await user.type(screen.getByTestId('create-table-argument-type-1'), 'String')
        await user.type(screen.getByTestId('create-table-argument-name-1'), 'age')

        expect(createButton()).toBeDisabled()
    })

    it('keeps the entered values when a Lookup argument is renamed', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'simpleLookup')
        await user.clear(screen.getByTestId('create-table-result-type'))
        await user.type(screen.getByTestId('create-table-result-type'), 'String')
        for (const [index, name] of ['make', 'year'].entries()) {
            await user.type(screen.getByTestId(`create-table-argument-type-${index}`), 'String')
            await user.type(screen.getByTestId(`create-table-argument-name-${index}`), name)
        }
        const filled = screen.getByTestId('create-table-cell-1-1')
        await user.clear(filled)
        await user.type(filled, 'Audi')

        // Renaming an argument leaves the shape of the lookup untouched, so the matrix stays as it was typed.
        await user.type(screen.getByTestId('create-table-argument-name-1'), 's')

        expect(screen.getByTestId('create-table-cell-1-1')).toHaveValue('Audi')
    })

    it('reads the callable tables only when a table that exercises one is asked for', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        // Opening asks for the types every table type offers, and for nothing only a test would need.
        expect(mockGetTypes).toHaveBeenCalledWith('project-id')
        expect(mockGetTables).not.toHaveBeenCalled()

        await user.selectOptions(screen.getByTestId('create-table-type'), 'test')

        await waitFor(() => expect(screen.getByTestId('create-table-target')).toHaveValue('source-table-id'))
        expect(mockGetTables).toHaveBeenLastCalledWith(
            'project-id',
            ['Rules', 'Spreadsheet', 'Method', 'TBasic', 'Column Match']
        )
        expect(mockGetTables).toHaveBeenCalledTimes(1)
    })

    it('asks for the callable tables again after the list failed to load', async () => {
        mockGetTables.mockRejectedValue(new Error('compilation failed'))
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'test')

        await waitFor(() => expect(mockNotifyError).toHaveBeenCalledWith(expect.objectContaining({
            title: 'project:create_table_modal.options_load_failed',
        })))
        // Nothing to write a test against, so the table cannot be created — and the dialog stays open to say so.
        expect(createButton()).toBeDisabled()

        // A failure is not an answer: choosing the type again asks once more.
        await user.selectOptions(screen.getByTestId('create-table-type'), 'datatype')
        await user.selectOptions(screen.getByTestId('create-table-type'), 'test')

        await waitFor(() => expect(mockGetTables).toHaveBeenCalledTimes(2))
    })

    it('names the sheet after the tested table when the sheets are read once more as Create Test opens', async () => {
        // The sheets read with the rest of the dialog fail, so the module is read again on its own.
        mockGetSheets.mockRejectedValueOnce(new Error('busy')).mockResolvedValueOnce(['Main', 'Rates'])
        render(<CreateTableModal />)
        await openModal({ sourceTableId: 'source-table-id' })
        await waitFor(() => expect(mockGetSheets).toHaveBeenCalledTimes(2))

        await waitFor(() => expect(screen.getByTestId('create-table-sheet')).toHaveValue('Eligibility'))
        await new Promise(resolve => setTimeout(resolve, 0))
        expect(screen.getByTestId('create-table-sheet')).toHaveValue('Eligibility')
    })

    it('reads the callable tables once when Create Test opens on one of them', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal({ sourceTableId: 'source-table-id' })
        await waitFor(() => expect(screen.getByTestId('create-table-target')).toHaveValue('source-table-id'))

        // A Test table opens on a Test table, so the list is read after all: the tested table's signature is what
        // the skeleton is built from, and the list is where the project names it.
        expect(mockGetTables).toHaveBeenCalledTimes(1)
        const targetSelect = screen.getByTestId('create-table-target')
        expect(within(targetSelect).getByRole('option', { name: 'Eligibility' })).toBeInTheDocument()

        // Looking for another table asks nobody: the list is already in hand.
        await user.click(targetSelect)

        expect(mockGetTables).toHaveBeenCalledTimes(1)
    })

    it('searches the tested tables by the names it lists, not by their ids', async () => {
        render(<CreateTableModal />)
        await openModal({ sourceTableId: 'source-table-id' })
        const targetSelect = screen.getByTestId('create-table-target')
        await waitFor(() => expect(targetSelect).toHaveValue('source-table-id'))

        expect(within(targetSelect).getByRole('option', { name: 'Eligibility' })).toHaveValue('source-table-id')
        expect(targetSelect).toHaveAttribute('data-searchable', 'true')
        expect(targetSelect).toHaveAttribute('data-search-by', 'label')
    })

    it('offers a void method to Run but not to Test', async () => {
        const targets: ProjectTable[] = [
            {
                id: 'void-table-id',
                tableType: 'SimpleRules',
                name: 'Audit',
                returnType: 'void',
                signature: 'Audit(String message)',
            },
            ...executableTables,
        ]
        mockGetTables.mockResolvedValue(targets)
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'test')
        const targetSelect = screen.getByTestId('create-table-target')
        await waitFor(() => expect(targetSelect).toHaveValue('source-table-id'))
        expect(within(targetSelect).queryByRole('option', { name: 'Audit' })).not.toBeInTheDocument()

        await user.selectOptions(screen.getByTestId('create-table-type'), 'run')
        expect(within(targetSelect).getByRole('option', { name: 'Audit' })).toBeInTheDocument()
        await user.selectOptions(targetSelect, 'void-table-id')

        await waitFor(() => expect(screen.getByTestId('create-table-header')).toHaveTextContent('Run Audit AuditRun'))
        expect(screen.getByTestId('create-table-skeleton')).toHaveTextContent('Message')
    })

    it('keeps the tested table when Test is switched to Run', async () => {
        mockGetTables.mockResolvedValue([
            { id: 'other-table-id', tableType: 'SimpleRules', name: 'Discount' },
            { id: 'source-table-id', tableType: 'SimpleRules', name: 'Eligibility' },
        ])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        await user.selectOptions(screen.getByTestId('create-table-type'), 'test')
        // Choosing the type takes the first table the project offers; the author then picks the one they meant.
        await waitFor(() => expect(screen.getByTestId('create-table-target')).toHaveValue('other-table-id'))
        await user.selectOptions(screen.getByTestId('create-table-target'), 'source-table-id')
        await waitFor(() => expect(screen.getByTestId('create-table-header'))
            .toHaveTextContent('Test Eligibility EligibilityTest'))

        // Both types are written against the same tested table, so switching must not fall back to the first one.
        await user.selectOptions(screen.getByTestId('create-table-type'), 'run')

        await waitFor(() => expect(screen.getByTestId('create-table-target')).toHaveValue('source-table-id'))
        expect(screen.getByTestId('create-table-header')).toHaveTextContent('Run Eligibility EligibilityTest')
        // One list for both types: the callable tables, read when Test was chosen.
        expect(mockGetTables).toHaveBeenCalledTimes(1)
    })

    it('refuses a Datatype declaring no field', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        // A header alone is not a table; OpenL binds the label row as a field declaration and the datatype breaks.
        await user.clear(screen.getByTestId('create-table-cell-0-0'))
        await user.clear(screen.getByTestId('create-table-cell-0-1'))

        expect(createButton()).toBeDisabled()
    })

    it('opens on its own default when the table offered is no longer one a test can call', async () => {
        render(<CreateTableModal />)

        await openModal({ sourceTableId: 'deleted-table-id' })

        // One unusable table must not cost the author every other type the modal offers.
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))
        expect(screen.getByTestId('create-table-module')).toHaveValue('Main')
        expect(screen.getByTestId('create-table-name')).toHaveValue('')
        expect(createButton()).toBeDisabled()
        expect(mockNotifyError).toHaveBeenCalledWith(expect.objectContaining({
            title: 'project:create_table_modal.tested_table_load_failed',
        }))
    })

    it('lists the sheets of the module a Test table moves to', async () => {
        mockGetModules.mockResolvedValue([
            { name: 'Main', path: 'rules/Main.xlsx' },
            { name: 'Tests', path: 'tests/Tests.xlsx' },
        ])
        mockGetSheets.mockImplementation(async (_project: string, module: string) =>
            module === 'Tests' ? ['Regression'] : ['Main', 'Rates'])
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Main'))

        // Moving the destination and building the skeleton happen at once; neither may cancel the other.
        await user.selectOptions(screen.getByTestId('create-table-type'), 'test')

        await waitFor(() => expect(screen.getByTestId('create-table-module')).toHaveValue('Tests'))
        await waitFor(() => {
            const sheets = within(screen.getByTestId('create-table-sheet-options'))
                .getAllByRole('option', { hidden: true })
            expect(sheets.map(option => option.getAttribute('value'))).toEqual(['Regression'])
        })
    })

    it('writes a range into a Simple Rules condition column', async () => {
        const user = userEvent.setup({ delay: null })
        render(<CreateTableModal />)
        await openModal()
        await waitFor(() => expect(screen.getByTestId('create-table-type')).toHaveValue('datatype'))

        await enterTableName(user, 'RangeProbe')
        await user.selectOptions(screen.getByTestId('create-table-type'), 'simpleRules')
        await user.type(screen.getByTestId('create-table-argument-type-0'), 'Integer')
        await user.type(screen.getByTestId('create-table-argument-name-0'), 'age')

        // The condition is matched by range, so the cell keeps what was typed instead of being read as one number.
        const condition = screen.getByTestId('create-table-cell-0-0')
        await user.clear(condition)
        await user.type(condition, '18-30')
        expect(condition).toHaveValue('18-30')
        expect(createButton()).toBeEnabled()

        await user.click(createButton())

        await waitFor(() => expect(mockCreateTable).toHaveBeenCalledTimes(1))
        expect(mockCreateTable.mock.calls[0]![1].table.source.map(row => row.map(cell => cell.value)))
            .toEqual([
                // The header spans the table, so the cells it covers are written empty.
                ['SimpleRules Boolean RangeProbe(Integer age)', null],
                ['age', 'Output'],
                ['18-30', 'TRUE'],
            ])
    })
})
