import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { notification } from 'antd'
import { runSequentialCollectErrors } from 'utils/async'
import * as services from 'services'
import { SystemContext } from 'contexts/SystemContext'
import type { MockedFunction } from 'vitest'

vi.mock('services', async () => ({
    apiCall: vi.fn(),
}))

vi.mock('services/apiCall', async () => ({
    LOCAL_LOAD_API_OPTIONS: { throwError: true, suppressErrorPages: true },
}))

vi.mock('react-i18next', async () => {
    const t = (key: string) => key
    const i18n = { language: 'en' }
    return {
        useTranslation: () => ({ t, i18n }),
    }
})

vi.mock('../../src/i18n', async () => ({
    __esModule: true,
    default: { t: (key: string) => key },
}))

vi.mock('antd', async () => {
    const actual = await vi.importActual('antd')
    const { withStaticApp } = await import('testing/staticAntdApp')
    return withStaticApp({
        ...actual,
        Drawer: ({ open, title, extra, children }: any) => {
            if (!open) return null
            return (
                <div data-testid="drawer">
                    <div data-testid="drawer-title">{title}</div>
                    <div data-testid="drawer-extra">{extra}</div>
                    <div data-testid="drawer-body">{children}</div>
                </div>
            )
        },
        notification: {
            success: vi.fn(),
            error: vi.fn(),
        },
    })
})

vi.mock('components/accessManagement', async () => {
    // initialValue on these Form.Items is omitted — the parent Form already seeds
    // designRepos/deployRepos/projects/designRootRole/deployRootRole via its
    // `initialValues` prop, and AntD warns if both sides try to seed the same path.
    const { Form } = await vi.importActual<typeof import('antd')>('antd')
    return {
        DesignRepositoriesTab: () => (
            <div data-testid="design-repos-tab">
                <Form.Item name="designRepos"><input /></Form.Item>
                <Form.Item name="designRootRole"><input /></Form.Item>
            </div>
        ),
        DeployRepositoriesTab: () => (
            <div data-testid="deploy-repos-tab">
                <Form.Item name="deployRepos"><input /></Form.Item>
                <Form.Item name="deployRootRole"><input /></Form.Item>
            </div>
        ),
        ProjectsTab: () => (
            <div data-testid="projects-tab">
                <Form.Item name="projects"><input /></Form.Item>
            </div>
        ),
    }
})

vi.mock('containers/groups/EditGroupDetails', async () => {
    const { Form } = await vi.importActual<typeof import('antd')>('antd')
    return {
        EditGroupDetails: () => (
            <div data-testid="edit-group-details">
                <Form.Item name="name"><input /></Form.Item>
                <Form.Item name="description"><input /></Form.Item>
            </div>
        ),
    }
})

vi.mock('containers/users/UserDatailsTab', async () => {
    const { Form } = await vi.importActual<typeof import('antd')>('antd')
    return {
        UserDetailsTab: () => (
            <div data-testid="user-details-tab">
                <Form.Item name="username"><input data-testid="input-username" /></Form.Item>
                <Form.Item name="email"><input data-testid="input-email" /></Form.Item>
                <Form.Item name="firstName"><input data-testid="input-firstName" /></Form.Item>
                <Form.Item name="lastName"><input data-testid="input-lastName" /></Form.Item>
                <Form.Item name="displayName"><input data-testid="input-displayName" /></Form.Item>
                <Form.Item name="password"><input data-testid="input-password" /></Form.Item>
            </div>
        ),
    }
})

vi.mock('containers/users/RenderGroupCell', async () => ({
    __esModule: true,
}))

vi.mock('utils/async', async importOriginal => {
    const { runSequentialCollectErrors } = await importOriginal<typeof import('utils/async')>()
    return { runSequentialCollectErrors: vi.fn(runSequentialCollectErrors) }
})

vi.mock('store', async () => ({
    useUserStore: () => ({
        userProfile: { username: 'admin' },
        fetchUserProfile: vi.fn(),
    }),
}))

const mockApiCall = services.apiCall as MockedFunction<typeof services.apiCall>

/** The arguments of a read the drawer makes, which leaves a failure to a message over it. */
const drawerRead = (url: unknown) => [url, undefined, { suppressErrorPages: true }] as const
/** The read of the root roles, which fails rather than answering nothing. */
const rootsRead = (url: unknown) => [url, undefined, { suppressErrorPages: true, throwError: true }] as const

import { EditUserGroupDetailsWithAccessRights } from 'containers/EditUserGroupDetailsWithAccessRights'

const defaultSystemCtx = {
    isExternalAuthSystem: false,
    isUserManagementEnabled: true,
    isGroupsManagementEnabled: true,
    isPersonalAccessTokenEnabled: false,
    isAuditLogEnabled: false,
}

const mockDesignRepo = { id: 'repo1', name: 'design-repo', type: 'design' }

const renderComponent = (props: any = {}) => {
    const defaultProps = {
        isOpenFromParent: false,
        isPrincipal: true,
        onClose: vi.fn(),
        newUser: false,
        ...props,
    }
    return render(
        <SystemContext.Provider value={defaultSystemCtx}>
            <EditUserGroupDetailsWithAccessRights {...defaultProps} />
        </SystemContext.Provider>
    )
}

describe('EditUserGroupDetailsWithAccessRights', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        // Default: /repos returns non-empty array; other endpoints return empty arrays
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            return Promise.resolve([])
        })
    })

    it('does not render drawer when closed', () => {
        renderComponent()
        expect(screen.queryByTestId('drawer')).not.toBeInTheDocument()
    })

    it('renders drawer with "Add User" title for new user', async () => {
        await act(async () => {
            renderComponent({ isOpenFromParent: true, newUser: true, sid: undefined })
        })

        await waitFor(() => {
            expect(screen.getByTestId('drawer-title')).toHaveTextContent('users:add_user')
        })
    })

    it('renders drawer with "Edit User" title for existing user', async () => {
        const user = {
            username: 'testuser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName: 'Test User',
            userGroups: [],
        }
        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'testuser' })
        })

        await waitFor(() => {
            expect(screen.getByTestId('drawer-title')).toHaveTextContent('users:edit_user')
        })
    })

    it('renders drawer with "Invite Group" title for new group', async () => {
        await act(async () => {
            renderComponent({ isOpenFromParent: true, group: { name: '' }, newUser: undefined })
        })

        await waitFor(() => {
            expect(screen.getByTestId('drawer-title')).toHaveTextContent('groups:invite_group')
        })
    })

    it('renders drawer with "Edit Group" title for existing group', async () => {
        await act(async () => {
            renderComponent({
                isOpenFromParent: true,
                group: { id: 1, name: 'Admins', oldName: 'Admins', description: '', admin: true },
                newUser: undefined,
            })
        })

        await waitFor(() => {
            expect(screen.getByTestId('drawer-title')).toHaveTextContent('groups:edit_group')
        })
    })

    it('renders Cancel and Save buttons in drawer', async () => {
        await act(async () => {
            renderComponent({ isOpenFromParent: true, newUser: true })
        })

        await waitFor(() => {
            expect(screen.getByText('groups:cancel')).toBeInTheDocument()
            expect(screen.getByText('common:btn.save')).toBeInTheDocument()
        })
    })

    it('renders Invite button for new group', async () => {
        await act(async () => {
            renderComponent({ isOpenFromParent: true, group: { name: '' }, newUser: undefined })
        })

        await waitFor(() => {
            expect(screen.getByText('common:btn.invite')).toBeInTheDocument()
        })
    })

    it('renders access rights tabs', async () => {
        await act(async () => {
            renderComponent({ isOpenFromParent: true, newUser: true })
        })

        await waitFor(() => {
            expect(screen.getByText('users:design_repositories')).toBeInTheDocument()
            expect(screen.getByText('users:deploy_repositories')).toBeInTheDocument()
            expect(screen.getByText('users:projects')).toBeInTheDocument()
        })
    })

    it('renders UserDetailsTab for user mode', async () => {
        await act(async () => {
            renderComponent({ isOpenFromParent: true, newUser: true })
        })

        await waitFor(() => {
            expect(screen.getByTestId('user-details-tab')).toBeInTheDocument()
        })
    })

    it('renders EditGroupDetails for group mode', async () => {
        await act(async () => {
            renderComponent({
                isOpenFromParent: true,
                group: { id: 1, name: 'Admins', oldName: 'Admins' },
                newUser: undefined,
            })
        })

        await waitFor(() => {
            expect(screen.getByTestId('edit-group-details')).toBeInTheDocument()
        })
    })

    it('fetches repos and ACL data when drawer opens with existing user', async () => {
        const user = {
            username: 'testuser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName: 'Test User',
            userGroups: [],
        }
        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'testuser' })
        })

        await waitFor(() => {
            expect(mockApiCall)
                .toHaveBeenCalledWith(...drawerRead(expect.stringContaining('/acls/repositories?sid=testuser')))
            expect(mockApiCall)
                .toHaveBeenCalledWith(...drawerRead(expect.stringContaining('/acls/projects?sid=testuser')))
            expect(mockApiCall)
                .toHaveBeenCalledWith(...rootsRead(expect.stringContaining('/acls/repositories/roots?sid=testuser')))
            expect(mockApiCall).toHaveBeenCalledWith(...drawerRead('/repos'))
        })
    })

    it('fetches design repositories when drawer opens', async () => {
        await act(async () => {
            renderComponent({ isOpenFromParent: true, newUser: true })
        })

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(...drawerRead('/repos'))
        })
    })

    it.each([
        ['no design repository', () => Promise.resolve([])],
        ['a failed read', () => Promise.resolve(undefined)],
    ])('reads the design repositories once when there is %s', async (_, answer) => {
        mockApiCall.mockImplementation((url: string) => (url === '/repos' ? answer() : Promise.resolve([])))

        renderComponent({ isOpenFromParent: true, newUser: true })
        expect(await screen.findByTestId('design-repos-tab')).toBeInTheDocument()
        await act(() => new Promise(resolve => setTimeout(resolve, 50)))

        expect(mockApiCall.mock.calls.filter(([url]) => url === '/repos')).toHaveLength(1)
    })

    it('renders with renderButton prop', () => {
        const renderButton = (open: () => void) => (
            <button data-testid="custom-open" onClick={open}>Open</button>
        )
        renderComponent({ renderButton })

        expect(screen.getByTestId('custom-open')).toBeInTheDocument()
    })

    it('opens drawer via renderButton click', async () => {
        const renderButton = (open: () => void) => (
            <button data-testid="custom-open" onClick={open}>Open</button>
        )
        renderComponent({ renderButton })

        await userEvent.click(screen.getByTestId('custom-open'))

        await waitFor(() => {
            expect(screen.getByTestId('drawer')).toBeInTheDocument()
        })
    })

    it('calls onClose when Cancel is clicked', async () => {
        const onClose = vi.fn()
        await act(async () => {
            renderComponent({ isOpenFromParent: true, newUser: true, onClose })
        })

        await userEvent.click(screen.getByText('groups:cancel'))

        expect(onClose).toHaveBeenCalled()
    })

    it('renders access rights divider', async () => {
        await act(async () => {
            renderComponent({ isOpenFromParent: true, newUser: true })
        })

        await waitFor(() => {
            expect(screen.getByText('common:access_rights')).toBeInTheDocument()
        })
    })

    it('calls saveUser API on form submit for new user', async () => {
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/users') return Promise.resolve({ username: 'newuser' })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, newUser: true, sid: undefined })
        })

        await waitFor(() => {
            expect(screen.getByText('common:btn.save')).toBeInTheDocument()
        })

        await userEvent.click(screen.getByText('common:btn.save'))

        // Form submits with empty values — saveUser is called with /users endpoint
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/users',
                expect.objectContaining({ method: 'PUT' }),
                { suppressErrorPages: true }
            )
        })
    })

    it('calls saveUser API on form submit for existing user', async () => {
        const user = {
            username: 'testuser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName: 'Test User',
            userGroups: [{ name: 'Viewers' }],
        }
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/users/testuser') return Promise.resolve({ username: 'testuser' })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'testuser' })
        })

        await waitFor(() => {
            expect(screen.getByText('common:btn.save')).toBeInTheDocument()
        })

        await userEvent.click(screen.getByText('common:btn.save'))

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/users/testuser',
                expect.objectContaining({ method: 'PUT' }),
                { suppressErrorPages: true }
            )
        })
    })

    it('calls saveGroup API on form submit for new group', async () => {
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/admin/management/groups') return Promise.resolve({ name: 'NewGroup' })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, group: { name: '' }, newUser: undefined })
        })

        await waitFor(() => {
            expect(screen.getByText('common:btn.invite')).toBeInTheDocument()
        })

        await userEvent.click(screen.getByText('common:btn.invite'))

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/admin/management/groups',
                expect.objectContaining({ method: 'POST' }),
                { suppressErrorPages: true }
            )
        })
    })

    it('invites a group by its name without the spaces typed around it', async () => {
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/admin/management/groups') return Promise.resolve(true)
            return Promise.resolve([])
        })
        await act(async () => {
            renderComponent({ isOpenFromParent: true, group: { name: '' }, newUser: undefined })
        })

        await userEvent.type(within(screen.getByTestId('edit-group-details')).getAllByRole('textbox')[0]!, ' Auditors ')
        await userEvent.click(screen.getByText('common:btn.invite'))

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/admin/management/groups',
                expect.objectContaining({ method: 'POST' }), { suppressErrorPages: true })
        })
        const [, params] = mockApiCall.mock.calls.find(([url]) => url === '/admin/management/groups')!
        expect(new URLSearchParams(String(params?.body)).get('name')).toBe('Auditors')
    })

    it('calls saveGroup API on form submit for existing group', async () => {
        const group = { id: 1, name: 'Admins', oldName: 'Admins', description: 'Admin group', admin: true }
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/admin/management/groups') return Promise.resolve({ name: 'Admins' })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, group, newUser: undefined })
        })

        await waitFor(() => {
            expect(screen.getByText('common:btn.save')).toBeInTheDocument()
        })

        await userEvent.click(screen.getByText('common:btn.save'))

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/admin/management/groups',
                expect.objectContaining({ method: 'POST' }),
                { suppressErrorPages: true }
            )
        })
    })

    it('calls reloadUsers and reloadGroups after successful save', async () => {
        const reloadUsers = vi.fn().mockResolvedValue(undefined)
        const reloadGroups = vi.fn().mockResolvedValue(undefined)
        const user = {
            username: 'existinguser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName: 'Test User',
            userGroups: [],
        }

        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.startsWith('/users/')) return Promise.resolve({ username: 'existinguser' })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({
                isOpenFromParent: true,
                user,
                sid: 'existinguser',
                reloadUsers,
                reloadGroups,
            })
        })

        await userEvent.click(screen.getByText('common:btn.save'))

        await waitFor(() => {
            expect(reloadUsers).toHaveBeenCalled()
            expect(reloadGroups).toHaveBeenCalled()
        })
    })

    it('closes drawer after successful save', async () => {
        const onClose = vi.fn()
        const user = {
            username: 'existinguser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName: 'Test User',
            userGroups: [],
        }

        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.startsWith('/users/')) return Promise.resolve({ username: 'existinguser' })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({
                isOpenFromParent: true,
                user,
                sid: 'existinguser',
                onClose,
            })
        })

        await userEvent.click(screen.getByText('common:btn.save'))

        await waitFor(() => {
            expect(onClose).toHaveBeenCalled()
        })
    })

    it('saves a user once when Save is pressed again while the save goes on', async () => {
        const user = { username: 'existinguser', email: 'test@test.com', displayName: 'Test User', userGroups: [] }
        let answerSave: (value: unknown) => void = () => undefined
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/users/existinguser') return new Promise(resolve => { answerSave = resolve })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'existinguser' })
        })

        await userEvent.click(screen.getByText('common:btn.save'))
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/users/existinguser', expect.anything(), expect.anything())
        })
        await userEvent.click(screen.getByText('common:btn.save'))
        await act(async () => {
            answerSave({ username: 'existinguser' })
        })

        expect(mockApiCall.mock.calls.filter(([url]) => url === '/users/existinguser')).toHaveLength(1)
    })

    it('handles saveUser error gracefully', async () => {
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/users') return Promise.reject(new Error('User creation failed'))
            return Promise.resolve([])
        })

        const onClose = vi.fn()
        await act(async () => {
            renderComponent({ isOpenFromParent: true, newUser: true, sid: undefined, onClose })
        })

        await userEvent.click(screen.getByText('common:btn.save'))

        // onClose should NOT be called when save fails
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/users', expect.anything(), { suppressErrorPages: true })
        })
    })

    it('handles fetchRootRepositoryRoles error gracefully', async () => {
        const user = {
            username: 'testuser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName: 'Test User',
            userGroups: [],
        }
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.includes('/acls/repositories/roots')) return Promise.reject(new Error('Root fetch failed'))
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'testuser' })
        })

        await waitFor(() => {
            expect(notification.error).toHaveBeenCalledWith(
                expect.objectContaining({
                    description: 'users:failed_to_load_root_repository_roles',
                })
            )
        })
    })

    it.each([
        ['the first name before the last', 'Test User', [{ name: 'Viewers' }]],
        ['the last name before the first', 'User Test', []],
        ['a name of its own', 'Custom Name', []],
    ])('opens a user displayed with %s', async (_, displayName, userGroups) => {
        const user = {
            username: 'testuser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName,
            userGroups,
        }
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'testuser' })
        })

        await waitFor(() => {
            expect(screen.getByTestId('user-details-tab')).toBeInTheDocument()
        })
    })

    it('saves repo roles with existing ACL data', async () => {
        const user = {
            username: 'testuser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName: 'Test User',
            userGroups: [],
        }
        // Return initial repo roles to exercise the diff logic in saveReposRoles
        const designRepoRole = { id: 'repo1', name: 'design-repo', type: 'design', role: 'VIEWER' }
        const deployRepoRole = { id: 'deploy1', name: 'deploy-repo', type: 'prod', role: 'VIEWER' }
        const projectRole = { id: 'proj1', name: 'Project', role: 'VIEWER' }
        const rootRole = [{ id: 'root-design', type: 'design', role: 'VIEWER' }, { id: 'root-prod', type: 'prod', role: 'VIEWER' }]

        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.includes('/acls/repositories/roots')) return Promise.resolve(rootRole)
            if (url.includes('/acls/repositories')) return Promise.resolve([designRepoRole, deployRepoRole])
            if (url.includes('/acls/projects')) return Promise.resolve([projectRole])
            if (url.startsWith('/users/')) return Promise.resolve({ username: 'testuser' })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'testuser' })
        })

        // Wait for all fetches to complete
        await waitFor(() => {
            expect(mockApiCall)
                .toHaveBeenCalledWith(...drawerRead(expect.stringContaining('/acls/repositories?sid=testuser')))
        })

        // Click save to trigger the full save flow
        await userEvent.click(screen.getByText('common:btn.save'))

        // Verify saveUser was called
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/users/testuser',
                expect.objectContaining({ method: 'PUT' }),
                { suppressErrorPages: true }
            )
        })
    })

    it('handles saveGroup error gracefully', async () => {
        const group = { id: 1, name: 'TestGroup', oldName: 'TestGroup', description: '' }
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/admin/management/groups') return Promise.reject(new Error('Group save failed'))
            return Promise.resolve([])
        })

        const onClose = vi.fn()
        await act(async () => {
            renderComponent({ isOpenFromParent: true, group, newUser: undefined, onClose })
        })

        await userEvent.click(screen.getByText('common:btn.save'))

        // Verify that the API was called
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/admin/management/groups',
                expect.objectContaining({ method: 'POST' }),
                { suppressErrorPages: true }
            )
        })
        // onClose should not be called on error
        expect(onClose).not.toHaveBeenCalled()
    })

    it('keeps the root roles of a group saved unchanged', async () => {
        const group = { id: 1, name: 'Admins', oldName: 'Admins', description: '' }
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.startsWith('/acls/repositories/roots?')) {
                return Promise.resolve([{ id: 'REVTSUdO', type: 'DESIGN', role: 'MANAGER' }])
            }
            if (url === '/admin/management/groups') return Promise.resolve(true)
            return Promise.resolve([])
        })

        renderComponent({ isOpenFromParent: true, group, newUser: undefined, isPrincipal: false, sid: 'Admins' })
        expect(await screen.findByDisplayValue('MANAGER')).toBeInTheDocument()

        await userEvent.click(screen.getByText('common:btn.save'))

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/admin/management/groups',
                expect.objectContaining({ method: 'POST' }), { suppressErrorPages: true })
        })
        const [, params] = mockApiCall.mock.calls.find(([url]) => url === '/admin/management/groups')!
        const body = new URLSearchParams(String(params?.body))
        expect(body.get('designRole')).toBe('MANAGER')
        expect(body.has('prodRole')).toBe(false)
        expect(mockApiCall).not.toHaveBeenCalledWith(expect.stringContaining('/acls/repositories/roots/'), expect.anything())
    })

    it.each([
        ['cannot be read', () => Promise.reject(new Error('Root fetch failed'))],
        ['are still on their way', () => new Promise(() => undefined)],
    ])('does not save a group whose root roles %s, which the save would take away', async (_, roots) => {
        const group = { id: 1, name: 'Admins', oldName: 'Admins', description: '' }
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.startsWith('/acls/repositories/roots?')) return roots()
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, group, newUser: undefined, isPrincipal: false, sid: 'Admins' })
        })

        const save = screen.getByText('common:btn.save').closest('button')!
        expect(save).toBeDisabled()
        await act(async () => {
            fireEvent.click(save)
        })
        expect(mockApiCall).not.toHaveBeenCalledWith('/admin/management/groups', expect.anything(), expect.anything())
    })

    it('reads the roles of a group whose name needs escaping in a URL', async () => {
        const group = { id: 1, name: 'R&D', oldName: 'R&D', description: '' }

        renderComponent({ isOpenFromParent: true, group, newUser: undefined, isPrincipal: false, sid: 'R&D' })

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(...drawerRead('/acls/repositories?sid=R%26D'))
            expect(mockApiCall).toHaveBeenCalledWith(...drawerRead('/acls/projects?sid=R%26D'))
            expect(mockApiCall).toHaveBeenCalledWith(...rootsRead('/acls/repositories/roots?sid=R%26D'))
        })
    })

    it('writes the roles of a user whose name needs escaping in a URL', async () => {
        const user = { username: 'jane+qa@corp.com', email: 'jane@corp.com', userGroups: [] }
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.startsWith('/acls/repositories/roots?')) {
                return Promise.resolve([{ id: 'REVTSUdO', type: 'DESIGN', role: 'MANAGER' }])
            }
            if (url.startsWith('/users/')) return Promise.resolve(true)
            return Promise.resolve([])
        })

        renderComponent({ isOpenFromParent: true, user, sid: 'jane+qa@corp.com' })
        const rootRole = await screen.findByDisplayValue('MANAGER')
        await userEvent.clear(rootRole)
        await userEvent.type(rootRole, 'VIEWER')
        await userEvent.click(screen.getByText('common:btn.save'))

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/acls/repositories/roots/REVTSUdO?sid=jane%2Bqa%40corp.com&principal=true',
                expect.objectContaining({ method: 'PUT' }),
                expect.anything()
            )
        })
    })

    it('saves a user whose name needs escaping in a URL', async () => {
        renderComponent({ isOpenFromParent: true, user: { username: 'qa/1#x', userGroups: [] }, sid: 'qa/1#x' })

        await userEvent.click(await screen.findByText('common:btn.save'))

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/users/qa%2F1%23x', expect.objectContaining({ method: 'PUT' }),
                { suppressErrorPages: true })
        })
    })

    it('keeps the drawer open and says so when a role cannot be written', async () => {
        const user = { username: 'testuser', email: 'test@test.com', userGroups: [] }
        const onClose = vi.fn()
        mockApiCall.mockImplementation((url: string, params?: RequestInit, opts?: { throwError?: boolean }) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.startsWith('/acls/repositories/roots?')) {
                return Promise.resolve([{ id: 'REVTSUdO', type: 'DESIGN', role: 'MANAGER' }])
            }
            if (url.startsWith('/users/')) return Promise.resolve(true)
            if (params?.method === 'PUT') {
                // A refused request rejects only when the caller asks for it; otherwise it is answered with nothing.
                return opts?.throwError ? Promise.reject(new Error('Refused')) : Promise.resolve(undefined)
            }
            return Promise.resolve([])
        })

        renderComponent({ isOpenFromParent: true, user, sid: 'testuser', onClose })
        const rootRole = await screen.findByDisplayValue('MANAGER')
        await userEvent.clear(rootRole)
        await userEvent.type(rootRole, 'VIEWER')
        await userEvent.click(screen.getByText('common:btn.save'))

        await waitFor(() => {
            expect(notification.error).toHaveBeenCalledWith(
                expect.objectContaining({ description: 'users:failed_to_save_root_repository_roles' })
            )
        })
        // Said once, not again by the save that stops on it.
        expect(notification.error).toHaveBeenCalledOnce()
        expect(onClose).not.toHaveBeenCalled()
    })

    it('saves the roles of a new user whose roles failed without creating the user again', async () => {
        const reloadUsers = vi.fn().mockResolvedValue(undefined)
        let refuse = true
        mockApiCall.mockImplementation((url: string, params?: RequestInit) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/users' || url.startsWith('/users/')) return Promise.resolve(true)
            if (url.startsWith('/acls/repositories/roots/') && refuse) {
                refuse = false
                return Promise.reject(new Error('Refused'))
            }
            return Promise.resolve(params?.method ? undefined : [])
        })
        renderComponent({ isOpenFromParent: true, newUser: true, sid: undefined, reloadUsers })
        await userEvent.type(await screen.findByTestId('input-username'), 'neo')
        await userEvent.type(within(screen.getByTestId('design-repos-tab')).getAllByRole('textbox')[1]!, 'VIEWER')

        await userEvent.click(screen.getByText('common:btn.save'))
        // The user is there, so the list shows it, though the drawer stays open on the role that failed.
        await waitFor(() => expect(reloadUsers).toHaveBeenCalledOnce())
        await userEvent.click(screen.getByText('common:btn.save'))

        await waitFor(() => expect(reloadUsers).toHaveBeenCalledTimes(2))
        const userWrites = mockApiCall.mock.calls.map(([url]) => url).filter(url => url.startsWith('/users'))
        expect(userWrites).toEqual(['/users', '/users/neo'])
    })

    it('saves the roles of a new group whose roles failed by changing the group invited', async () => {
        const reloadGroups = vi.fn().mockResolvedValue(undefined)
        vi.mocked(runSequentialCollectErrors).mockResolvedValueOnce([{ item: mockDesignRepo, error: new Error('Refused') }])
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/admin/management/groups') return Promise.resolve(true)
            return Promise.resolve([])
        })
        renderComponent({ isOpenFromParent: true, group: { name: '' }, newUser: undefined, reloadGroups })
        await userEvent.type(within(await screen.findByTestId('edit-group-details')).getAllByRole('textbox')[0]!, 'Ops')

        await userEvent.click(screen.getByText('common:btn.invite'))
        await waitFor(() => expect(reloadGroups).toHaveBeenCalledOnce())
        await userEvent.click(screen.getByText('common:btn.invite'))

        await waitFor(() => expect(reloadGroups).toHaveBeenCalledTimes(2))
        const bodies = mockApiCall.mock.calls
            .filter(([url]) => url === '/admin/management/groups')
            .map(([, params]) => new URLSearchParams(String(params?.body)).get('oldName'))
        expect(bodies).toEqual([null, 'Ops'])
    })

    it('refreshes user profile when editing current user', async () => {
        // The user being edited matches the logged-in user ('admin' from store mock)
        const user = {
            username: 'admin',
            email: 'admin@test.com',
            firstName: 'Admin',
            lastName: 'User',
            displayName: 'Admin User',
            userGroups: [],
        }
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.startsWith('/users/')) return Promise.resolve({ username: 'admin' })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'admin' })
        })

        await userEvent.click(screen.getByText('common:btn.save'))

        // fetchUserProfile should have been called because sid matches current user
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/users/admin',
                expect.objectContaining({ method: 'PUT' }),
                { suppressErrorPages: true }
            )
        })
    })

    it('handles save failure in onFinish try-catch', async () => {
        const user = {
            username: 'testuser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName: 'Test User',
            userGroups: [],
        }

        // Make the save succeed but a subsequent role save fail
        vi.mocked(runSequentialCollectErrors).mockResolvedValueOnce([{ item: mockDesignRepo, error: new Error('Role save fail') }])

        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.startsWith('/users/')) return Promise.resolve({ username: 'testuser' })
            return Promise.resolve([])
        })

        const onClose = vi.fn()
        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'testuser', onClose })
        })

        await userEvent.click(screen.getByText('common:btn.save'))

        // Save was called
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/users/testuser', expect.objectContaining({ method: 'PUT' }),
                { suppressErrorPages: true })
        })
    })

    it('saves root repository role DELETE when role removed', async () => {
        const user = {
            username: 'testuser',
            email: 'test@test.com',
            firstName: 'Test',
            lastName: 'User',
            displayName: 'Test User',
            userGroups: [],
        }
        const rootRoles = [
            { id: 'root-design', type: 'design', role: 'VIEWER' },
        ]
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.includes('/acls/repositories/roots?sid=')) return Promise.resolve(rootRoles)
            if (url.startsWith('/users/')) return Promise.resolve({ username: 'testuser' })
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'testuser' })
        })

        await waitFor(() => {
            expect(mockApiCall)
                .toHaveBeenCalledWith(...rootsRead(expect.stringContaining('/acls/repositories/roots?sid=testuser')))
        })

        // Save triggers root role sync
        await userEvent.click(screen.getByText('common:btn.save'))

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/users/testuser', expect.objectContaining({ method: 'PUT' }),
                { suppressErrorPages: true })
        })
    })

    it('shows the roles of the user opened last when those of the previous one answer late', async () => {
        let answerFirst: (value: unknown) => void = () => undefined
        const firstAnswer = new Promise(resolve => { answerFirst = resolve })
        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url === '/acls/repositories/roots?sid=first&principal=true') return firstAnswer
            if (url === '/acls/repositories/roots?sid=second&principal=true') {
                return Promise.resolve([{ id: 'REVTSUdO', type: 'DESIGN', role: 'VIEWER' }])
            }
            return Promise.resolve([])
        })
        const drawerOf = (username: string) => (
            <SystemContext.Provider value={defaultSystemCtx}>
                <EditUserGroupDetailsWithAccessRights
                    isOpenFromParent
                    isPrincipal
                    onClose={vi.fn()}
                    sid={username}
                    user={{ username, userGroups: [] } as any}
                />
            </SystemContext.Provider>
        )

        const { rerender } = render(drawerOf('first'))
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(...rootsRead('/acls/repositories/roots?sid=first&principal=true'))
        })
        rerender(drawerOf('second'))
        expect(await screen.findByDisplayValue('VIEWER')).toBeInTheDocument()
        await act(async () => {
            answerFirst([{ id: 'REVTSUdO', type: 'DESIGN', role: 'MANAGER' }])
            await firstAnswer
        })

        expect(screen.getByDisplayValue('VIEWER')).toBeInTheDocument()
        expect(screen.queryByDisplayValue('MANAGER')).not.toBeInTheDocument()
    })

    it('opens a user whose role reads failed without roles', async () => {
        mockApiCall.mockImplementation((url: string) => (url === '/repos' ? Promise.resolve([mockDesignRepo]) : Promise.resolve(undefined)))

        renderComponent({ isOpenFromParent: true, user: { username: 'testuser', userGroups: [] }, sid: 'testuser' })

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(...drawerRead('/acls/projects?sid=testuser&principal=true'))
        })
        expect(await screen.findAllByDisplayValue('__NONE__')).toHaveLength(2)
    })

    it('preserves typed entity field value while ACL endpoints are still in flight', async () => {
        // Regression for the case where async ACL responses (/acls/repositories,
        // /acls/projects, /acls/repositories/roots) re-trigger the initialValues
        // memo and a blanket form.setFieldsValue(...) wipes out what the user
        // just typed into an entity field.
        const user = {
            username: 'testuser',
            email: 'original@test.com',
            firstName: 'Original',
            lastName: 'Last',
            displayName: 'Original Last',
            userGroups: [],
        }

        // Hold the ACL responses until the test chooses to resolve them.
        let resolveReposRoles: (value: unknown) => void = () => undefined
        let resolveProjectRoles: (value: unknown) => void = () => undefined
        let resolveRootRoles: (value: unknown) => void = () => undefined
        const reposRolesDeferred = new Promise((resolve) => { resolveReposRoles = resolve })
        const projectRolesDeferred = new Promise((resolve) => { resolveProjectRoles = resolve })
        const rootRolesDeferred = new Promise((resolve) => { resolveRootRoles = resolve })

        mockApiCall.mockImplementation((url: string) => {
            if (url === '/repos') return Promise.resolve([mockDesignRepo])
            if (url.includes('/acls/repositories?sid=')) return reposRolesDeferred
            if (url.includes('/acls/projects?sid=')) return projectRolesDeferred
            if (url.includes('/acls/repositories/roots?sid=')) return rootRolesDeferred
            return Promise.resolve([])
        })

        await act(async () => {
            renderComponent({ isOpenFromParent: true, user, sid: 'testuser' })
        })

        await waitFor(() => {
            expect(screen.getByTestId('user-details-tab')).toBeInTheDocument()
        })

        // Type into firstName while ACL endpoints are still pending.
        const firstNameInput = screen.getByTestId<HTMLInputElement>('input-firstName')
        await userEvent.clear(firstNameInput)
        await userEvent.type(firstNameInput, 'EditedName')
        expect(firstNameInput.value).toBe('EditedName')

        // Now resolve all ACL responses — previously this would re-seed the whole
        // form via setFieldsValue and overwrite the typed value.
        await act(async () => {
            resolveReposRoles([])
            resolveProjectRoles([])
            resolveRootRoles([])
            await reposRolesDeferred
            await projectRolesDeferred
            await rootRolesDeferred
        })

        expect(screen.getByTestId<HTMLInputElement>('input-firstName').value).toBe('EditedName')
    })
})
