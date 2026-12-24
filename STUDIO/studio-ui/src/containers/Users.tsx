import React, { useState, useEffect, useMemo, useContext } from 'react'
import { App, Badge, Button, Row, Table, Typography, Tooltip, theme } from 'antd'
import {
    DeleteOutlined,
    EditOutlined,
    ExclamationCircleOutlined,
    ExclamationCircleTwoTone,
} from '@ant-design/icons'
import dayjs from 'dayjs'
import { apiCall } from 'services'
import { useTranslation } from 'react-i18next'
import { SystemContext } from '../contexts'
import { UserGroupType } from '../constants'
import { UserDetails } from '../types/user'
import { ColumnsType } from 'antd/es/table/interface'
import { RenderGroupCell, type SelectedGroup } from './users/RenderGroupCell'
import { GroupsLoadError } from './groups/GroupsLoadError'
import { useGroups } from './groups/useGroups'
import { formatDateTime, useDateFormats } from '../utils/dateFormat'
import { tablePagination } from '../utils/tablePagination'
import { EditUserGroupDetailsWithAccessRights } from './EditUserGroupDetailsWithAccessRights'
import { DefaultGroupInfo } from '../components/DefaultGroupInfo'
import { useSearchScope } from '../hooks/useSearchScope'

export const Users: React.FC = () => {
    const { modal } = App.useApp()
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const { isExternalAuthSystem, isGroupsManagementEnabled, systemSettings } = useContext(SystemContext)
    const [selectedUser, setSelectedUser] = useState<UserDetails>()
    const [users, setUsers] = useState<UserDetails[]>([])
    const { groups, error: groupsError, reloadGroups } = useGroups()
    const [isLoading, setIsLoading] = useState(false)
    const [isEditDrawerOpen, setIsEditDrawerOpen] = useState(false)
    const [searchText, setSearchText] = useState('')
    useSearchScope({
        id: 'users',
        label: t('common:search.scopes.users'),
        onChange: setSearchText,
        placeholder: t('users:search_placeholder'),
        value: searchText,
    })

    const filteredUsers = useMemo(() => {
        const needle = searchText.trim().toLowerCase()
        return users.filter((user) => !needle || [user.username, user.displayName, user.email]
            .some((value) => value?.toLowerCase().includes(needle)))
    }, [users, searchText])

    const showEditUserDrawer = () => {
        setIsEditDrawerOpen(true)
    }

    // The group a tag of the table names, opened in a drawer of its own: one for the table, not one for every tag.
    const [openedGroup, setOpenedGroup] = useState<SelectedGroup>()

    const hideEditUserDrawer = () => {
        setIsEditDrawerOpen(false)
        setSelectedUser(undefined)
    }

    const fetchUsers = async () => {
        setIsLoading(true)
        try {
            const response: unknown = await apiCall('/users')
            // A failed read was reported by apiCall and keeps the users shown.
            if (Array.isArray(response)) {
                setUsers(response)
            }
        } finally {
            setIsLoading(false)
        }
    }

    useEffect(() => {
        void fetchUsers()
    }, [])

    const removeUser = (username: string) => {
        modal.confirm({
            className: 'confirm-user-modal',
            title: t('users:confirm_deletion'),
            content: t('users:confirm_delete_user'),
            onOk: () => {
                // A refusal, such as for a user another administrator has deleted meanwhile, is told over the list,
                // which is read again either way, rather than by an error page in its place.
                void apiCall(`/users/${encodeURIComponent(username)}`, {
                    method: 'DELETE',
                }, { suppressErrorPages: true })
                    .then(fetchUsers)
            },
            onCancel: () => {},
        })
    }

    const onEditUser = (record: UserDetails, event?: React.MouseEvent) => {
        if (event && !(event.target instanceof HTMLElement && event.target.className.includes('ant-table-cell'))) {
            return
        }
        setSelectedUser({ ...record })
        showEditUserDrawer()
    }

    const dateFormats = useDateFormats()
    const allColumns: ColumnsType<UserDetails> = [
        {
            title: t('users:users_table.username'),
            key: 'username',
            sorter: (a, b) => a.username.localeCompare(b.username),
            render: ({ username, userGroups, unsafePassword }) => {
                const userNameComponent = Array.isArray(userGroups) && userGroups.some(({ type }) => type === UserGroupType.Admin)
                    ? [<Typography.Text key="name" strong>{username}</Typography.Text>]
                    : [username]

                if (unsafePassword) {
                    userNameComponent.push(
                        <Tooltip key="unsafe-password" title={t('users:unsafe_default_password')}>
                            <ExclamationCircleOutlined style={{ color: token.colorError, marginInlineStart: token.marginXXS }} />
                        </Tooltip>
                    )
                }

                return userNameComponent
            },
        },
        {
            title: t('users:users_table.full_name'),
            dataIndex: 'displayName',
            key: 'displayName',
            sorter: (a, b) => (a.displayName ?? '').localeCompare(b.displayName ?? ''),
        },
        {
            title: t('users:users_table.email'),
            dataIndex: 'email',
            key: 'email',
            sorter: (a, b) => (a.email ?? '').localeCompare(b.email ?? ''),
            render: (email, record) => {
                if (record.externalFlags && !record.externalFlags.emailVerified && systemSettings?.supportedFeatures?.emailVerification) {
                    return (
                        <span>
                            {email}{' '}
                            <Tooltip title={t('users:email_not_verified')}>
                                <ExclamationCircleTwoTone twoToneColor={token.colorWarning} />
                            </Tooltip>
                        </span>
                    )
                }
                return email
            },
        },
        {
            title: t('users:users_table.groups'),
            dataIndex: 'userGroups',
            key: 'userGroups',
            render: (_, { userGroups, notMatchedExternalGroupsCount, username }) => (
                <RenderGroupCell
                    groups={groups}
                    notMatchedExternalGroupsCount={notMatchedExternalGroupsCount}
                    onOpenGroup={setOpenedGroup}
                    userGroups={userGroups}
                    username={username}
                />
            ),
        },
        {
            title: t('users:users_table.last_login'),
            dataIndex: 'lastLoginTime',
            key: 'lastLoginTime',
            defaultSortOrder: 'descend',
            sorter: (a, b) => (a.lastLoginTime ? dayjs(a.lastLoginTime).valueOf() : 0)
                - (b.lastLoginTime ? dayjs(b.lastLoginTime).valueOf() : 0),
            render: (lastLoginTime: string | undefined, { online }) => {
                const lastLoginComponent = lastLoginTime
                    ? <span>{formatDateTime(lastLoginTime, dateFormats)}</span>
                    : <Typography.Text type="secondary">{t('users:users_table.never_logged_in')}</Typography.Text>

                if (online) {
                    return <Badge dot color="green">{lastLoginComponent}</Badge>
                }

                return lastLoginComponent
            },
        },
        {
            title: t('users:users_table.actions'),
            width: 150,
            render: (_: string, record: UserDetails) => {
                const canDelete = !record.superUser && !record.currentUser
                let deleteTooltip = ''
                if (record.superUser) {
                    deleteTooltip = t('users:cannot_delete_superuser')
                } else if (record.currentUser) {
                    deleteTooltip = t('users:cannot_delete_yourself')
                }
                return (
                    <>
                        <Button
                            icon={<EditOutlined />}
                            onClick={() => onEditUser(record)}
                            type="text"
                        />
                        <Tooltip title={deleteTooltip}>
                            <Button
                                disabled={!canDelete}
                                icon={<DeleteOutlined />}
                                onClick={canDelete ? () => removeUser(record.username) : undefined}
                                type="text"
                            />
                        </Tooltip>
                    </>
                )
            },
        },
    ]

    const columns = isGroupsManagementEnabled
        ? allColumns
        : allColumns.filter((column) => column.key !== 'userGroups')

    return (
        <>
            {isGroupsManagementEnabled && <DefaultGroupInfo />}
            {isGroupsManagementEnabled && groupsError && <GroupsLoadError onRetry={reloadGroups} />}
            <Table
                columns={columns}
                dataSource={filteredUsers}
                loading={isLoading}
                pagination={tablePagination(t)}
                rowKey={(record) => record.username}
                onRow={(record) => ({
                    onDoubleClick: (event) => onEditUser(record, event),
                })}
            />
            {!isExternalAuthSystem && (
                <Row justify="end">
                    <Button
                        onClick={showEditUserDrawer}
                        style={{ marginTop: 20 }}
                        type="primary"
                    >
                        {t('users:add_user')}
                    </Button>
                </Row>
            )}
            <EditUserGroupDetailsWithAccessRights
                isOpenFromParent={isEditDrawerOpen}
                isPrincipal={true}
                newUser={!selectedUser}
                onClose={hideEditUserDrawer}
                reloadUsers={fetchUsers}
                sid={selectedUser?.username}
                user={selectedUser}
            />
            <EditUserGroupDetailsWithAccessRights
                group={openedGroup}
                isOpenFromParent={openedGroup !== undefined}
                onClose={() => setOpenedGroup(undefined)}
                reloadGroups={reloadGroups}
                reloadUsers={fetchUsers}
                sid={openedGroup?.name}
            />
        </>
    )
}
