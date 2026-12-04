import { describe, expect, it } from 'vitest'
import type { TFunction } from 'i18next'
import { projectOriginOf } from './projectOrigin'
import { ProjectStatus } from '../../constants/project'
import type { Project } from '../../types/projects'

// Writes a key with its values, so a test reads which text names what.
const t = ((key: string, values?: Record<string, unknown>) => (values
    ? `${key}(${Object.entries(values).map(([name, value]) => `${name}=${String(value)}`).join(', ')})`
    : key)) as unknown as TFunction

const project: Project = {
    branch: 'release-2024.1',
    comment: '',
    id: 'p1',
    modifiedAt: '',
    modifiedBy: '',
    name: 'Claims',
    repository: 'design',
    revision: '',
    status: ProjectStatus.Closed,
}

describe('projectOriginOf', () => {
    it('names a project removed from the default branch, explaining it by main alone', () => {
        expect(projectOriginOf({ ...project, defaultBranch: 'main', removedFromDefaultBranch: true }, t)).toEqual({
            kind: 'removed',
            explanation: 'browser.branch.origin_explained(mark=browser.branch.removed(branch=main), '
                + 'hint=browser.branch.removed_hint(defaultBranch=main))',
        })
    })

    it('names a project the default branch never had as new in the branch it is shown on', () => {
        expect(projectOriginOf({ ...project, branch: 'feature-pricing', defaultBranch: 'main' }, t)).toEqual({
            kind: 'new',
            explanation: 'browser.branch.origin_explained(mark=browser.branch.new(branch=feature-pricing), '
                + 'hint=browser.branch.new_hint(defaultBranch=main))',
        })
    })

    it('names no origin the server tells nothing of', () => {
        expect(projectOriginOf({ ...project, inDefaultBranch: true }, t)).toBeNull()
        expect(projectOriginOf({ ...project, status: ProjectStatus.Local }, t)).toBeNull()
    })

    it('names no origin for a project shown on no branch', () => {
        expect(projectOriginOf({ ...project, branch: '', defaultBranch: 'main' }, t)).toBeNull()
    })
})
