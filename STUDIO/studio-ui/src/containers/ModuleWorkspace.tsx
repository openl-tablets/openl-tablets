import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useNavigate, useParams, useSearchParams } from 'react-router'
import { useTranslation } from 'react-i18next'
import { Alert, App, Button, Empty, Skeleton } from 'antd'
import { ReloadOutlined } from '@ant-design/icons'
import type { ModuleTable, RawTableCellUsage, RawTableView, SummaryTable } from 'types/tables'
import type { Project } from '../types/projects'
import {
    getMessageStacktrace,
    getModuleTables,
    getRawTable,
    isModuleNotFound,
    isTableNotFound,
    stopEditingTable,
    TABLE_PAGE_ROWS,
    type CellSearchScope,
    cellScopeOf,
    type ModuleInfo,
} from '../services/modules'
import { LOCAL_LOAD_API_OPTIONS, notifyLoadFailure } from '../services/apiCall'
import { isCompiled, type ProjectStatusDetailedMessage } from '../services/projectStatus'
import { localizationRoute, moduleRoute, projectFileRoute, projectRoute } from '../services/projectId'
import { projectIdOfParams } from '../services/mavenDependencies'
import { isUnresolvedProjectLink } from '../services/projectLink'
import { supportsBranches } from '../utils/repositoryFeatures'
import { errorMessage } from '../utils/errorMessage'
import { isMarkdownPath } from '../utils/workbooks'
import { useLoadGeneration, useReleaseOnClose } from '../hooks'
import { useSettingsStore } from '../store'
import { ProjectStatus } from '../constants/project'
import { originOf, placeOf, rolesOf } from '../components/tableRoles'
import { CompileProblemsPanel } from './projects/CompileProblemsPanel'
import { ClosedProject } from './projects/ClosedProject'
import { ProjectScreenHeader } from './projects/ProjectScreenHeader'
import { useOpenProject } from './projects/useOpenProject'
import { ModuleTablesTree } from './modules/ModuleTablesTree'
import { OTHER_KIND, showOtherSetting } from './modules/tableGrouping'
import { ModuleActionBar } from './modules/ModuleActionBar'
import { TableDetailsPanel } from './modules/TableDetailsPanel'
import type { TableEditorHandle, Written } from './modules/TableEditor'
import { TableProblems } from './modules/TableProblems'
import { ModuleSearchResults } from './modules/ModuleSearchResults'
import { TableEditor } from './modules/TableEditor'
import { TableToolbar } from './modules/TableToolbar'
import { CompilationWait, waitsForCompilation } from './modules/ModuleCompilationView'
import { useModuleCompilation } from './modules/useModuleCompilation'
import { useDiscardConfirm } from './modules/useDiscardConfirm'
import { useOverwriteConfirm } from './modules/useOverwriteConfirm'
import { useSharedStyles } from './projects/sharedStyles'
import { ProjectScreenPending } from './projects/ProjectScreenPending'
import {
    keptModuleTables,
    keptProject,
    keepTableMessages,
    keptTableWindow,
    modulesQuery,
    readModuleTables,
    readProject,
    readTableWindow,
} from '../services/keptReads'
import { queryClient } from '../services/queryClient'
import { useLiveProjectChanges } from '../hooks/useLiveProjectChanges'
import { useReadAgain } from '../hooks/useReadAgain'
import { useRefetchOn } from '../hooks/useRefetchOn'
import { errorHandler } from '../utils/errorHandling'
import { useStyles } from './ModuleWorkspace.styles'

/** The modules of a project whose modules could not be read: none, the same list every time. */
const NO_MODULES: ModuleInfo[] = []

/** What the reader asked to be compiled again: a module, how many times, and whether from the workbook afresh. */
interface Reload {
    module: string
    token: number
    rebuild: boolean
}

/** No refresh asked for. */
const NO_RELOAD: Reload = { module: '', token: 0, rebuild: false }

/** The refresh asked for the module on screen: none when it was pressed on another module. */
const reloadOf = (reload: Reload, module: string): Reload => (reload.module === module ? reload : NO_RELOAD)

/** The tables of a module, read with or without the free-form tables, and where they were read. */
interface LoadedTables {
    at: string
    other: boolean
    round: number
    tables: ModuleTable[]
}

/** The tables of the module on screen, and whether a list read otherwise than asked for now stands for them. */
interface ShownTables {
    tables: ModuleTable[] | null
    tablesReloading: boolean
}

/**
 * The tables of the module on screen: none for tables read of another module. The list is reloading while it was
 * read with or without the free-form tables otherwise than the reader asks for now.
 */
const tablesOf = (loaded: LoadedTables | null, here: string, showOther: boolean): ShownTables => (loaded?.at === here
    ? { tables: loaded.tables, tablesReloading: loaded.other !== showOther }
    : { tables: null, tablesReloading: false })

/**
 * The verdict that the table named in the address is unlisted, while it belongs to the list on screen: a list still
 * on its way, or one that holds the table after all, takes it back.
 */
const unlistedOn = <T extends { address: string }>(
    unlisted: T | null,
    address: string,
    shown: ShownTables,
    selected: ModuleTable | null
): T | null => (unlisted?.address === address && shown.tables !== null && !shown.tablesReloading && selected === null
    ? unlisted
    : null)

/**
 * How many rows of a table have to be read for the cell named in A1 notation to be among them, counted from its first
 * row as the roles of its cells count them; undefined for no cell, one that lies above the table, or a table read
 * without its place.
 */
const rowsReaching = (table: Pick<RawTableView, 'pos'>, address: string | null): number | undefined => {
    const first = originOf(table)
    const named = placeOf(address ?? undefined)
    const rows = first === undefined || named === undefined ? 0 : named.row - first.row + 1
    return rows > 0 ? rows : undefined
}

/** The parameters of the address with the search reaching as far as said: the project is not named, being the usual. */
const reaching = (params: URLSearchParams, reach: CellSearchScope): URLSearchParams => {
    const next = new URLSearchParams(params)
    if (reach === 'all') {
        next.set('scope', reach)
    } else {
        next.delete('scope')
    }
    return next
}

/** The parameters of the address without the results of a search: what it looked for and how far. */
const withoutResults = (params: URLSearchParams): URLSearchParams => {
    const next = reaching(params, 'project')
    next.delete('find')
    return next
}

/** The project read for the address, or null while what was read belongs to another one. */
const projectReadFor = (
    read: { address: string, project: Project } | null,
    address: string | undefined
): Project | null => (read !== null && read.address === address ? read.project : null)

/**
 * Tells the server that the reader has put down the table they took up to write.
 *
 * <p>Taking a table up to write it holds the project, so that nobody else is offered the same table while the
 * edits are still on screen. The table is put down again once the reader closes the editor, opens another table,
 * leaves the module or closes the page. The server lets the project go only where there is nothing left to protect,
 * so a project carrying changes that are saved and not committed keeps it.
 */
const useTablePutDown = (editing: boolean, projectId: string | undefined, tableId: string | null) => {
    const heldProject = editing ? projectId ?? null : null
    const heldTable = editing ? tableId : null
    const putDown = useCallback(
        () => (heldProject === null || heldTable === null ? undefined : stopEditingTable(heldProject, heldTable)),
        [heldProject, heldTable]
    )
    useReleaseOnClose(heldProject === null || heldTable === null ? null : putDown)
}

/**
 * One module of a project, opened for reading.
 *
 * The screen wears the project's own head — the project sits in the trail, the module takes the title — so opening
 * a module reads as a step deeper into the project rather than as a second place to be.
 *
 * A module can only be read once it is compiled, and compiling through to it takes minutes on a large project. So
 * nothing is waited for over HTTP: the compilation is asked for, its progress is followed on the project's status
 * channel, and the tables are read the moment this module is named as compiled — while the modules after it go on
 * compiling behind the open screen.
 */
export const ModuleWorkspace = () => {
    const { t } = useTranslation('repository')
    const { styles } = useStyles()
    const { styles: shared } = useSharedStyles()
    const navigate = useNavigate()
    const { notification } = App.useApp()
    const route = useParams()
    const { moduleName = '' } = route
    const projectId = projectIdOfParams(route) ?? ''
    const [search, setSearch] = useSearchParams()
    // The text Enter searched every cell of the module for, in the address so Back returns to what it found: the results
    // take the place of the table while it is there.
    const finding = search.get('find')
    const findingScope = cellScopeOf(search.get('scope'))
    // How far the next search reaches, as chosen in the search field; while results are shown, how far theirs did.
    const [chosenScope, setChosenScope] = useState<CellSearchScope>('project')
    const cellScope = finding === null ? chosenScope : findingScope
    // How many times the filter of the tree was cleared: the tree keeps the text it is filtered by, and clears it when
    // this changes, so a key typed redraws the tree alone. The reach of the search goes back to the project with it.
    const [filterResets, setFilterResets] = useState(0)
    const clearTreeFilter = useCallback(() => {
        setFilterResets(count => count + 1)
        setChosenScope('project')
    }, [])
    // Whether the results of a search were put away by a table picked in the tree, which the filter of the tree led to.
    const pickedInTree = useRef(false)

    // The project as read for an address. The screen stays mounted when it moves on to another project, and what it
    // read for the previous address is none of the new one's: nothing is shown, compiled or read of it there.
    // The project as its page read it moments ago, when that read is still trusted: the editor opens on it at once.
    const [projectRead, setProjectRead] = useState<{ address: string, project: Project } | null>(() => {
        const kept = keptProject(projectId, ['status'])
        return kept === undefined ? null : { address: projectId, project: kept }
    })
    const project = projectReadFor(projectRead, projectId)
    const [statusReadAt, setStatusReadAt] = useState(0)
    const [loadError, setLoadError] = useState<string | null>(null)
    // Whether the link leads to no project: shown in place of the module.
    const [linkProblem, setLinkProblem] = useState(false)
    // The editor opens on the tables it read of this module last time, when that read is still trusted: the tree
    // stands at once rather than as a skeleton.
    const [loaded, setLoaded] = useState<LoadedTables | null>(
        () => {
            const branchRead = project?.branch ?? null
            const other = showOtherSetting.read()
            const tables = project === null ? undefined : keptModuleTables(projectId, branchRead, moduleName, other)
            return tables === undefined
                ? null
                : { at: `${projectId} ${branchRead} ${moduleName}`, other, round: 0, tables }
        })
    // A refresh may read the tables before the compilation it asked for has begun: the status at hand still names
    // the module as compiled, from before, and the tables answer with what was compiled then — another program may
    // have changed the files since. So the tables are read once more, in a round of their own, when a compilation
    // that started after the refresh ends.
    const [round, setRound] = useState(0)
    const refreshed = useRef<'none' | 'asked' | 'compiling'>('none')
    // The free-form tables — the ones OpenL does not recognize — are left out of the tree unless the reader asks
    // for them, as the Editor's tree hid its utility tables. Asked for, they are read with the rest: the server
    // lists them only on request. The choice is this browser's, as the tree's view is — when it is the reader's:
    // a screen that turns them on to show a table it was sent to does so for this visit alone.
    const [showOther, setShowOther] = useState(showOtherSetting.read)
    const chooseOther = useCallback((shown: boolean) => {
        setShowOther(shown)
        showOtherSetting.write(shown)
    }, [])
    // A search of the tree counts the tables the type filter hides from it.
    const findAllTables = useCallback(
        () => getModuleTables(projectId, moduleName, { includeOther: true }),
        [projectId, moduleName]
    )
    // A screen sent to a free-form table it knows the kind of asks for them before going there, so the module
    // is read once, with the table in the list.
    const showIfOther = useCallback((kind: string) => {
        if (kind === OTHER_KIND) {
            setShowOther(true)
        }
    }, [])
    // The table on screen when the editor opened, as it was read moments ago: drawn in the first frame, not after it.
    const [table, setTable] = useState<RawTableView | null>(() => {
        const tableId = search.get('table')
        return tableId === null ? null : keptTableWindow(projectId, tableId, moduleName) ?? null
    })
    // Why the table could not be read, and whether the server said it holds no table of the address at all.
    const [tableError, setTableError] = useState<{ message: string, gone: boolean } | null>(null)
    const [moreLoading, setMoreLoading] = useState(false)
    /** Whether the project has compiled through since this module was opened; see the effects below. */
    const [projectCompiled, setProjectCompiled] = useState(false)
    const [editing, setEditing] = useState(false)
    // The cell a message was raised against, asked for from beside that message.
    const [editCell, setEditCell] = useState<string | null>(null)
    // The table settings the user keeps for themselves, which the Editor has always obeyed.
    const showHeader = useSettingsStore(state => state.settings.showHeader)
    const showFormulas = useSettingsStore(state => state.settings.showFormulas)
    // Bumped by Refresh, so the module is compiled again and its tables read afresh.
    // What the reader asked to be compiled again, and how many times. A refresh belongs to the module it was
    // pressed on: carried over to the next module, it would rebuild that one from the workbook as well.
    // A reader who asks for the module again may mean either of two things: build it from the workbook
    // afresh, dropping everything compiled before, or simply read what it holds now. A write to a table
    // is the second: the session already lets go of what it compiled, and asking for a rebuild on top of
    // that spends a minute on work nobody asked for, with every read of the module waiting behind it.
    const [reload, setReload] = useState(NO_RELOAD)
    const { token: reloadToken, rebuild } = reloadOf(reload, moduleName)
    const tableLoads = useLoadGeneration()
    // A revision opened for reading is the copy in the workspace, so a write to it saves over everything
    // committed since — which the reader is asked about before the write, not told about after it.
    const confirmWrite = useOverwriteConfirm(project)
    // Cells the reader has written into the table and not yet saved. Anything that reads the workbook afresh
    // loses them, so it asks first — and the panel that writes the table's properties writes them along.
    const [tableDirty, setTableDirty] = useState(false)
    const confirmDiscard = useDiscardConfirm(tableDirty)
    const editor = useRef<TableEditorHandle>(null)


    // The branch the workspace copy of the project stands on. Switching it checks another copy out, and
    // everything this screen read of the project — its modules, their tables, how far it has compiled —
    // belongs to the branch it was read on.
    const branch = project?.branch ?? null

    // The module on screen, of the copy of the project it was read from: a module of another project, or of
    // another branch of this one, is another module, whatever it is called.
    const here = `${projectId} ${branch} ${moduleName}`
    // The module on screen when an answer arrives: a failure of a read for a module the reader has left is not
    // this screen's to report.
    const onScreen = useRef(here)
    useEffect(() => {
        onScreen.current = here
    }, [here])

    // Only the tables read for the module now open count as this screen's.
    // The list on screen was read without the free-form tables the reader has since asked for, or with the ones
    // they no longer want: it stays until the one asked for is in, and the rail says that one is on its way.
    const shown = tablesOf(loaded, here, showOther)
    const { tables, tablesReloading } = shown

    // The table on screen rides in the address, so a link to it opens it again, Back steps between tables, and
    // a refresh keeps the reader where they were.
    // A message names the piece of a cell it is about by where that piece begins and ends; the text it counts
    // in is the cell's own, which the table on screen already holds. Read once per table rather than per
    // message: the screen redraws on every status the compilation pushes.
    const textAt = useMemo(() => {
        const held = new Map((table?.source ?? []).flat().map(cell => [cell.cell, cell.value?.toString()]))
        return (cell: string) => held.get(cell)
    }, [table?.source])

    const selectedId = search.get('table')
    // The cell a message was raised against, carried here by the reader who opened that message.
    const raisedCell = search.get('errorCell')
    // The cell a link leads to, carried here by the reader who followed it, until it is picked.
    const linkedCell = search.get('cell')
    const selected = useMemo(
        () => (tables ?? []).find(candidate => candidate.id === selectedId) ?? null,
        [tables, selectedId]
    )
    // The version of the selected table as it was read, which its writes are based on; none while it is not read.
    const selectedVersion = table?.id === selectedId ? table.version : undefined

    const projectLoads = useLoadGeneration()
    const projectReadAgain = useReadAgain(projectId)
    const tableReadAgain = useReadAgain(`${projectId} ${selectedId}`)

    const load = useCallback(() => {
        if (!projectId) {
            return
        }
        const { generation, startedAt } = projectLoads.start(true)
        // The page of the project read it moments ago, most likely: its read answers, and the editor opens at once.
        readProject(projectId, ['status'], LOCAL_LOAD_API_OPTIONS, { fresh: projectReadAgain() })
            .then(loaded => {
                // An older read may be for an address the screen has left.
                if (!projectLoads.isLatest(generation)) {
                    return
                }
                setProjectRead({ address: projectId, project: loaded })
                setStatusReadAt(startedAt)
                // A read that answers puts the last failure behind it: one error while a module compiles
                // would otherwise leave the screen on a dead end until the browser is reloaded.
                setLoadError(null)
                setLinkProblem(false)
            })
            .catch((error: unknown) => {
                if (!projectLoads.isLatest(generation)) {
                    return
                }
                if (isUnresolvedProjectLink(error)) {
                    setLinkProblem(true)
                } else {
                    setLoadError(errorMessage(error))
                }
            })
    }, [projectId, projectLoads, projectReadAgain])

    // A new address starts afresh: what went wrong with the previous one is no longer this screen's.
    useEffect(() => {
        setLoadError(null)
        setLinkProblem(false)
        load()
    }, [load])

    // A module of a project nobody opened cannot be read: the workspace holds no copy of it to compile. The
    // same question the Projects screen asks is asked here, and the module opens once it is answered.
    const closed = project?.status === ProjectStatus.Closed
    const failedToOpen = useCallback((error: unknown) => setLoadError(errorMessage(error)), [])
    const { opening, open: openThisProject } = useOpenProject(project, load, failedToOpen)

    // The project no longer has the module: a sync with another branch took it away, or another session did.
    // Nothing is left to read here, whether the compilation or the read of the tables finds that out, so the
    // reader goes to the project. Both may find it out, and the reader is told once.
    const leaveGoneModule = useCallback(() => {
        notification.warning({ key: `module-gone ${moduleName}`, title: t('browser.module.gone', { module: moduleName }) })
        void navigate(projectRoute(projectId), { replace: true })
    }, [moduleName, navigate, notification, projectId, t])

    // Followed by the id the server issued, not the one the address carries: a link written elsewhere may
    // spell the same project a little differently, and the channel is named after the server's spelling.
    const compilation = useModuleCompilation({
        projectId: project?.id ?? '',
        branch,
        moduleName,
        initial: project?.compileStatus ?? null,
        initialReadAt: statusReadAt,
        reloadToken,
        enabled: project !== null && !closed,
        rebuild,
    })

    useEffect(() => {
        if (compilation.gone) {
            leaveGoneModule()
        }
    }, [compilation.gone, leaveGoneModule])

    // Where the module's own workbook is named, so it can be exported. The descriptor does not always spell it
    // out — a project whose modules are discovered by pattern declares none — so the resolved list is read.
    //
    // Read once the project is: the list is the branch's, and asking before the project says which branch it
    // stands on spends a read on a question nobody can answer yet.
    const read = project !== null
    // The editor may open on what the page of the project read moments ago, while the server is still on its way to
    // tell of a change made elsewhere — another session, another client: when it tells of one, the editor reads the
    // project and its modules again.
    const [pinged, setPinged] = useState(0)
    const readAgainOnPing = useCallback(() => {
        load()
        setPinged(count => count + 1)
    }, [load])
    useLiveProjectChanges(project?.id, readAgainOnPing)
    const modulesReadable = projectId !== '' && !closed && read
    const modulesAsked = modulesQuery(projectId, branch)
    const modulesRead = useQuery({ ...modulesAsked, enabled: modulesReadable }, queryClient)
    useRefetchOn(modulesAsked.queryKey, modulesRead.refetch, `${reloadToken} ${pinged}`, modulesReadable)
    const modules = modulesRead.isError ? NO_MODULES : modulesRead.data ?? null

    // The tables are read once the module is compiled, so the read answers at once instead of waiting for the
    // compilation to reach it. They are kept under the module they belong to: moving to another module, or to
    // another branch of the project, keeps this screen mounted, and what it read before is none of theirs.
    //
    // The read on its way is remembered, because until it answers there is nothing to say it was made: anything
    // that moves while it is in flight — the project read again beside it, the compilation saying once more that
    // it is done — would otherwise ask for the same module a second time. Two such reads open the same module of
    // the same session at once, and the second takes the compilation the first is waiting on out from under it.
    //
    // Asking for the free-form tables, or no longer asking, reads the module again with the answer to that
    // question; what was read before stays on screen until the new list is in, rather than the tree going blank.
    // A read that fails leaves that list where it is and puts the choice back to what it was read with, so the
    // screen stays readable and the rail says what it shows; the failure is reported beside it.
    const reading = useRef<string | null>(null)
    useEffect(() => {
        const asked = `${here} ${reloadToken} ${showOther} ${round}`
        const current = tables !== null && !tablesReloading && loaded?.round === round
        if (!projectId || !compilation.ready || reading.current === asked || current) {
            return
        }
        reading.current = asked
        readModuleTables(projectId, branch, moduleName, showOther)
            .then(found => setLoaded({ at: here, other: showOther, round, tables: found }))
            .catch((error: unknown) => {
                if (onScreen.current !== here) {
                    return
                }
                if (isModuleNotFound(error)) {
                    leaveGoneModule()
                } else if (tablesReloading) {
                    chooseOther(!showOther)
                    notifyLoadFailure(t('browser.module.tables_load_failed'), error)
                } else {
                    setLoadError(errorMessage(error))
                }
            })
            .finally(() => {
                if (reading.current === asked) {
                    reading.current = null
                }
            })
    }, [
        here,
        projectId,
        branch,
        moduleName,
        compilation.ready,
        tables,
        tablesReloading,
        reloadToken,
        showOther,
        chooseOther,
        t,
        leaveGoneModule,
        loaded?.round,
        round
    ])

    useEffect(() => {
        if (refreshed.current === 'asked' && compilation.state === 'compiling') {
            refreshed.current = 'compiling'
        } else if (refreshed.current === 'compiling' && isCompiled(compilation.state)) {
            refreshed.current = 'none'
            setRound(count => count + 1)
        }
    }, [compilation.state])

    // A module opens on a table rather than on an empty canvas: the first one the list carries. The same
    // correction moves off the table on screen once the module holds it no more: the reader took the free-form
    // tables out of the list, or switched to a branch that does not carry it.
    //
    // Any other table the address names may be a free-form one, which a list read without them does not hold:
    // they are asked for once, for this visit and this branch, before the table is given up on. A table the
    // whole list does not hold is not swapped for another one: the screen says there is no such table. When the
    // free-form tables cannot be read, nothing can be said of the table: the screen says so instead, and they are
    // not asked for again until the reader refreshes the module. Nothing is decided while a list is still on its
    // way.
    //
    // The table named in the address, of the module and the project it names.
    const tableAddress = `${projectId} ${moduleName} ${selectedId}`
    // The table last on screen: the one that can vanish from under the reader.
    const shownTable = useRef<string | null>(null)
    const movedTable = useRef<{ from: string, to: string } | null>(null)
    // The table the free-form tables were last asked for, on its branch, and the refresh they were asked for in.
    const otherAskedFor = useRef<string | null>(null)
    // A table the module does not list: absent from the whole list, or not looked for among the free-form tables
    // because they could not be read.
    const [unlisted, setUnlisted] = useState<{ address: string, absent: boolean } | null>(null)
    // The verdict belongs to the list it was reached on.
    const tableUnlisted = unlistedOn(unlisted, tableAddress, shown, selected)
    const address = search.toString()
    useEffect(() => {
        movedTable.current = null
    }, [address])
    useEffect(() => {
        if (tables === null || tablesReloading) {
            return
        }
        if (selectedId !== null && tables.some(candidate => candidate.id === selectedId)) {
            shownTable.current = tableAddress
            setUnlisted(null)
            return
        }
        const moved = movedTable.current
        if (moved !== null && moved.from === selectedId && tables.some(candidate => candidate.id === moved.to)) {
            return
        }
        if (selectedId !== null && shownTable.current !== tableAddress) {
            const asking = `${here} ${selectedId} ${reloadToken}`
            if (showOther) {
                setUnlisted({ address: tableAddress, absent: true })
            } else if (otherAskedFor.current !== asking) {
                otherAskedFor.current = asking
                setShowOther(true)
            } else {
                // Asked for already: they could not be read, or the reader put them away after the whole list was
                // seen, which keeps what it said.
                setUnlisted(current => current?.address === tableAddress && current.absent
                    ? current
                    : { address: tableAddress, absent: false })
            }
            return
        }
        // The results of a search stand in place of a table: none is opened under them.
        if (tables.length > 0 && finding === null) {
            void navigate(moduleRoute(projectId, moduleName, (tables[0] as ModuleTable).id), { replace: true })
        }
    }, [
        tables,
        tablesReloading,
        showOther,
        selectedId,
        here,
        moduleName,
        navigate,
        projectId,
        tableAddress,
        reloadToken,
        finding
    ])

    // Refresh compiles the module again and re-reads its tables. What the reader was looking at is kept: the
    // address still names it, and it is drawn again as soon as the tables are back. Whether the project has
    // compiled through is an open question again until the compilation asked for has finished.
    const refresh = useCallback((rebuilding = true) => {
        refreshed.current = 'asked'
        setLoaded(null)
        setTableError(null)
        setProjectCompiled(false)
        setReload(asked => ({ module: moduleName, token: asked.token + 1, rebuild: rebuilding }))
    }, [moduleName])

    // Another program wrote the files. The screen is never read again by itself, as the reader may be in the
    // middle of an edit: a notification says so until the module is compiled again or the reader leaves it.
    // Its button refreshes the way the screen refreshes now, whatever was pending when the notification opened.
    const refreshFromDisk = useRef(() => {})
    useEffect(() => {
        refreshFromDisk.current = () => confirmDiscard(() => refresh())
    }, [confirmDiscard, refresh])
    const changedOnDisk = compilation.changedOnDisk && !closed
    useEffect(() => {
        if (!changedOnDisk) {
            return undefined
        }
        const key = `module-changed-on-disk ${projectId} ${moduleName}`
        notification.warning({
            key,
            title: t('browser.module.changed_on_disk'),
            description: t('browser.module.changed_on_disk_hint'),
            duration: 0,
            props: { 'data-testid': 'module-changed-on-disk' },
            actions: (
                <Button icon={<ReloadOutlined />} onClick={() => refreshFromDisk.current()}>
                    {t('browser.module.refresh')}
                </Button>
            ),
        })
        return () => notification.destroy(key)
    }, [changedOnDisk, moduleName, notification, projectId, t])

    // Opening a revision replaces the workspace copy of the project: the project itself is read again, and the
    // module is compiled from what the revision holds.
    const reopenRevision = useCallback(() => {
        load()
        refresh()
    }, [load, refresh])

    // A table written from this screen — created, copied, or a test generated for one — is opened where it
    // landed. The module is compiled again first: a table is in the list only once the workbook is read again.
    const openWritten = useCallback((written: SummaryTable, module: string) => {
        load()
        refresh(false)
        showIfOther(written.kind)
        void navigate(moduleRoute(projectId, module, written.id))
    }, [load, navigate, projectId, refresh, showIfOther])

    // The properties of a table are rows of the table itself, so writing them rewrites it: the module is
    // compiled again and the table drawn afresh, under the id it has once it was written.
    //
    // Compiled again, not built afresh: a write already leaves the session without a compiled module, and
    // asking for a rebuild on top of that reads the whole workspace again for nothing.
    const tableRewritten = useCallback((written: string) => {
        load()
        refresh(false)
        if (written !== selectedId) {
            movedTable.current = selectedId === null ? null : { from: selectedId, to: written }
            void navigate(moduleRoute(projectId, moduleName, written), { replace: true })
        }
    }, [load, moduleName, navigate, projectId, refresh, selectedId])

    // A test covering this module's tables may be written in another one, so what covers them is only known
    // once the project's compilation has finished — however it finished.
    //
    // Held once it is true: the status says "compiled" as each module finishes and "compiling" again while the
    // next is built, and a screen that asks the server on this answer would ask again on every flip. Compiling
    // this module afresh is what makes the question open again; see refresh.
    //
    // A module switched to that is compiled already, of a project built already, is answered as it stands: no
    // compilation is asked for it, so no status will come to say so.
    //
    // A compilation that ended counts even when the state never read as compiling: on a busy page the status that
    // it started and the one that it ended reach the screen as one, and the state reads as compiled throughout.
    useEffect(() => {
        setProjectCompiled(compilation.ready && isCompiled(compilation.state))
    }, [branch, moduleName])

    useEffect(() => {
        if (isCompiled(compilation.state)) {
            setProjectCompiled(true)
        }
    }, [compilation.state, compilation.compilationsEnded])

    // A table that is gone leaves the screen on the module it was written in, which opens on its first table.
    const tableRemoved = useCallback(() => {
        reopenRevision()
        void navigate(moduleRoute(projectId, moduleName), { replace: true })
    }, [moduleName, navigate, projectId, reopenRevision])

    // "Show Header" puts away the rows the table's header takes, which the read names — the header line, a
    // properties section, the service rows of a decision table. The table is handed over whole and told how
    // many rows to keep out of sight: a row put away must keep the number it has in the table, or an edit is
    // written to the row it is drawn at rather than the row it was made in.
    const hiddenRows = showHeader ? 0 : table?.headerHeight ?? 0
    // What the cells of the table are, which the Studio look draws it by. Every window of the table shares them.
    const roles = useMemo(() => (table === null ? undefined : rolesOf(table)), [table])

    /**
     * Writes what the reader has done to the table's cells, and answers the table to write its properties to.
     *
     * <p>The properties of a table are rows of the table itself: written on their own they would be written
     * over what the reader has on screen, and a table grown by them stands under another id. Answers null
     * where the cells cannot be written as they stand, so nothing else of the table is written either.
     */
    const writeCellsFirst = useCallback(async (): Promise<Written | null> => {
        const written = await editor.current?.write()
        if (written !== undefined) {
            return written
        }
        return selectedId === null ? null : { tableId: selectedId, changed: false }
    }, [selectedId])

    // A table opened puts the results of a search away: Back brings them again. The cell a message marked belongs to
    // the table the message led to, so it is not marked in the table opened next. A link may lead to a cell of the
    // table it opens.
    const openTableById = useCallback((picked: string, cell?: string) => {
        setSearch(params => {
            const next = withoutResults(params)
            next.set('table', picked)
            next.delete('errorCell')
            if (cell) {
                next.set('cell', cell)
            } else {
                next.delete('cell')
            }
            return next
        })
    }, [setSearch])

    // The cell a link led to is picked once: the address no longer names it, so a refresh leaves the reader free.
    const linkedCellPicked = useCallback(() => {
        setSearch(params => {
            const next = new URLSearchParams(params)
            next.delete('cell')
            return next
        }, { replace: true })
    }, [setSearch])

    // A search of the cells takes the place of the table, so the edits on screen are asked about first. It reaches as
    // far as chosen in the search field; Enter pressed again on the text searched reaches the projects it depends on.
    const searchCells = useCallback((text: string) => confirmDiscard(() => setSearch(params => {
        const next = new URLSearchParams(params)
        next.set('find', text)
        return reaching(next, params.get('find') === text ? 'all' : cellScope)
    })), [cellScope, confirmDiscard, setSearch])

    // A reach chosen while results are on screen searches the same text again that far.
    const chooseCellScope = useCallback((reach: CellSearchScope) => {
        setChosenScope(reach)
        if (finding !== null) {
            setSearch(params => reaching(params, reach))
        }
    }, [finding, setSearch])

    const closeResults = useCallback(() => setSearch(withoutResults), [setSearch])

    // A table picked in the tree filtered by a search keeps the text, and how far the search reached with it.
    const openTable = useCallback((picked: ModuleTable) => {
        pickedInTree.current = finding !== null
        if (finding !== null) {
            setChosenScope(findingScope)
        }
        openTableById(picked.id)
    }, [finding, findingScope, openTableById])

    // The results of a search put away any other way — a table opened from them, Close Results, Back — leave the search
    // behind: the tree is filtered by it no more. A table picked in the tree keeps the filter that led to it.
    const searched = useRef(finding)
    useEffect(() => {
        if (searched.current !== null && finding === null && !pickedInTree.current) {
            clearTreeFilter()
        }
        pickedInTree.current = false
        searched.current = finding
    }, [clearTreeFilter, finding])

    // Editing belongs to the table it started on: opening another one — or another module — leaves it, and so do the
    // results of a search, which take its place: the hold on the table is let go with it.
    useEffect(() => {
        setEditing(false)
        setEditCell(null)
    }, [moduleName, selectedId, finding])

    useTablePutDown(editing, project?.id, selectedId)

    // A word in a cell that names another table is a way into it: the same screen when the table is one of
    // this module's, its own module's screen when it lives elsewhere. A word that leads to a cell, as a key of a
    // record leads to the cell holding it, opens the table with that cell picked.
    const openUsage = useCallback((usage: RawTableCellUsage) => {
        // A link leads the reader somewhere the filter of the tree did not: the whole tree is shown again.
        clearTreeFilter()
        // The key of a message leads to its texts in every language, which the project keeps for all its modules: a
        // key only a project it depends on gives leads to that project.
        if (usage.messageKey) {
            void navigate(localizationRoute(usage.projectId ?? projectId, usage.messageKey))
            return
        }
        if (!usage.tableId || !usage.module) {
            return
        }
        // A table this one uses may be written in a project this one depends on, and is read through that
        // project's own screen — the module it names belongs to it, not to the project being read, even when the
        // two modules are named alike.
        if (usage.module === moduleName && (!usage.projectId || usage.projectId === project?.id)) {
            openTableById(usage.tableId, usage.cell)
            return
        }
        void navigate(moduleRoute(usage.projectId ?? projectId, usage.module, usage.tableId, usage.cell, 'linked'))
    }, [clearTreeFilter, moduleName, navigate, openTableById, project?.id, projectId])

    // The trace behind a message, read through the module the table was read through — the one whose
    // compilation raised it.
    const readStacktrace = useCallback(
        (message: ProjectStatusDetailedMessage) => getMessageStacktrace(projectId, message.id, moduleName),
        [moduleName, projectId]
    )

    // A table a search found is opened where it is written: this screen when it belongs to the module on it, its own
    // module's screen — of its own project — when it does not. A free-form one is listed before it is opened.
    const openFound = useCallback((found: ModuleTable) => {
        showIfOther(found.kind)
        const here = (!found.module || found.module === moduleName)
            && (!found.projectId || found.projectId === project?.id)
        if (here) {
            openTableById(found.id)
            return
        }
        void navigate(moduleRoute(found.projectId ?? projectId, found.module ?? moduleName, found.id))
    }, [moduleName, navigate, openTableById, project?.id, projectId, showIfOther])

    // Whatever the address names is what is drawn, however it got there — a click, a link, or the Back button.
    //
    // Read once the module's own list names that table, which is the moment there is something to read: a link
    // followed into a project nobody opened is answered with "the project is not opened", and a link carried
    // over from another module names a table this one does not hold. The list arrives when the module is
    // compiled, and the table is read then — so opening the project from this screen draws it, unasked.
    // Read by the identifier the address names rather than by the entry the list hands back: reading the list
    // again builds those entries afresh, and a table would be read a second time for no other reason than
    // that — two reads of the same module of the same session, each of them opening it.
    const listed = selected !== null
    // A table the module holds but does not list — the one the compiler built to choose between the versions of
    // an overloaded rule, which a word in a cell leads to — is read all the same, once the whole list is known not
    // to name it. It is shown and not written: nothing but the compiler writes it.
    const readable = listed || tableUnlisted?.absent === true
    // Only a table the module lists is written: the one it holds without listing is built by the compiler.
    const canWriteListed = listed && !!project?.capabilities?.canWrite
    // A table of a Markdown file is plain text: its cells are written here, but not its look, which the file does not
    // keep. Asked of the file the table comes from, not of the module, which may include a file of the other kind.
    const markdownTable = isMarkdownPath(selected?.file)
    // The compilations of the project that ended while the editor was open. A table read begun before the last of them
    // answers with the messages of the compilation before, so its messages are asked again once it arrives.
    const compilationsEnded = useRef(0)
    // Asks again for the messages of a table, and only for them: the rows stay as drawn. Set below, for the checkout
    // on screen.
    const readMessagesAgain = useRef<(tableId: string) => void>(() => undefined)
    // Laid out before the frame is painted: a table kept from moments ago is drawn in the frame that selects it, with
    // no skeleton between.
    useLayoutEffect(() => {
        if (!projectId || selectedId === null || !readable) {
            setTable(null)
            setTableError(null)
            return
        }
        const { generation } = tableLoads.start(false)
        // A table the editor showed moments ago is drawn at once, as it was read then; read again, it is asked for.
        const fresh = tableReadAgain()
        setTable((fresh ? undefined : keptTableWindow(projectId, selectedId, moduleName)) ?? null)
        setTableError(null)
        // Only the first window of a tall table is drawn; the rest is fetched as the reader asks for it. What the band
        // offers to run is what the read says can be run.
        const endedBefore = compilationsEnded.current
        readTableWindow(projectId, selectedId, moduleName, { fresh })
            .then(loaded => {
                if (tableLoads.isLatest(generation)) {
                    setTable(loaded)
                    if (compilationsEnded.current !== endedBefore) {
                        readMessagesAgain.current(loaded.id)
                    }
                }
            })
            .catch((error: unknown) => {
                if (tableLoads.isLatest(generation)) {
                    setTableError({
                        message: errorMessage(error),
                        gone: isTableNotFound(error),
                    })
                }
            })
    }, [projectId, selectedId, readable, moduleName, tableLoads, tableReadAgain])

    // The run state a table is read with can age. Read while the rest of the project was still being built -
    // which is where a switch to another module leaves it - it says a run must stay inside the module, and
    // that is no longer so once the build ends. It is asked again then, and only it: the rows stay as drawn.
    // A state that never kept a run inside the module has nothing to ask again about, and one read after the
    // build ended, which is where a read begun during it lands, is asked again as soon as it arrives.
    const runState = table?.runState
    const keptInModule = runState === 'can-run-module'
    useEffect(() => {
        if (!projectCompiled || !projectId || selectedId === null || !listed || !keptInModule) {
            return undefined
        }
        let stale = false
        getRawTable(projectId, selectedId, { module: moduleName, maxRows: 1, runState: true })
            .then(loaded => {
                // The answer is for the table on screen alone - the one left may still be there while the one
                // selected is on its way - and a state that has not changed leaves the rows as drawn.
                const answered = loaded.runState
                if (!stale && answered !== undefined) {
                    setTable(current => (current?.id === loaded.id && current.runState !== answered
                        ? { ...current, runState: answered }
                        : current))
                }
            })
            .catch(() => {
                // The band keeps the state it was read with.
            })
        return () => {
            stale = true
        }
    }, [projectCompiled, projectId, selectedId, listed, moduleName, keptInModule])

    // The messages of the linter come with the compilation of the whole project: the one still running when the module
    // opens, or the one a refresh, a write or a restore starts again. A table read before it ends has none, as the
    // server leaves out the messages that point at the cells as they were. Once a compilation of the project ends, the
    // messages of the table on screen are asked again, and those of a table still on its way once it arrives.
    //
    // An answer counts for the project, the branch and the module it was asked on, as another branch holds tables of
    // the same ids, and only while no later read of the same table was asked for: two reads may answer in any order.
    const checkout = `${projectId} ${branch ?? ''} ${moduleName}`
    useEffect(() => {
        let active = true
        const latest = new Map<string, number>()
        let reads = 0
        readMessagesAgain.current = (tableId: string) => {
            reads += 1
            const read = reads
            latest.set(tableId, read)
            getRawTable(projectId, tableId, { module: moduleName, maxRows: 1, styles: false })
                .then(loaded => {
                    if (active && latest.get(tableId) === read) {
                        const messages = loaded.messages ?? []
                        setTable(current => (current?.id === loaded.id ? { ...current, messages } : current))
                        // The table opened next time from what was read of it shows them too
                        keepTableMessages(projectId, loaded.id, moduleName, messages)
                    }
                })
                .catch((error: unknown) => {
                    // The block keeps the messages it was read with
                    errorHandler.logError(error)
                })
        }
        return () => {
            active = false
        }
    }, [checkout, projectId, moduleName])
    const compileState = useRef(compilation.state)
    useEffect(() => {
        const ended = compileState.current === 'compiling' && compilation.state !== 'compiling'
        compileState.current = compilation.state
        if (ended) {
            compilationsEnded.current += 1
            if (projectId && selectedId !== null) {
                readMessagesAgain.current(selectedId)
            }
        }
    }, [compilation.state, projectId, selectedId])

    // The next rows of the same table, appended to what is already drawn: a window of them, or as many as reach a row
    // the screen has to show.
    const showMoreRows = useCallback((count: number = TABLE_PAGE_ROWS) => {
        if (!projectId || selectedId === null || table === null || moreLoading) {
            return
        }
        setMoreLoading(true)
        // The window belongs to the table it continues: picking another one while it is on its way leaves
        // these rows with nothing to be added to, and they are dropped rather than drawn under the new table.
        const { generation } = tableLoads.start(true)
        getRawTable(projectId, selectedId, {
            module: moduleName,
            startRow: table.source.length,
            maxRows: count,
            metaInfo: true,
        })
            .then(next => setTable(shown => (shown === null || !tableLoads.isLatest(generation) ? shown : {
                ...shown,
                source: [...shown.source, ...next.source],
            })))
            .catch((error: unknown) => {
                if (tableLoads.isLatest(generation)) {
                    setTableError({ message: errorMessage(error), gone: false })
                }
            })
            .finally(() => setMoreLoading(false))
    }, [projectId, selectedId, moduleName, table, moreLoading, tableLoads])

    // A message names a cell, to open or to mark, and a link a cell to pick, below the rows read so far: the rows are
    // read down to it, and the cell is opened or picked once it is there. A message leading to another table waits for that table to be read: the rows
    // of the one it leaves are not read on.
    const namedRows = table?.id === selectedId ? rowsReaching(table, editCell ?? raisedCell ?? linkedCell) : undefined
    const readRows = table?.source.length ?? 0
    const belowRead = namedRows !== undefined && namedRows > readRows && namedRows <= (table?.totalRows ?? readRows)
    // The rows last asked for: a read that failed or brought no rows is not asked for again until the table or the
    // cell changes.
    const askedRows = useRef<string | null>(null)
    useEffect(() => {
        if (moreLoading) {
            return
        }
        const asked = belowRead ? `${selectedId}:${readRows}:${namedRows}` : null
        if (belowRead && asked !== askedRows.current) {
            showMoreRows(namedRows - readRows)
        }
        askedRows.current = asked
    }, [belowRead, moreLoading, namedRows, readRows, selectedId, showMoreRows])

    if (linkProblem) {
        return <ProjectScreenPending linkProblem testId="module-workspace-loading" />
    }

    if (loadError) {
        return (
            <Alert
                showIcon
                data-testid="module-workspace-error"
                description={loadError}
                title={t('browser.module.load_failed')}
                type="error"
            />
        )
    }

    if (!project) {
        return <ProjectScreenPending linkProblem={false} testId="module-workspace-loading" />
    }

    const modulePath = modules?.find(declared => declared.name === moduleName)?.path

    const testCount = compilation.tests
    /** What stands in for the module while it cannot be read: its project closed, or not compiled through. */
    const compilationCanvas = () => {
        if (closed) {
            return (
                <ClosedProject
                    description={t('browser.module.project_closed')}
                    onOpen={openThisProject}
                    opening={opening}
                    testId="module-project-closed"
                />
            )
        }
        if (waitsForCompilation(compilation)) {
            // A compilation of a large project takes minutes, and a reader who no longer wants to wait says so.
            return (
                <CompilationWait
                    compilation={compilation}
                    moduleName={moduleName}
                    onCancelFailed={error => setLoadError(errorMessage(error))}
                    onRefresh={() => refresh()}
                    projectId={projectId}
                />
            )
        }
        return null
    }

    /** The table picked in the module, or why there is none to show. */
    const tableCanvas = () => {
        // A table the list does not name is shown only when it was read: the module holds it after all. Only the
        // server saying it holds no such table is "not found"; any other failure is told as it is, below.
        if (tableUnlisted && (!tableUnlisted.absent || tableError?.gone === true)) {
            return (
                <div className={shared.workspaceCentered}>
                    {tableUnlisted.absent
                        ? <Empty data-testid="module-table-missing" description={t('browser.module.table_not_found')} />
                        : <Empty data-testid="module-table-unread" description={t('browser.module.table_lookup_failed')} />}
                </div>
            )
        }
        if (tableError !== null) {
            return (
                <div className={shared.workspaceCentered}>
                    <Alert
                        showIcon
                        description={tableError.message}
                        title={t('browser.module.table_load_failed')}
                        type="error"
                    />
                </div>
            )
        }
        if (selectedId === null || (tables !== null && tables.length === 0)) {
            // A module compiled to nothing has no table to draw, whatever the address still names.
            return (
                <div className={shared.workspaceCentered}>
                    <Empty data-testid="module-no-table" description={t('browser.module.pick_a_table')} />
                </div>
            )
        }
        // The band of actions belongs to the table that was picked, not to the body being read for it, and it
        // keeps its place while that read is on its way — a band taken away and put back asks the server again
        // for everything it shows.
        // A table gathered from several partial tables is read here and not written: the cells it is drawn
        // from do not sit together, so there is nothing for an editor to write back into. Neither is a table the
        // list does not name, which no band of actions is offered for either.
        const canWriteTable = canWriteListed && table?.partial !== true
        const toolbar = selected === null ? null : (
            <TableToolbar
                branch={branch}
                canWrite={canWriteTable}
                confirmWrite={confirmWrite}
                moduleName={moduleName}
                onEdit={() => setEditing(true)}
                onRemoved={tableRemoved}
                onWritten={openWritten}
                projectCompiled={projectCompiled}
                projectId={project.id}
                readOnly={project.readOnly === true}
                runState={runState}
                table={selected}
                version={selectedVersion}
            />
        )
        // The rows of the table left behind are not drawn under the address of the one on its way.
        if (table?.id !== selectedId) {
            return (
                <>
                    {toolbar}
                    <div className={styles.canvas}><Skeleton active data-testid="module-table-loading" /></div>
                </>
            )
        }
        const shown = table.source.length
        const total = table.totalRows ?? shown
        return (
            <>
                {toolbar}
                <TableProblems
                    cellText={textAt}
                    markdown={markdownTable}
                    messages={table.messages ?? []}
                    onEditCell={canWriteTable ? setEditCell : undefined}
                    onOpenFile={(path, line) => void navigate(projectFileRoute(project.id, path, line))}
                    onStacktrace={readStacktrace}
                    partial={table.partial === true}
                />
                <TableEditor
                    ref={editor}
                    canMark={!markdownTable && !modulePath?.toLowerCase().endsWith('.xls')}
                    canvasClassName={styles.canvas}
                    canWrite={canWriteTable}
                    editing={editing}
                    formulas={showFormulas}
                    hiddenRows={hiddenRows}
                    kind={table.kind}
                    layout={table.layout}
                    markCell={raisedCell}
                    maxRows={table.source.length}
                    moduleName={moduleName}
                    onDirtyChange={setTableDirty}
                    onEditingChange={setEditing}
                    onOpenedAt={() => setEditCell(null)}
                    onOpenUsage={openUsage}
                    onPickedAt={linkedCellPicked}
                    onSaved={tableRewritten}
                    openAt={belowRead ? null : editCell}
                    pickAt={belowRead ? null : linkedCell}
                    plainText={markdownTable}
                    projectId={project.id}
                    roles={roles}
                    rows={table.source}
                    tableId={selectedId}
                    testId="module-table"
                    version={table.version}
                    whole={shown >= total}
                >
                    {shown < total && (
                        <div className={styles.more}>
                            <Button
                                data-testid="module-table-more"
                                loading={moreLoading}
                                onClick={() => showMoreRows()}
                            >
                                {t('browser.module.show_more_rows', { shown, total })}
                            </Button>
                        </div>
                    )}
                </TableEditor>
            </>
        )
    }

    /** What a search of the cells found, in place of the table. */
    const resultsCanvas = (text: string) => (
        <ModuleSearchResults
            moduleName={moduleName}
            onClose={closeResults}
            onOpen={openFound}
            onShowOther={chooseOther}
            projectId={projectId}
            projectName={project.name}
            scope={findingScope}
            showOther={showOther}
            text={text}
        />
    )

    const canvas = () => compilationCanvas() ?? (finding === null ? tableCanvas() : resultsCanvas(finding))

    return (
        <div className={shared.workspacePage} data-testid="module-workspace">
            <div className={shared.workspaceBody}>
                <ModuleTablesTree
                    cellScope={cellScope}
                    closed={closed}
                    filterResets={filterResets}
                    module={here}
                    onCellScope={chooseCellScope}
                    onFindAll={findAllTables}
                    onSearchCells={searchCells}
                    onSelectTable={openTable}
                    onShowOther={chooseOther}
                    reloading={tablesReloading}
                    selectedTableId={selected?.id}
                    showOther={showOther}
                    tables={tables}
                />
                <div className={shared.workspaceMain}>
                    <ProjectScreenHeader
                        branch={branch}
                        compilation={compilation}
                        compilationDisabled={closed}
                        confirmDiscard={confirmDiscard}
                        modules={modules}
                        onBranchSwitched={() => load()}
                        onRefresh={() => confirmDiscard(() => refresh())}
                        opening={opening}
                        project={project}
                        selectedKey={moduleName}
                        switcherDisabled={!closed && !compilation.ready && compilation.state === 'compiling'}
                        testId="module-header"
                        title={moduleName}
                        actions={(
                            <ModuleActionBar
                                confirmDiscard={confirmDiscard}
                                // Nothing beside the module's name acts on a module that is not built yet:
                                // there is nothing to run, nothing to test and nothing to write against.
                                disabled={closed || !compilation.ready}
                                moduleName={moduleName}
                                modulePath={modulePath}
                                onProjectChanged={reopenRevision}
                                onRevisionOpened={reopenRevision}
                                onTableCreated={openWritten}
                                onVerify={() => confirmDiscard(() => refresh())}
                                project={project}
                                projectCompiled={projectCompiled}
                                testCount={testCount}
                                verifyNeeded={compilation.verifyNeeded}
                            />
                        )}
                    />
                    <div className={styles.withDetails}>
                        <div className={styles.main}>{canvas()}</div>
                        {compilation.ready && !closed && finding === null && (!tableUnlisted || table !== null) && (
                            <TableDetailsPanel
                                beforeSave={writeCellsFirst}
                                canWrite={canWriteListed}
                                confirmWrite={confirmWrite}
                                listed={readable}
                                moduleName={moduleName}
                                onOpenTable={openTableById}
                                onSaved={tableRewritten}
                                projectId={project.id}
                                tableId={selectedId}
                                version={selectedVersion}
                            />
                        )}
                    </div>
                    <CompileProblemsPanel
                        project={project}
                        statusReadAt={statusReadAt}
                        supportsBranches={supportsBranches({ features: project.repositoryInfo?.features })}
                    />
                </div>
            </div>
        </div>
    )
}
