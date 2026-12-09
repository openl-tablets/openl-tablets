import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ComparisonTree, onlyFormattingDiffers } from './ComparisonTree'
import type { Comparison } from 'types/compare'

vi.mock('react-i18next', () => {
    // The key with the values it was given, so a test can assert what a message is built from.
    const t = (key: string, params?: Record<string, string>) => (params
        ? `${key} ${Object.values(params).join(' ')}`
        : key)
    return { useTranslation: () => ({ t }) }
})

// Ant Design's Tree needs layout jsdom does not run; it stands in as the nested list it draws.
vi.mock('antd', () => {
    const Node = ({ node, onSelect, onExpand }: any) => (
        <li>
            {onExpand && <button data-testid={`expand-${node.key}`} onClick={() => onExpand([])} type="button" />}
            {node.selectable === false
                ? <span>{node.title}</span>
                : <button onClick={() => onSelect([node.key])}>{node.title}</button>}
            {node.children?.length > 0 && (
                <ul>
                    {node.children.map((child: any) => <Node key={child.key} node={child} onSelect={onSelect} />)}
                </ul>
            )}
        </li>
    )
    return {
        Empty: Object.assign(({ description }: any) => <div>{description}</div>, { PRESENTED_IMAGE_SIMPLE: 'simple' }),
        Tree: ({ treeData, onSelect, expandedKeys, onExpand, motion }: any) => (
            <ul data-expanded={JSON.stringify(expandedKeys)} data-motion={String(motion)} data-testid="tree">
                {treeData.map((node: any) => (
                    <Node
                        key={node.key}
                        node={expandedKeys?.includes(node.key) === false ? { ...node, children: [] } : node}
                        onExpand={onExpand}
                        onSelect={onSelect}
                    />
                ))}
            </ul>
        ),
    }
})

const COMPARISON: Comparison = {
    id: 'cmp-1',
    identical: false,
    sheets: [
        {
            id: '0',
            name: 'step1',
            type: 'sheet',
            status: 'changed',
            children: [
                { id: '0-0', name: 'Data String phrases', type: 'table', status: 'removed' },
                { id: '0-1', name: 'Data Integer numbers', type: 'table', status: 'equal' },
                {
                    id: '0-2',
                    name: 'Data Customer customers',
                    type: 'table',
                    status: 'changed',
                    moved: true,
                    firstRange: 'A1:F5',
                    secondRange: 'H1:M6',
                },
                {
                    id: '0-3',
                    name: 'Data Integer ages',
                    type: 'table',
                    status: 'equal',
                    firstRange: 'A9:B12',
                    secondRange: 'A10:B13',
                },
                {
                    id: '0-4',
                    name: 'Data Integer limits',
                    type: 'table',
                    status: 'moved',
                    moved: true,
                    firstRange: 'A20:B22',
                    secondRange: 'D20:E22',
                },
            ],
        },
        {
            id: '1',
            name: 'Intro',
            type: 'sheet',
            status: 'equal',
            children: [{ id: '1-0', name: 'Tutorial2', type: 'table', status: 'equal' }],
        },
    ],
}

describe('ComparisonTree', () => {
    it('lists the elements that differ, and their sheets', () => {
        render(<ComparisonTree comparison={COMPARISON} onSelect={vi.fn()} showEqualElements={false} />)

        expect(screen.getByText('step1')).toBeInTheDocument()
        expect(screen.getByText('Data String phrases')).toBeInTheDocument()
        expect(screen.queryByText('Data Integer numbers')).toBeNull()
        // A sheet whose elements are all equal is left out with them.
        expect(screen.queryByText('Intro')).toBeNull()
    })

    it('lists the equal elements when they are asked for', () => {
        render(<ComparisonTree showEqualElements comparison={COMPARISON} onSelect={vi.fn()} />)

        expect(screen.getByText('Data Integer numbers')).toBeInTheDocument()
        expect(screen.getByText('Intro')).toBeInTheDocument()
    })

    it('opens a sheet the equal elements bring back', () => {
        const { rerender } = render(
            <ComparisonTree comparison={COMPARISON} onSelect={vi.fn()} showEqualElements={false} />
        )
        // A sheet whose every element is equal is not listed at all while they are left out.
        expect(screen.queryByText('Intro')).toBeNull()

        rerender(<ComparisonTree showEqualElements comparison={COMPARISON} onSelect={vi.fn()} />)

        // It is listed now, and open, so what it holds is read without opening it by hand.
        expect(screen.getByText('Intro')).toBeInTheDocument()
        expect(screen.getByTestId('tree').getAttribute('data-expanded')).toContain('"1"')
    })

    it('leaves closed what the reader closed', async () => {
        render(<ComparisonTree showEqualElements comparison={COMPARISON} onSelect={vi.fn()} />)

        await userEvent.click(screen.getByTestId('expand-0'))

        expect(screen.getByTestId('tree').getAttribute('data-expanded')).not.toContain('"0"')
        expect(screen.queryByText('Data Customer customers')).toBeNull()
    })

    it('opens a sheet at once rather than sliding it open', () => {
        render(<ComparisonTree comparison={COMPARISON} onSelect={vi.fn()} showEqualElements={false} />)

        expect(screen.getByTestId('tree')).toHaveAttribute('data-motion', 'false')
    })

    it('marks an element with what became of it', () => {
        const { container } = render(<ComparisonTree showEqualElements comparison={COMPARISON} onSelect={vi.fn()} />)

        // The same marks the old window used: a file lost, one that reads differently, one that reads
        // the same - and, where a file is gained, one gained.
        const marks = [...container.querySelectorAll('[title]')].map(node => node.getAttribute('title'))
        expect(marks).toContain('status_removed')
        expect(marks).toContain('status_changed')
        expect(marks).toContain('status_equal')
    })

    it('marks an element the second file adds', () => {
        const added: Comparison = {
            ...COMPARISON,
            sheets: [{ ...COMPARISON.sheets[0]!, children: [{ id: '0-3', name: 'New', type: 'table', status: 'added' }] }],
        }

        const { container } = render(<ComparisonTree comparison={added} onSelect={vi.fn()} showEqualElements={false} />)

        const marks = [...container.querySelectorAll('[title]')].map(node => node.getAttribute('title'))
        expect(marks).toContain('status_added')
    })

    it('says where a table moved on purpose stood and stands now', () => {
        const { container } = render(
            <ComparisonTree comparison={COMPARISON} onSelect={vi.fn()} showEqualElements={false} />
        )

        expect(screen.getByText('moved_places A1:F5 H1:M6')).toBeInTheDocument()
        expect(screen.getByText('moved_places A20:B22 D20:E22')).toBeInTheDocument()
        const marks = [...container.querySelectorAll('[title]')].map(node => node.getAttribute('title'))
        expect(marks).toContain('status_moved')
    })

    it('says nothing of the place of a table only pushed down by the rows above it', () => {
        render(<ComparisonTree showEqualElements comparison={COMPARISON} onSelect={vi.fn()} />)

        expect(screen.getByText('Data Integer ages')).toBeInTheDocument()
        expect(screen.queryByText('moved_places A9:B12 A10:B13')).toBeNull()
    })

    it('answers with the element that was picked', async () => {
        const onSelect = vi.fn()
        render(<ComparisonTree comparison={COMPARISON} onSelect={onSelect} showEqualElements={false} />)

        await userEvent.click(screen.getByText('Data String phrases'))

        expect(onSelect).toHaveBeenCalledWith('0-0')
    })

    it('says that there is nothing to compare when every element is equal', () => {
        render(
            <ComparisonTree
                comparison={{ ...COMPARISON, sheets: [COMPARISON.sheets[1]!] }}
                onSelect={vi.fn()}
                showEqualElements={false}
            />
        )

        expect(screen.getByText('no_elements')).toBeInTheDocument()
    })

    describe('a table that differs in formatting only', () => {
        const restyled: Comparison = {
            ...COMPARISON,
            sheets: [
                {
                    id: '0',
                    name: 'Main',
                    type: 'sheet',
                    status: 'changed',
                    children: [
                        { id: '0-0', name: 'Rules String Hello', type: 'table', status: 'changed' },
                        { id: '0-1', name: 'Data Rate rates', type: 'table', status: 'changed', formattingOnly: true },
                        {
                            id: '0-2',
                            name: 'Data Limit limits',
                            type: 'table',
                            status: 'changed',
                            formattingOnly: true,
                            moved: true,
                            firstRange: 'A20:B22',
                            secondRange: 'D20:E22',
                        },
                    ],
                },
                {
                    id: '1',
                    name: 'Styles',
                    type: 'sheet',
                    status: 'changed',
                    children: [{ id: '1-0', name: 'Data Tax taxes', type: 'table', status: 'changed', formattingOnly: true }],
                },
            ],
        }
        /** The mark an element is listed with, which says what became of it. */
        const markOf = (name: string) => screen.getByText(new RegExp(name)).querySelector('[title]')?.getAttribute('title')

        it('is listed as a changed one unless told otherwise', () => {
            render(<ComparisonTree comparison={restyled} onSelect={vi.fn()} showEqualElements={false} />)

            expect(screen.getByText(/Data Rate rates/)).toBeInTheDocument()
            expect(screen.getByText(/Data Tax taxes/)).toBeInTheDocument()
        })

        it('is left out with its sheet while the changes of formatting are', () => {
            render(
                <ComparisonTree
                    comparison={restyled}
                    onSelect={vi.fn()}
                    showEqualElements={false}
                    showFormattingChanges={false}
                />
            )

            expect(screen.getByText(/Rules String Hello/)).toBeInTheDocument()
            expect(screen.queryByText(/Data Rate rates/)).toBeNull()
            // A sheet whose tables differ in formatting only is left out with them.
            expect(screen.queryByText(/Styles/)).toBeNull()
            // A table moved as well is still a moved one.
            expect(screen.getByText(/Data Limit limits/)).toBeInTheDocument()
            expect(screen.getByText('moved_places A20:B22 D20:E22')).toBeInTheDocument()
        })

        it('is listed as an equal one, on a sheet that reads the same, when the equal elements are asked for', () => {
            render(
                <ComparisonTree
                    showEqualElements
                    comparison={restyled}
                    onSelect={vi.fn()}
                    showFormattingChanges={false}
                />
            )

            expect(markOf('Data Rate rates')).toBe('status_equal')
            expect(markOf('Data Limit limits')).toBe('status_moved')
            expect(markOf('Styles')).toBe('status_equal')
            expect(markOf('Main')).toBe('status_changed')
        })

        it('is all that differs only when nothing else does', () => {
            const only: Comparison = { ...restyled, sheets: [restyled.sheets[1]!] }

            expect(onlyFormattingDiffers(only, false)).toBe(true)
            // Another table reads differently, and one was moved.
            expect(onlyFormattingDiffers(restyled, false)).toBe(false)
            // Nothing differs at all.
            expect(onlyFormattingDiffers({ ...COMPARISON, sheets: [COMPARISON.sheets[1]!] }, false)).toBe(false)
            // A sheet only one file holds differs, whatever its tables.
            expect(onlyFormattingDiffers({
                ...only,
                sheets: [...only.sheets, { id: '2', name: 'New', type: 'sheet', status: 'added', children: [] }],
            }, false)).toBe(false)
        })

        it('counts the cells outside OpenL tables only when they are asked for', () => {
            const sheet = restyled.sheets[1]!
            const note = { id: '1-1', name: 'Note on taxes', type: 'table', other: true } as const
            // A restyled note alone: showing the changes of formatting would list nothing without the other tables.
            const restyledNote: Comparison = {
                ...restyled,
                sheets: [{ ...sheet, children: [{ ...note, status: 'changed', formattingOnly: true }] }],
            }
            expect(onlyFormattingDiffers(restyledNote, false)).toBe(false)
            expect(onlyFormattingDiffers(restyledNote, true)).toBe(true)
            // A note that reads differently is not listed either, so the restyled table is all there is to show.
            const changedNote: Comparison = {
                ...restyled,
                sheets: [{ ...sheet, children: [...sheet.children!, { ...note, status: 'changed' }] }],
            }
            expect(onlyFormattingDiffers(changedNote, false)).toBe(true)
            expect(onlyFormattingDiffers(changedNote, true)).toBe(false)
        })
    })

    it('lists the cells outside OpenL tables only when asked for, unless both versions changed them differently', () => {
        const withOther: Comparison = {
            ...COMPARISON,
            sheets: [{
                id: '2',
                name: 'Notes',
                type: 'sheet',
                status: 'changed',
                children: [
                    { id: '2-0', name: 'Rules String Hello', type: 'table', status: 'changed' },
                    { id: '2-1', name: 'Note on prices', type: 'table', status: 'changed', other: true },
                    { id: '2-2', name: 'Total', type: 'table', status: 'changed', other: true, conflict: true },
                ],
            }],
        }
        const { rerender } = render(
            <ComparisonTree comparison={withOther} onSelect={vi.fn()} showEqualElements={false} />
        )

        expect(screen.getByText(/Rules String Hello/)).toBeInTheDocument()
        expect(screen.queryByText(/Note on prices/)).toBeNull()
        // A conflict is listed whatever it holds.
        expect(screen.getByText(/Total/)).toBeInTheDocument()

        rerender(<ComparisonTree showOtherTables comparison={withOther} onSelect={vi.fn()} showEqualElements={false} />)
        expect(screen.getByText(/Note on prices/)).toBeInTheDocument()
    })
})
