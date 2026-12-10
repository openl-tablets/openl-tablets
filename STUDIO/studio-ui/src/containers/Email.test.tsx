import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Modal, notification } from 'antd'
import { Email } from './Email'
import * as services from '../services'
import type { MockedFunction } from 'vitest'

vi.mock('../services', () => ({ apiCall: vi.fn() }))

vi.mock('antd', async () => {
    const actual = await vi.importActual<typeof import('antd')>('antd')
    const { withStaticApp } = await import('testing/staticAntdApp')
    return withStaticApp({
        ...actual,
        Modal: { ...actual.Modal, confirm: vi.fn() },
        notification: { success: vi.fn(), error: vi.fn() },
    })
})

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

vi.mock('../components', async () => {
    const { Form } = await vi.importActual<typeof import('antd')>('antd')
    type FieldProps = { label?: string, value?: string, checked?: boolean, onChange?: React.ChangeEventHandler }
    // The form hands no value to a field it holds none for; a text stays controlled as an empty one.
    const Text = ({ label, value, onChange, type }: FieldProps & { type?: string }) => (
        <input aria-label={label} onChange={onChange} type={type} value={value ?? ''} />
    )
    const Check = ({ label, checked, onChange }: FieldProps) => (
        <input aria-label={label} checked={!!checked} onChange={onChange} type="checkbox" />
    )
    return {
        Checkbox: ({ label, name }: { label: string, name: string }) => (
            <Form.Item name={name} valuePropName="checked"><Check label={label} /></Form.Item>
        ),
        Input: ({ label, name }: { label: string, name: string }) => (
            <Form.Item name={name}><Text label={label} /></Form.Item>
        ),
        InputPassword: ({ label, name }: { label: string, name: string }) => (
            <Form.Item name={name}><Text label={label} type="password" /></Form.Item>
        ),
    }
})

const mockApiCall = services.apiCall as MockedFunction<typeof services.apiCall>

/** Applies the settings the form holds, as the confirmation does, and answers the button that applies them. */
const apply = async () => {
    const button = screen.getByRole('button', { name: 'common:btn.apply' })
    await userEvent.click(button)
    await act(async () => {
        vi.mocked(Modal.confirm).mock.calls[0]![0].onOk!()
    })
    return button
}

describe('Email', () => {
    const reload = vi.fn()

    beforeEach(() => {
        vi.stubGlobal('location', { ...window.location, reload })
    })

    afterEach(() => {
        vi.unstubAllGlobals()
    })

    it('shows the settings of the server', async () => {
        mockApiCall.mockResolvedValue({ url: 'smtps://mail.example.com', username: 'mailer', password: '' })

        render(<Email />)

        expect(await screen.findByDisplayValue('smtps://mail.example.com')).toBeInTheDocument()
        expect(screen.getByRole('checkbox', { name: 'email:enable_verification' })).toBeChecked()
    })

    it('opens with nothing filled in when the settings cannot be read', async () => {
        mockApiCall.mockResolvedValue(undefined)

        render(<Email />)

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith('/admin/settings/mail'))
        expect(await screen.findByRole('checkbox', { name: 'email:enable_verification' })).not.toBeChecked()
    })

    it.each([
        ['deleted', true, 1],
        ['refused', undefined, 0],
    ])('announces the settings deleted and reloads only once they are %s', async (_, answer, times) => {
        mockApiCall.mockResolvedValueOnce({ url: '', username: '', password: '' })
        render(<Email />)
        await screen.findByRole('checkbox', { name: 'email:enable_verification' })
        mockApiCall.mockResolvedValueOnce(answer)

        const button = await apply()

        await waitFor(() => expect(mockApiCall).toHaveBeenLastCalledWith('/admin/settings/mail',
            { method: 'DELETE' }, { suppressErrorPages: true }))
        // A deletion reloads the page a second later, when the button stops loading.
        await waitFor(() => expect(button).not.toHaveClass('ant-btn-loading'), { timeout: 2000 })
        expect(reload).toHaveBeenCalledTimes(times)
        expect(notification.success).toHaveBeenCalledTimes(times)
    })
})
