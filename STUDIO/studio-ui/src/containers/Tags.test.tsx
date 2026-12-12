import React from 'react'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { notification } from 'antd'
import * as services from 'services'
import { EmptyError } from 'services/apiCall'
import type { MockedFunction } from 'vitest'

vi.mock('antd/es/input/TextArea', async () => {
    return {
        __esModule: true,
        default: React.forwardRef((props: React.TextareaHTMLAttributes<HTMLTextAreaElement>, ref: React.Ref<HTMLTextAreaElement>) =>
            <textarea ref={ref} {...props} />
        ),
    }
})

vi.mock('services', async () => ({
    apiCall: vi.fn(),
}))

import { Tags } from 'containers/Tags'

vi.mock('react-i18next', async () => {
    const t = (key: string, opts?: Record<string, unknown>) => {
        if (opts?.['count'] !== undefined) return `${key} (${opts['count']})`
        return key
    }
    const i18n = { language: 'en' }
    return {
        useTranslation: () => ({ t, i18n }),
        Trans: ({ i18nKey }: { i18nKey: string }) => <span>{i18nKey}</span>,
    }
})

vi.mock('antd', async () => {
    const actual = await vi.importActual('antd')
    const { withStaticApp } = await import('testing/staticAntdApp')
    return withStaticApp({
        ...actual,
        notification: {
            success: vi.fn(),
            error: vi.fn(),
            warning: vi.fn(),
        },
    })
})

const mockApiCall = services.apiCall as MockedFunction<typeof services.apiCall>

const mockTagTypes = [
    {
        id: 1,
        name: 'Domain',
        extensible: false,
        nullable: false,
        tags: [{ id: 1, name: 'Policy', tagTypeId: 1 }],
    },
]

describe('Tags', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        mockApiCall
            .mockResolvedValueOnce(mockTagTypes) // fetchTagTypes
            .mockResolvedValueOnce(['%Domain%-*']) // fetchTemplates
    })

    it('renders and loads tag types and templates on mount', async () => {
        render(<Tags />)

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith('/admin/tag-config/types')
            expect(mockApiCall).toHaveBeenCalledWith('/admin/tag-config/templates')
        })
    })

    it('loads templates into textarea', async () => {
        render(<Tags />)

        await waitFor(() => {
            const textarea = document.querySelector('textarea')
            expect(textarea).toBeInTheDocument()
            expect(textarea?.value).toBe('%Domain%-*')
        })
    })

    it('calls save templates API on Save Templates click', async () => {
        mockApiCall
            .mockResolvedValueOnce(undefined) // saveTemplatesRequest (PUT)

        render(<Tags />)

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledTimes(2) // initial fetches
        })
        await screen.findByDisplayValue('%Domain%-*')

        const saveButton = screen.getByRole('button', { name: /tags:save_templates/i })
        await userEvent.click(saveButton)

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/admin/tag-config/templates',
                expect.objectContaining({ method: 'PUT' }),
                { throwError: true, suppressErrorPages: true }
            )
            expect(notification.success).toHaveBeenCalledWith({
                title: 'tags:templates_saved',
            })
        })
    })

    it('shows server error message on save failure', async () => {
        mockApiCall
            .mockRejectedValueOnce(new Error('Invalid tag template: Cannot find tag type \'Foo\'.'))

        render(<Tags />)

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledTimes(2)
        })
        await screen.findByDisplayValue('%Domain%-*')

        const saveButton = screen.getByRole('button', { name: /tags:save_templates/i })
        await userEvent.click(saveButton)

        await waitFor(() => {
            expect(notification.error).toHaveBeenCalledWith({
                title: 'Invalid tag template: Cannot find tag type \'Foo\'.',
            })
        })
    })

    it('leaves a save refused by an expired session to the login prompt without an empty error', async () => {
        render(<Tags />)
        await screen.findByDisplayValue('%Domain%-*')
        mockApiCall.mockRejectedValueOnce(new EmptyError())

        await userEvent.click(screen.getByRole('button', { name: /tags:save_templates/i }))

        await waitFor(() => expect(mockApiCall).toHaveBeenCalledTimes(3))
        expect(notification.error).not.toHaveBeenCalled()
    })

    it('saves the templates and opens the preview on Fill Tags click', async () => {
        mockApiCall
            .mockResolvedValueOnce(undefined) // saveTemplatesRequest (PUT)
            .mockResolvedValueOnce([]) // the preview the modal loads

        render(<Tags />)

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledTimes(2)
        })
        await screen.findByDisplayValue('%Domain%-*')

        const fillButton = screen.getByRole('button', { name: /tags:fill_tags_for_project/i })
        await userEvent.click(fillButton)

        // The preview shows what filling would do; nothing is written before the user confirms it.
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/admin/tag-config/fill/preview',
                expect.objectContaining({ method: 'GET' }),
                { throwError: true, suppressErrorPages: true }
            )
        })
        expect(mockApiCall).not.toHaveBeenCalledWith(
            '/admin/tag-config/fill',
            expect.anything(),
            expect.anything()
        )
    })

    it('fills the picked projects, shows what each got, and reads the tag types again', async () => {
        mockApiCall
            .mockResolvedValueOnce(undefined) // saveTemplatesRequest (PUT) — the templates decide the preview
            .mockResolvedValueOnce([{
                projectName: 'Policy-rules',
                modifiable: true,
                tags: [{ type: 'Domain', derived: 'Policy', state: 'assign' }],
            }]) // the preview the modal loads
            .mockResolvedValueOnce([{ projectName: 'Policy-rules', outcome: 'updated', tags: { Domain: 'Policy' } }])

        render(<Tags />)
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledTimes(2)
        })

        await userEvent.click(screen.getByRole('button', { name: /tags:fill_tags_for_project/i }))
        expect(await screen.findByTestId('fill-project-Policy-rules')).toBeInTheDocument()

        await userEvent.click(screen.getByRole('button', { name: /fill_preview.apply/i }))

        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledWith(
                '/admin/tag-config/fill',
                expect.objectContaining({ method: 'POST' }),
                { throwError: true, suppressErrorPages: true }
            )
        })
        // The window now says what the project got, and only closes.
        expect(await screen.findByTestId('fill-result-Policy-rules-Domain')).toHaveTextContent('Policy')
        expect(screen.getByRole('button', { name: 'fill_result.close' })).toBeInTheDocument()
        expect(screen.queryByRole('button', { name: /cancel/i })).not.toBeInTheDocument()
        // Filling may have created tag values, so the catalog is read again.
        await waitFor(() => {
            expect(mockApiCall.mock.calls.filter(([url]) => url === '/admin/tag-config/types')).toHaveLength(2)
        })
    })

    it('creates a tag type once, named without the spaces around it, on Enter and then leaving', async () => {
        const created = new Promise(() => undefined)
        render(<Tags />)
        const name = await screen.findByPlaceholderText('tags:tag_input_placeholder')
        mockApiCall.mockImplementation((url, params) => (params?.method === 'POST' ? created : Promise.resolve([])))

        await userEvent.type(name, ' Region {Enter}')
        await userEvent.tab()

        const posts = mockApiCall.mock.calls.filter(([url, params]) => url === '/admin/tag-config/types' && params?.method === 'POST')
        expect(posts).toHaveLength(1)
        expect(posts[0]![1]?.body).toContain('"name":"Region"')
    })

    it('deletes a tag leaving a refusal to a message over the catalog, which is read again', async () => {
        render(<Tags />)
        await screen.findByText('Policy')
        mockApiCall.mockResolvedValue(undefined)

        // The close control of the tag, named by the locale of Ant Design
        await userEvent.click(within(screen.getByText('Policy').parentElement!).getByRole('button', { name: /close/i }))

        await waitFor(() => {
            expect(mockApiCall.mock.calls.filter(([url]) => url === '/admin/tag-config/types')).toHaveLength(2)
        })
        expect(mockApiCall).toHaveBeenCalledWith('/admin/tag-config/types/1/tags/1', { method: 'DELETE' },
            { suppressErrorPages: true })
    })

    it('creates a tag type leaving a refusal to a message over the catalog, which is read again', async () => {
        render(<Tags />)
        await screen.findByText('Policy')
        mockApiCall.mockResolvedValue(undefined)

        await userEvent.type(screen.getByPlaceholderText('tags:tag_input_placeholder'), 'Region{Enter}')

        await waitFor(() => {
            expect(mockApiCall.mock.calls.filter(call => call.length === 1 && call[0] === '/admin/tag-config/types'))
                .toHaveLength(2)
        })
        expect(mockApiCall).toHaveBeenCalledWith('/admin/tag-config/types',
            expect.objectContaining({ method: 'POST' }), { suppressErrorPages: true })
    })

    it('adds a tag to a tag type and reads the catalog again', async () => {
        render(<Tags />)
        await screen.findByText('Policy')
        mockApiCall.mockResolvedValue(undefined)

        await userEvent.click(screen.getByText('tags:add_tag'))
        // The field of the new value takes the focus.
        await userEvent.keyboard('Claim{Enter}')

        await waitFor(() => {
            expect(mockApiCall.mock.calls.filter(([url]) => url === '/admin/tag-config/types')).toHaveLength(2)
        })
        expect(mockApiCall).toHaveBeenCalledWith('/admin/tag-config/types/1/tags', { method: 'POST', body: 'Claim' },
            { suppressErrorPages: true })
    })

    it('renames a tag and reads the catalog again', async () => {
        render(<Tags />)
        await screen.findByText('Policy')
        mockApiCall.mockResolvedValue(undefined)

        await userEvent.dblClick(screen.getByText('Policy'))
        const field = screen.getByDisplayValue('Policy')
        await userEvent.clear(field)
        await userEvent.type(field, 'Claim{Enter}')

        await waitFor(() => {
            expect(mockApiCall.mock.calls.filter(([url]) => url === '/admin/tag-config/types')).toHaveLength(2)
        })
        expect(mockApiCall).toHaveBeenCalledWith('/admin/tag-config/types/1/tags/1', { method: 'PUT', body: 'Claim' },
            { suppressErrorPages: true })
    })

    it('handles fetchTagTypes failure gracefully', async () => {
        mockApiCall.mockReset()
        mockApiCall
            .mockResolvedValueOnce(undefined) // fetchTagTypes returns undefined on error
            .mockResolvedValueOnce(['%Domain%-*']) // fetchTemplates, shown once both answers are handled

        render(<Tags />)

        // Should not crash — tagTypes stays as empty array
        await waitFor(() => {
            expect(mockApiCall).toHaveBeenCalledTimes(2)
        })
        await screen.findByDisplayValue('%Domain%-*')
    })
})
