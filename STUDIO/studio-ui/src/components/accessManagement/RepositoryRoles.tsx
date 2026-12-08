import React, { useMemo } from 'react'
import { Button, Divider, Flex, Form, Select as AntdSelect } from 'antd'
import type { DefaultOptionType } from 'antd/es/select'
import { DeleteOutlined, PlusOutlined } from '@ant-design/icons'
import { NONE_ROLE_VALUE, REPOSITORY_SEARCH, roleOptions } from './utils'
import { useTranslation } from 'react-i18next'
import { Repository } from '../../types/repositories'

const TEXTS = {
    design: {
        role: 'users:default_design_repository_role',
        roleTooltip: 'users:default_design_repository_role_tooltip',
        repository: 'common:design_repository',
    },
    deploy: {
        role: 'users:default_deploy_repository_role',
        roleTooltip: 'users:default_deploy_repository_role_tooltip',
        repository: 'common:deploy_repository',
    },
} as const

interface RepositoryRolesProps {
    /** Whose roles are edited: the form keeps them in `<kind>RootRole` and `<kind>Repos`. */
    kind: keyof typeof TEXTS
    repositories: Repository[]
    /** The repositories that already have a role, which cannot be chosen once more. */
    selectedRepositories: string[]
}

/** The default role in the repositories of a kind, and the roles in each of them. */
export const RepositoryRoles: React.FC<RepositoryRolesProps> = ({ kind, repositories, selectedRepositories }) => {
    const { t } = useTranslation()
    const texts = TEXTS[kind]

    const repositoryOptions: DefaultOptionType[] = useMemo(() => {
        return repositories.map(repository => ({
            label: repository.name,
            value: repository.aclId,
            disabled: selectedRepositories.includes(repository.aclId)
        }))
    }, [repositories, selectedRepositories])

    const defaultRoleOptions = useMemo(() => ([
        { label: t('common:none'), value: NONE_ROLE_VALUE },
        ...roleOptions
    ]), [t])

    return (
        <>
            <Form.Item
                label={t(texts.role)}
                name={`${kind}RootRole`}
                style={{ width: '100%' }}
                tooltip={t(texts.roleTooltip)}
            >
                <AntdSelect
                    options={defaultRoleOptions}
                    placeholder={t('common:select_role')}
                    style={{ width: '100%' }}
                />
            </Form.Item>
            <Divider size="middle" />
            <Form.List name={`${kind}Repos`}>
                {(fields, { add, remove }) => (
                    <>
                        {fields.map(({ key, name, ...restField }) => (
                            <Flex key={key} align="center" gap="small" style={{ marginBottom: 8 }}>
                                <Form.Item
                                    {...restField}
                                    name={[name, 'id']}
                                    rules={[{ required: true, message: t('common:select_repository') }]}
                                    style={{ flex: 1, minWidth: 0, marginBottom: 0 }}
                                >
                                    <AntdSelect
                                        options={repositoryOptions}
                                        placeholder={t(texts.repository)}
                                        showSearch={REPOSITORY_SEARCH}
                                        style={{ width: '100%' }}
                                    />
                                </Form.Item>
                                <Form.Item
                                    {...restField}
                                    name={[name, 'role']}
                                    rules={[{ required: true, message: t('common:select_role') }]}
                                    style={{ flex: 1, minWidth: 0, marginBottom: 0 }}
                                >
                                    <AntdSelect
                                        options={roleOptions}
                                        placeholder={t('common:role_t')}
                                        style={{ width: '100%' }}
                                    />
                                </Form.Item>
                                <Button
                                    aria-label={t('common:btn.delete')}
                                    icon={<DeleteOutlined />}
                                    onClick={() => remove(name)}
                                    style={{ flexShrink: 0, alignSelf: 'flex-start' }}
                                    type="text"
                                />
                            </Flex>
                        ))}
                        <Form.Item style={{ marginTop: 24 }}>
                            <Button block icon={<PlusOutlined />} onClick={() => add()} type="dashed">
                                {t('common:add_role')}
                            </Button>
                        </Form.Item>
                    </>
                )}
            </Form.List>
        </>
    )
}
