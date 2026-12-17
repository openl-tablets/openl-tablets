import { act, render, renderHook, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { STATUS_QUIET_SPELL_MS } from '../../hooks/useLiveProjectStatus'
import { subscribeProjectStatus, type ProjectStatusUpdate } from '../../services/projectStatus'
import { getProject } from '../../services/repositories'
import { moduleNotFound } from '../../testing/errors'
import { startModuleCompilation } from '../../services/modules'
import type { Project } from '../../types/projects'
import { useModuleCompilation } from './useModuleCompilation'

// Only the channel and the request are stubbed; the readiness rule stays the one the editor runs on.
vi.mock('../../services/projectStatus', async importOriginal => ({
    ...(await importOriginal<typeof import('../../services/projectStatus')>()),
    subscribeProjectStatus: vi.fn(),
}))

vi.mock('../../services/repositories', () => ({ getProject: vi.fn() }))

vi.mock('../../services/modules', async importOriginal => ({
    isModuleNotFound: (await importOriginal<typeof import('../../services/modules')>()).isModuleNotFound,
    startModuleCompilation: vi.fn(),
}))

const compiling = (compiled: number, total: number, ...names: string[]): ProjectStatusUpdate => ({
    projectId: 'p1',
    branch: 'main',
    compileState: 'compiling',
    compilation: { modules: { compiled, total, compiledModules: names } },
})

const Probe = ({ initial, reloadToken, branch, enabled, module, rebuild, compileOnOpen }: {
    initial?: ProjectStatusUpdate | null
    reloadToken?: number
    branch?: string | null
    enabled?: boolean
    module?: string
    rebuild?: boolean
    compileOnOpen?: boolean
}) => {
    const { ready, compiled, total, failure, tests } = useModuleCompilation({
        projectId: 'p1',
        branch: branch === undefined ? 'main' : branch,
        moduleName: module ?? 'Claims',
        initial: initial ?? null,
        reloadToken,
        enabled: enabled ?? true,
        rebuild: rebuild ?? true,
        compileOnOpen,
    })
    return (
        <span data-testid="state">
            {`${ready ? 'ready' : 'waiting'} ${compiled}/${total} ${failure ?? '-'} tests:${tests}`}
        </span>
    )
}

/** Captures the channel listener, so a test can push a status by hand. */
const captureUpdates = () => {
    let onUpdate!: (update: ProjectStatusUpdate) => void
    vi.mocked(subscribeProjectStatus).mockImplementation((_id, _branch, listener) => {
        onUpdate = listener
        return { unsubscribe: vi.fn() }
    })
    return (update: ProjectStatusUpdate) => act(() => onUpdate(update))
}

describe('useModuleCompilation', () => {
    beforeEach(() => {
        vi.mocked(startModuleCompilation).mockResolvedValue(undefined)
    })

    it('waits for the branch before joining the channel it is named after', () => {
        const push = captureUpdates()
        // The project has not been read yet: its branch is unknown, and so is the channel to listen on.
        const { rerender, getByTestId } = render(<Probe branch={null} enabled={false} />)
        expect(subscribeProjectStatus).not.toHaveBeenCalled()
        expect(startModuleCompilation).not.toHaveBeenCalled()

        rerender(<Probe enabled branch="main" />)

        // One channel, joined once: re-joining would throw away what a quick compilation already said.
        expect(subscribeProjectStatus).toHaveBeenCalledTimes(1)
        expect(subscribeProjectStatus).toHaveBeenCalledWith('p1', 'main', expect.any(Function))
        push(compiling(2, 2, 'Claims'))
        expect(getByTestId('state')).toHaveTextContent('ready 2/2')
    })

    it('asks for the compilation and waits, reporting how far it has come', async () => {
        const push = captureUpdates()
        const { getByTestId } = render(<Probe />)

        // Opening a module compiles what is not compiled yet; it does not throw away what is.
        expect(startModuleCompilation).toHaveBeenCalledWith('p1', 'Claims', { reset: false, refresh: false })
        push(compiling(3, 12, 'Pricing'))

        expect(getByTestId('state').textContent?.trim()).toEqual('waiting 3/12 - tests:0')
    })

    it('counts a compilation that started and ended between two renders', () => {
        const push = captureUpdates()
        const { result } = renderHook(() => useModuleCompilation({
            projectId: 'p1',
            branch: 'main',
            moduleName: 'Claims',
            initial: null,
        }))
        const ok = { ...compiling(1, 1, 'Claims'), compileState: 'ok' as const }
        push(ok)
        expect(result.current.compilationsEnded).toBe(0)

        // Both statuses reach the screen as one: the state reads as compiled before and after.
        const listener = vi.mocked(subscribeProjectStatus).mock.lastCall![2]
        const states: string[] = []
        act(() => {
            listener(compiling(0, 1))
            listener(ok)
            states.push(result.current.state)
        })
        expect(states).toEqual(['ok'])
        expect(result.current.state).toBe('ok')
        expect(result.current.compilationsEnded).toBe(1)
    })

    it('keeps the number of tests a full status reported while the compilation goes on reporting progress', () => {
        const push = captureUpdates()
        const { getByTestId } = render(<Probe />)

        push({
            projectId: 'p1',
            branch: 'main',
            compileState: 'ok',
            compilation: { modules: { compiled: 2, total: 2, compiledModules: ['Claims'] }, tests: { total: 7 } },
        })
        expect(getByTestId('state')).toHaveTextContent('tests:7')

        // A progress status counts no tests — walking every method for that is what it exists to avoid — and
        // the Test button must not empty and fill again with every push.
        push(compiling(1, 2, 'Claims'))

        expect(getByTestId('state')).toHaveTextContent('tests:7')
    })

    it('is ready the moment the channel names this module, whatever the rest are still doing', async () => {
        const push = captureUpdates()
        const { getByTestId } = render(<Probe />)

        push(compiling(4, 12, 'Pricing', 'Claims'))

        // Four of twelve: the modules after this one are still compiling, and the editor opens anyway.
        expect(getByTestId('state').textContent?.trim()).toEqual('ready 4/12 - tests:0')
    })

    it('keeps a module compiled once the channel has named it, whatever the next report carries', async () => {
        const push = captureUpdates()
        const { getByTestId } = render(<Probe />)

        push(compiling(12, 12, 'Claims'))
        expect(getByTestId('state')).toHaveTextContent('ready')

        // A progress report carries only what the compiling thread could read without waiting, and often not
        // the names. The editor must not close on the module it just opened.
        push(compiling(12, 12))

        expect(getByTestId('state')).toHaveTextContent('ready')
    })

    it('answers for the module switched to at once, not for the one left', async () => {
        const push = captureUpdates()
        const { getByTestId, rerender } = render(<Probe module="Claims" />)
        push(compiling(12, 12, 'Claims'))
        expect(getByTestId('state')).toHaveTextContent('ready')

        // The channel has not named the other module, so nothing of it is read on the strength of the first.
        rerender(<Probe module="Policies" />)
        expect(getByTestId('state')).toHaveTextContent('waiting')
        push(compiling(13, 14, 'Policies'))
        expect(getByTestId('state')).toHaveTextContent('ready')

        // Back on the first, what was learnt about it still stands, even under a report that names no module.
        push(compiling(14, 14))
        rerender(<Probe module="Claims" />)
        expect(getByTestId('state')).toHaveTextContent('ready')
    })

    it('asks for no compilation when the module is already compiled', async () => {
        captureUpdates()
        const { getByTestId } = render(<Probe initial={compiling(12, 12, 'Claims')} />)

        expect(startModuleCompilation).not.toHaveBeenCalled()
        expect(getByTestId('state').textContent?.trim()).toEqual('ready 12/12 - tests:0')
    })

    it('asks again on a refresh, even for a module already compiled', async () => {
        captureUpdates()
        const { rerender } = render(<Probe initial={compiling(12, 12, 'Claims')} reloadToken={0} />)
        expect(startModuleCompilation).not.toHaveBeenCalled()

        rerender(<Probe initial={compiling(12, 12, 'Claims')} reloadToken={1} />)

        // A refresh builds the module again from the workbook rather than keeping what is compiled.
        expect(startModuleCompilation).toHaveBeenCalledWith('p1', 'Claims', { reset: true, refresh: true })
    })

    it('only follows the compilation of a screen that compiles nothing on open, until the reader refreshes it', () => {
        captureUpdates()
        const { rerender } = render(<Probe compileOnOpen={false} reloadToken={0} />)
        expect(startModuleCompilation).not.toHaveBeenCalled()

        rerender(<Probe compileOnOpen={false} reloadToken={1} />)

        expect(startModuleCompilation).toHaveBeenCalledWith('p1', 'Claims', { reset: true, refresh: true })
    })

    it('reads the module again after a write rather than building it afresh', async () => {
        captureUpdates()
        const { rerender } = render(<Probe rebuild initial={compiling(12, 12, 'Claims')} reloadToken={0} />)

        rerender(<Probe initial={compiling(12, 12, 'Claims')} rebuild={false} reloadToken={1} />)

        // A write already leaves the session without a compiled module. Asking for it to be built from the
        // workbook on top of that reads the whole workspace again, and every read of the module waits behind
        // that — a minute of it on a project of any size.
        expect(startModuleCompilation).toHaveBeenCalledWith('p1', 'Claims', { reset: false, refresh: true })
    })

    it('asks for a refresh once, however often the reader comes back to that module', async () => {
        captureUpdates()
        const compiled = compiling(12, 12, 'Claims')
        const { rerender } = render(<Probe initial={compiled} module="Claims" reloadToken={1} />)
        expect(startModuleCompilation).toHaveBeenCalledWith('p1', 'Claims', { reset: true, refresh: true })

        // Another module is read, and then the reader comes back to the one they refreshed. The refresh is
        // not asked for again: it would rebuild that module from its workbook on every round trip.
        rerender(<Probe initial={compiled} module="Pricing" reloadToken={0} />)
        expect(startModuleCompilation).toHaveBeenCalledWith('p1', 'Pricing', { reset: false, refresh: false })
        rerender(<Probe initial={compiled} module="Claims" reloadToken={1} />)

        expect(startModuleCompilation).toHaveBeenCalledTimes(2)
    })

    it('compiles the module again on a branch visited before, whose copy of the project is gone', async () => {
        captureUpdates()
        const { rerender } = render(<Probe branch="main" />)
        expect(startModuleCompilation).toHaveBeenCalledTimes(1)

        // Another branch is checked out, and then the first one again. Switching drops everything compiled
        // from the copy it replaces, so the module is compiled again rather than waited on forever.
        rerender(<Probe branch="release" />)
        rerender(<Probe branch="main" />)

        expect(startModuleCompilation).toHaveBeenCalledTimes(3)
    })

    it('waits again for a module compiled on a branch visited before, whose copy of the project is gone', async () => {
        const push = captureUpdates()
        const { getByTestId, rerender } = render(<Probe branch="main" />)
        push(compiling(12, 12, 'Claims'))
        expect(getByTestId('state')).toHaveTextContent('ready')

        rerender(<Probe branch="release" />)
        push(compiling(0, 12))
        rerender(<Probe branch="main" />)
        push(compiling(0, 12))

        // What was compiled from the first copy is gone with it: the module is compiled again and waited for.
        expect(getByTestId('state')).toHaveTextContent('waiting')
        expect(startModuleCompilation).toHaveBeenCalledTimes(3)
    })

    it('keeps a module ready on another branch where it is compiled too, whatever a later report names', () => {
        const push = captureUpdates()
        const compiledOn = (branch: string) => ({ ...compiling(12, 12, 'Claims'), branch })
        const { getByTestId, rerender } = render(<Probe branch="main" initial={compiledOn('main')} />)

        rerender(<Probe branch="release" initial={compiledOn('release')} />)
        push(compiling(5, 12))

        expect(getByTestId('state')).toHaveTextContent('ready')
        expect(startModuleCompilation).not.toHaveBeenCalled()
    })

    it('asks once, however many statuses arrive', async () => {
        const push = captureUpdates()
        render(<Probe />)

        push(compiling(1, 12))
        push(compiling(2, 12))
        push(compiling(3, 12, 'Pricing'))

        expect(startModuleCompilation).toHaveBeenCalledTimes(1)
    })

    it('reports a compilation that could not even be asked for', async () => {
        captureUpdates()
        vi.mocked(startModuleCompilation).mockRejectedValue(new Error('no such module'))

        const { getByTestId, findByText } = render(<Probe />)

        await findByText(/no such module/)
        expect(getByTestId('state').textContent?.trim()).toEqual('waiting 0/0 no such module tests:0')
    })

    it.each([
        ['is gone when the project has no such module', moduleNotFound(), true],
        ['is not gone when the compilation fails for another reason', new Error('no such module'), false],
    ])('%s', async (_case, refusal, gone) => {
        captureUpdates()
        vi.mocked(startModuleCompilation).mockRejectedValue(refusal)

        const { result } = renderHook(() => useModuleCompilation({
            projectId: 'p1',
            branch: 'main',
            moduleName: 'Claims',
            initial: null,
        }))

        await waitFor(() => expect(result.current.failure).toBe(refusal.message))
        expect(result.current.gone).toBe(gone)
    })

    it('keeps a failure to the module it was asked for, when it arrives after another one was opened', async () => {
        captureUpdates()
        let refuse!: (error: Error) => void
        vi.mocked(startModuleCompilation)
            .mockImplementationOnce(() => new Promise((_resolve, reject) => { refuse = reject }))
            .mockResolvedValue(undefined)

        const { result, rerender } = renderHook(({ module }) => useModuleCompilation({
            projectId: 'p1',
            branch: 'main',
            moduleName: module,
            initial: null,
        }), { initialProps: { module: 'Claims' } })
        rerender({ module: 'Policy' })
        await waitFor(() => expect(startModuleCompilation).toHaveBeenCalledWith('p1', 'Policy', { reset: false, refresh: false }))
        await act(async () => refuse(moduleNotFound()))

        // The module now open is not the one the server could not find.
        expect(result.current.gone).toBe(false)
        expect(result.current.failure).toBeNull()

        rerender({ module: 'Claims' })
        expect(result.current.gone).toBe(true)
    })

    describe('reading the status again after a quiet spell', () => {
        beforeEach(() => {
            vi.useFakeTimers()
            // A read that carries no status says nothing new, so it starts no further spell.
            vi.mocked(getProject).mockResolvedValue({} as Project)
        })

        afterEach(() => {
            vi.useRealTimers()
        })

        /** Lets a few quiet spells pass, and says whether the status was read again meanwhile. */
        const readAgain = async () => {
            // The answers already on their way land first: act draws what they change only once it ends.
            await act(async () => {
                await vi.advanceTimersByTimeAsync(0)
            })
            await act(async () => {
                await vi.advanceTimersByTimeAsync(3 * STATUS_QUIET_SPELL_MS)
            })
            return vi.mocked(getProject).mock.calls.length > 0
        }

        it('reads while the compilation it asked for may still end unheard', async () => {
            captureUpdates()
            render(<Probe />)

            expect(await readAgain()).toBe(true)
        })

        it('reads nothing on a screen that compiles nothing on open, until a compilation is reported running', async () => {
            const push = captureUpdates()
            render(<Probe compileOnOpen={false} />)

            expect(await readAgain()).toBe(false)

            push(compiling(1, 12))
            expect(await readAgain()).toBe(true)
        })

        it.each([
            ['refused', new Error('no such module')],
            ['gone', moduleNotFound()],
        ])('reads nothing for a module whose compilation was %s', async (_case, refusal) => {
            captureUpdates()
            vi.mocked(startModuleCompilation).mockRejectedValue(refusal)
            render(<Probe />)

            expect(await readAgain()).toBe(false)
        })

        it('reads nothing while the module waits for the reader to verify it', async () => {
            const push = captureUpdates()
            render(<Probe />)

            push({ projectId: 'p1', branch: 'main', compileState: 'ok', manualCompileNeeded: true })

            expect(await readAgain()).toBe(false)
        })
    })
})
