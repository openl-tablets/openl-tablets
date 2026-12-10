import { act, render, screen } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { useAppStore } from 'store'
import { DefaultLayout } from './DefaultLayout'

const drawn = vi.hoisted(() => ({ header: 0 }))

vi.mock('containers/Header', () => ({
    Header: () => {
        drawn.header += 1
        return <header />
    },
}))
vi.mock('containers/DeployModal', () => ({ DeployModal: () => null }))
vi.mock('containers/MergeModal', () => ({ MergeModal: () => null }))
vi.mock('containers/DeleteBranchModal', () => ({ DeleteBranchModal: () => null }))
vi.mock('containers/projects/OpenProjectModal', () => ({ OpenProjectModal: () => null }))
vi.mock('containers/DeleteProjectModal', () => ({ DeleteProjectModal: () => null }))
vi.mock('containers/TableInput', () => ({
    BenchmarkLaunchHost: () => null,
    RunLaunchHost: () => null,
    TestsLaunchHost: () => null,
    TraceLaunchHost: () => null,
}))
vi.mock('containers/TableGraphModal', () => ({ TableGraphModal: () => null }))
vi.mock('containers/UpdateModuleModal', () => ({ UpdateModuleModal: () => null }))
vi.mock('containers/UpdateProjectModal', () => ({ UpdateProjectModal: () => null }))
vi.mock('containers/CreateTableModal', () => ({ CreateTableModal: () => null }))
vi.mock('containers/CopyTableModal', () => ({ CopyTableModal: () => null }))
vi.mock('containers/ExportProjectModalHost', () => ({ ExportProjectModalHost: () => null }))
vi.mock('components/LoadingOverlay', () => ({ LoadingOverlay: () => null }))
vi.mock('hooks/useWorkspaceChanges', () => ({ useWorkspaceChanges: () => undefined }))
vi.mock('pages/403', () => ({ default: () => <p>Forbidden page</p> }))
vi.mock('pages/404', () => ({ default: () => <p>Not Found page</p> }))
vi.mock('pages/500', () => ({ default: () => <p>Server Error page</p> }))

const renderLayout = () => {
    const router = createMemoryRouter([{
        element: <DefaultLayout />,
        children: [
            { path: '/', element: <p>Home screen</p> },
            { path: '/other', element: <p>Other screen</p> },
        ],
    }])
    render(<RouterProvider router={router} />)
    return router
}

describe('DefaultLayout', () => {
    beforeEach(() => {
        drawn.header = 0
        useAppStore.setState({ showForbidden: false, showNotFound: false, showServerError: false, loaderCount: 0 })
    })

    it('is not drawn again, header and all, while the loading overlay comes and goes', () => {
        renderLayout()
        const before = drawn.header

        act(() => useAppStore.getState().showLoader())
        act(() => useAppStore.getState().hideLoader())

        expect(drawn.header).toBe(before)
        expect(screen.getByText('Home screen')).toBeInTheDocument()
    })

    it('shows an error page in place of the screen until the reader goes elsewhere', async () => {
        const router = renderLayout()

        act(() => useAppStore.getState().setShowNotFound(true))
        expect(screen.getByText('Not Found page')).toBeInTheDocument()
        expect(screen.queryByText('Home screen')).toBeNull()

        await act(() => router.navigate('/other'))

        expect(screen.getByText('Other screen')).toBeInTheDocument()
        expect(useAppStore.getState().showNotFound).toBe(false)
    })
})
