import { render, screen, waitFor } from '@testing-library/react'
import { Form } from 'antd'
import { Input, InputPassword } from './index'

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

const renderFields = (initialValues: Record<string, unknown>, field: React.ReactNode) => {
    let read: () => Record<string, unknown> = () => ({})
    const Fields = () => {
        const [form] = Form.useForm()
        read = () => form.getFieldsValue(true)
        return <Form form={form} initialValues={initialValues}>{field}</Form>
    }
    render(<Fields />)
    return () => read()
}

const urlInput = () => screen.getByLabelText('URL')

describe('form fields', () => {
    it('shows a bare value and leaves the field enabled', async () => {
        const values = renderFields({ url: 'http://repo' }, <Input label="URL" name="url" />)

        await waitFor(() => expect(urlInput()).toHaveValue('http://repo'))
        expect(urlInput()).toBeEnabled()
        expect(values()).toEqual({ url: 'http://repo' })
    })

    it('unwraps a value the server sends as read-only and disables the field', async () => {
        const wrapped = { value: 'http://repo', readOnly: true }
        const values = renderFields({ url: wrapped }, <Input label="URL" name="url" />)

        await waitFor(() => expect(urlInput()).toBeDisabled())
        expect(urlInput()).toHaveValue('http://repo')
        expect(values()).toEqual({ url: 'http://repo' })
    })

    it('is disabled when its owner asks for it', async () => {
        renderFields({ url: 'http://repo' }, <Input disabled label="URL" name="url" />)

        await waitFor(() => expect(urlInput()).toBeDisabled())
    })

    it('requires a value only when it is required', async () => {
        renderFields({}, (
            <>
                <Input required label="URL" name="url" />
                <Input label="Name" name="name" />
            </>
        ))

        await waitFor(() => expect(urlInput()).toBeRequired())
        expect(screen.getByLabelText('Name')).not.toBeRequired()
    })

    it('does not require a secret the server already keeps', async () => {
        const values = renderFields({ password: { secret: true } }, (
            <InputPassword required label="Password" name="password" />
        ))

        await waitFor(() => expect(values()).toEqual({ password: undefined }))
        await waitFor(() => expect(screen.getByLabelText('Password')).not.toBeRequired())
    })
})
