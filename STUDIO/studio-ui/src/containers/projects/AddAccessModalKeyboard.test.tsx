import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AddAccessModal } from './AddAccessModal'
import { Role } from '../../constants'
import { searchProjectAclSubjects, setProjectAcl } from '../../services/acl'
import { SystemContext } from '../../contexts'

/*
 * The keys of the subject field, driven through the real AutoComplete: the order in which it reports a key and picks
 * a suggestion is what decides the subject granted, so no mock stands in for it here.
 */

vi.mock('../../services/acl', () => ({
    searchProjectAclSubjects: vi.fn(),
    setProjectAcl: vi.fn(),
}))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

const renderModal = () => render(
    <SystemContext.Provider
        value={{
            isExternalAuthSystem: false,
            isGroupsManagementEnabled: false,
            isPersonalAccessTokenEnabled: false,
            isAuditLogEnabled: false,
            isUserManagementEnabled: true,
        }}
    >
        <AddAccessModal open onClose={vi.fn()} onGranted={vi.fn()} projectId="p1" projectName="Alpha" />
    </SystemContext.Provider>
)

/** Presses a key in the field, with the key code the list of suggestions reads. */
const press = (field: HTMLElement, key: string, keyCode: number) => {
    fireEvent.keyDown(field, { key, keyCode, which: keyCode })
}

describe('AddAccessModal keys', () => {
    beforeEach(() => {
        vi.mocked(searchProjectAclSubjects).mockResolvedValue(['john.doe'])
        vi.mocked(setProjectAcl).mockResolvedValue()
    })

    it('takes the highlighted suggestion on Enter instead of granting the typed text', async () => {
        renderModal()
        const field = within(await screen.findByTestId('add-access-sid')).getByRole('combobox')
        fireEvent.change(field, { target: { value: 'jo' } })
        await screen.findByTitle('john.doe')

        press(field, 'ArrowDown', 40)
        press(field, 'Enter', 13)

        await waitFor(() => expect(field).toHaveValue('john.doe'))
        expect(setProjectAcl).not.toHaveBeenCalled()

        press(field, 'Enter', 13)

        await waitFor(() => expect(setProjectAcl).toHaveBeenCalledWith('p1', 'john.doe', Role.VIEWER, true))
        expect(setProjectAcl).toHaveBeenCalledTimes(1)
    })

    it('grants the typed text on Enter when no suggestion is highlighted', async () => {
        renderModal()
        const field = within(await screen.findByTestId('add-access-sid')).getByRole('combobox')
        fireEvent.change(field, { target: { value: 'jane' } })

        press(field, 'Enter', 13)

        await waitFor(() => expect(setProjectAcl).toHaveBeenCalledWith('p1', 'jane', Role.VIEWER, true))
    })
})
