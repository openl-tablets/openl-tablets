import React, { useEffect, useMemo } from 'react'
import { App, Button, Divider, Form, Row, Typography } from 'antd'
import { Trans, useTranslation } from 'react-i18next'
import { WIDTH_OF_FORM_LABEL } from '../constants'
import { Checkbox, RadioGroup } from '../components/form'
import { SecurityUserMode } from '../constants/security'
import { InitialUsers } from './security/InitialUsers'
import { apiCall } from '../services'
import { EmptyError, LOCAL_LOAD_API_OPTIONS } from '../services/apiCall'
import { errorMessage } from '../utils/errorMessage'
import { ActiveDirectoryMode } from './security/ActiveDirectoryMode'
import { SAMLMode } from './security/SAMLMode'
import { OAuth2Mode } from './security/OAuth2Mode'
import InfoFieldModal from '../components/modal/InfoFieldModal'
import { SingleMode } from './security/SingleMode'
import { fieldValue } from '../components/form/utils'
import type { InputTextField } from '../global'
import { jsonRequest } from '../services/requests'

/** The authentication settings as the server sends them, each field alone or wrapped with its flags. */
interface SecuritySettings {
    userMode?: InputTextField
    [field: string]: unknown
}

/** The authentication settings a save sends: the fields of the form unwrap what they are given, so each goes alone. */
interface SecuritySettingsRequest {
    userMode?: string
    [field: string]: unknown
}

const radioGroupStyle: React.CSSProperties = {
    display: 'flex',
    flexDirection: 'column',
    gap: 8,
}

const UserModeModal = (
    <InfoFieldModal
        text={(
            <>
                <p>
                    <b>Single-User</b> - Only the currently logged in user can run OpenL Studio.
                </p>
                <p>
                    <b>Multi-User</b> - Multiple users can run OpenL Studio using their unique user names. User credentials are managed in OpenL Studio.
                </p>
                <p>
                    <b>Active Directory</b>, <b>SSO: SAML</b>, and <b>SSO: OAuth2</b> modes allow multiple users to run OpenL Studio using their unique user names. User credentials are managed by the respective identity provider server.
                </p>
            </>
        )}
    />
)

const BypassProtectedBranchesModal = (
    <InfoFieldModal
        text={(
            <>
                <p>
                    <Trans
                        components={[<b key="b" />]}
                        i18nKey="security:allowBypassProtectedBranches_info_enabled"
                    />
                </p>
                <p>
                    <Trans
                        components={[<b key="b" />]}
                        i18nKey="security:allowBypassProtectedBranches_info_scope_intro"
                    />
                </p>
                <ul>
                    <li>
                        <Trans
                            components={[<b key="b" />]}
                            i18nKey="security:allowBypassProtectedBranches_info_scope_project"
                        />
                    </li>
                    <li>
                        <Trans
                            components={[<b key="b" />]}
                            i18nKey="security:allowBypassProtectedBranches_info_scope_repository"
                        />
                    </li>
                </ul>
                <p>
                    <Trans
                        components={[<b key="b" />]}
                        i18nKey="security:allowBypassProtectedBranches_info_note"
                    />
                </p>
            </>
        )}
    />
)

export const Security = () => {
    const { modal, notification } = App.useApp()
    const { t } = useTranslation()
    const [form] = Form.useForm()
    const [securitySettings, setSecuritySettings] = React.useState<SecuritySettings | undefined>(undefined)
    const [userGroups, setUserGroups] = React.useState<{ label: string, value: string }[]>([])
    const [loadingUserGroups, setLoadingUserGroups] = React.useState<boolean>(false)
    const userMode = Form.useWatch('userMode', form)
    const mode = fieldValue(userMode)
    const settingsMode = fieldValue(securitySettings?.userMode)

    const userModeOptions = [
        { label: t('security:user_modes.single'), value: SecurityUserMode.SINGLE },
        { label: t('security:user_modes.multi'), value: SecurityUserMode.MULTI },
        { label: t('security:user_modes.ad'), value: SecurityUserMode.AD },
        { label: t('security:user_modes.saml'), value: SecurityUserMode.SAML },
        { label: t('security:user_modes.oauth2'), value: SecurityUserMode.OAUTH2 },
    ]

    const fetchSecuritySettings = async () => {
        const response = await apiCall('/admin/settings/authentication')
        setSecuritySettings(response)
        form.setFieldsValue(response)
    }

    const saveSecuritySettings = async (values: SecuritySettingsRequest) => {
        const submittedMode = values.userMode
        const requestMethod = submittedMode === settingsMode ? 'PATCH' : 'POST'

        await apiCall('/admin/settings/authentication', {
            method: requestMethod,
            headers: {
                'Content-Type': 'application/merge-patch+json',
            },
            body: JSON.stringify(values),
        }, LOCAL_LOAD_API_OPTIONS)
            .then(() => {
                window.location.reload()
            })
            .catch((error: unknown) => {
                // Told over the form that is kept; an expired session is answered by the login prompt instead.
                if (!(error instanceof EmptyError)) {
                    notification.error({ title: `${t('common:error')}: ${errorMessage(error)}` })
                }
            })
    }

    /** Fills in the template of the chosen user mode; one that answers once another mode is chosen is dropped. */
    const fetchSecuritySettingsTemplate = async (isCurrent: () => boolean) => {
        // A failed read is told by apiCall over the form, which keeps what it shows, not by an error page in its place.
        // The template is only read, so the projects and files kept for the other pages stay.
        const request = jsonRequest('POST', { userMode: mode })
        const response = await apiCall('/admin/settings/authentication/template', request,
            { suppressErrorPages: true, skipWorkspaceEvent: true })
        if (isCurrent()) {
            form.setFieldsValue(response)
        }
    }

    const fetchUserGroups = async () => {
        setLoadingUserGroups(true)
        try {
            const response = await apiCall('/admin/management/groups', undefined, {
                throwError: true,
                suppressErrorPages: true,
            })
            if (response && Object.keys(response).length) {
                const groups = Object.keys(response).map(group => ({
                    label: group,
                    value: group,
                }))
                groups.unshift({ label: t('common:none'), value: '' })
                setUserGroups(groups)
            }
        } catch {
            // Endpoint is only registered when active backend user.mode is not single/multi.
            // Switching the UI does not reconfigure the backend until Apply — silently skip.
        } finally {
            setLoadingUserGroups(false)
        }
    }

    const onFinish = (values: SecuritySettingsRequest) => {
        modal.confirm({
            title: t('security:confirm_apply_configuration'),
            content: t('security:confirm_apply_configuration_message'),
            onOk: () => {
                void saveSecuritySettings(values)
            },
        })
    }

    useEffect(() => {
        void fetchSecuritySettings()
    }, [])

    useEffect(() => {
        let current = true
        if (typeof userMode !== 'object' && mode !== settingsMode) {
            void fetchSecuritySettingsTemplate(() => current)
        } else if (typeof securitySettings?.userMode !== 'object' || !securitySettings.userMode.readOnly) {
            form.resetFields()
        }
        return () => {
            current = false
        }
    }, [userMode])

    useEffect(() => {
        const endpointAvailable = settingsMode
            && settingsMode !== SecurityUserMode.SINGLE
            && settingsMode !== SecurityUserMode.MULTI
        if (endpointAvailable && !loadingUserGroups
            && mode && mode !== SecurityUserMode.SINGLE && mode !== SecurityUserMode.MULTI
            && userGroups.length === 0) {
            void fetchUserGroups()
        }
    }, [userMode, settingsMode])

    const Component = useMemo(() => {
        switch (mode) {
            case SecurityUserMode.SINGLE:
                return <SingleMode />
            case SecurityUserMode.AD:
                return <ActiveDirectoryMode />
            case SecurityUserMode.SAML:
                return <SAMLMode />
            case SecurityUserMode.OAUTH2:
                return <OAuth2Mode />
            default:
                return null
        }
    }, [mode])

    return (
        <Form
            labelWrap
            form={form}
            initialValues={securitySettings ?? {}}
            labelAlign="end"
            labelCol={{ flex: WIDTH_OF_FORM_LABEL }}
            onFinish={onFinish}
            wrapperCol={{ flex: 1 }}
        >
            <Divider titlePlacement="start">{t('security:select_user_mode')}</Divider>
            <Typography.Paragraph>{t('security:select_user_mode_info')}</Typography.Paragraph>
            <RadioGroup
                label={t('security:user_mode')}
                name="userMode"
                options={userModeOptions}
                style={radioGroupStyle}
                tooltip={{ icon: UserModeModal }}
            />
            {Component}
            {mode && mode !== SecurityUserMode.SINGLE && (
                <InitialUsers showDefaultGroup={mode !== SecurityUserMode.MULTI} userGroups={userGroups} />
            )}
            <Checkbox label={t('security:allowProjectCreateDelete')} name="allowProjectCreateDelete" />
            <Checkbox
                label={t('security:allowBypassProtectedBranches')}
                name="allowBypassProtectedBranches"
                tooltip={{ icon: BypassProtectedBranchesModal }}
            />
            <Row justify="end">
                <Button htmlType="submit" type="primary">
                    {t('common:btn.apply')}
                </Button>
            </Row>
        </Form>
    )
}
