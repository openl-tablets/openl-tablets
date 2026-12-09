import { act, render, waitFor } from '@testing-library/react'
import { App, Form } from 'antd'
import type { Repository } from 'types/repositories'
import { ProjectsTab } from './ProjectsTab'

const { apiCall } = vi.hoisted(() => ({ apiCall: vi.fn() }))

vi.mock('services/apiCall', async importOriginal => ({
    ...await importOriginal<typeof import('services/apiCall')>(),
    default: apiCall,
}))

vi.mock('services', () => ({ apiCall }))

vi.mock('../../i18n', () => ({ default: { t: (key: string) => key } }))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en', resolvedLanguage: 'en' } }) }
})

const repositories = (name: string) => [{ id: 'design', aclId: 'design', name }] as Repository[]

const tab = (designRepositories: Repository[]) => (
    <App>
        <Form>
            <ProjectsTab designRepositories={designRepositories} selectedProjects={[]} />
        </Form>
    </App>
)

describe('ProjectsTab', () => {
    it('reads every project once, whatever the design repositories that name their groups', async () => {
        apiCall.mockResolvedValue({ content: [{ id: 'p1', name: 'Project', repository: 'design' }] })

        const { rerender } = render(tab([]))
        await waitFor(() => expect(apiCall).toHaveBeenCalledTimes(1))
        // The answer of the read is taken in
        await act(async () => undefined)
        rerender(tab(repositories('Design')))
        await act(async () => undefined)

        expect(apiCall).toHaveBeenCalledTimes(1)
        // A page of the projects would leave out the projects after it
        const [url] = apiCall.mock.calls[0]!
        expect(new URLSearchParams(url.split('?')[1]).get('unpaged')).toBe('true')
    })
})
