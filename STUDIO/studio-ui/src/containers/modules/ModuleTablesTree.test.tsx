import type { ComponentProps } from 'react'
import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { ModuleTable } from 'types/tables'
import { ModuleTablesTree } from './ModuleTablesTree'
import { pressSearchEnter, searchFor, searchScope } from '../../testing/search'

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en' } }) }
})

const tables: ModuleTable[] = [
    { id: 'one', name: 'Greeting', kind: 'Rules', tableType: 'SimpleRules', sheet: 'Rules' },
]

/** The rail over the one table, with whatever a test asks to be different. */
const rail = (over: Partial<ComponentProps<typeof ModuleTablesTree>> = {}) => {
    const onShowOther = vi.fn()
    const props = {
        cellScope: 'project' as const,
        module: 'Main',
        onCellScope: vi.fn(),
        onSearchCells: vi.fn(),
        onSelectTable: vi.fn(),
        onShowOther,
        reloading: false,
        showOther: false,
        tables,
        ...over,
    }
    const { rerender } = render(<ModuleTablesTree {...props} />)
    rail.rerender = (next: Partial<ComponentProps<typeof ModuleTablesTree>>) =>
        rerender(<ModuleTablesTree {...props} {...next} />)
    return onShowOther
}
rail.rerender = (_next: Partial<ComponentProps<typeof ModuleTablesTree>>): void => undefined

/** The handle that opens or folds the group of the given name. */
const switcherOf = (group: string) =>
    screen.getByText(group).closest('.ant-tree-treenode')!.querySelector('.ant-tree-switcher')!

describe('ModuleTablesTree', () => {
    beforeEach(() => localStorage.clear())

    it('takes the width it was dragged to, so a long name can be made room for', () => {
        localStorage.setItem('openl.module.rail.width', '420')

        rail()

        expect(screen.getByTestId('module-rail')).toHaveStyle({ width: '420px' })
        expect(screen.getByTestId('module-rail-resizer')).toBeInTheDocument()
    })

    it('folds away by the handle of its top row, stays folded for the next module, and unfolds for a search', async () => {
        rail()

        await userEvent.click(screen.getByTestId('module-rail-collapse'))

        expect(screen.getByTestId('module-rail-collapsed')).toBeInTheDocument()
        expect(screen.getByTestId('module-rail-expand')).toHaveTextContent('common:search.scopes.tables')
        expect(screen.queryByTestId('module-tables-tree')).toBeNull()
        expect(localStorage.getItem('openl.module.rail.collapsed')).toBe('true')

        // What the search finds is shown in the rail.
        searchFor('greet')

        expect(await screen.findByTestId('module-tables-tree')).toBeInTheDocument()
        expect(localStorage.getItem('openl.module.rail.collapsed')).toBeNull()
    })

    it('filters the names it shows as the reader types, and searches the cells for the text on Enter', async () => {
        const shown: ModuleTable[] = [
            { id: 'one', name: 'Greeting', kind: 'Rules', tableType: 'SimpleRules', sheet: 'Rules' },
            { id: 'two', name: 'Premium', kind: 'Rules', tableType: 'SimpleRules', sheet: 'Rules' },
        ]
        const onSearchCells = vi.fn()
        rail({ onSearchCells, selectedTableId: 'two', tables: shown })
        expect(screen.getByText('Premium')).toBeInTheDocument()

        searchFor('greet')

        // The tables are already in the browser, so the filter costs no request.
        expect(screen.queryByText('Premium')).toBeNull()
        expect(onSearchCells).not.toHaveBeenCalled()

        pressSearchEnter()

        // The text in the cells is the server's to look for; the rail stays filtered by the text sent.
        expect(onSearchCells).toHaveBeenCalledWith('greet')
        expect(screen.queryByText('Premium')).toBeNull()
    })

    it('shows a table the filter matches on another sheet than the open table', () => {
        const shown: ModuleTable[] = [
            { id: 'one', name: 'Greeting', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetA' },
            { id: 'two', name: 'Premium', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetB' },
        ]
        rail({ selectedTableId: 'two', tables: shown })
        expect(screen.queryByText('Greeting')).toBeNull()

        searchFor('greet')

        expect(screen.getByText('Greeting')).toBeInTheDocument()

        // Without a filter, only the branch of the open table stands open again.
        searchFor('')

        expect(screen.queryByText('Greeting')).toBeNull()
        expect(screen.getByText('Premium')).toBeInTheDocument()
    })

    it('keeps the groups the reader opened when the list is read again, and when another table is opened', async () => {
        const shown: ModuleTable[] = [
            { id: 'one', name: 'Greeting', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetA' },
            { id: 'two', name: 'Premium', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetB' },
            { id: 'three', name: 'Discount', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetC' },
        ]
        rail({ selectedTableId: 'two', tables: shown })
        await userEvent.click(switcherOf('SheetA'))
        expect(screen.getByText('Greeting')).toBeInTheDocument()

        // A save, a live change or Refresh hands the rail the same tables anew.
        rail.rerender({ selectedTableId: 'two', tables: shown.map(table => ({ ...table })) })

        expect(screen.getByText('Greeting')).toBeInTheDocument()

        // Opening a table of another group opens its branch beside the ones that stood open (GitHub #2729).
        rail.rerender({ selectedTableId: 'three', tables: shown })

        expect(screen.getByText('Greeting')).toBeInTheDocument()
        expect(screen.getByText('Premium')).toBeInTheDocument()
        expect(screen.getByText('Discount')).toBeInTheDocument()

        // A group the reader folds stays folded while they open other tables.
        await userEvent.click(switcherOf('SheetA'))
        rail.rerender({ selectedTableId: 'two', tables: shown })

        expect(screen.queryByText('Greeting')).toBeNull()
        expect(screen.getByText('Premium')).toBeInTheDocument()
        expect(screen.getByText('Discount')).toBeInTheDocument()
    })

    it('opens only the branch of the open table in another module', async () => {
        const shown: ModuleTable[] = [
            { id: 'one', name: 'Greeting', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetA' },
            { id: 'two', name: 'Premium', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetB' },
        ]
        rail({ selectedTableId: 'two', tables: shown })
        await userEvent.click(switcherOf('SheetA'))
        expect(screen.getByText('Greeting')).toBeInTheDocument()

        // Another module of the same sheets does not inherit what stood open in this one.
        rail.rerender({ module: 'Other', selectedTableId: 'two', tables: shown })

        expect(screen.queryByText('Greeting')).toBeNull()
        expect(screen.getByText('Premium')).toBeInTheDocument()
    })

    it('opens only the branch of the open table on coming back before the list of another module arrived', async () => {
        const shown: ModuleTable[] = [
            { id: 'one', name: 'Greeting', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetA' },
            { id: 'two', name: 'Premium', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetB' },
        ]
        rail({ selectedTableId: 'two', tables: shown })
        await userEvent.click(switcherOf('SheetA'))
        expect(screen.getByText('Greeting')).toBeInTheDocument()

        // The reader leaves for another module, and comes back while its list is still on its way.
        rail.rerender({ module: 'Other', selectedTableId: undefined, tables: null })
        rail.rerender({ selectedTableId: 'two', tables: shown })

        expect(screen.queryByText('Greeting')).toBeNull()
        expect(screen.getByText('Premium')).toBeInTheDocument()
    })

    it('keeps the groups the reader opened while Refresh reads the list again', async () => {
        const shown: ModuleTable[] = [
            { id: 'one', name: 'Greeting', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetA' },
            { id: 'two', name: 'Premium', kind: 'Rules', tableType: 'SimpleRules', sheet: 'SheetB' },
        ]
        rail({ selectedTableId: 'two', tables: shown })
        await userEvent.click(switcherOf('SheetA'))

        // Refresh drops the list, and the table open with it, until both are read again.
        rail.rerender({ selectedTableId: undefined, tables: null })
        rail.rerender({ selectedTableId: 'two', tables: shown.map(table => ({ ...table })) })

        expect(screen.getByText('Greeting')).toBeInTheDocument()
        expect(screen.getByText('Premium')).toBeInTheDocument()
    })

    it('clears the text it is filtered by once the screen asks it to', () => {
        const shown: ModuleTable[] = [
            { id: 'one', name: 'Greeting', kind: 'Rules', tableType: 'SimpleRules', sheet: 'Rules' },
            { id: 'two', name: 'Premium', kind: 'Rules', tableType: 'SimpleRules', sheet: 'Rules' },
        ]
        rail({ filterResets: 0, selectedTableId: 'two', tables: shown })
        searchFor('greet')
        expect(screen.queryByText('Premium')).toBeNull()

        rail.rerender({ filterResets: 0, selectedTableId: 'two', tables: shown })
        expect(searchScope('tables').value).toBe('greet')

        rail.rerender({ filterResets: 1, selectedTableId: 'two', tables: shown })
        expect(searchScope('tables').value).toBe('')
        expect(screen.getByText('Premium')).toBeInTheDocument()
    })

    it('offers beside the search how far Enter searches the cells: the project, or its dependencies too', () => {
        const onCellScope = vi.fn()
        rail({ onCellScope })

        const { action, onEnter } = searchScope('tables')
        expect(onEnter).toBeDefined()
        expect(action?.label).toBe('browser.module.search_scope')
        expect(action?.choice).toBe('project')
        expect(action?.choices).toEqual([
            { value: 'project', label: 'browser.module.search_scope_project' },
            { value: 'all', label: 'browser.module.search_scope_all' },
        ])

        act(() => action?.onChoice('all'))
        expect(onCellScope).toHaveBeenLastCalledWith('all')
        act(() => action?.onChoice('project'))
        expect(onCellScope).toHaveBeenLastCalledWith('project')

        rail.rerender({ cellScope: 'all' })
        expect(searchScope('tables').action?.choice).toBe('all')
    })

    it('asks for the utility tables to be listed from the filter dialog, as the Editor\'s filter let a reader ask', async () => {
        const onShowOther = rail()

        await userEvent.click(screen.getByTestId('module-tables-filter'))
        await userEvent.click(await screen.findByTestId('module-tables-other'))
        await userEvent.click(screen.getByText('common:btn.apply'))

        // Whether they are listed is the server's to decide, so the rail asks rather than filtering what it holds.
        expect(onShowOther).toHaveBeenCalledWith(true)
    })

    it('leaves the choice as it was when the filter dialog is cancelled, or applied unchanged', async () => {
        const onShowOther = rail()

        await userEvent.click(screen.getByTestId('module-tables-filter'))
        await userEvent.click(await screen.findByTestId('module-tables-other'))
        await userEvent.click(screen.getByText('common:btn.cancel'))
        await userEvent.click(screen.getByTestId('module-tables-filter'))
        // The dialog opens on the choice as it stands, not on what was ticked and thrown away.
        expect(screen.getByTestId('module-tables-other')).not.toBeChecked()
        await userEvent.click(screen.getByText('common:btn.apply'))

        // Nothing changed, so nothing is asked of the server.
        expect(onShowOther).not.toHaveBeenCalled()
    })

    it('draws the shape of a list until the tables are read, and holds the choice meanwhile', () => {
        rail({ tables: null })

        expect(document.querySelector('.ant-skeleton')).not.toBeNull()
        expect(screen.queryByTestId('module-tables-tree')).toBeNull()
        // A read is on its way; a choice made now would start a second one beside it.
        expect(screen.getByTestId('module-tables-filter')).toBeDisabled()
    })

    it('tells to open a closed project instead of drawing a list that never comes', () => {
        rail({ closed: true, tables: null })

        expect(screen.getByTestId('module-tables-closed')).toHaveTextContent('browser.module.tables_closed')
        expect(document.querySelector('.ant-skeleton')).toBeNull()
        expect(screen.getByTestId('module-tables-filter')).toBeDisabled()
    })

    it('keeps the list on screen, dimmed, while the one asked for is on its way, and holds the choice', () => {
        rail({ reloading: true, selectedTableId: 'one', showOther: true })

        // What was read before stays readable under the spinner; a second choice would ask for a third list.
        expect(screen.getByText('Greeting')).toBeInTheDocument()
        expect(screen.getByTestId('module-tables-reloading')).toHaveClass('ant-spin-spinning')
        expect(screen.getByTestId('module-tables-filter')).toBeDisabled()
    })

    it('says how many tables the type filter hides from the search, and shows them on a click (EPBDS-16932)',
        async () => {
            const every: ModuleTable[] = [
                ...tables,
                { id: 'auto', name: 'Auto Policy Calculation', kind: 'Other', tableType: 'Other', sheet: 'Rules' },
                { id: 'notes', name: 'Notes', kind: 'Other', tableType: 'Other', sheet: 'Rules' },
            ]
            const onFindAll = vi.fn().mockResolvedValue(every)
            const onShowOther = rail({ onFindAll })

            searchFor('auto')

            const note = await screen.findByTestId('module-tables-hidden')
            expect(note).toHaveTextContent('browser.module.hidden_by_filter')
            // The note wraps rather than cutting its end off, so the link stays in sight in a narrow rail.
            expect(note).not.toHaveClass('ant-typography-ellipsis')
            expect(screen.getByTestId('module-tables-empty')).toHaveTextContent('browser.module.no_match')
            await userEvent.click(screen.getByTestId('module-tables-hidden-show'))
            expect(onShowOther).toHaveBeenCalledWith(true)
            expect(onFindAll).toHaveBeenCalledTimes(1)
        })

    it('says nothing about hidden tables while the filter hides none the search would find', async () => {
        const onFindAll = vi.fn().mockResolvedValue(tables)
        rail({ onFindAll })

        searchFor('greet')

        // The read answers before the screen is looked at again.
        await act(async () => {
            await Promise.resolve()
        })
        expect(onFindAll).toHaveBeenCalled()
        expect(screen.queryByTestId('module-tables-hidden')).toBeNull()
    })

    it('reads nothing more while the filter lists every table', () => {
        const onFindAll = vi.fn().mockResolvedValue(tables)
        rail({ onFindAll, showOther: true })

        searchFor('greet')

        expect(onFindAll).not.toHaveBeenCalled()
    })

    it('says when nothing in the module answers the search', async () => {
        rail()

        searchFor('nothing here')

        expect(screen.getByTestId('module-tables-empty')).toHaveTextContent('browser.module.no_match')
    })

    it('says how many errors a table raised, and marks the one a test exercises', async () => {
        const broken = { ...tables[0], id: 'bad', name: 'Broken', errors: 3 } as ModuleTable
        const covered = { ...tables[0], id: 'ok', name: 'Covered', hasTests: true } as ModuleTable

        rail({ selectedTableId: 'bad', tables: [...tables, broken, covered] })

        // The broken table says three, and the sheet it is written on says three for it — the tables that
        // compiled say nothing. Only the table a test exercises is marked.
        expect(screen.getAllByTestId('module-table-errors').map(badge => badge.textContent)).toEqual(['3', '3'])
        expect(screen.getAllByTestId('module-table-tested')).toHaveLength(1)
    })

    it('gathers on a group the errors of everything under it', () => {
        const here = { ...tables[0], id: 'bad', name: 'Broken', sheet: 'Claims', errors: 3 } as ModuleTable
        const alsoHere = { ...tables[0], id: 'worse', name: 'Worse', sheet: 'Claims', errors: 4 } as ModuleTable

        rail({ selectedTableId: 'bad', tables: [...tables, here, alsoHere] })

        // The sheet holding both stands for seven; the sheet holding the table that compiled stands for none.
        expect(screen.getAllByTestId('module-table-errors').map(badge => badge.textContent)).toEqual(['7', '3', '4'])
    })

    it('shows what a table is, in full, on the name the tree cuts short', async () => {
        const named = { ...tables[0], id: 'sig', name: 'Region', signature: 'Region (String state)' } as ModuleTable

        rail({ selectedTableId: 'sig', tables: [named] })

        await userEvent.hover(screen.getByText('Region'))

        expect(await screen.findByText('Region (String state)')).toBeInTheDocument()
    })

    it('shows the whole name of a group on the name the tree cuts short', () => {
        const sheet = 'Premium Calculation for the Commercial Lines of Business'
        const placed = { ...tables[0], id: 'premium', name: 'Premium', sheet } as ModuleTable

        rail({ selectedTableId: 'premium', tables: [placed] })

        expect(screen.getByTitle(sheet)).toHaveTextContent(sheet)
        // A table tells what it is on a tooltip of its own.
        expect(screen.getByText('Premium')).not.toHaveAttribute('title')
    })

    it('draws a table that takes no part in the rules apart from the others', () => {
        const switchedOff = { ...tables[0], id: 'off', name: 'Retired', active: false } as ModuleTable

        rail({ selectedTableId: 'off', tables: [...tables, switchedOff] })

        expect(screen.getByTestId('module-table-inactive')).toHaveTextContent('Retired')
        // Only the switched-off table is drawn that way.
        expect(screen.getAllByTestId('module-table-inactive')).toHaveLength(1)
    })
})
