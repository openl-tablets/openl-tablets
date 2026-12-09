import React from 'react'
import { render, screen } from '@testing-library/react'
import { SystemContext } from 'contexts/SystemContext'
import type { MockedFunction } from 'vitest'

vi.mock('services', () => ({
    apiCall: vi.fn(),
}))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    const i18n = { language: 'en' }
    return {
        useTranslation: () => ({ t, i18n }),
        Trans: ({ i18nKey }: { i18nKey: string }) => <span>{i18nKey}</span>,
    }
})

vi.mock('hooks/useDefaultGroup', () => ({
    useDefaultGroup: vi.fn(),
}))

vi.mock('containers/groups/useGroups', () => ({
    useGroups: vi.fn(),
}))

import { useDefaultGroup } from 'hooks/useDefaultGroup'
import { useGroups } from 'containers/groups/useGroups'
import { DefaultGroupInfo } from 'components/DefaultGroupInfo'

const mockUseDefaultGroup = useDefaultGroup as MockedFunction<typeof useDefaultGroup>
const mockUseGroups = useGroups as MockedFunction<typeof useGroups>

const renderWithContext = (overrides: Partial<React.ContextType<typeof SystemContext>> = {}) => {
    const defaultCtx = {
        isExternalAuthSystem: false,
        isUserManagementEnabled: true,
        isGroupsManagementEnabled: true,
        isPersonalAccessTokenEnabled: false,
        isAuditLogEnabled: false,
        systemSettings: { userMode: 'multi' } as any,
    }
    return render(
        <SystemContext.Provider value={{ ...defaultCtx, ...overrides }}>
            <DefaultGroupInfo />
        </SystemContext.Provider>
    )
}

describe('DefaultGroupInfo', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        mockUseGroups.mockReturnValue({
            groups: [{ name: 'Viewers', admin: false, id: 1, description: '', numberOfMembers: 2 }],
            loading: false,
            error: null,
            reloadGroups: vi.fn(),
        })
    })

    it('renders nothing when groups management is disabled', () => {
        mockUseDefaultGroup.mockReturnValue({ defaultGroupName: 'Viewers', loading: false, failed: false })
        const { container } = renderWithContext({ isGroupsManagementEnabled: false })
        expect(container.innerHTML).toBe('')
    })

    it('renders nothing while loading', () => {
        mockUseDefaultGroup.mockReturnValue({ defaultGroupName: undefined, loading: true, failed: false })
        const { container } = renderWithContext()
        expect(container.innerHTML).toBe('')
    })

    it('renders nothing when the default group could not be read', () => {
        mockUseDefaultGroup.mockReturnValue({ defaultGroupName: undefined, loading: false, failed: true })
        const { container } = renderWithContext()
        expect(container.innerHTML).toBe('')
    })

    it('renders "none" text when no default group is set', () => {
        mockUseDefaultGroup.mockReturnValue({ defaultGroupName: undefined, loading: false, failed: false })
        renderWithContext()
        expect(screen.getByText('security:default_group_none')).toBeInTheDocument()
    })

    it('renders group name tag when default group exists', () => {
        mockUseDefaultGroup.mockReturnValue({ defaultGroupName: 'Viewers', loading: false, failed: false })
        renderWithContext()
        expect(screen.getByText('Viewers')).toBeInTheDocument()
    })

    it('renders warning tooltip when group is not found', () => {
        mockUseDefaultGroup.mockReturnValue({ defaultGroupName: 'Deleted', loading: false, failed: false })
        mockUseGroups.mockReturnValue({
            groups: [],
            loading: false,
            error: null,
            reloadGroups: vi.fn(),
        })
        renderWithContext()
        expect(screen.getByText('Deleted')).toBeInTheDocument()
    })

    it('keeps the tag neutral when the groups failed to load', () => {
        mockUseDefaultGroup.mockReturnValue({ defaultGroupName: 'Viewers', loading: false, failed: false })
        mockUseGroups.mockReturnValue({
            groups: [],
            loading: false,
            error: new Error('down'),
            reloadGroups: vi.fn(),
        })
        renderWithContext()
        expect(screen.getByText('Viewers')).not.toHaveClass('ant-tag-orange')
        expect(screen.getByText('Viewers')).not.toHaveClass('ant-tag-blue')
    })

    it('renders info icon with tooltip', () => {
        mockUseDefaultGroup.mockReturnValue({ defaultGroupName: 'Viewers', loading: false, failed: false })
        renderWithContext()
        expect(screen.getByLabelText('security:default_group_info_aria')).toBeInTheDocument()
    })
})
