/**
 * Tests of src/profile-refusal.ts: the error an agent gets when OpenL Studio refuses a user with an incomplete profile.
 */

import { afterEach, describe, expect, it, vi } from 'vitest'
import { OpenLClient } from './client.js'
import { executeTool, registerAllTools } from './handlers/index.js'

registerAllTools()

const client = new OpenLClient({ baseUrl: 'http://localhost:8080/openl', publicUrl: 'https://rules.example.com/openl/' })

/** Makes OpenL Studio answer every request with a conflict. */
const conflict = (code: string, message: string): void => {
    vi.stubGlobal('fetch', vi.fn(async () => Response.json({ code, message }, { status: 409 })))
}

const incomplete = (): void => conflict(
    'openl.error.409.profile.incomplete.message',
    'The user profile has no email and no display name. Complete the profile, then try again.'
)

describe('the refusal of an incomplete profile', () => {
    afterEach(() => {
        vi.unstubAllGlobals()
    })

    it('tells the agent the reason, to stop, and the page the user completes the profile on', async () => {
        incomplete()

        await expect(executeTool('list_repositories', {}, client)).rejects.toThrow(
            'OpenL Studio refused the operation. '
            + 'The user profile has no email and no display name. Complete the profile, then try again.\n'
            + 'Stop and tell this to the user. Do not invent the values. '
            + 'Ask the user to complete the profile on this page, then repeat the operation:\n'
            + 'https://rules.example.com/openl/administration/user/profile'
        )
    })

    it('sends the user to the administrator when an external system controls an empty field', async () => {
        conflict(
            'openl.error.409.profile.incomplete.external.message',
            'The user profile has no email. An external system controls this data.'
        )

        const refusal = await executeTool('list_repositories', {}, client).catch((error: unknown) => error as Error)

        expect((refusal as Error).message).toContain('The user profile has no email.')
        expect((refusal as Error).message).toContain('Ask the user to contact the administrator of OpenL Studio.')
        expect((refusal as Error).message).not.toContain('https://')
    })

    it('is not taken for a debug session that is not suspended', async () => {
        incomplete()

        await expect(executeTool('step_trace', { projectId: 'P1', type: 'into' }, client))
            .rejects.toThrow('/administration/user/profile')
    })

    it('leaves any other conflict to the tool', async () => {
        conflict('openl.error.409.project.merge.running.message', 'A merge is still running. Wait until it ends.')

        const refusal = await executeTool('list_repositories', {}, client).catch((error: unknown) => error as Error)

        expect((refusal as Error).message).toContain('A merge is still running.')
        expect((refusal as Error).message).not.toContain('profile')
    })
})
