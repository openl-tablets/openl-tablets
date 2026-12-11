import React from 'react'
import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Modal, notification } from 'antd'
import { PersonalAccessTokens } from './PersonalAccessTokens'
import { SystemContext } from '../contexts'
import * as services from '../services'
import { ApiHttpError, EmptyError } from '../services/apiCall'
import type { MockedFunction } from 'vitest'

vi.mock('../services', () => ({ apiCall: vi.fn() }))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

vi.mock('./PersonalAccessTokens.styles', () => ({
    useStyles: () => ({ styles: {}, cx: (...names: unknown[]) => names.filter(Boolean).join(' ') }),
}))

// Ant Design Table hangs act() in jsdom (see AGENTS.md) — mock antd with plain HTML equivalents.
vi.mock('antd', async () => {
    const formInstance = {
        submit: () => formInstance._onFinish?.({ name: ' ci-token ', expirationOption: '7_days' }),
        resetFields: vi.fn(),
        _onFinish: undefined as ((values: unknown) => void) | undefined,
    }
    const Form = ({ children, onFinish }: { children?: React.ReactNode, onFinish?: (values: unknown) => void }) => {
        formInstance._onFinish = onFinish
        return <form>{children}</form>
    }
    Form.Item = ({ children, label }: { children?: React.ReactNode, label?: React.ReactNode }) => (
        <div>
            {label}
            {children}
        </div>
    )
    Form.useForm = () => [formInstance]
    const Typography = {
        Title: ({ children }: { children?: React.ReactNode }) => <h4>{children}</h4>,
        Paragraph: ({ children }: { children?: React.ReactNode }) => <p>{children}</p>,
        Text: ({ children }: { children?: React.ReactNode }) => <span>{children}</span>,
    }
    const { withStaticApp } = await import('testing/staticAntdApp')
    return withStaticApp({
        Alert: ({ title }: { title?: React.ReactNode }) => <div>{title}</div>,
        Button: ({ children, icon, onClick, ...rest }: {
            children?: React.ReactNode
            icon?: React.ReactNode
            onClick?: () => void
            'data-testid'?: string
            'aria-label'?: string
        }) => (
            <button
                aria-label={rest['aria-label']}
                data-testid={rest['data-testid']}
                onClick={onClick}
                type="button"
            >
                {icon}
                {children}
            </button>
        ),
        DatePicker: () => <input />,
        Drawer: ({ open, title, extra, children }: {
            open?: boolean
            title?: React.ReactNode
            extra?: React.ReactNode
            children?: React.ReactNode
        }) => (open ? (
            <div role="dialog">
                {title}
                {extra}
                {children}
            </div>
        ) : null),
        Empty: ({ description, children }: { description?: React.ReactNode, children?: React.ReactNode }) => (
            <div>
                {description}
                {children}
            </div>
        ),
        Form,
        Input: () => <input />,
        Modal: { confirm: vi.fn() },
        notification: { error: vi.fn(), success: vi.fn() },
        Select: () => <select />,
        Space: ({ children }: { children?: React.ReactNode }) => <div>{children}</div>,
        Flex: ({ children }: { children?: React.ReactNode }) => <div>{children}</div>,
        Table: ({ columns, dataSource }: {
            columns: Array<{
                key: string
                dataIndex?: string
                render?: (value: unknown, row: object) => React.ReactNode
            }>
            dataSource: Array<Record<string, unknown>>
        }) => (
            <table data-testid="pat-table">
                <tbody>
                    {dataSource.map(row => (
                        <tr key={String(row['publicId'])}>
                            {columns.map(column => {
                                const value = column.dataIndex ? row[column.dataIndex] : undefined
                                const shown = column.render ? column.render(value, row) : String(value)
                                return <td key={column.key}>{shown}</td>
                            })}
                        </tr>
                    ))}
                </tbody>
            </table>
        ),
        Tag: ({ children }: { children?: React.ReactNode }) => <span>{children}</span>,
        Tooltip: ({ open, title, children }: {
            open?: boolean
            title?: React.ReactNode
            children?: React.ReactNode
        }) => (
            <>
                {children}
                {open ? <div>{title}</div> : null}
            </>
        ),
        Typography,
    })
})

const mockApiCall = services.apiCall as MockedFunction<typeof services.apiCall>

const writeText = vi.fn()

const systemContextValue = {
    isPersonalAccessTokenEnabled: true,
    isAuditLogEnabled: false,
} as React.ContextType<typeof SystemContext>

const renderPat = (contextValue = systemContextValue) => render(
    <SystemContext.Provider value={contextValue}>
        <PersonalAccessTokens />
    </SystemContext.Provider>
)

describe('PersonalAccessTokens', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        writeText.mockResolvedValue(undefined)
        Object.defineProperty(navigator, 'clipboard', { configurable: true, value: { writeText } })
    })

    afterEach(() => {
        Object.defineProperty(navigator, 'clipboard', { configurable: true, value: undefined })
    })

    it('renders nothing when personal access tokens are disabled', async () => {
        mockApiCall.mockResolvedValue([])
        const disabled = { isPersonalAccessTokenEnabled: false } as React.ContextType<typeof SystemContext>
        renderPat(disabled)
        await waitFor(() => expect(screen.queryByText('pat:title')).not.toBeInTheDocument())
    })

    it('reports a failed read of the tokens itself, in place of an error page', async () => {
        mockApiCall.mockRejectedValueOnce(new ApiHttpError(500, 'Server is down'))

        renderPat()

        await waitFor(() => expect(notification.error).toHaveBeenCalledWith({ title: 'Server is down' }))
        expect(mockApiCall).toHaveBeenCalledWith(
            '/users/personal-access-tokens',
            undefined,
            { throwError: true, suppressErrorPages: true }
        )
    })

    it('leaves an expired session to the login prompt without an empty error', async () => {
        mockApiCall.mockRejectedValueOnce(new EmptyError())

        renderPat()

        expect(await screen.findByText('pat:no_tokens')).toBeInTheDocument()
        expect(notification.error).not.toHaveBeenCalled()
    })

    it('creates a token and copies it to clipboard with feedback', async () => {
        mockApiCall.mockResolvedValueOnce([]) // initial token list

        renderPat()
        expect(await screen.findByText('pat:no_tokens')).toBeInTheDocument()

        // Open the create drawer and submit the form
        await userEvent.click(screen.getByRole('button', { name: /pat:create_token/ }))
        const createdToken = {
            publicId: 'id-1',
            name: 'ci-token',
            loginName: 'admin',
            createdAt: '2026-07-06T00:00:00Z',
            expiresAt: null,
            token: 'SECRET123',
        }
        mockApiCall.mockResolvedValueOnce(createdToken) // POST create
        mockApiCall.mockResolvedValueOnce([createdToken]) // refetch token list
        await userEvent.click(screen.getByRole('button', { name: /common:btn.create/ }))

        // The created token is shown once and can be copied
        await waitFor(() => expect(screen.getByText('SECRET123')).toBeInTheDocument())
        // The name is sent without the spaces typed around it, which would tell apart two tokens that look alike.
        const create = mockApiCall.mock.calls.find(([, init]) => init?.method === 'POST')
        expect(JSON.parse((create?.[1] as RequestInit).body as string)).toMatchObject({ name: 'ci-token' })
        await userEvent.click(screen.getByTestId('pat-copy-token'))

        await waitFor(() => expect(writeText).toHaveBeenCalledWith('SECRET123'))
        // The "copied" tooltip driven by the shared hook state is shown
        await waitFor(() => expect(screen.getByText('pat:token_copied')).toBeInTheDocument())
        expect(notification.error).not.toHaveBeenCalled()
    })

    describe('a token deleted', () => {
        const tokens = [
            { publicId: 'id-1', name: 'ci-token', createdAt: '2026-07-06T00:00:00Z', expiresAt: null },
            {
                publicId: 'id-2',
                name: 'old-token',
                createdAt: '2025-01-01T00:00:00Z',
                expiresAt: '2025-02-01T00:00:00Z',
            },
        ]

        /** Asks to delete the first token, and answers the question with Delete. */
        const deleteFirst = async () => {
            renderPat()
            expect(await screen.findByText('ci-token')).toBeInTheDocument()
            await userEvent.click(screen.getAllByRole('button', { name: 'pat:delete' })[0]!)
            const { onOk } = vi.mocked(Modal.confirm).mock.calls[0]![0]
            await act(async () => {
                await onOk!()
            })
        }

        it('is deleted and the tokens are read again', async () => {
            mockApiCall.mockResolvedValueOnce(tokens).mockResolvedValueOnce(true).mockResolvedValueOnce(tokens.slice(1))

            await deleteFirst()

            expect(mockApiCall).toHaveBeenCalledWith('/users/personal-access-tokens/id-1', { method: 'DELETE' },
                { throwError: true, suppressErrorPages: true })
            await waitFor(() => expect(screen.queryByText('ci-token')).not.toBeInTheDocument())
            // The token past its date is marked so.
            expect(screen.getByText('pat:expired')).toBeInTheDocument()
            expect(notification.error).not.toHaveBeenCalled()
        })

        it('tells why it was refused, and keeps the list', async () => {
            mockApiCall.mockResolvedValueOnce(tokens).mockRejectedValueOnce(new ApiHttpError(409, 'Token is in use'))

            await deleteFirst()

            expect(notification.error).toHaveBeenCalledWith({ title: 'Token is in use' })
            expect(screen.getByText('ci-token')).toBeInTheDocument()
        })
    })
})
