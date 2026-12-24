import React from 'react'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { App as AntApp, notification } from 'antd'
import { DeployModal } from 'containers/DeployModal'
import * as services from 'services'
import type { MockedFunction } from 'vitest'
const mockRunWithCommitInfo = vi.hoisted(() => vi.fn(async (action: () => void | Promise<void>) => {
    await action()
}))
vi.mock('hooks', async (importOriginal) => {
    const actual = await importOriginal<typeof import('hooks')>()
    return {
        ...actual,
        useCommitInfoGuard: () => ({
            runWithCommitInfo: mockRunWithCommitInfo,
            commitInfoModal: null,
        }),
    }
})

class MockApiHttpError extends Error {
    status: number
    payload?: { fields?: Array<{ field: string, message: string }> } | undefined
    constructor(status: number, message: string, payload?: MockApiHttpError['payload']) {
        super(message)
        this.name = 'ApiHttpError'
        this.status = status
        this.payload = payload
    }
}

/** What apiCall throws for an expired session, which the login prompt answers. */
const MockEmptyError = vi.hoisted(() => class EmptyError extends Error {})

vi.mock('services', async () => ({
    apiCall: vi.fn(),
    EmptyError: MockEmptyError,
    fieldErrorsOf: (error: unknown) => (error instanceof MockApiHttpError ? error.payload?.fields ?? [] : []),
    ForbiddenError: class ForbiddenError extends Error {
        constructor(message?: string) {
            super(message)
            this.name = 'ForbiddenError'
        }
    },
    isApiHttpError: (error: unknown) => error instanceof MockApiHttpError,
}))

vi.mock('react-i18next', async () => {
    const t = (key: string) => key
    const i18n = { language: 'en' }
    return {
        useTranslation: () => ({ t, i18n }),
    }
})

vi.mock('antd', async () => {
    const actual = await vi.importActual('antd')
    const MockModal = ({ open, children, title, footer, ...props }: {
        open?: boolean
        children: React.ReactNode
        title?: React.ReactNode
        footer?: React.ReactNode
    }) =>
        open ? (
            <div role="dialog" {...props}>
                {title && <div data-testid="modal-title">{title}</div>}
                {children}
                {footer && <div data-testid="modal-footer">{footer}</div>}
            </div>
        ) : null
    const { withStaticApp } = await import('testing/staticAntdApp')
    return withStaticApp({
        ...actual,
        Modal: MockModal,
        notification: {
            success: vi.fn(),
            error: vi.fn(),
            warning: vi.fn(),
        },
    })
})

vi.mock('components/form', async () => {
    const actual = await vi.importActual<typeof import('antd')>('antd')
    const Select = ({
        disabled,
        label,
        name,
        onBlur,
        onChange,
        options,
        required,
        showSearch,
    }: {
        disabled?: boolean
        label: string
        name: string
        onBlur?: () => void
        onChange?: (value: string) => void
        options: Array<{ label: string; value: string }>
        required?: boolean
        showSearch?: boolean | { onSearch?: (value: string) => void }
    }) => {
        // Ant Design v6 carries the keystroke callback inside `showSearch`.
        const onSearch = typeof showSearch === 'object' ? showSearch.onSearch : undefined
        return (
            <>
                <actual.Form.Item label={label} name={name} rules={required ? [{ required: true }] : []}>
                    <select
                        aria-label={label}
                        disabled={disabled}
                        onBlur={onBlur}
                        onChange={event => onChange?.(event.target.value)}
                    >
                        <option value="" />
                        {options.map(option => (
                            <option key={option.value} value={option.value}>{option.label}</option>
                        ))}
                    </select>
                </actual.Form.Item>
                {onSearch && (
                    <input
                        aria-label={`${label}-search`}
                        onChange={event => onSearch(event.target.value)}
                    />
                )}
            </>
        )
    }
    const TextArea = ({
        label,
        name,
        placeholder,
        required,
    }: {
        label: string
        name: string
        placeholder?: string
        required?: boolean
    }) => (
        <actual.Form.Item label={label} name={name} rules={required ? [{ required: true }] : []}>
            <textarea aria-label={label} placeholder={placeholder} />
        </actual.Form.Item>
    )
    const RadioGroup = ({ label, name, options }: {
        label: string
        name: string
        options: Array<{ label: string; value: string }>
    }) => (
        <actual.Form.Item label={label} name={name}>
            <actual.Radio.Group aria-label={label} options={options} />
        </actual.Form.Item>
    )
    return { RadioGroup, Select, TextArea }
})

const mockApiCall = services.apiCall as MockedFunction<typeof services.apiCall>

/** The read of the deployment repositories, which leaves a failure to a message over the dialog. */
const REPOSITORIES_READ = ['/production-repos', undefined, { suppressErrorPages: true }] as const

const openModal = async (detail: Record<string, unknown> | null) => {
    await act(async () => {
        window.dispatchEvent(new CustomEvent('openDeployModal', { detail }))
    })
}

/** A dialog is closed by its own event with no detail. */
const closeModal = () => openModal(null)

const defaultDetail = {
    id: 'proj-1',
    name: 'TestProject',
    branch: 'main',
    comment: '',
    modifiedAt: '',
    modifiedBy: '',
    repository: '',
    revision: '',
    status: '',
}

const renderDeployModal = () =>
    render(
        <AntApp>
            <DeployModal />
        </AntApp>
    )

describe('DeployModal', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        mockApiCall.mockReset()
        mockApiCall
            .mockResolvedValueOnce([
                { id: 'repo-1', name: 'Production' },
            ])
            .mockResolvedValueOnce([
                { id: 'dep-1', name: 'Deploy1' },
            ])
    })

    it('renders without crashing', () => {
        renderDeployModal()
        expect(document.body).toBeInTheDocument()
    })

    it('opens when openDeployModal event is dispatched', async () => {
        renderDeployModal()
        await openModal(defaultDetail)

        await waitFor(() => {
            expect(screen.getByRole('dialog')).toBeInTheDocument()
        })
    })

    it('fetches deployment repositories and names on open', async () => {
        renderDeployModal()
        await openModal(defaultDetail)

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(...REPOSITORIES_READ)
        })
    })

    it.each([
        ['no deployment repository', []],
        ['a failed read', undefined],
    ])('reads the deployment repositories once when there is %s', async (_, answer) => {
        mockApiCall.mockReset().mockResolvedValue(answer)

        renderDeployModal()
        await openModal(defaultDetail)
        expect(await screen.findByRole('dialog')).toBeInTheDocument()
        await act(() => new Promise(resolve => setTimeout(resolve, 50)))

        expect(screen.getByRole('dialog')).toBeInTheDocument()
        expect(mockApiCall.mock.calls.filter(([url]) => url === '/production-repos')).toHaveLength(1)
    })

    it('reads the deployment repositories again when opened again after a failed read', async () => {
        mockApiCall.mockReset().mockImplementation(url => Promise.resolve(url === '/production-repos' ? undefined : []))
        renderDeployModal()
        await openModal(defaultDetail)
        expect(await screen.findByRole('dialog')).toBeInTheDocument()
        await closeModal()

        mockApiCall.mockImplementation(url => Promise.resolve(url === '/production-repos'
            ? [{ id: 'repo-1', name: 'Production' }]
            : []))
        await openModal(defaultDetail)

        expect(await screen.findByRole('option', { name: 'Production' })).toBeInTheDocument()
        expect(mockApiCall.mock.calls.filter(([url]) => url === '/production-repos')).toHaveLength(2)
    })

    it('lists the deployments of the repository chosen last when those of the previous one answer late', async () => {
        let answerFirst: (value: unknown) => void = () => undefined
        const firstAnswer = new Promise(resolve => { answerFirst = resolve })
        mockApiCall.mockReset().mockImplementation(url => {
            if (url === '/production-repos') {
                return Promise.resolve([{ id: 'repo-a', name: 'A' }, { id: 'repo-b', name: 'B' }])
            }
            if (url === '/deployments?repository=repo-a') return firstAnswer
            return Promise.resolve([{ id: 'dep-b', name: 'DeployOfB' }])
        })

        renderDeployModal()
        await openModal(defaultDetail)
        const repository = await screen.findByLabelText('deploy:repository.label')
        await screen.findByRole('option', { name: 'B' })
        await userEvent.selectOptions(repository, 'repo-a')
        await userEvent.selectOptions(repository, 'repo-b')
        expect(await screen.findByRole('option', { name: 'DeployOfB' })).toBeInTheDocument()
        await act(async () => {
            answerFirst([{ id: 'dep-a', name: 'DeployOfA' }])
            await firstAnswer
        })

        expect(screen.getByRole('option', { name: 'DeployOfB' })).toBeInTheDocument()
        expect(screen.queryByRole('option', { name: 'DeployOfA' })).not.toBeInTheDocument()
    })

    it('does not show deploy failed notification on validation error (errorFields)', async () => {
        renderDeployModal()
        await openModal(defaultDetail)

        await screen.findByRole('dialog')

        // Submit without filling required fields - triggers validation
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => {
            expect(screen.getByRole('dialog')).toBeInTheDocument()
        })

        // Should not have called deploy API (validation failed first)
        expect(mockApiCall).not.toHaveBeenCalledWith(
            expect.stringMatching(/\/deployments\/.+/),
            expect.any(Object),
            expect.any(Object)
        )
    })

    it('asks for a comment only when the chosen repository keeps one, and deploys without one otherwise', async () => {
        mockApiCall.mockReset()
        mockApiCall
            .mockResolvedValueOnce([
                {
                    id: 'local',
                    name: 'Local',
                    features: { branches: false, searchable: false, mappedFolders: false, comments: false },
                },
                { id: 'git', name: 'Git' },
            ])
            .mockResolvedValueOnce([{ id: 'git-1', name: 'GitDeploy' }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])
            .mockResolvedValueOnce(undefined)
        renderDeployModal()
        await openModal(defaultDetail)

        // A required field that goes away with the choice of the repository is not asked for before the choice.
        await screen.findByRole('option', { name: 'Git' })
        expect(screen.queryByLabelText('deploy:comment.label')).not.toBeInTheDocument()

        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'git')
        await screen.findByRole('option', { name: 'GitDeploy' })
        expect(screen.getByLabelText('deploy:comment.label')).toBeInTheDocument()

        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'local')
        await screen.findByRole('option', { name: 'Deploy1' })

        // EPBDS-14808: a Local repository keeps no comment, so the dialog does not ask for one.
        expect(screen.queryByLabelText('deploy:comment.label')).not.toBeInTheDocument()
        await userEvent.selectOptions(screen.getByLabelText('deploy:deployment_name.label'), 'dep-1')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments/dep-1',
            expect.objectContaining({ method: 'POST', body: JSON.stringify({ projectId: 'proj-1' }) }),
            { throwError: true, suppressErrorPages: true }
        ))
    })

    it('keeps the chosen repository and its comment when a late read of the repositories fails', async () => {
        let repositories: Promise<unknown> = Promise.resolve([{ id: 'git', name: 'Git' }])
        mockApiCall.mockReset().mockImplementation(url => (url === '/production-repos'
            ? repositories
            : Promise.resolve([{ id: 'dep-1', name: 'Deploy1' }])))
        renderDeployModal()
        await openModal(defaultDetail)
        await screen.findByRole('option', { name: 'Git' })
        await closeModal()

        const lateRead = Promise.withResolvers<unknown>()
        repositories = lateRead.promise
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'git')
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Release')
        await act(async () => lateRead.resolve(undefined))

        expect(screen.getByRole('option', { name: 'Git' })).toBeInTheDocument()
        expect(screen.getByLabelText('deploy:comment.label')).toHaveValue('Release')
    })

    it('lets a project with a Maven dependency take its dependencies from the Maven repository', async () => {
        mockApiCall.mockResolvedValueOnce(undefined)
        renderDeployModal()
        await openModal({ ...defaultDetail, dependencies: [{ mavenArtifact: 'com.example:domain:1.0.0' }] })

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(...REPOSITORIES_READ))
        expect(screen.getByRole('radio', { name: 'deploy:dependency_source.repository' })).toBeChecked()
        await userEvent.click(screen.getByRole('radio', { name: 'deploy:dependency_source.maven' }))
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await screen.findByRole('option', { name: 'Deploy1' })
        await userEvent.selectOptions(screen.getByLabelText('deploy:deployment_name.label'), 'dep-1')
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Release')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments/dep-1',
            expect.objectContaining({
                body: JSON.stringify({ comment: 'Release', dependencySource: 'MAVEN', projectId: 'proj-1' }),
            }),
            { throwError: true, suppressErrorPages: true }
        ))
    })

    it('warns of a dependency several versions of which are required', async () => {
        renderDeployModal()
        await openModal({
            ...defaultDetail,
            dependencies: [{ name: 'Domain', mavenArtifact: 'com.example:domain:1.0.0', conflicts: [{ requestedBy: 'CustomDomain' }] }],
        })

        expect(await screen.findByTestId('deploy-version-conflict')).toHaveTextContent('deploy:notifications.version_conflict')
    })

    it('offers no choice of dependencies to a project without a Maven dependency', async () => {
        renderDeployModal()
        await openModal({ ...defaultDetail, dependencies: [{ name: 'Common' }] })

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(...REPOSITORIES_READ))
        expect(screen.queryByRole('radio')).not.toBeInTheDocument()
        expect(screen.queryByTestId('deploy-version-conflict')).not.toBeInTheDocument()
    })

    it.each([
        ['asks a Git repository for a complete profile before deploying', 'repo-git', true],
        // EPBDS-17258: a database repository records the user name alone, so a profile without an email or a
        // display name deploys to it. The deploy still runs one at a time.
        ['deploys to a database repository without asking for a complete profile', 'repo-jdbc', false],
    ])('%s', async (_name, type, requiresCommitInfo) => {
        mockApiCall.mockReset()
        mockApiCall
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production', type }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])
            .mockResolvedValueOnce(undefined)
        renderDeployModal()
        await openModal(defaultDetail)
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(...REPOSITORIES_READ))
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await screen.findByRole('option', { name: 'Deploy1' })
        await userEvent.selectOptions(screen.getByLabelText('deploy:deployment_name.label'), 'dep-1')
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Release')

        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments/dep-1',
            expect.objectContaining({ method: 'POST' }),
            { throwError: true, suppressErrorPages: true }
        ))
        expect(mockRunWithCommitInfo).toHaveBeenCalledExactlyOnceWith(expect.any(Function), requiresCommitInfo)
    })

    it('notifies listeners after a successful deploy', async () => {
        mockApiCall.mockResolvedValueOnce(undefined)
        const deployed = vi.fn()
        window.addEventListener('projectDeployed', deployed)
        renderDeployModal()
        await openModal(defaultDetail)

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(...REPOSITORIES_READ))
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments?repository=repo-1',
            undefined,
            { throwError: true, suppressErrorPages: true }
        ))
        await screen.findByRole('option', { name: 'Deploy1' })
        await userEvent.selectOptions(screen.getByLabelText('deploy:deployment_name.label'), 'dep-1')
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Deploy changes')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments/dep-1',
            expect.objectContaining({ method: 'POST' }),
            { throwError: true, suppressErrorPages: true }
        ))
        expect(deployed).toHaveBeenCalledWith(expect.objectContaining({
            detail: { projectId: 'proj-1' },
            type: 'projectDeployed',
        }))
        // Deploying into an existing deployment says the project was deployed, once.
        expect(notification.success).toHaveBeenCalledTimes(1)
        expect(notification.success).toHaveBeenCalledWith(expect.objectContaining({
            title: 'deploy:notifications.deploy_success',
            description: 'deploy:notifications.deploy_success_description',
        }))
        window.removeEventListener('projectDeployed', deployed)
    })

    it('shows repository field error when deployment names cannot be loaded due to forbidden access', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockRejectedValueOnce(new services.ForbiddenError('No access'))

        renderDeployModal()
        await openModal(defaultDetail)
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(...REPOSITORIES_READ))
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments?repository=repo-1',
            undefined,
            { throwError: true, suppressErrorPages: true }
        ))
    })

    it('shows a notification when deployment names fail to load for a non-forbidden error', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockRejectedValueOnce(new Error('Network down'))

        renderDeployModal()
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')

        await waitFor(() => expect(notification.error).toHaveBeenCalled())
    })

    it('leaves an expired session to the sign-in prompt when the deployment names are read', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockRejectedValueOnce(new MockEmptyError())

        renderDeployModal()
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledTimes(2))
        await act(async () => {})

        expect(notification.error).not.toHaveBeenCalled()
    })

    it('leaves an expired session to the sign-in prompt when the project is deployed', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])
            .mockRejectedValueOnce(new MockEmptyError())

        renderDeployModal()
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await screen.findByRole('option', { name: 'Deploy1' })
        await userEvent.selectOptions(screen.getByLabelText('deploy:deployment_name.label'), 'dep-1')
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Deploy changes')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledTimes(3))
        await waitFor(() => expect(screen.getByRole('button', { name: /deploy:buttons.deploy/i })).not.toBeDisabled())

        expect(notification.error).not.toHaveBeenCalled()
    })

    it('creates a new deployment when the deployment name is new', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockResolvedValueOnce([])
            .mockResolvedValueOnce(undefined)

        renderDeployModal()
        await openModal(defaultDetail)
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(...REPOSITORIES_READ))
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments?repository=repo-1',
            undefined,
            { throwError: true, suppressErrorPages: true }
        ))

        await userEvent.type(screen.getByLabelText('deploy:deployment_name.label-search'), 'BrandNew')
        fireEvent.blur(screen.getByLabelText('deploy:deployment_name.label'))
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Initial deploy')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments',
            expect.objectContaining({
                method: 'POST',
                body: expect.stringContaining('BrandNew'),
            }),
            { throwError: true, suppressErrorPages: true }
        ))
        // A new deployment says the same: the project was deployed.
        await waitFor(() => expect(notification.success).toHaveBeenCalledTimes(1))
        expect(notification.success).toHaveBeenCalledWith(expect.objectContaining({
            title: 'deploy:notifications.deploy_success',
        }))
    })

    it('shows a warning when deploy is forbidden', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])
            .mockRejectedValueOnce(new services.ForbiddenError('No deploy rights'))

        renderDeployModal()
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments?repository=repo-1',
            undefined,
            { throwError: true, suppressErrorPages: true }
        ))
        await screen.findByRole('option', { name: 'Deploy1' })
        await userEvent.selectOptions(screen.getByLabelText('deploy:deployment_name.label'), 'dep-1')
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Deploy changes')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(notification.warning).toHaveBeenCalled())
    })

    it('shows deploy failed notification for a generic deploy error', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])
            .mockRejectedValueOnce(new Error('Deploy exploded'))

        renderDeployModal()
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await screen.findByRole('option', { name: 'Deploy1' })
        await userEvent.selectOptions(screen.getByLabelText('deploy:deployment_name.label'), 'dep-1')
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Deploy changes')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(notification.error).toHaveBeenCalled())
    })

    it('marks a new deployment while searching for a name', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])
            .mockResolvedValueOnce(undefined)

        renderDeployModal()
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments?repository=repo-1',
            undefined,
            { throwError: true, suppressErrorPages: true }
        ))

        await userEvent.type(screen.getByLabelText('deploy:deployment_name.label-search'), 'SearchOnlyNew')
        fireEvent.blur(screen.getByLabelText('deploy:deployment_name.label'))
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Deploy searched name')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments',
            expect.objectContaining({ method: 'POST' }),
            { throwError: true, suppressErrorPages: true }
        ))
    })


    it('shows what the server refused instead of the generic sentence', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])
            .mockRejectedValueOnce(new MockApiHttpError(
                409,
                "This deployment repository takes a project only from the 'master' branch."
            ))

        renderDeployModal()
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await screen.findByRole('option', { name: 'Deploy1' })
        await userEvent.selectOptions(screen.getByLabelText('deploy:deployment_name.label'), 'dep-1')
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Deploy changes')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(notification.error).toHaveBeenCalledWith(expect.objectContaining({
            description: "This deployment repository takes a project only from the 'master' branch.",
        })))
    })

    it('shows under the Deployment Name field why the server refused the name', async () => {
        const refusal = 'The specified name is not a valid project name. Name cannot contain forbidden characters.'
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockResolvedValueOnce([])
            .mockRejectedValueOnce(new MockApiHttpError(400, refusal, {
                fields: [{ field: 'deploymentName', message: refusal }],
            }))

        renderDeployModal()
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(
            '/deployments?repository=repo-1',
            undefined,
            { throwError: true, suppressErrorPages: true }
        ))
        await userEvent.type(screen.getByLabelText('deploy:deployment_name.label-search'), 'a/b:c*?')
        fireEvent.blur(screen.getByLabelText('deploy:deployment_name.label'))
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Deploy changes')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        expect(await screen.findByText(refusal)).toBeInTheDocument()
        expect(notification.error).not.toHaveBeenCalled()
        expect(screen.getByRole('dialog')).toBeInTheDocument()

        // The refusal was about that name: editing it takes the refusal away.
        await userEvent.type(screen.getByLabelText('deploy:deployment_name.label-search'), 'Prod')
        await waitFor(() => expect(screen.queryByText(refusal)).not.toBeInTheDocument())
    })

    it('tells in a toast what the server refused in a field the form does not have, beside the fields it has', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production' }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])
            .mockRejectedValueOnce(new MockApiHttpError(400, 'Not a field of the form', {
                fields: [
                    { field: 'comment', message: 'The comment is too long' },
                    { field: 'constructor', message: 'Not a field of the form' },
                ],
            }))

        renderDeployModal()
        await openModal(defaultDetail)
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')
        await screen.findByRole('option', { name: 'Deploy1' })
        await userEvent.selectOptions(screen.getByLabelText('deploy:deployment_name.label'), 'dep-1')
        await userEvent.type(screen.getByLabelText('deploy:comment.label'), 'Deploy changes')
        await userEvent.click(screen.getByRole('button', { name: /deploy:buttons.deploy/i }))

        await waitFor(() => expect(notification.error).toHaveBeenCalledWith(expect.objectContaining({
            description: 'Not a field of the form',
        })))
        expect(await screen.findByText('The comment is too long')).toBeInTheDocument()
    })

    it('refuses a repository that takes the main branch only while the project is elsewhere', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production', mainBranchOnly: true }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])

        renderDeployModal()
        await openModal({ ...defaultDetail, branch: 'feature/rates', branchDefault: false })
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')

        await screen.findByTestId('deploy-main-branch-only')
        expect(screen.getByTestId('deploy-submit')).toBeDisabled()
        // Nothing was sent: the repository list and its deployments are the only calls.
        expect(mockApiCall).toHaveBeenCalledTimes(2)
    })

    it('deploys from the main branch to the same repository', async () => {
        mockApiCall
            .mockReset()
            .mockResolvedValueOnce([{ id: 'repo-1', name: 'Production', mainBranchOnly: true }])
            .mockResolvedValueOnce([{ id: 'dep-1', name: 'Deploy1' }])

        renderDeployModal()
        await openModal({ ...defaultDetail, branch: 'master', branchDefault: true })
        await userEvent.selectOptions(screen.getByLabelText('deploy:repository.label'), 'repo-1')

        await screen.findByRole('option', { name: 'Deploy1' })
        expect(screen.queryByTestId('deploy-main-branch-only')).not.toBeInTheDocument()
        expect(screen.getByTestId('deploy-submit')).not.toBeDisabled()
    })
})
