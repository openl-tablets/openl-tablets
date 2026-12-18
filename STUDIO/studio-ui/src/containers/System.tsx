import { App, Button, Col, Divider, Form, Typography, Row, theme } from 'antd'
import type { FormRule } from 'antd'
import React, { useContext, useEffect } from 'react'
import { WarningFilled } from '@ant-design/icons'
import { Trans, useTranslation } from 'react-i18next'
import { apiCall } from '../services'
import { EmptyError, LOCAL_LOAD_API_OPTIONS } from '../services/apiCall'
import { errorMessage } from '../utils/errorMessage'
import { Input, InputNumber, Checkbox, InputPassword } from '../components'
import { WIDTH_OF_FORM_LABEL } from '../constants'
import { SystemContext } from '../contexts'
import { mergePatch } from '../services/requests'

interface SystemSettings {
    auditOutputsConsole: boolean
    auditRetention: string
    autoCompile: boolean
    dispatchingValidationEnabled: boolean
    detectProjectsByExcelFiles: boolean
    formatTablesOnSave: boolean
    ignoredPaths: string
    projectHistoryCount: number
    testRunThreadCount: number | string
    updateSystemProperties: boolean
    db: {
        maximumPoolSize: number
        password: string
        url: string
        user: string
    }
    /** The experimental features, each off by default. */
    experimental: {
        markdownTables: boolean
    }
}

/**
 * Tests run in a whole number of threads, from 1 to 999,999,999. The field keeps the text as typed, so a letter,
 * a symbol, a fraction, a negative number or a blank is refused with a message instead of being dropped.
 *
 * Nine digits at most keep the count within what the settings hold, so it is sent as the number typed.
 */
export const THREAD_COUNT_RULE: FormRule = { required: true, pattern: /^[1-9]\d{0,8}$/ }

/**
 * A period setting, read as the server reads it: a number with its unit, such as 90d, 2w, 6m or 1y, or a period in
 * ISO 8601, such as P1Y6M. The period is longer than zero, and a number without its unit is refused. An empty value
 * stands for no period.
 */
export const PERIOD_RULE: FormRule = {
    validator: (_, value: unknown) => {
        const text = typeof value === 'string' ? value.trim() : ''
        const valid = !text || (/^P?(\d+Y)?(\d+M)?(\d+W)?(\d+D)?$/i.test(text) && /[1-9]/.test(text))
        return valid ? Promise.resolve() : Promise.reject(new Error(text))
    },
}

/** Options of an action of the page: a refusal is told over the page, not by an error page in its place. */
const REFUSAL_OVER_THE_PAGE = { suppressErrorPages: true }

export const System: React.FC = () => {
    const { modal, notification } = App.useApp()
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const { isAuditLogEnabled } = useContext(SystemContext)
    const [systemSettings, setSystemSettings] = React.useState<SystemSettings | undefined>()
    const [form] = Form.useForm()

    const fetchSystemSettings = async () => {
        // Fetch system settings from the server
        const response = await apiCall('/admin/settings/system')
        setSystemSettings(response)
    }

    const deleteAllHistory = async () => {
        // A refused request was reported by apiCall over the page, which then answers with nothing.
        if (await apiCall('/admin/local-history', { method: 'DELETE' }, REFUSAL_OVER_THE_PAGE)) {
            notification.success({
                title: t('system:delete_all_history_success'),
            })
        }
    }

    const showDeleteAllHistoryConfirm = () => {
        // Show confirmation dialog before deleting all history
        modal.confirm({
            title: t('system:confirm_delete_all_history'),
            content: t('system:confirm_delete_all_history_message'),
            onOk: deleteAllHistory,
        })
    }

    const showApplyConfirm = () => {
        // Show confirmation dialog before applying changes
        modal.confirm({
            title: t('system:confirm_apply_settings'),
            content: t('system:confirm_apply_settings_message'),
            onOk: () => {
                form.submit()
            },
        })
    }

    const showRestoreDefaultsConfirm = () => {
        // Show confirmation dialog before restoring defaults
        modal.confirm({
            title: t('system:confirm_restore_defaults'),
            content: t('system:confirm_restore_defaults_message'),
            onOk: () => {
                // A refused request was reported by apiCall over the page, which then answers with nothing.
                void apiCall('/admin/settings/system', { method: 'DELETE' }, REFUSAL_OVER_THE_PAGE)
                    .then(restored => {
                        if (restored) {
                            window.location.reload()
                        }
                    })
            },
        })
    }

    const onFinish = async (values: SystemSettings) => {
        // Apply the changes to the system settings
        await apiCall('/admin/settings/system', mergePatch({ ...values, testRunThreadCount: Number(values.testRunThreadCount) }), LOCAL_LOAD_API_OPTIONS).then(() => {
            window.location.reload()
        }).catch((e: unknown) => {
            // Told over the form that is kept; an expired session is answered by the login prompt instead.
            if (!(e instanceof EmptyError)) {
                notification.error({ title: `${t('common:error')}: ${errorMessage(e)}` })
            }
        })
    }

    useEffect(() => {
        void fetchSystemSettings()
    }, [])

    if (!systemSettings) {
        return null
    }

    return (
        <Form
            labelWrap
            form={form}
            initialValues={systemSettings}
            labelAlign="end"
            labelCol={{ flex: WIDTH_OF_FORM_LABEL }}
            onFinish={onFinish}
            wrapperCol={{ flex: 1 }}
        >
            <Divider titlePlacement="start">{t('system:core')}</Divider>
            <Checkbox
                label={t('system:dispatching_validation')}
                name="dispatchingValidationEnabled"
            />
            <Checkbox
                label={t('system:verify_on_edit')}
                name="autoCompile"
            />
            <Divider titlePlacement="start">{t('system:testing')}</Divider>
            <Input
                label={t('system:thread_number_for_tests')}
                name="testRunThreadCount"
                rules={[{ ...THREAD_COUNT_RULE, message: t('system:thread_number_invalid') }]}
            />
            <Divider titlePlacement="start">{t('system:projects')}</Divider>
            <Row data-testid="project-history-settings" gutter={8} wrap={false}>
                <Col flex="auto">
                    <InputNumber
                        label={t('system:maximum_count_of_changes')}
                        name="projectHistoryCount"
                    />
                </Col>
                <Col flex="none">
                    <Button onClick={showDeleteAllHistoryConfirm}>{t('system:clear_all_history')}</Button>
                </Col>
            </Row>
            <Checkbox
                label={t('system:detect_projects_by_excel_files')}
                name="detectProjectsByExcelFiles"
                tooltip={t('system:detect_projects_by_excel_files_info')}
            />
            <Input
                label={t('system:ignored_paths')}
                name="ignoredPaths"
                tooltip={t('system:ignored_paths_info')}
            />
            <Divider titlePlacement="start">{t('system:other')}</Divider>
            <Checkbox
                label={t('system:format_tables_on_save')}
                name="formatTablesOnSave"
                tooltip={t('system:format_tables_on_save_info')}
            />
            <Checkbox
                label={t('system:update_table_properties')}
                name="updateSystemProperties"
            />
            {isAuditLogEnabled && (
                <>
                    <Divider titlePlacement="start">{t('system:audit_log')}</Divider>
                    <Input
                        label={t('system:audit_retention')}
                        name="auditRetention"
                        placeholder={t('system:audit_retention_forever')}
                        rules={[{ ...PERIOD_RULE, message: t('system:audit_retention_invalid') }]}
                        tooltip={t('system:audit_retention_info')}
                    />
                    <Checkbox
                        label={t('system:audit_outputs_console')}
                        name="auditOutputsConsole"
                        tooltip={t('system:audit_outputs_console_info')}
                    />
                </>
            )}
            <Divider titlePlacement="start">{t('system:experimental')}</Divider>
            <Typography.Paragraph>
                {t('system:experimental_info')}
            </Typography.Paragraph>
            <Checkbox
                label={t('system:markdown_tables')}
                name={['experimental', 'markdownTables']}
                tooltip={t('system:markdown_tables_info')}
            />
            <Divider titlePlacement="start">{t('system:database_configuration')}</Divider>
            <Typography.Paragraph>
                {t('system:database_configuration_info')}
            </Typography.Paragraph>
            <Input label={t('system:db_url')} name={['db', 'url']} />
            <Input label={t('system:login')} name={['db', 'user']} />
            <InputPassword label={t('system:password')} name={['db', 'password']} />
            <InputNumber label={t('system:maximum_pool_size')} name={['db', 'maximumPoolSize']} />
            <Row justify="end">
                <Button onClick={showApplyConfirm} type="primary">
                    {t('common:btn.apply')}
                </Button>
            </Row>
            <Divider style={{ color: token.colorError }} titlePlacement="start">{t('system:reset_settings')}</Divider>
            <p>
                <WarningFilled style={{ color: token.colorError }} />
                <Trans
                    components={[<b key="b" style={{ color: token.colorError }} />]}
                    i18nKey="system:restore_defaults_warning"
                />
            </p>
            <Row justify="end">
                <Button danger onClick={showRestoreDefaultsConfirm}>
                    {t('system:restore_defaults_and_restart')}
                </Button>
            </Row>
        </Form>
    )
}
