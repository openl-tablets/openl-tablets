import type { ReactNode } from 'react'
import type { TFunction } from 'i18next'
import type { Project } from '../../types/projects'

/** Where a project the default branch does not hold comes from, in words. */
export interface ProjectOrigin {
    /**
     * `removed` when main had the project where a branch holding it parted from it, `new` when it is new in its
     * branch, as the test ids and the translation keys name it.
     */
    kind: 'removed' | 'new'
    /** The mark and what it means, naming main and no other branch: `Removed from main. main had this project…`. */
    explanation: string
}

/**
 * The origin of a project the default branch does not hold: removed from main when main had it where a branch
 * holding it parted from main, new in its branch when every branch holding it parted without it.
 *
 * The server names the default branch only for such a project, once the repository history tells its origin, so a
 * project main holds, a project of unknown origin, a local project and a project of a repository without branches
 * have none. The explanation names no other branch than main: the fact may come from another branch that holds the
 * project than the one it is shown on.
 */
export const projectOriginOf = (project: Project, t: TFunction): ProjectOrigin | null => {
    const defaultBranch = project.defaultBranch
    if (!defaultBranch || !project.branch) {
        return null
    }
    const removed = project.removedFromDefaultBranch === true
    const kind = removed ? 'removed' : 'new'
    return {
        kind,
        explanation: t('browser.branch.origin_explained', {
            mark: t(`browser.branch.${kind}`, { branch: removed ? defaultBranch : project.branch }),
            hint: t(`browser.branch.${kind}_hint`, { defaultBranch }),
        }),
    }
}

/** The change of a file whose look a project the default branch lacks takes: modified when removed, added when new. */
export const originMarkOf = (origin: ProjectOrigin): 'modified' | 'added' =>
    origin.kind === 'removed' ? 'modified' : 'added'

/**
 * What pointing at the name of a marked project shows: the full name, which a long name cut short hides, then the
 * mark and what it means.
 */
export const originTooltip = (name: string, origin: ProjectOrigin): ReactNode => (
    <>
        {name}
        <br />
        {origin.explanation}
    </>
)
