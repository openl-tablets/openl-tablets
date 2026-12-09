import { useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Avatar, Layout, Menu, MenuProps, Alert, Space } from 'antd'
import { UserOutlined } from '@ant-design/icons'
import { useStyles } from './Header.styles'
import { UserMenu } from './header/UserMenu'
import { ThemeSwitch } from './header/ThemeSwitch'
import { SettingsMenu } from './header/SettingsMenu'
import { HeaderSearch } from './header/HeaderSearch'
import { Link, useLocation } from 'react-router'
import Logo from '../components/Logo'
import { HeaderActionsSlot } from '../components/HeaderActions'
import { hasDeploymentRepositories } from '../services/deployments'
import { SystemContext } from '../contexts'
import { useAppNavigate, useScript } from '../hooks'
import { useNotificationStore } from 'store'

type MenuItem = Required<MenuProps>['items'][number]

const { Header: AntHeader } = Layout

export const Header = () => {
    const { t } = useTranslation()
    const { styles } = useStyles()
    const [isUserMenuOpen, setIsUserMenuOpen] = useState(false)
    const { systemSettings } = useContext(SystemContext)
    const notification = useNotificationStore(state => state.notification)
    const appNavigate = useAppNavigate()
    const { pathname } = useLocation()
    useScript(systemSettings?.scripts)

    const onOpenUserMenu = useCallback(() => {
        setIsUserMenuOpen(true)
    }, [])

    const onCloseUserMenu = useCallback(() => {
        setIsUserMenuOpen(false)
    }, [])

    // Deployments are only worth a tab for a user who may read at least one deployment repository.
    const [showDeployments, setShowDeployments] = useState(false)
    useEffect(() => {
        let current = true
        void hasDeploymentRepositories().then(available => {
            if (current) {
                setShowDeployments(available)
            }
        })
        return () => {
            current = false
        }
    }, [])

    const menuItems: MenuItem[] = [
        {
            key: '/projects',
            label: t('common:menu.projects'),
        },
        ...(showDeployments ? [{
            key: '/deployments',
            label: t('common:menu.deployments'),
        }] : []),
    ]

    const Notify = useMemo(() => {
        if (notification) {
            return (<Alert
                key={notification}
                banner
                closable
                title={notification}
                type="error"
            />)
        }
        return null
    }, [notification])

    const activeKeyFromPath = useMemo(() => {
        // Project pages (/projects/<id>) still belong to the Projects tab.
        if (pathname.startsWith('/projects')) {
            return '/projects'
        }
        if (pathname.startsWith('/deployments')) {
            return '/deployments'
        }
        return pathname
    }, [pathname])

    return (
        <>
            <AntHeader className={styles.header}>
                <div className={styles.brand}>
                    {/* The cube leads home, to the welcome page, as the name beside it does, which a narrow window hides. */}
                    <Link aria-hidden className="header-logo" tabIndex={-1} to="/">
                        <Logo />
                    </Link>
                    <div className="header-title">
                        <Link to="/">{t('common:openl_studio')}</Link>
                    </div>
                </div>
                <HeaderSearch />
                <Menu
                    className={styles.menu}
                    items={menuItems}
                    mode="horizontal"
                    onClick={({ key }) => appNavigate(key)}
                    selectedKeys={[activeKeyFromPath]}
                />
                <HeaderActionsSlot className={styles.actions} />
                <Space size="small">
                    <SettingsMenu />
                    <ThemeSwitch />
                    <Avatar icon={<UserOutlined />} onClick={onOpenUserMenu} />
                </Space>
                <UserMenu isOpen={isUserMenuOpen} onClose={onCloseUserMenu} />
            </AntHeader>
            {Notify}
        </>
    )
}
