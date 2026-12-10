import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Modal } from 'antd'
import { GroupsContext } from 'contexts/GroupsContext'
import { apiCall } from 'services'
import { searchFor, searchScope } from '../testing/search'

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
        <div data-open={props.isOpenFromParent} data-sid={props.sid} data-testid="edit-drawer" />
    ),
}))

vi.mock('components/DefaultGroupInfo', async () => ({
    DefaultGroupInfo: () => <div data-testid="default-group-info" />,
}))

vi.mock('containers/groups/GroupMembers', async () => ({
    GroupMembers: ({ groupId }: any) => <div data-group-id={groupId} data-testid="group-members-mock" />,
}))

import { Groups } from 'containers/Groups'

const mockGroups = [
    { name: 'Administrators', admin: true, id: 1, description: 'Full access', numberOfMembers: 2 },
    { name: 'Viewers', admin: false, id: 2, description: 'Read-only access', numberOfMembers: 5 },
]

const renderGroups = (overrides: any = {}) => {
    const groupsCtx = {
        groups: mockGroups,
        loading: false,
        error: null,
        reloadGroups: vi.fn(),
        ...overrides.groups,
    }
    return render(
        <GroupsContext.Provider value={groupsCtx}>
            <Groups />
        </GroupsContext.Provider>
    )
}

describe('Groups', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('renders the groups table with column headers', async () => {
        await act(async () => {
            renderGroups()
        })

        expect(screen.getByText('groups:table.name')).toBeInTheDocument()
        expect(screen.getByText('groups:table.description')).toBeInTheDocument()
        expect(screen.getByText('groups:table.members')).toBeInTheDocument()
        expect(screen.getByText('groups:table.actions')).toBeInTheDocument()
        expect(screen.getByText('Administrators')).toBeInTheDocument()
        expect(screen.getByText('Viewers')).toBeInTheDocument()
    })

    it('hands the search of the groups to the header, and keeps no search box of its own', async () => {
        await act(async () => {
            renderGroups()
        })

        expect(screen.getByTestId('default-group-info')).toBeInTheDocument()
        expect(searchScope('groups')).toMatchObject({
            label: 'common:search.scopes.groups',
            placeholder: 'groups:search_placeholder',
            value: '',
        })
        expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
    })

    it('filters groups by name', async () => {
        await act(async () => {
            renderGroups()
        })

        searchFor('view')

        expect(screen.getByText('Viewers')).toBeInTheDocument()
        expect(screen.queryByText('Administrators')).not.toBeInTheDocument()
    })

    it('shows the group members when a row is expanded', async () => {
        await act(async () => {
            renderGroups()
        })

        const expandButtons = screen.getAllByRole('button', { name: /expand/i })
        await userEvent.click(expandButtons[0]!)

        await waitFor(() => {
            expect(screen.getByTestId('group-members-mock')).toHaveAttribute('data-group-id', '1')
        })
    })

    it('shows the pagination with a page size selector', async () => {
        await act(async () => {
            renderGroups()
        })

        expect(screen.getByText('common:table.showing_rows')).toBeInTheDocument()
        // the page size selector is the only combobox on the page
        expect(screen.getByRole('combobox')).toBeInTheDocument()
    })

    it('clears the name filter', async () => {
        await act(async () => {
            renderGroups()
        })

        searchFor('nothing-matches')
        expect(screen.queryByText('Viewers')).not.toBeInTheDocument()

        searchFor('')
        expect(screen.getByText('Viewers')).toBeInTheDocument()
        expect(screen.getByText('Administrators')).toBeInTheDocument()
    })

    it('deletes a group once asked, and reads the groups again', async () => {
        const reloadGroups = vi.fn()
        vi.mocked(apiCall).mockResolvedValue(true)
        renderGroups({ groups: { reloadGroups } })

        const row = screen.getByText('Viewers').closest('tr')!
        await userEvent.click(within(row).getByRole('button', { name: 'delete' }))
        expect(apiCall).not.toHaveBeenCalled()
        await act(async () => {
            vi.mocked(Modal.confirm).mock.calls[0]![0].onOk!()
        })

        expect(apiCall).toHaveBeenCalledWith('/admin/management/groups/2', { method: 'DELETE' },
            { suppressErrorPages: true })
        await waitFor(() => expect(reloadGroups).toHaveBeenCalledOnce())
    })

    it('opens the drawer of the group picked to edit', async () => {
        renderGroups()

        const row = screen.getByText('Viewers').closest('tr')!
        await userEvent.click(within(row).getByRole('button', { name: 'edit' }))

        expect(screen.getByTestId('edit-drawer')).toHaveAttribute('data-open', 'true')
    })
})
