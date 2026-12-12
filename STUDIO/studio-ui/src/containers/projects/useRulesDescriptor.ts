import { useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { App } from 'antd'
import { ProjectStatus } from '../../constants/project'
import type { Project } from '../../types/projects'
import { uploadFile, writeRootFile } from '../../services/files'
import { readFileText, readProjectFiles } from '../../services/keptReads'
import { getProjectIndex } from '../../services/projectIndex'
import { getProjects } from '../../services/repositories'
import {
    EMPTY_RULES_DESCRIPTOR,
    parseRulesDescriptor,
    serializeRulesDescriptor,
    type ModuleDeclaration,
    type RulesDescriptor,
} from '../../services/rulesDescriptor'
import { repositoryFacetOf } from './projectListing'
import { makesOneModule } from './openApiModules'
import { errorHandler } from '../../utils/errorHandling'
import { errorMessage } from '../../utils/errorMessage'

/** What tells the projects a dependency of the project can name. A local project has no repository of its own. */
interface DependentProject {
    name: string
    repository: string
    branch: string
    local: boolean
}

/**
 * The names of the projects a dependency of the project can name.
 *
 * A project of its own repository counts only when the branch of the project holds it. The server tells them,
 * by the exact name of the branch. A project of another repository counts on any branch, so the projects the
 * tree lists are enough. Every project counts for a local project.
 *
 * A deleted project and a project named as the project itself are left out.
 */
const dependencyCandidates = async ({ name, repository, branch, local }: DependentProject): Promise<string[]> => {
    const [own, index] = await Promise.all([
        local
            ? []
            : getProjects(
                { unpaged: true, fields: 'name', repositories: [repository], branch },
                { throwError: true, suppressErrorPages: true }
            ).then(page => page.content),
        getProjectIndex(),
    ])
    const others = index.projects.filter(candidate =>
        candidate.status !== ProjectStatus.Deleted && (local || repositoryFacetOf(candidate) !== repository))
    const names = new Set([...own, ...others].map(candidate => candidate.name))
    names.delete(name)
    return [...names].sort((left, right) => left.localeCompare(right))
}

/** What rules.xml declares for each module, indexed by its rules-root path. */
const declarationsByPath = (declarations: ModuleDeclaration[]): Record<string, ModuleDeclaration> =>
    Object.fromEntries(declarations.filter(module => module.path).map(module => [module.path, module]))

/**
 * What a descriptor section reads and edits: the working copy shown, and how a change lands in the draft.
 *
 * <p>`namesClash` tells that the edit generates the rules and the data types into modules of one name, which the
 * save refuses.
 */
export interface DescriptorEditor {
    editing: boolean
    shown: RulesDescriptor
    namesClash: boolean
    editDraft: (change: Partial<RulesDescriptor>) => void
}

/**
 * The rules.xml of a project as the overview edits it: read on mount and on reload, edited as a working
 * copy, and written back with everything the editor does not manage preserved.
 *
 * Editing is only offered once the file has been read — a failed read must not let a save overwrite a
 * real rules.xml from an empty base, silently dropping everything it declared.
 *
 * An edit under way ends only by its own Save or Cancel: nothing it does reaches the project before the
 * save, and a reload of the same project refreshes the read view underneath it without dropping it.
 */
export const useRulesDescriptor = (project: Project, reloadToken: number | undefined, onSaved: () => void) => {
    const { t } = useTranslation('repository')
    const { notification } = App.useApp()
    const [rules, setRules] = useState<RulesDescriptor>(EMPTY_RULES_DESCRIPTOR)
    const [fileExists, setFileExists] = useState(false)
    // The paths of the files of the project, read with the descriptor: they say whether rules.xml is there, and the
    // OpenAPI section picks a specification from them.
    const [files, setFiles] = useState<string[]>([])
    const [state, setState] = useState<'loading' | 'ready' | 'error'>('loading')
    const [editing, setEditing] = useState(false)
    const [draft, setDraft] = useState<RulesDescriptor>(EMPTY_RULES_DESCRIPTOR)
    const [saving, setSaving] = useState(false)
    // The OpenAPI specification picked from the file system, waiting for the save that writes it into the
    // project: until a save takes it, cancelling the edit leaves the project as it was.
    const [stagedUpload, setStagedUpload] = useState<File | null>(null)
    // The projects a dependency can be chosen from, read while editing.
    const [projectNames, setProjectNames] = useState<string[]>([])
    // The project the descriptor on screen belongs to; another one starts from nothing, the same one is
    // only refreshed.
    const readFor = useRef<string | null>(null)
    // How many saves have written this descriptor, so a read that started before one can tell that its
    // text is older than what is now in the file.
    const saves = useRef(0)
    // Whether the shown descriptor is being replaced by a fresh read of the same project.
    const [refreshing, setRefreshing] = useState(false)

    /** Leaves the edit: the file it staged goes with it, since only a save ever writes one. */
    const endEditing = () => {
        setEditing(false)
        setStagedUpload(null)
    }

    useEffect(() => {
        let cancelled = false
        // Re-reading the same project keeps what is already shown: dropping back to the loading state would
        // take the Edit and Migrate buttons away and put them back, which reads as a flicker, not as
        // progress. The reload the re-read belongs to shows itself over the whole project.
        const sameProject = readFor.current === project.id
        if (!sameProject) {
            readFor.current = project.id
            setState('loading')
            // Another project is another descriptor, so an edit of the previous one has nothing to save here.
            endEditing()
        }
        // The buttons keep their place through the re-read, but not their offer: an edit started here would
        // take its draft from the descriptor about to be replaced and save it back over the newer one. An
        // edit already under way keeps both draft and offer — it ends by its own Save or Cancel, and is
        // saved over the base it was started from; a text this read brings while the save runs is dropped,
        // so the base can never move under a save.
        setRefreshing(sameProject)
        const savesAtRead = saves.current
        // The first read of a project may take what its page kept; reading it again asks the server.
        readProjectFiles(project.id, { fresh: sameProject })
            .then(nodes => {
                // The files are kept even when rules.xml cannot be read: the OpenAPI section still finds a
                // specification among them. Only a failed listing clears them.
                const paths = nodes.filter(node => node.type === 'file').map(node => node.path)
                if (!cancelled) {
                    setFiles(paths)
                }
                return paths.includes('rules.xml')
            }, (e: unknown) => {
                if (!cancelled) {
                    setFiles([])
                }
                throw e
            })
            .then(async exists => {
                const xml = exists ? await readFileText(project.id, 'rules.xml', { fresh: sameProject }) : ''
                if (cancelled) {
                    return
                }
                if (saves.current === savesAtRead) {
                    setFileExists(exists)
                    setRules(parseRulesDescriptor(xml))
                }
                setState('ready')
                setRefreshing(false)
            })
            .catch(() => {
                if (cancelled) {
                    return
                }
                // A save made since the read started wrote the file, so what it wrote stands: the read is dropped.
                if (saves.current === savesAtRead) {
                    setRules(EMPTY_RULES_DESCRIPTOR)
                    setState('error')
                }
                setRefreshing(false)
            })
        return () => { cancelled = true }
    }, [project.id, reloadToken])

    const editDraft = (change: Partial<RulesDescriptor>) => setDraft(previous => ({ ...previous, ...change }))

    // The projects a dependency can name are read again when the project moves to another branch during the
    // edit, and an answer for an earlier branch is dropped.
    const { name, repository, branch } = project
    const local = project.status === ProjectStatus.Local
    useEffect(() => {
        if (!editing) {
            return undefined
        }
        let cancelled = false
        setProjectNames([])
        dependencyCandidates({ name, repository, branch, local })
            .then(names => {
                if (!cancelled) {
                    setProjectNames(names)
                }
            })
            .catch((error: unknown) => {
                errorHandler.logError(error)
            })
        return () => { cancelled = true }
    }, [editing, name, repository, branch, local])

    const startEditing = () => {
        setDraft(rules)
        setEditing(true)
    }

    /**
     * Writes the picked OpenAPI specification into the project, and says whether the save may go on.
     *
     * Only a file the draft still names is written: a later pick replaced it, and writing it anyway would
     * leave the project with a specification nothing refers to.
     *
     * The picked file replaces a project file of the same name: an updated specification is picked under the name
     * it has, and a save tried again writes it again.
     */
    const writeStagedUpload = async (): Promise<boolean> => {
        if (stagedUpload === null || draft.openapi?.path !== stagedUpload.name) {
            return true
        }
        try {
            await uploadFile(project.id, '', stagedUpload, stagedUpload.name, true)
            return true
        } catch (e) {
            notification.error({ title: t('browser.overview.openapi_upload_failed'), description: errorMessage(e) })
            return false
        }
    }

    const saveEditing = async () => {
        setSaving(true)
        try {
            if (!await writeStagedUpload()) {
                return
            }
            const xml = serializeRulesDescriptor(draft)
            await writeRootFile(project.id, 'rules.xml', xml, fileExists ? 'overwrite' : 'create')
            // The file now says what this save wrote, so a read that started before it is answering a
            // question this save has answered better: its text is dropped rather than put back. A save
            // that failed wrote nothing, and leaves the read that was in flight to answer.
            saves.current += 1
            // Adopt the saved text at once, so the read view shows it without waiting for the reload and a
            // second save writes over the file that now exists rather than re-creating it from nothing.
            setRules(draft)
            setFileExists(true)
            endEditing()
            onSaved()
        } catch (e) {
            notification.error({ title: t('browser.overview.save_failed'), description: errorMessage(e) })
        } finally {
            setSaving(false)
        }
    }

    // What a module declares — its method filter, whether it compiles on its own — is in the file rather
    // than in the resolved module, so it is indexed by path and shown on the row it belongs to.
    const declaredModules = useMemo(() => declarationsByPath(rules.moduleDeclarations), [rules.moduleDeclarations])

    const shown = editing ? draft : rules
    // Refused only where the edit makes the names one, as the server refuses them: names saved so stay editable.
    const editor: DescriptorEditor = { editing, shown, namesClash: makesOneModule(rules.openapi, shown.openapi), editDraft }
    return {
        state,
        refreshing,
        editing,
        saving,
        fileExists,
        files,
        projectNames,
        declaredModules,
        editor,
        startEditing,
        cancelEditing: endEditing,
        saveEditing,
        staged: stagedUpload,
        stageUpload: (file: File) => setStagedUpload(file),
    }
}
