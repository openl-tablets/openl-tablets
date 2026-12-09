import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { Header } from './Header'
import { hasDeploymentRepositories } from '../services/deployments'

const { appNavigateMock, pathnameRef, notificationRef } = vi.hoisted(() => ({
    appNavigateMock: vi.fn(),
    pathnameRef: { current: '/projects' },
    notificationRef: { current: '' },
}))

vi.mock('../services/deployments', () => ({ hasDeploymentRepositories: vi.fn() }))

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (key: string) => key }) }))

vi.mock('react-router', () => ({
    Link: ({ children, to, ...rest }: { children?: unknown, to: string }) => <a href={to} {...rest}>{children as never}</a>,
    useLocation: () => ({ pathname: pathnameRef.current }),
}))

vi.mock('./Header.styles', () => ({
    useStyles: () => ({ styles: new Proxy({}, { get: () => '' }) }),
}))

vi.mock('./header/UserMenu', () => ({ UserMenu: () => null }))
vi.mock('./header/ThemeSwitch', () => ({ ThemeSwitch: () => <div data-testid="theme-switch" /> }))
vi.mock('./header/SettingsMenu', () => ({ SettingsMenu: () => <div data-testid="settings-menu" /> }))
vi.mock('./header/HeaderSearch', () => ({ HeaderSearch: () => <div data-testid="header-search" /> }))
vi.mock('../components/Logo', () => ({ default: () => null }))
vi.mock('../hooks', () => ({ useAppNavigate: () => appNavigateMock, useScript: () => {} }))
vi.mock('store', () => ({
    useNotificationStore: <T,>(select: (state: { notification: string }) => T) => select({ notification: notificationRef.current }),
}))
vi.mock('../services', () => ({ CONFIG: { CONTEXT: '/web' } }))

vi.mock('antd', () => {
    interface Item { key: string, label: unknown }
    const Menu = ({ items, onClick, selectedKeys }: {
        items?: Item[]
        onClick?: (info: { key: string }) => void
        selectedKeys?: string[]
    }) => (
        <ul>
            {items?.map(item => (
                <li
                    key={item.key}
                    data-selected={selectedKeys?.includes(item.key) || undefined}
                    data-testid={`menu-${item.key}`}
                >
                    <button onClick={() => onClick?.({ key: item.key })} type="button">{item.label as never}</button>
                </li>
            ))}
        </ul>
    )
    const Layout = { Header: ({ children }: { children?: unknown }) => <header>{children as never}</header> }
    const passthrough = ({ children }: { children?: unknown }) => <div>{children as never}</div>
    const Alert = ({ title }: { title?: unknown }) => <div data-testid="notification">{title as never}</div>
    return {
        Alert,
        Avatar: passthrough,
        Col: passthrough,
        Layout,
        Menu,
        Row: passthrough,
        Space: passthrough,
    }
})

vi.mock('@ant-design/icons', () => ({ UserOutlined: () => null }))

describe('Header', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        vi.resetModules()
        pathnameRef.current = '/projects'
        notificationRef.current = ''
    })

    it('shows the notification an administrator sent to every user', async () => {
        vi.mocked(hasDeploymentRepositories).mockResolvedValue(false)
        notificationRef.current = 'Studio restarts at 5 PM'

        render(<Header />)

        expect((await screen.findByTestId('notification')).textContent).toBe('Studio restarts at 5 PM')
    })

    it('offers the deployments tab to a user who may read a deployment repository', async () => {
        vi.mocked(hasDeploymentRepositories).mockResolvedValue(true)

        render(<Header />)

        expect(await screen.findByTestId('menu-/deployments')).toBeTruthy()
    })

    it('hides the deployments tab from a user who may read none', async () => {
        vi.mocked(hasDeploymentRepositories).mockResolvedValue(false)

        render(<Header />)

        await waitFor(() => expect(hasDeploymentRepositories).toHaveBeenCalled())
        expect(screen.queryByTestId('menu-/deployments')).toBeNull()
        // The tab it cannot offer never costs the user the one beside it.
        expect(screen.getByTestId('menu-/projects')).toBeTruthy()
    })

    it('moves the highlight with the location and drops it on screens without a tab', async () => {
        vi.mocked(hasDeploymentRepositories).mockResolvedValue(true)

        const { rerender } = render(<Header />)
        expect((await screen.findByTestId('menu-/projects')).getAttribute('data-selected')).toBe('true')
        // A project page still belongs to the Projects tab.
        pathnameRef.current = '/projects/abc'
        rerender(<Header />)
        expect(screen.getByTestId('menu-/projects').getAttribute('data-selected')).toBe('true')

        // Administration has no tab of its own, so no tab may stay lit.
        pathnameRef.current = '/administration/system'
        rerender(<Header />)
        expect(screen.getByTestId('menu-/projects').getAttribute('data-selected')).toBeNull()
    })

    it('leads home, to the welcome page, from the cube as from the name, which a narrow window hides', () => {
        vi.mocked(hasDeploymentRepositories).mockResolvedValue(false)

        const { container } = render(<Header />)

        const cube = container.querySelector('a.header-logo')
        expect(cube).toHaveAttribute('href', '/')
        // The name is the link a reader tabs to; the cube beside it is not a second stop.
        expect(cube).toHaveAttribute('tabindex', '-1')
        expect(screen.getByRole('link', { name: 'common:openl_studio' })).toHaveAttribute('href', '/')
    })

    it('puts the one search between the name of the application and the tabs', async () => {
        vi.mocked(hasDeploymentRepositories).mockResolvedValue(true)

        render(<Header />)

        const search = screen.getByTestId('header-search')
        expect(screen.getByText('common:openl_studio').compareDocumentPosition(search))
            .toBe(Node.DOCUMENT_POSITION_FOLLOWING)
        expect(search.compareDocumentPosition(await screen.findByTestId('menu-/projects')))
            .toBe(Node.DOCUMENT_POSITION_FOLLOWING)
    })

    it('offers My Settings and the theme switcher beside the avatar', async () => {
        vi.mocked(hasDeploymentRepositories).mockResolvedValue(true)

        render(<Header />)

        const settings = await screen.findByTestId('settings-menu')
        expect(settings.compareDocumentPosition(screen.getByTestId('theme-switch')))
            .toBe(Node.DOCUMENT_POSITION_FOLLOWING)
    })

    it('switches tabs through the app instead of loading the page anew', async () => {
        vi.mocked(hasDeploymentRepositories).mockResolvedValue(true)

        render(<Header />)

        await userEvent.click(await screen.findByText('common:menu.deployments'))
        expect(appNavigateMock).toHaveBeenCalledWith('/deployments')
    })
})
