import { useEffect, useMemo, useState, type ReactNode } from 'react'
import i18next from 'i18next'
import type { Project } from '../../types/projects'
import type { Repository } from '../../types/repositories'
import { getDesignRepositories } from '../../services/repositories'
import { LOCAL_LOAD_API_OPTIONS, notifyLoadFailure } from '../../services/apiCall'
import { creatableRepositories } from '../../utils/repositoryFeatures'
import { SaveProjectModal } from './SaveProjectModal'
import { CopyProjectModal } from './CopyProjectModal'
import { openMergeDialog } from './branchDialogs'
import type { BusyId } from './projectActions'

/** The actions of a project that answer with a dialog, wherever the project is shown from. */
export interface ProjectDialogActions {
    save: () => void
    copy: () => void
    sync: () => void
    deploy: () => void
}

interface ProjectDialogOptions {
    /** Reads the project again, after an action changed it. */
    onChanged: () => void
    /**
     * Marks the screen busy for as long as the action runs, when the screen shows such a state. The read
     * that follows an action is the slower half of it, so it is covered too.
     */
    busy?: ((id: BusyId, run: () => Promise<unknown>) => void) | undefined
}

/**
 * The project's own actions as both the project screen and the module editor offer them: one place decides
 * what each of them opens and what happens once it is done, so a project is never saved one way on one
 * screen and another way on the next.
 *
 * <p>What the caller draws is up to it — which actions are offered at all comes from the project's
 * capabilities, read through {@link isActionAvailable}.
 */
export const useProjectDialogs = (
    project: Project | null,
    { onChanged, busy }: ProjectDialogOptions
): { actions: ProjectDialogActions, dialogs: ReactNode } => {
    const [saveOpen, setSaveOpen] = useState(false)
    const [copySource, setCopySource] = useState<Project | null>(null)
    // Read only when the copy dialog first opens; `null` until then, and again after a failed read.
    const [repositories, setRepositories] = useState<Repository[] | null>(null)

    useEffect(() => {
        if (copySource === null || repositories !== null) {
            return
        }
        getDesignRepositories(LOCAL_LOAD_API_OPTIONS)
            .then(setRepositories)
            // The dialog can still cut a branch without the list, so a failed read costs the copy half rather than
            // the whole dialog. It is said out loud, or the copy half looks simply absent, and the next opening of
            // the dialog reads the list again.
            .catch((error: unknown) =>
                notifyLoadFailure(i18next.t('repository:browser.copy_dialog.repositories_failed'), error))
    }, [copySource, repositories])

    /** Runs the work under the screen's busy state when it has one, and plainly when it has none. */
    const run = (id: BusyId, work: () => Promise<unknown>) => {
        if (busy) {
            busy(id, work)
        } else {
            void work()
        }
    }

    const actions: ProjectDialogActions = {
        save: () => setSaveOpen(true),
        copy: () => setCopySource(project),
        // The dialog reads the project's branches before it can be shown — a whole round trip the button
        // holds its spinner for, instead of dead-ending until a dialog appears unannounced.
        sync: () => {
            if (project) {
                run('sync', () => openMergeDialog(project, () => run('sync', () => Promise.resolve(onChanged()))))
            }
        },
        deploy: () => window.dispatchEvent(new CustomEvent('openDeployModal', { detail: project })),
    }

    // Kept as one list across renders: the copy dialog starts afresh whenever it is handed another one, and
    // a screen re-reading itself in the background would empty the form under the author's hands.
    const creatable = useMemo(() => creatableRepositories(repositories ?? []), [repositories])

    // Each dialog hands the project back busy: its own spinner covers the request, and the busy state
    // covers the read that follows it.
    const dialogs = (
        <>
            <SaveProjectModal
                onClose={() => setSaveOpen(false)}
                onSaved={() => run('save', () => Promise.resolve(onChanged()))}
                open={saveOpen}
                project={project}
            />
            <CopyProjectModal
                onClose={() => setCopySource(null)}
                onCopied={() => run('copy', () => Promise.resolve(onChanged()))}
                open={copySource !== null}
                project={copySource}
                repositories={creatable}
            />
        </>
    )

    return { actions, dialogs }
}
