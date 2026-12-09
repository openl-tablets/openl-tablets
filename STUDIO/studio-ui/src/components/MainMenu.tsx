import React, { useContext } from 'react'
import { Menu } from 'antd'
import type { MenuProps } from 'antd'
import { useLocation, useNavigate } from 'react-router'
import { useTranslation } from 'react-i18next'
import {
    AuditOutlined,
    CloudDownloadOutlined,
    DatabaseOutlined,
    KeyOutlined,
    MailOutlined,
    NotificationOutlined,
    NumberOutlined,
    SafetyOutlined,
    TeamOutlined,
    ToolOutlined,
    UserOutlined,
} from '@ant-design/icons'
import { PermissionContext, SystemContext } from '../contexts'
import { useStyles } from './MainMenu.styles'

type MenuItem = Required<MenuProps>['items'][number]

const MenuItems = {
    userProfile: '/administration/user/profile',
    userTokens: '/administration/user/tokens',
    repositories: '/administration/repositories/design',
    system: '/administration/system',
    security: '/administration/security',
    users: '/administration/admin/management/users',
    groups: '/administration/admin/management/groups',
    notification: '/administration/notification',
    tags: '/administration/tags',
    mail: '/administration/mail',
    maven: '/administration/maven',
    audit: '/administration/audit',
}

/**
 * The item of the page at a path: the System page for the administration itself, the one item of the repositories for
 * each of their tabs, and the item of the path for any other page.
 */
const keyOf = (pathname: string) => {
    let end = pathname.length
    while (pathname.endsWith('/', end)) {
        end--
    }
    const path = pathname.slice(0, end)
    if (path === '/administration') {
        return MenuItems.system
    }
    return path.startsWith('/administration/repositories/') ? MenuItems.repositories : path
}

const MainMenu: React.FC = () => {
    const { t } = useTranslation()
    const { styles } = useStyles()
    const { hasAdminPermission } = useContext(PermissionContext)
    const {
        isUserManagementEnabled,
        isGroupsManagementEnabled,
        isPersonalAccessTokenEnabled,
        isAuditLogEnabled,
    } = useContext(SystemContext)
    const navigate = useNavigate()
    const location = useLocation()

    const item = (key: string, icon: React.ReactNode, label: string): MenuItem => ({
        key,
        icon,
        label: t(`common:menu.${label}`),
    })
    const items: MenuItem[] = [
        item(MenuItems.userProfile, <UserOutlined />, 'my_profile'),
        ...(isPersonalAccessTokenEnabled
            ? [item(MenuItems.userTokens, <KeyOutlined />, 'personal_access_tokens')]
            : []),
        { type: 'divider' },
        ...(hasAdminPermission() ? [
            item(MenuItems.repositories, <DatabaseOutlined />, 'repositories'),
            item(MenuItems.system, <ToolOutlined />, 'system'),
            item(MenuItems.security, <SafetyOutlined />, 'security'),
            ...(isUserManagementEnabled ? [item(MenuItems.users, <UserOutlined />, 'users')] : []),
            ...(isGroupsManagementEnabled
                ? [item(MenuItems.groups, <TeamOutlined />, 'groups')]
                : []),
            ...(isAuditLogEnabled ? [item(MenuItems.audit, <AuditOutlined />, 'audit_log')] : []),
            item(MenuItems.notification, <NotificationOutlined />, 'notification'),
            item(MenuItems.tags, <NumberOutlined />, 'tags'),
            item(MenuItems.mail, <MailOutlined />, 'mail'),
            item(MenuItems.maven, <CloudDownloadOutlined />, 'maven'),
        ] : []),
    ]

    return (
        <div className={styles.root} id="main-menu">
            <Menu
                items={items}
                selectedKeys={[keyOf(location.pathname)]}
                onClick={({ key }) => {
                    void navigate(key)
                }}
            />
        </div>
    )
}

export default MainMenu
