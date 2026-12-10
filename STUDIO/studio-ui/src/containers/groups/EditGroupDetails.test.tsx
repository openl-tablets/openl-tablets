import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { Form } from 'antd'
import { apiCall } from 'services'
import { EditGroupDetails } from './EditGroupDetails'

vi.mock('services', () => ({ apiCall: vi.fn() }))

vi.mock('react-i18next', () => ({
    useTranslation: () => ({ t: (key: string) => key }),
}))

interface SelectProps {
    name: string
    options?: { value: string, label: string }[]
    showSearch: { onSearch: (text: string) => void }
}

vi.mock('components', () => ({
    Select: ({ name, options, showSearch }: SelectProps) => (
        <div>
            <input aria-label={name} onChange={event => showSearch.onSearch(event.target.value)} />
            <ul>
                {options?.map(option => <li key={option.value}>{option.label}</li>)}
            </ul>
        </div>
    ),
    Input: () => null,
    Checkbox: () => null,
}))

const renderDetails = () => render(
    <Form>
        <EditGroupDetails />
    </Form>
)

const search = (text: string) => fireEvent.change(screen.getByLabelText('name'), { target: { value: text } })

describe('EditGroupDetails', () => {
    beforeEach(() => {
        vi.mocked(apiCall).mockReset()
    })

    it('offers the external groups matching the text typed', async () => {
        vi.mocked(apiCall).mockResolvedValue(['Sales', 'Sales EU'])
        renderDetails()

        search('Sa les')

        expect(await screen.findByText('Sales EU')).toBeInTheDocument()
        expect(apiCall).toHaveBeenCalledWith('/admin/management/groups/external?search=Sa%20les', undefined,
            { suppressErrorPages: true })
    })

    it('drops the matches of an earlier text that answer after those of the text typed last', async () => {
        let answerEarlier: (groups: string[]) => void = () => undefined
        vi.mocked(apiCall)
            .mockReturnValueOnce(new Promise(resolve => {
                answerEarlier = resolve
            }))
            .mockResolvedValueOnce(['Sales'])
        renderDetails()

        search('S')
        search('Sa')
        expect(await screen.findByText('Sales')).toBeInTheDocument()

        await act(async () => answerEarlier(['Support']))

        expect(screen.queryByText('Support')).not.toBeInTheDocument()
        expect(screen.getByText('Sales')).toBeInTheDocument()
    })

    it('keeps the matches shown when a later search fails', async () => {
        vi.mocked(apiCall)
            .mockResolvedValueOnce(['Sales'])
            // apiCall has told the failure and answers with nothing.
            .mockResolvedValueOnce(undefined)
        renderDetails()

        search('Sa')
        expect(await screen.findByText('Sales')).toBeInTheDocument()

        search('Sal')
        await waitFor(() => expect(apiCall).toHaveBeenCalledTimes(2))

        expect(screen.getByText('Sales')).toBeInTheDocument()
    })
})
