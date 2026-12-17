import { useEffect, useRef, useState } from 'react'
import { useLiveProjectStatus } from '../../hooks/useLiveProjectStatus'
import { isModuleNotFound, startModuleCompilation } from '../../services/modules'
import type { ProjectCompileState, ProjectCompileStatus } from '../../services/projectStatus'
import { errorHandler } from '../../utils/errorHandling'

/** How far the project has come, and whether the module the editor is opening is among what is done. */
export interface ModuleCompilation {
    /** True once this module is compiled, whatever the modules after it are still doing. */
    ready: boolean
    /** Modules compiled so far, and how many there are in all — what the progress reads from. */
    compiled: number
    total: number
    /** Set when the compilation could not even be asked for; nothing will arrive on the channel. */
    failure: string | null
    /** Set when the project has no such module to compile: a sync or another session took it away. */
    gone: boolean
    /** How many tests the compiled project holds, as the channel reports them. */
    tests: number
    /** How the project's own compilation is going, for the screen to show beside the module. */
    state: ProjectCompileState
    /**
     * Set while the module is waiting for the reader to compile it — a write landed in a workbook it is compiled
     * with, automatic compilation switched off, so what the compiler says about the module is what it said before
     * that write.
     */
    verifyNeeded: boolean
    /**
     * Set when another program changed a file the module is compiled from since it was read. Nothing is read again
     * by itself: the reader may be in the middle of an edit, and it is the reader who refreshes.
     */
    changedOnDisk: boolean
    /** The status behind all of the above, so the screen can phrase what it says about it. */
    status: ProjectCompileStatus | null
    /**
     * How many compilations the channel has reported ending since the screen joined it. Counted as each status
     * arrives, not as the screen is drawn: on a busy page a compilation can start and end between two renders, and
     * the state would read as compiled throughout.
     */
    compilationsEnded: number
}

/** The module whose compilation is followed, and how it is asked for. */
interface ModuleCompilationRequest {
    projectId: string
    branch: string | null
    moduleName: string
    initial: ProjectCompileStatus | null
    initialReadAt?: number | undefined
    reloadToken?: number | undefined
    enabled?: boolean | undefined
    /** Whether the module is to be built from its workbook afresh, dropping what was compiled before. */
    rebuild?: boolean | undefined
    /**
     * Whether opening the screen compiles the module. A screen that only follows the compilation, as the messages of
     * the project do, compiles the module only when the reader refreshes it.
     */
    compileOnOpen?: boolean | undefined
}

const modulesOf = (status: ProjectCompileStatus | null) => status?.compilation?.modules

/**
 * Follows a module's compilation and says when its tables can be read.
 *
 * Compiling through to a module takes minutes on a large project, so nothing is waited for over HTTP: the
 * compilation is asked for once, and how far it has come arrives on the project's status channel, which names each
 * module as it finishes. The editor renders as soon as this module is named — the modules after it go on compiling
 * behind the open screen.
 *
 * A module already compiled when the screen opens is ready at once, and no compilation is asked for. A refresh
 * asks for it to be built again from the workbook, dropping what was compiled before — that is what a refresh is
 * for.
 *
 * While a compilation asked for here, or one the channel reports running, can still bring this module, the status
 * is read again after every quiet spell, so an end the channel missed still opens the module. A refused request, a
 * module that is gone and a module waiting for the reader's Verify stop the reads: nothing is under way to end.
 *
 * Nothing is asked for at all while {@code enabled} is false — of a project nobody has opened there is no copy to
 * compile, and the screen asks the reader to open it first.
 */
export const useModuleCompilation = ({
    projectId,
    branch,
    moduleName,
    initial,
    initialReadAt = 0,
    reloadToken = 0,
    enabled = true,
    rebuild = true,
    compileOnOpen = true,
}: ModuleCompilationRequest): ModuleCompilation => {
    // The failure stays with the module and the branch it was asked for: an answer that arrives after the reader
    // moved to another module says nothing about the one now open.
    const [failure, setFailure] = useState<{ of: string, error: Error } | null>(null)
    const failed = failure?.of === `${projectId} ${branch ?? ''} ${moduleName}` ? failure.error : null
    // A compilation reporting its progress says how far it has come, not how many tests the project holds —
    // counting those walks every method it compiled. The last count stands until a full status brings a new one,
    // so the Test button does not empty and fill again with every push.
    const counted = useRef(0)
    // Subscribed only once the project is known, and with it the branch the channel is named after. Listening
    // before that subscribes to the wrong channel and throws away what it heard when the right one replaces it,
    // which on a project that compiles in a moment means hearing nothing at all.
    // Waiting for the module, the status is read again after a quiet spell: an end the socket missed reaches it
    const [waiting, setWaiting] = useState(false)
    const running = useRef(false)
    const [compilationsEnded, setCompilationsEnded] = useState(0)
    const countEnded = (update: ProjectCompileStatus) => {
        if (update.compileState === 'compiling') {
            running.current = true
        } else if (running.current) {
            running.current = false
            setCompilationsEnded(count => count + 1)
        }
    }
    const status = useLiveProjectStatus(projectId, branch, enabled, initial, initialReadAt, waiting, countEnded)
    const compiledModules = modulesOf(status)?.compiledModules
    const named = (compiledModules ?? []).includes(moduleName)
    // A module named as compiled stays compiled. A compilation reports its progress many times a second, and a
    // progress report carries only what it could read without waiting — often not the names — so a screen
    // reading this answer alone would open on the module and close again with the next report. Compiling this
    // module afresh is what makes the question open again.
    //
    // Remembered under the name of the module and the copy of the project it was compiled in, so that the
    // module switched to is answered for itself in the very render it is switched to, not for the one left -
    // and a module come back to is still ready, whatever the report at hand carries. Switching the branch checks
    // another copy out and drops everything compiled from the first, so what was remembered goes with it.
    const checkout = `${projectId} ${branch ?? ''}`
    const compiledKey = `${checkout} ${moduleName} ${reloadToken}`
    const [compiledKeys, setCompiledKeys] = useState<{ checkout: string, keys: ReadonlySet<string> }>(
        { checkout, keys: new Set() })
    if (compiledKeys.checkout !== checkout) {
        setCompiledKeys({ checkout, keys: new Set() })
    }
    const ready = (compiledKeys.checkout === checkout && compiledKeys.keys.has(compiledKey)) || named

    useEffect(() => {
        if (named) {
            setCompiledKeys(compiled => (compiled.keys.has(compiledKey)
                ? compiled
                : { checkout: compiled.checkout, keys: new Set(compiled.keys).add(compiledKey) }))
        }
    }, [named, compiledKey])

    // Asked for once per module, and once more for every refresh. Re-asking on each pushed status would restart
    // the very compilation the pushes are reporting on, and the session compiles one module at a time.
    //
    // Every request made is remembered, not just the last: a reader who refreshes one module, reads another and
    // comes back would otherwise be asking for that refresh again on every return, rebuilding the module from
    // its workbook each time.
    //
    // Remembered for one copy of the project, though. Switching the branch checks another copy out and drops
    // everything compiled from the first, so what was asked for before says nothing about what is compiled now:
    // a module opened again on a branch already visited is compiled again rather than waited on forever.
    const asked = useRef({ checkout: '', keys: new Set<string>() })
    useEffect(() => {
        const checkout = `${projectId} ${branch ?? ''}`
        if (asked.current.checkout !== checkout) {
            asked.current = { checkout, keys: new Set() }
        }
        const key = `${moduleName} ${reloadToken}`
        // A module already compiled needs no compiling — unless a refresh asked, which is exactly a request to
        // compile it again.
        const unasked = reloadToken === 0 && (ready || !compileOnOpen)
        if (!enabled || asked.current.keys.has(key) || unasked) {
            return
        }
        asked.current.keys.add(key)
        setFailure(null)
        startModuleCompilation(projectId, moduleName, {
            reset: rebuild && reloadToken > 0,
            refresh: reloadToken > 0,
        }).catch((error: unknown) => {
            const refused = error instanceof Error ? error : new Error(String(error))
            errorHandler.logError(refused)
            setFailure({ of: `${checkout} ${moduleName}`, error: refused })
        })
    }, [projectId, branch, moduleName, reloadToken, ready, enabled, rebuild, compileOnOpen])

    // A screen that compiles nothing on open has nothing to wait for until the reader asks, or a compilation runs.
    const compiling = status?.compileState === 'compiling'
    const verifyNeeded = status?.manualCompileNeeded === true
    useEffect(() => {
        const askedHere = asked.current.checkout === `${projectId} ${branch ?? ''}`
            && asked.current.keys.has(`${moduleName} ${reloadToken}`)
        setWaiting(enabled && !ready && failed === null && !verifyNeeded && (askedHere || compiling))
    }, [projectId, branch, moduleName, reloadToken, enabled, ready, failed, verifyNeeded, compiling])

    counted.current = status?.compilation?.tests?.total ?? counted.current

    return {
        ready,
        compiled: modulesOf(status)?.compiled ?? 0,
        total: modulesOf(status)?.total ?? 0,
        failure: failed?.message ?? null,
        gone: isModuleNotFound(failed),
        tests: counted.current,
        state: status?.compileState ?? 'idle',
        verifyNeeded,
        changedOnDisk: status?.changedOnDisk === true,
        status,
        compilationsEnded,
    }
}
