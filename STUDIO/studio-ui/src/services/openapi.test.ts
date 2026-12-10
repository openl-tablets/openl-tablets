import { beforeEach, describe, expect, it, vi } from 'vitest'
import apiCall from './apiCall'
import { generateOpenApiTables, getOpenApiGenerationPlan, writeOpenApiSchema } from './openapi'

vi.mock('./apiCall', async importOriginal => ({
    ...await importOriginal<typeof import('./apiCall')>(),
    default: vi.fn(),
}))

const LOCAL = { throwError: true, suppressErrorPages: true }

describe('openapi service', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('writes the specification of the project, leaving a failure to the screen that asked', async () => {
        vi.mocked(apiCall).mockResolvedValue({ path: 'openapi.json', created: true })

        await expect(writeOpenApiSchema('p1')).resolves.toEqual({ path: 'openapi.json', created: true })

        expect(apiCall).toHaveBeenCalledWith('/projects/p1/openapi/schema', { method: 'POST' }, LOCAL)
    })

    it('reads the plan of a generation, naming only the modules asked for', async () => {
        vi.mocked(apiCall).mockResolvedValue({})

        await getOpenApiGenerationPlan('p1')
        await getOpenApiGenerationPlan('p1', 'Rules', 'Models')

        expect(apiCall).toHaveBeenNthCalledWith(1, '/projects/p1/openapi/generation', undefined, LOCAL)
        expect(apiCall).toHaveBeenNthCalledWith(2,
            '/projects/p1/openapi/generation?algorithmModuleName=Rules&modelModuleName=Models', undefined, LOCAL)
    })

    it('generates the tables from the specification it names', async () => {
        vi.mocked(apiCall).mockResolvedValue(true)
        const asked = {
            path: 'openapi.json',
            algorithmModuleName: 'Rules',
            algorithmModulePath: 'rules/Rules.xlsx',
            modelModuleName: 'Models',
            modelModulePath: 'rules/Models.xlsx',
        }

        await generateOpenApiTables('p1', asked)

        expect(apiCall).toHaveBeenCalledWith('/projects/p1/openapi/generation',
            expect.objectContaining({ method: 'POST', body: JSON.stringify(asked) }), LOCAL)
    })
})
