import { useContext } from 'react'
import { act, render, screen, waitFor } from '@testing-library/react'
import { PermissionContext, SystemContext } from '../contexts'
import { apiCall } from '../services'
import { SecurityProvider } from './SecurityProvider'

vi.mock('../services', () => ({ apiCall: vi.fn() }))

const user = vi.hoisted(() => ({ profile: undefined as { administrator: boolean } | undefined }))
vi.mock('store', () => ({ useUserStore: () => ({ userProfile: user.profile }) }))

const Shown = () => {
    const system = useContext(SystemContext)
    const { hasAdminPermission } = useContext(PermissionContext)
    return (
        <dl>
            <dd data-testid="version">{system.appVersion}</dd>
            <dd data-testid="external">{String(system.isExternalAuthSystem)}</dd>
            <dd data-testid="users">{String(system.isUserManagementEnabled)}</dd>
            <dd data-testid="groups">{String(system.isGroupsManagementEnabled)}</dd>
            <dd data-testid="tokens">{String(system.isPersonalAccessTokenEnabled)}</dd>
            <dd data-testid="audit">{String(system.isAuditLogEnabled)}</dd>
            <dd data-testid="admin">{String(hasAdminPermission())}</dd>
        </dl>
    )
}

const answer = (info: object, settings: object) => vi.mocked(apiCall)
    .mockImplementation(async url => (url === '/settings' ? settings : info))

const textOf = (id: string) => screen.getByTestId(id).textContent

describe('SecurityProvider', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        user.profile = undefined
    })

    it('tells what the system supports and names a snapshot by its build', async () => {
        user.profile = { administrator: true }
        answer(
            { 'openl.version': '7.0.0-SNAPSHOT', 'openl.build.number': 'abc123' },
            { userMode: 'EXTERNAL', supportedFeatures: { userManagement: true, auditLog: true } }
        )

        render(<SecurityProvider><Shown /></SecurityProvider>)

        expect(await screen.findByText('7.0.0-abc123')).toBeInTheDocument()
        expect(textOf('external')).toBe('true')
        expect(textOf('users')).toBe('true')
        expect(textOf('audit')).toBe('true')
        expect(textOf('groups')).toBe('false')
        expect(textOf('tokens')).toBe('false')
        expect(textOf('admin')).toBe('true')
    })

    it('shows a released version as it is, and no rights before the profile is known', async () => {
        answer({ 'openl.version': '7.0.0', 'openl.build.number': 'abc123' }, {})

        render(<SecurityProvider><Shown /></SecurityProvider>)

        expect(await screen.findByText('7.0.0')).toBeInTheDocument()
        expect(textOf('external')).toBe('false')
        expect(textOf('admin')).toBe('false')
    })

    it('keeps what it read when a read again after a change of the profile fails', async () => {
        user.profile = { administrator: true }
        answer(
            { 'openl.version': '7.0.0', 'openl.build.number': 'abc123' },
            { userMode: 'EXTERNAL', supportedFeatures: { userManagement: true } }
        )
        const { rerender } = render(<SecurityProvider><Shown /></SecurityProvider>)
        expect(await screen.findByText('7.0.0')).toBeInTheDocument()

        // A failed read resolves nothing
        vi.mocked(apiCall).mockResolvedValue(undefined)
        user.profile = { administrator: true }
        rerender(<SecurityProvider><Shown /></SecurityProvider>)
        await waitFor(() => expect(apiCall).toHaveBeenCalledTimes(4))
        await act(async () => undefined)

        expect(textOf('version')).toBe('7.0.0')
        expect(textOf('external')).toBe('true')
        expect(textOf('users')).toBe('true')
    })

    it('keeps the settings read for the profile of now when a read for the profile before answers late', async () => {
        const late: Array<() => void> = []
        vi.mocked(apiCall).mockImplementation(url => new Promise(resolve => {
            const early = url === '/settings' ? { supportedFeatures: { auditLog: false } } : { 'openl.version': '6.0.0' }
            late.push(() => resolve(early))
        }))
        const { rerender } = render(<SecurityProvider><Shown /></SecurityProvider>)

        answer({ 'openl.version': '7.0.0' }, { supportedFeatures: { auditLog: true } })
        user.profile = { administrator: true }
        rerender(<SecurityProvider><Shown /></SecurityProvider>)
        expect(await screen.findByText('7.0.0')).toBeInTheDocument()
        await act(async () => late.forEach(resolve => resolve()))

        expect(textOf('version')).toBe('7.0.0')
        expect(textOf('audit')).toBe('true')
    })
})
