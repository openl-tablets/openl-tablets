import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Modal } from 'antd'
import * as services from 'services'
import { SystemContext } from 'contexts/SystemContext'
import { GroupsContext } from 'contexts/GroupsContext'
import { UserGroupType } from 'constants/users'
import { formatDateTime } from 'utils/dateFormat'
import type { MockedFunction } from 'vitest'
import { hasSearchScope, searchFor, searchScope } from '../testing/search'

vi.mock('services', async () => ({
    apiCall: vi.fn(),
}))

vi.mock('react-i18next', async () => {
    const t = (key: string) => key
    const i18n = { language: 'en' }
    return {
        useTranslation: () => ({ t, i18n }),
        Trans: ({ i18nKey }: { i18nKey: string }) => <span>{i18nKey}</span>,
    }
})

vi.mock('antd', async () => {
    const actual = await vi.importActual<typeof import('antd')>('antd')
    const { withStaticApp } = await import('testing/staticAntdApp')
    return withStaticApp({
        ...actual,
        Modal: {
            ...actual.Modal,
            confirm: vi.fn(),
        },
        notification: {
            ...actual.notification,
            success: vi.fn(),
            error: vi.fn(),
        },
    })
})

vi.mock('containers/EditUserGroupDetailsWithAccessRights', async () => ({
    EditUserGroupDetailsWithAccessRights: (props: any) => (
        // The table keeps two drawers: the one of a user, and the one of the group a tag names.
        <div
            data-open={props.isOpenFromParent}
            data-sid={props.sid}
            data-testid={'newUser' in props ? 'edit-drawer' : 'group-drawer'}
            onClick={props.onClose}
        />
    ),
}))

vi.mock('components/DefaultGroupInfo', async () => ({
    DefaultGroupInfo: () => <div data-testid="default-group-info" />,
}))

vi.mock('containers/users/RenderGroupCell', async () => ({
    RenderGroupCell: ({ userGroups, onOpenGroup }: any) => (
        <span data-testid="group-cell">
            {userGroups?.map((g: any) => g.name).join(', ')}
            {userGroups?.map((g: any) => (
                <button
                    key={g.name}
                    data-testid={`open-group-${g.name}`}
                    onClick={() => onOpenGroup({ name: g.name })}
                />
            ))}
        </span>
    ),
}))

const mockApiCall = services.apiCall as MockedFunction<typeof services.apiCall>

import { Users } from 'containers/Users'

const mockUsers = [
    {
        username: 'admin',
        displayName: 'Admin User',
        email: 'admin@test.com',
        online: true,
        currentUser: true,
        superUser: true,
        unsafePassword: false,
        externalFlags: { emailVerified: true },
        userGroups: [{ name: 'Admins', type: UserGroupType.Admin }],
        notMatchedExternalGroupsCount: 0,
        lastLoginTime: '2026-07-01T10:30:00Z',
    },
    {
        username: 'viewer',
        displayName: 'Viewer User',
        email: 'viewer@test.com',
        online: false,
        currentUser: false,
        superUser: false,
        unsafePassword: true,
        externalFlags: { emailVerified: true },
        userGroups: [{ name: 'Viewers', type: UserGroupType.Default }],
        notMatchedExternalGroupsCount: 0,
    },
]

const mockGroups = [
    { name: 'Admins', admin: true, id: 1, description: '', numberOfMembers: 1 },
    { name: 'Viewers', admin: false, id: 2, description: '', numberOfMembers: 1 },
]

const renderUsers = (overrides: any = {}) => {
    const systemCtx = {
        isExternalAuthSystem: false,
        isUserManagementEnabled: true,
        isGroupsManagementEnabled: true,
        isPersonalAccessTokenEnabled: false,
        isAuditLogEnabled: false,
        systemSettings: { userMode: 'multi', supportedFeatures: {} } as any,
        ...overrides.system,
    }
    const groupsCtx = {
        groups: mockGroups,
        loading: false,
        error: null,
        reloadGroups: vi.fn(),
        ...overrides.groups,
    }
    return render(
        <SystemContext.Provider value={systemCtx}>
            <GroupsContext.Provider value={groupsCtx}>
                <Users />
            </GroupsContext.Provider>
        </SystemContext.Provider>
    )
}

describe('Users', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        mockApiCall.mockResolvedValue(mockUsers)
    })

    it('fetches and renders user table on mount', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/users')
        })
        expect(screen.getByText('admin')).toBeInTheDocument()
        expect(screen.getByText('viewer')).toBeInTheDocument()
    })

    it('stops loading when the users cannot be read', async () => {
        mockApiCall.mockResolvedValue(undefined)

        const { container } = renderUsers()

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith('/users'))
        await act(() => new Promise(resolve => setTimeout(resolve, 50)))
        expect(container.querySelector('[aria-busy="true"]')).toBeNull()
    })

    it('renders column headers', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('users:users_table.username')).toBeInTheDocument()
        })
        expect(screen.getByText('users:users_table.full_name')).toBeInTheDocument()
        expect(screen.getByText('users:users_table.email')).toBeInTheDocument()
        expect(screen.getByText('users:users_table.groups')).toBeInTheDocument()
        expect(screen.getByText('users:users_table.last_login')).toBeInTheDocument()
        expect(screen.getByText('users:users_table.actions')).toBeInTheDocument()
    })

    it('sorts users by the last login time, the most recent first, by default', async () => {
        // the server lists the user who has never signed in first
        mockApiCall.mockResolvedValue([...mockUsers].reverse())
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('admin')).toBeInTheDocument()
        })
        expect(screen.getByText('users:users_table.last_login').closest('th')).toHaveAttribute('aria-sort', 'descending')
        expect(screen.getByText('users:users_table.username').closest('th')).not.toHaveAttribute('aria-sort')
        expect(within(screen.getAllByRole('row')[1]!).getByText('admin')).toBeInTheDocument()
    })

    it('sorts users by the last login time ascending on column header click', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('viewer')).toBeInTheDocument()
        })

        // the first click clears the default order, the second sorts ascending
        await userEvent.click(screen.getByText('users:users_table.last_login'))
        await userEvent.click(screen.getByText('users:users_table.last_login'))

        // viewer has never signed in and sorts as the oldest
        expect(screen.getByText('users:users_table.last_login').closest('th')).toHaveAttribute('aria-sort', 'ascending')
        expect(within(screen.getAllByRole('row')[1]!).getByText('viewer')).toBeInTheDocument()
    })

    it('sorts users by full name on column header click', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('viewer')).toBeInTheDocument()
        })

        // The second click sorts descending, so Viewer User comes first
        await userEvent.click(screen.getByText('users:users_table.full_name'))
        await userEvent.click(screen.getByText('users:users_table.full_name'))

        const rows = screen.getAllByRole('row')
        expect(within(rows[1]!).getByText('Viewer User')).toBeInTheDocument()
    })

    it('filters users by search text', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('admin')).toBeInTheDocument()
        })

        searchFor('viewer@test')

        expect(screen.getByText('viewer')).toBeInTheDocument()
        expect(screen.queryByText('admin')).not.toBeInTheDocument()
    })

    it('shows the visible rows counter in the pagination', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('admin')).toBeInTheDocument()
        })
        expect(screen.getByText('common:table.showing_rows')).toBeInTheDocument()
    })

    it('renders last login time and Never for users who have not signed in', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('admin')).toBeInTheDocument()
        })
        // admin has lastLoginTime, viewer has none
        expect(screen.getByText(formatDateTime('2026-07-01T10:30:00Z')!)).toBeInTheDocument()
        expect(screen.getByText('users:users_table.never_logged_in')).toBeInTheDocument()
    })

    it('shows active user badge in the Last Login column', async () => {
        const formattedLastLogin = formatDateTime('2026-07-01T10:30:00Z')!

        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText(formattedLastLogin)).toBeInTheDocument()
        })

        expect(screen.getByText('admin').closest('td')?.querySelector('.ant-badge-color-green'))
            .not.toBeInTheDocument()
        expect(screen.getByText(formattedLastLogin).closest('td')?.querySelector('.ant-badge-color-green'))
            .toBeInTheDocument()
    })

    it('hides groups column when groups management is disabled', async () => {
        await act(async () => {
            renderUsers({ system: { isGroupsManagementEnabled: false } })
        })

        await waitFor(() => {
            expect(screen.getByText('admin')).toBeInTheDocument()
        })
        expect(screen.queryByText('users:users_table.groups')).not.toBeInTheDocument()
    })

    it('renders Add User button when not external auth', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('users:add_user')).toBeInTheDocument()
        })
    })

    it('hides Add User button for external auth systems', async () => {
        await act(async () => {
            renderUsers({ system: { isExternalAuthSystem: true } })
        })

        await waitFor(() => {
            expect(screen.getByText('admin')).toBeInTheDocument()
        })
        expect(screen.queryByText('users:add_user')).not.toBeInTheDocument()
    })

    it('renders DefaultGroupInfo when groups management is enabled', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByTestId('default-group-info')).toBeInTheDocument()
        })
    })

    it('hands the search of the users to the header, and keeps no search box of its own', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByTestId('default-group-info')).toBeInTheDocument()
        })
        expect(searchScope('users')).toMatchObject({
            label: 'common:search.scopes.users',
            placeholder: 'users:search_placeholder',
            value: '',
        })
        expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
    })

    it('takes the search back from the header once the screen is left', async () => {
        const { unmount } = renderUsers()
        await waitFor(() => expect(hasSearchScope('users')).toBe(true))

        unmount()

        expect(hasSearchScope('users')).toBe(false)
    })

    it('does not render DefaultGroupInfo when groups management is disabled', async () => {
        await act(async () => {
            renderUsers({ system: { isGroupsManagementEnabled: false } })
        })

        await waitFor(() => {
            expect(screen.getByText('admin')).toBeInTheDocument()
        })
        expect(screen.queryByTestId('default-group-info')).not.toBeInTheDocument()
    })

    it('opens the group a tag names in the one group drawer of the table, and closes it', async () => {
        renderUsers()
        await userEvent.click(await screen.findByTestId('open-group-Viewers'))

        // One drawer for the groups of every row, beside the one of a user, which stays closed.
        const drawer = screen.getByTestId('group-drawer')
        expect(drawer).toHaveAttribute('data-open', 'true')
        expect(drawer).toHaveAttribute('data-sid', 'Viewers')
        expect(screen.getByTestId('edit-drawer')).toHaveAttribute('data-open', 'false')

        await userEvent.click(drawer)
        expect(screen.getByTestId('group-drawer')).toHaveAttribute('data-open', 'false')
    })

    it('renders edit drawer component', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByTestId('edit-drawer')).toBeInTheDocument()
        })
    })

    it('shows groups error alert with retry button', async () => {
        const reloadGroups = vi.fn()
        await act(async () => {
            renderUsers({ groups: { error: new Error('fail'), reloadGroups } })
        })

        await waitFor(() => {
            expect(screen.getByText('groups:retry')).toBeInTheDocument()
        })
    })

    it('opens edit drawer when Edit button is clicked', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('viewer')).toBeInTheDocument()
        })

        // Click the first edit button (for 'admin' row)
        const editButtons = screen.getAllByRole('button', { name: /edit/i })
        await userEvent.click(editButtons[0]!)

        await waitFor(() => {
            expect(screen.getByTestId('edit-drawer')).toHaveAttribute('data-open', 'true')
        })
    })

    it('opens edit drawer on Add User button click', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('users:add_user')).toBeInTheDocument()
        })

        await userEvent.click(screen.getByText('users:add_user'))

        await waitFor(() => {
            expect(screen.getByTestId('edit-drawer')).toHaveAttribute('data-open', 'true')
        })
    })

    it('shows confirm modal when delete button is clicked', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('viewer')).toBeInTheDocument()
        })

        // viewer is not superUser and not currentUser, so delete is enabled
        const deleteButtons = screen.getAllByRole('button', { name: /delete/i })
        // admin has disabled delete (superUser + currentUser), viewer has enabled delete
        const viewerDeleteButton = deleteButtons[1]!
        await userEvent.click(viewerDeleteButton)

        await waitFor(() => {
            expect(Modal.confirm).toHaveBeenCalledWith(
                expect.objectContaining({
                    title: 'users:confirm_deletion',
                })
            )
        })
    })

    it('calls delete API and refreshes users on confirm', async () => {
        mockApiCall
            .mockResolvedValueOnce(mockUsers) // initial fetchUsers
            .mockResolvedValueOnce(undefined) // DELETE /users/viewer
            .mockResolvedValueOnce([mockUsers[0]]) // refetch after delete

        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('viewer')).toBeInTheDocument()
        })

        const deleteButtons = screen.getAllByRole('button', { name: /delete/i })
        await userEvent.click(deleteButtons[1]!)

        await waitFor(() => {
            expect(Modal.confirm).toHaveBeenCalled()
        })

        // Trigger the onOk callback
        const onOk = vi.mocked(Modal.confirm).mock.calls[0]![0].onOk
        await act(async () => {
            await onOk!()
        })

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/users/viewer', expect.objectContaining({ method: 'DELETE' }),
                { suppressErrorPages: true })
        })
    })

    it('deletes a user whose name needs escaping in a URL', async () => {
        mockApiCall.mockResolvedValue([{ ...mockUsers[1], username: 'qa/1#x' }])
        renderUsers()
        await userEvent.click(await screen.findByRole('button', { name: /delete/i }))
        const onOk = vi.mocked(Modal.confirm).mock.calls[0]![0].onOk
        await act(async () => {
            await onOk!()
        })

        expect(mockApiCall).toHaveBeenCalledWith('/users/qa%2F1%23x', expect.objectContaining({ method: 'DELETE' }),
            { suppressErrorPages: true })
    })

    it('renders admin username as bold', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('admin')).toBeInTheDocument()
        })

        // Admin user should have bold text (Typography.Text strong)
        const adminCell = screen.getByText('admin')
        expect(adminCell.tagName).toBe('STRONG')
    })

    it('explains the icon next to an unverified email in a tooltip', async () => {
        const usersWithUnverified = [
            {
                ...mockUsers[1],
                externalFlags: { emailVerified: false },
            },
        ]
        mockApiCall.mockResolvedValue(usersWithUnverified)

        await act(async () => {
            renderUsers({
                system: {
                    systemSettings: {
                        userMode: 'multi',
                        supportedFeatures: { emailVerification: true },
                    },
                },
            })
        })

        const emailCell = await screen.findByText('viewer@test.com')
        await userEvent.hover(within(emailCell).getByRole('img', { name: 'exclamation-circle' }))

        expect(await screen.findByText('users:email_not_verified')).toBeInTheDocument()
    })

    it('disables delete button for superuser', async () => {
        await act(async () => {
            renderUsers()
        })

        await waitFor(() => {
            expect(screen.getByText('admin')).toBeInTheDocument()
        })

        // First delete button is for admin (superUser) - should be disabled
        const deleteButtons = screen.getAllByRole('button', { name: /delete/i })
        expect(deleteButtons[0]).toBeDisabled()
    })
})
