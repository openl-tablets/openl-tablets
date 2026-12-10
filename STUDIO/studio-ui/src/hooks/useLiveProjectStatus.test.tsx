import { act, render } from '@testing-library/react'
import { useRef } from 'react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { subscribeProjectStatus, type ProjectCompileStatus, type ProjectStatusUpdate } from '../services/projectStatus'
import { getProject } from '../services/repositories'
import webSocketService from '../services/websocket'
import type { Project } from '../types/projects'
import { STATUS_QUIET_SPELL_MS, useLiveProjectStatus } from './useLiveProjectStatus'

// Only the channel is stubbed; the freshness rule stays the one the screens use.
vi.mock('../services/projectStatus', async importOriginal => ({
    ...(await importOriginal<typeof import('../services/projectStatus')>()),
    subscribeProjectStatus: vi.fn(),
}))

vi.mock('../services/repositories', () => ({ getProject: vi.fn() }))

vi.mock('../services/websocket', () => {
    const listeners = new Set<() => void>()
    return {
        default: {
            onReconnect: (listener: () => void) => {
                listeners.add(listener)
                return () => listeners.delete(listener)
            },
            reconnect: () => listeners.forEach(listener => listener()),
        },
    }
})

const STATUS_ONLY = { includes: ['status'], fields: 'compileStatus' }

/** A status as a read of the project carries it, which names no project. */
const status = (compileState: ProjectCompileStatus['compileState'], message?: string): ProjectCompileStatus => ({
    compileState,
    ...(message === undefined ? {} : {
        compilation: {
            messages: { total: 1, errors: 1, warnings: 0, items: [{ id: 1, summary: message, severity: 'ERROR', stacktrace: false }] },
        },
    }),
})

const Probe = ({ enabled, initial, readAt, waiting }: {
    enabled: boolean
    initial: ProjectCompileStatus | null
    readAt?: number
    waiting?: boolean
}) => {
    const live = useLiveProjectStatus('p1', 'main', enabled, initial, readAt, waiting)
    return <span data-testid="state">{live?.compileState ?? 'none'}</span>
}

const Messages = ({ initial, readAt }: { initial: ProjectCompileStatus, readAt?: number }) => {
    const live = useLiveProjectStatus('p1', 'main', true, initial, readAt)
    return <span data-testid="message">{live?.compilation?.messages?.items?.[0]?.summary ?? 'none'}</span>
}

/** Captures the channel listener, so a test can push a status by hand; a pushed status names its project. */
const captureUpdates = () => {
    let onUpdate!: (update: ProjectStatusUpdate) => void
    vi.mocked(subscribeProjectStatus).mockImplementation((_id, _branch, listener) => {
        onUpdate = listener
        return { unsubscribe: vi.fn() }
    })
    return (update: ProjectCompileStatus) => onUpdate({ ...update, projectId: 'p1', branch: 'main' })
}

describe('useLiveProjectStatus', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        vi.mocked(subscribeProjectStatus).mockReturnValue({ unsubscribe: vi.fn() })
    })

    it('subscribes, seeds from the initial status and applies pushed updates when enabled', async () => {
        const push = captureUpdates()

        const { getByTestId } = render(<Probe enabled initial={status('ok')} />)
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        expect(subscribeProjectStatus).toHaveBeenCalledWith('p1', 'main', expect.any(Function))
        expect(getByTestId('state').textContent).toBe('ok')

        act(() => push(status('errors')))
        expect(getByTestId('state').textContent).toBe('errors')
    })

    it('gives way to a read that started after the push, so a lost update does not stick', async () => {
        const push = captureUpdates()

        const { getByTestId, rerender } = render(<Probe enabled initial={status('idle')} readAt={1_000} />)
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        // The channel says the project is compiling, which is newer than the read behind the screen.
        act(() => push(status('compiling')))
        expect(getByTestId('state').textContent).toBe('compiling')

        // A read started after that push carries the answer the server gives now - the finished compile
        // whose push never arrived - so the pushed status steps aside.
        rerender(<Probe enabled initial={status('ok')} readAt={Date.now() + 1_000} />)
        expect(getByTestId('state').textContent).toBe('ok')
    })

    it('keeps the push that arrived while the read behind the screen was still in flight', async () => {
        const push = captureUpdates()
        // A moment before the push, so the two cannot fall into the same millisecond and tie.
        const readStartedAt = Date.now() - 1_000

        const { getByTestId, rerender } = render(<Probe enabled initial={status('idle')} readAt={readStartedAt} />)
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 0))
        })
        act(() => push(status('compiling')))

        // The read that was already running lands afterwards with what the server knew before the push.
        rerender(<Probe enabled initial={status('ok')} readAt={readStartedAt} />)

        expect(getByTestId('state').textContent).toBe('compiling')
    })

    it('answers with the same object when a re-read brings back the same status', async () => {
        const Identity = ({ initial }: { initial: ProjectCompileStatus }) => {
            const live = useLiveProjectStatus('p1', 'main', true, initial)
            const seen = useRef<ProjectCompileStatus | null>(null)
            const stable = seen.current === null || seen.current === live
            seen.current = live
            return <span data-testid="stable">{String(stable)}</span>
        }

        // A read carries an equal status in a new object - the panels derive their message lists and
        // their paging from it, so a new identity would reset what the user expanded.
        const { getByTestId, rerender } = render(<Identity initial={status('errors')} />)
        rerender(<Identity initial={status('errors')} />)

        expect(getByTestId('stable').textContent).toBe('true')
    })

    it('answers again when only the message texts changed, not their counts', async () => {
        const push = captureUpdates()
        const { getByTestId, rerender } = render(<Messages initial={status('errors', 'the old error')} />)
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        // The author fixed one error and introduced another, so the counts and the state are the same.
        act(() => push(status('errors', 'the new error')))
        expect(getByTestId('message').textContent).toBe('the new error')

        // The same holds for a read that brings the new text.
        rerender(<Messages initial={status('errors', 'a third error')} readAt={Date.now() + 1_000} />)
        expect(getByTestId('message').textContent).toBe('a third error')
    })

    it('leaves a pushed status alone when a read carries none at all', async () => {
        const push = captureUpdates()
        const { getByTestId, rerender } = render(<Probe enabled initial={status('idle')} readAt={1_000} />)
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 0))
        })
        act(() => push(status('errors')))

        // The server holds no compilation for the project, so its answer says nothing about it.
        rerender(<Probe enabled initial={null} readAt={Date.now() + 1_000} />)

        expect(getByTestId('state').textContent).toBe('errors')
    })

    it('drops a push of the branch left behind, even when the new one looks just like it', async () => {
        const push = captureUpdates()
        // Every value the hook answers with, including the render committed before the resubscribe
        // effect runs - that one is painted, so the branch left behind must not show through it.
        const answered: string[] = []
        const readAt = Date.now() - 1_000
        const Branch = ({ branch, initial }: { branch: string, initial: ProjectCompileStatus }) => {
            const live = useLiveProjectStatus('p1', branch, true, initial, readAt)
            answered.push(live?.compilation?.messages?.items?.[0]?.summary ?? 'none')
            return null
        }

        const { rerender } = render(<Branch branch="main" initial={status('errors', 'from main')} />)
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 0))
        })
        act(() => push(status('errors', 'pushed on main')))
        answered.length = 0

        // A branch just cut from main: same state, same counts, its own messages.
        rerender(<Branch branch="feature" initial={status('errors', 'from feature')} />)

        expect(answered).not.toContain('pushed on main')
        expect(answered.at(-1)).toBe('from feature')
    })

    it('does not subscribe when disabled', async () => {
        const { getByTestId } = render(<Probe enabled={false} initial={status('ok')} />)
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        expect(subscribeProjectStatus).not.toHaveBeenCalled()
        expect(getByTestId('state').textContent).toBe('none')
    })

    it('reads the status afresh once the channel reconnects, as nothing pushed meanwhile arrives', async () => {
        vi.mocked(getProject).mockResolvedValue({ compileStatus: status('warnings') } as Project)

        const { getByTestId } = render(<Probe enabled initial={status('compiling')} />)
        await act(async () => {
            (webSocketService as unknown as { reconnect: () => void }).reconnect()
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        // The compilation ended while the connection was down: it is not shown as running for good.
        expect(getByTestId('state').textContent).toBe('warnings')
        // The status alone is asked for, not the rest of the project.
        expect(getProject).toHaveBeenCalledWith('p1', STATUS_ONLY, expect.anything())
    })

    it('reads the status again after a quiet spell while the caller waits, as an end may reach nobody', async () => {
        vi.useFakeTimers()
        try {
            captureUpdates()
            vi.mocked(getProject).mockResolvedValue({ compileStatus: status('warnings') } as Project)
            const { getByTestId, rerender } = render(<Probe enabled waiting initial={status('compiling')} />)

            // The compilation ended between the read and the subscription: nothing is pushed
            await act(async () => {
                await vi.advanceTimersByTimeAsync(STATUS_QUIET_SPELL_MS - 100)
            })
            expect(getProject).not.toHaveBeenCalled()
            await act(async () => {
                await vi.advanceTimersByTimeAsync(200)
            })
            expect(getProject).toHaveBeenCalledWith('p1', STATUS_ONLY, expect.anything())
            expect(getByTestId('state').textContent).toBe('warnings')

            // A caller no longer waiting reads nothing more
            rerender(<Probe enabled initial={status('compiling')} waiting={false} />)
            await act(async () => {
                await vi.advanceTimersByTimeAsync(3 * STATUS_QUIET_SPELL_MS)
            })
            expect(getProject).toHaveBeenCalledTimes(1)
        } finally {
            vi.useRealTimers()
        }
    })

    it('reads the status again after the next quiet spell when a read fails', async () => {
        vi.useFakeTimers()
        try {
            captureUpdates()
            vi.mocked(getProject)
                .mockRejectedValueOnce(new Error('502'))
                .mockResolvedValue({ compileStatus: status('warnings') } as Project)
            const { getByTestId } = render(<Probe enabled waiting initial={status('compiling')} />)

            await act(async () => {
                await vi.advanceTimersByTimeAsync(STATUS_QUIET_SPELL_MS + 100)
            })
            expect(getProject).toHaveBeenCalledTimes(1)
            expect(getByTestId('state').textContent).toBe('compiling')

            await act(async () => {
                await vi.advanceTimersByTimeAsync(STATUS_QUIET_SPELL_MS)
            })
            expect(getProject).toHaveBeenCalledTimes(2)
            expect(getByTestId('state').textContent).toBe('warnings')
        } finally {
            vi.useRealTimers()
        }
    })

    it('reads nothing again while it hears the compilation going on', async () => {
        vi.useFakeTimers()
        try {
            const push = captureUpdates()
            render(<Probe enabled waiting initial={status('compiling')} />)
            for (let i = 0; i < 4; i++) {
                await act(async () => {
                    await vi.advanceTimersByTimeAsync(STATUS_QUIET_SPELL_MS / 2)
                    push({ ...status('compiling'), compilation: { modules: { compiled: i, total: 4 } } })
                })
            }

            expect(getProject).not.toHaveBeenCalled()
        } finally {
            vi.useRealTimers()
        }
    })

    it('unsubscribes on unmount', async () => {
        const unsubscribe = vi.fn()
        vi.mocked(subscribeProjectStatus).mockReturnValue({ unsubscribe })

        const { unmount } = render(<Probe enabled initial={status('ok')} />)
        await act(async () => {
            await new Promise(resolve => setTimeout(resolve, 0))
        })
        unmount()

        expect(unsubscribe).toHaveBeenCalled()
    })
})
