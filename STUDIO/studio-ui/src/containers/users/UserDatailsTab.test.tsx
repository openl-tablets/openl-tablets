import { App as AntApp, Button, Form } from 'antd'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { UserDetailsTab } from './UserDatailsTab'
import { SystemContext } from '../../contexts/SystemContext'
import { DisplayUserName } from '../../constants'
import type { UserExternalFlags, UserProfile } from '../../types/user'
import type { SystemSettings } from '../../types/system'

const { apiCall } = vi.hoisted(() => ({ apiCall: vi.fn() }))

vi.mock('../../services', () => ({ apiCall }))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

const renderUserDetails = (externalFlags?: UserExternalFlags) => {
    const onFinish = vi.fn()

    render(
        <Form onFinish={onFinish}>
            <UserDetailsTab
                displayPasswordField={false}
                externalFlags={externalFlags}
            />
            <Button htmlType="submit">Save</Button>
        </Form>
    )

    return onFinish
}

describe('UserDetailsTab', () => {
    it('rejects an empty email and display name', async () => {
        const onFinish = renderUserDetails()

        await userEvent.click(screen.getByRole('button', { name: 'Save' }))

        expect(await screen.findByText('users:edit_modal.email_required')).toBeInTheDocument()
        expect(screen.getByText('users:edit_modal.display_name_required')).toBeInTheDocument()
        expect(onFinish).not.toHaveBeenCalled()
    })

    it('tells the display name is required once a name is typed, not as a new user is opened', async () => {
        render(
            <Form initialValues={{ displayNameSelect: DisplayUserName.Other }}>
                <UserDetailsTab isNewUser displayPasswordField={false} />
            </Form>
        )
        await waitFor(() => expect(screen.getByLabelText('users:edit_modal.first_name')).toBeInTheDocument())
        await new Promise(resolve => setTimeout(resolve, 50))

        expect(screen.queryByText('users:edit_modal.display_name_required')).not.toBeInTheDocument()

        await userEvent.type(screen.getByLabelText('users:edit_modal.first_name'), 'Jane')

        expect(await screen.findByText('users:edit_modal.display_name_required')).toBeInTheDocument()
    })

    it('lets a custom display name be typed as a new user is opened', async () => {
        render(
            <Form initialValues={{ displayNameSelect: DisplayUserName.Other }}>
                <UserDetailsTab isNewUser displayPasswordField={false} />
            </Form>
        )
        const displayName = (await screen.findAllByRole('textbox')).find(input => input.id === 'displayName')!

        await waitFor(() => expect(displayName).toBeEnabled())
        await userEvent.type(displayName, 'Probe Display')

        expect(displayName).toHaveValue('Probe Display')
    })

    it('composes the display name of the names unless it is custom', async () => {
        render(
            <Form initialValues={{ displayNameSelect: DisplayUserName.FirstLast }}>
                <UserDetailsTab isNewUser displayPasswordField={false} />
            </Form>
        )
        const displayName = (await screen.findAllByRole('textbox')).find(input => input.id === 'displayName')!

        await userEvent.type(screen.getByLabelText('users:edit_modal.first_name'), 'Jane')

        await waitFor(() => expect(displayName).toHaveValue('Jane'))
        expect(displayName).toBeDisabled()
    })

    it('does not require an email or a display name that an external system manages', async () => {
        const onFinish = renderUserDetails({
            emailExternal: true,
            displayNameExternal: true,
            firstNameExternal: false,
            lastNameExternal: false,
            emailVerified: false,
        })

        await userEvent.click(screen.getByRole('button', { name: 'Save' }))

        await waitFor(() => expect(onFinish).toHaveBeenCalledOnce())
    })

    describe('Resend Verification Email', () => {
        const profile = {
            username: 'jdoe',
            email: 'jdoe@example.com',
            firstName: 'John',
            lastName: 'Doe',
            displayName: 'John Doe',
            externalFlags: {
                displayNameExternal: false,
                emailExternal: false,
                emailVerified: false,
                firstNameExternal: false,
                lastNameExternal: false,
            },
        } as UserProfile

        const renderProfile = (user: UserProfile = profile) => render(
            <AntApp>
                <SystemContext.Provider
                    value={{
                        isExternalAuthSystem: false,
                        isUserManagementEnabled: true,
                        isGroupsManagementEnabled: true,
                        isPersonalAccessTokenEnabled: false,
                        isAuditLogEnabled: false,
                        systemSettings: { supportedFeatures: { emailVerification: true } } as SystemSettings,
                    }}
                >
                    <Form
                        initialValues={{
                            username: user.username,
                            email: user.email,
                            firstName: user.firstName,
                            lastName: user.lastName,
                            displayName: user.displayName,
                            displayNameSelect: DisplayUserName.FirstLast,
                        }}
                    >
                        <UserDetailsTab
                            displayPasswordField={false}
                            userProfile={user}
                        />
                    </Form>
                </SystemContext.Provider>
            </AntApp>
        )

        it('resends the email from a form nobody changed', async () => {
            apiCall.mockResolvedValue(undefined)
            renderProfile()

            const resend = await screen.findByRole('button', { name: 'users:resend_verification_email' })
            await waitFor(() => expect(resend).toBeEnabled())
            await userEvent.click(resend)

            expect(apiCall).toHaveBeenCalledExactlyOnceWith('/mail/send/jdoe', { method: 'POST' },
                { throwError: true, suppressErrorPages: true })
            // The email just sent is not sent again until the pause is over.
            await waitFor(() => expect(resend).toBeDisabled())
        })

        it('resends the email of a user whose name needs escaping in a URL', async () => {
            apiCall.mockResolvedValue(undefined)
            renderProfile({ ...profile, username: 'j#doe' })

            const resend = await screen.findByRole('button', { name: 'users:resend_verification_email' })
            await waitFor(() => expect(resend).toBeEnabled())
            await userEvent.click(resend)

            expect(apiCall).toHaveBeenCalledExactlyOnceWith('/mail/send/j%23doe', { method: 'POST' },
                { throwError: true, suppressErrorPages: true })
        })

        it('keeps the email of the user, not changes to other fields, for the resend', async () => {
            renderProfile()

            await userEvent.type(screen.getByLabelText('users:edit_modal.first_name'), 'ny')

            expect(await screen.findByRole('button', { name: 'users:resend_verification_email' })).toBeEnabled()
        })

        it('waits for a changed email to be saved before resending', async () => {
            renderProfile()

            const email = screen.getByDisplayValue('jdoe@example.com')
            await userEvent.clear(email)
            await userEvent.type(email, 'john@example.com')

            expect(screen.getByRole('button', { name: 'users:resend_verification_email' })).toBeDisabled()
        })
    })
})
