import React, { useEffect, useState } from 'react'
import { App, Button, Form, Typography, Row } from 'antd'
import { Input, InputPassword, Checkbox } from '../components'
import { useTranslation } from 'react-i18next'
import { WIDTH_OF_FORM_LABEL } from '../constants'
import { apiCall } from '../services'
import { mergePatch } from '../services/requests'

interface EmailSettings {
    password: string // empty string
    url: string
    username: string
}

export const Email: React.FC = () => {
    const { modal, notification } = App.useApp()
    const { t } = useTranslation()
    const [form] = Form.useForm()
    const isActive = Form.useWatch('isActive', form)
    const [loading, setLoading] = useState(false)

    const fetchEmailSettings = async () => {
        const response: EmailSettings | undefined = await apiCall('/admin/settings/mail')
        // A failed read was reported by apiCall, which then answers with nothing.
        if (!response) {
            return
        }
        form.setFieldsValue(response)
        if (response.url || response.username) {
            form.setFieldValue('isActive', true)
        }
    }

    const onFinish = async (values: EmailSettings & { isActive: boolean }) => {
        setLoading(true)
        const { isActive, ...restValues } = values
        // A refused request was reported by apiCall over the form, which then answers with nothing; no error page
        // takes the place of the form.
        const refusalOverTheForm = { suppressErrorPages: true }
        const applied = isActive
            ? await apiCall('/admin/settings/mail', mergePatch(restValues), refusalOverTheForm)
            : await apiCall('/admin/settings/mail', { method: 'DELETE' }, refusalOverTheForm)
        if (!applied) {
            setLoading(false)
            return
        }
        notification.success({
            title: t('email:email_server_configuration'),
            description: isActive
                ? t('email:email_server_configuration_saved')
                : t('email:email_server_configuration_deleted'),
        })
        setTimeout(() => {
            setLoading(false)
            window.location.reload()
        }, 1000)
    }

    const showChangeEmailConfirm = () => {
        modal.confirm({
            title: t('email:confirm_change_email_settings'),
            content: t('email:confirm_change_email_settings_message'),
            onOk: () => {
                form.submit()
            }
        })
    }

    useEffect(() => {
        void fetchEmailSettings()
    }, [])

    return (
        <Form
            labelWrap
            form={form}
            labelAlign="end"
            labelCol={{ flex: WIDTH_OF_FORM_LABEL }}
            onFinish={onFinish}
            wrapperCol={{ flex: 1 }}
        >
            <Typography.Title level={4} style={{ marginTop: 0 }}>
                {t('email:email_server_configuration')}
            </Typography.Title>
            <Checkbox
                label={t('email:enable_verification')}
                name="isActive"
            />
            {isActive && (
                <>
                    <Input
                        label={t('email:url')}
                        name="url"
                        rules={[{
                            required: true,
                            message: t('common:validation.required')
                        }]}
                    />
                    <Input
                        label={t('email:username')}
                        name="username"
                        rules={[{
                            required: true,
                            message: t('common:validation.required')
                        }]}
                    />
                    <InputPassword
                        required
                        label={t('email:password')}
                        name="password"
                    />
                </>
            )}
            <Row justify="end">
                <Button
                    loading={loading}
                    onClick={showChangeEmailConfirm}
                    type="primary"
                >
                    {t('common:btn.apply')}
                </Button>
            </Row>
        </Form>
    )
}
