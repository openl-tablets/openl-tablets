/**
 * The refusal of OpenL Studio to work for a user whose profile has no email or no display name.
 *
 * OpenL Studio refuses every such request, whichever tool sends it, so the client of the REST API recognizes the
 * refusal. A tool could take its 409 for a conflict of its own, such as a debug session that is not suspended.
 */

import { ProtocolError, ProtocolErrorCode } from '@modelcontextprotocol/server'
import { buildUrl, isConflictError, type HttpError } from './http.js'
import { extractApiErrorInfo } from './utils.js'

/** The user can enter the empty fields. */
const INCOMPLETE_CODE = 'openl.error.409.profile.incomplete.message'

/** An external system, such as SAML, controls an empty field. */
const CONTROLLED_EXTERNALLY_CODE = 'openl.error.409.profile.incomplete.external.message'

/** The page of OpenL Studio where the user completes the profile. */
const PROFILE_PAGE = '/administration/user/profile'

/**
 * Returns the error for the agent when OpenL Studio refused a request for an incomplete profile, and nothing for any
 * other failure.
 *
 * The error gives the reason of OpenL Studio, which names the empty fields, and tells what to ask the user. It has the
 * link to My Profile only when the user can enter the fields.
 *
 * @param publicUrl the address of OpenL Studio its users open
 */
export function incompleteProfileRefusal(error: HttpError, publicUrl: string): ProtocolError | undefined {
    if (!isConflictError(error)) {
        return undefined
    }
    const { code, message } = extractApiErrorInfo(error.response?.data, 409)
    if (code !== INCOMPLETE_CODE && code !== CONTROLLED_EXTERNALLY_CODE) {
        return undefined
    }
    const nextStep = code === INCOMPLETE_CODE
        ? 'Ask the user to complete the profile on this page, then repeat the operation:\n'
            + buildUrl({ baseURL: publicUrl, url: PROFILE_PAGE })
        : 'Ask the user to contact the administrator of OpenL Studio.'
    return new ProtocolError(
        ProtocolErrorCode.InvalidRequest,
        `OpenL Studio refused the operation. ${message}\n`
            + `Stop and tell this to the user. Do not invent the values. ${nextStep}`
    )
}
