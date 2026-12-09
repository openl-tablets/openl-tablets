import { render, screen, waitFor } from '@testing-library/react'
import { Form } from 'antd'
import { notifyLoadFailure } from 'services/apiCall'
import { getProductionRepositories } from 'services/deployments'
import { DeployRepositoriesTab } from './DeployRepositoriesTab'

vi.mock('services/apiCall', () => ({ notifyLoadFailure: vi.fn() }))

vi.mock('services/deployments', () => ({ getProductionRepositories: vi.fn() }))

vi.mock('../../i18n', () => ({ default: { t: (key: string) => key } }))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t, i18n: { language: 'en', resolvedLanguage: 'en' } }) }
})

const renderTab = () => render(
    <Form>
        <DeployRepositoriesTab selectedRepositories={[]} />
    </Form>
)

describe('DeployRepositoriesTab', () => {
    it('keeps the roles on screen and reports a failed read of the deploy repositories', async () => {
        const failure = new Error('down')
        vi.mocked(getProductionRepositories).mockRejectedValue(failure)

        renderTab()

        await waitFor(() => expect(notifyLoadFailure)
            .toHaveBeenCalledWith('repository:deployments.repositories_load_failed', failure))
        expect(screen.getByText('users:default_deploy_repository_role')).toBeInTheDocument()
    })

    it('offers the deploy repositories it read', async () => {
        vi.mocked(getProductionRepositories).mockResolvedValue([
            { id: 'prod', aclId: 'prod-acl', name: 'Production' },
        ] as Awaited<ReturnType<typeof getProductionRepositories>>)

        renderTab()

        await waitFor(() => expect(getProductionRepositories).toHaveBeenCalledTimes(1))
        expect(notifyLoadFailure).not.toHaveBeenCalled()
        expect(screen.getByText('users:default_deploy_repository_role')).toBeInTheDocument()
    })
})
