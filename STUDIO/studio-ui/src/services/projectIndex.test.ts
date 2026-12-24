import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { WORKSPACE_CHANGED_EVENT } from './apiCall'
import { getProjectIndex, invalidateProjectIndex, isProjectIndexStale, peekProjectIndex } from './projectIndex'
import { queryClient } from './queryClient'
import { getProjects } from './repositories'
// The reads kept for the next screen listen for a change made in this tab, and drop the snapshot with them.
import './keptReads'

vi.mock('./repositories', () => ({ getProjects: vi.fn() }))

const page = (...names: string[]) => ({ content: names.map(name => ({ id: name, name })) })

describe('the projects snapshot', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        queryClient.clear()
        vi.mocked(getProjects).mockResolvedValue(page('Alpha') as never)
    })

    it('hands a screen coming back the snapshot it read, once read and while it is trusted', async () => {
        const reading = getProjectIndex()
        expect(peekProjectIndex()).toBeUndefined()

        const index = await reading
        expect(peekProjectIndex()).toBe(index)

        invalidateProjectIndex()
        expect(peekProjectIndex()).toBeUndefined()
    })

    it('is read once and shared, so the list and the tree cost one request between them', async () => {
        const [first, second] = await Promise.all([getProjectIndex(), getProjectIndex()])

        expect(getProjects).toHaveBeenCalledTimes(1)
        expect(first).toBe(second)
        expect(first.projects.map(project => project.name)).toEqual(['Alpha'])
    })

    it('keys the compile status each project carries by the id of the project', async () => {
        vi.mocked(getProjects).mockResolvedValue({
            content: [{ id: 'p1', name: 'Alpha', compileStatus: { compileState: 'compiling' } }, { id: 'p2', name: 'Beta' }],
        } as never)

        const index = await getProjectIndex()

        expect(index.statuses).toEqual([{ projectId: 'p1', compileState: 'compiling' }])
    })

    it('puts on each project the repository the page tells once, and none on a local project', async () => {
        const design = { name: 'Design', type: 'repo-git' }
        vi.mocked(getProjects).mockResolvedValue({
            content: [
                { id: 'p1', name: 'Alpha', repository: 'design', status: 'CLOSED' },
                { id: 'p2', name: 'Beta', repository: 'design', status: 'LOCAL' },
                { id: 'p3', name: 'Gamma', repository: 'local', status: 'LOCAL' },
            ],
            repositories: { design },
        } as never)

        const index = await getProjectIndex()

        expect(index.projects.map(project => project.repositoryInfo)).toEqual([design, undefined, undefined])
    })

    it('is read again after anything on the server changed, wherever the change was made', async () => {
        await getProjectIndex()
        vi.mocked(getProjects).mockResolvedValue(page('Alpha', 'Beta') as never)

        // A project deleted on its own page: the list the user goes back to must not show it.
        window.dispatchEvent(new Event(WORKSPACE_CHANGED_EVENT))
        const reread = await getProjectIndex()

        expect(getProjects).toHaveBeenCalledTimes(2)
        expect(reread.projects.map(project => project.name)).toEqual(['Alpha', 'Beta'])
    })

    it('coalesces changes that land while a read is on the wire into a single re-read', async () => {
        let answerFirst: (page: unknown) => void = () => undefined
        vi.mocked(getProjects).mockReturnValueOnce(new Promise(resolve => {
            answerFirst = resolve
        }) as never)

        // A read is on the wire; two changes land before it answers. They must not each start their own
        // request — but the answer must still reflect them.
        const inflight = getProjectIndex()
        window.dispatchEvent(new Event(WORKSPACE_CHANGED_EVENT))
        window.dispatchEvent(new Event(WORKSPACE_CHANGED_EVENT))
        const joined = getProjectIndex()
        expect(getProjects).toHaveBeenCalledTimes(1)

        vi.mocked(getProjects).mockResolvedValue(page('Alpha', 'Beta') as never)
        answerFirst(page('Alpha'))

        // The caller that asked during the read is answered with the workspace as it is after the changes,
        // not with what was on the wire before them.
        expect((await inflight).projects.map(project => project.name)).toEqual(['Alpha', 'Beta'])
        expect(await joined).toBe(await inflight)
        expect(getProjects).toHaveBeenCalledTimes(2)

        // The re-read is the shared snapshot now, so a later reader costs nothing.
        await getProjectIndex()
        expect(getProjects).toHaveBeenCalledTimes(2)
    })

    it('reads again once, not for as long as changes keep landing during the reads', async () => {
        // A change lands during each of the first three reads.
        let reads = 0
        vi.mocked(getProjects).mockImplementation(async () => {
            const names = ['Alpha', 'Beta', 'Gamma', 'Delta'].slice(0, ++reads)
            if (reads <= 3) {
                window.dispatchEvent(new Event(WORKSPACE_CHANGED_EVENT))
            }
            return page(...names) as never
        })

        // The caller is answered with what the second read brought, rather than kept waiting.
        expect((await getProjectIndex()).projects.map(project => project.name)).toEqual(['Alpha', 'Beta'])
        expect(getProjects).toHaveBeenCalledTimes(2)

        // That answer shows no change since: it is not trusted, so the next caller reads again.
        expect(isProjectIndexStale()).toBe(true)
        expect((await getProjectIndex()).projects).toHaveLength(4)
        expect(getProjects).toHaveBeenCalledTimes(4)
        expect(isProjectIndexStale()).toBe(false)
    })

    it('keeps the snapshot it already read when the coalesced re-read fails', async () => {
        let answerFirst: (page: unknown) => void = () => undefined
        vi.mocked(getProjects).mockReturnValueOnce(new Promise(resolve => {
            answerFirst = resolve
        }) as never)

        const inflight = getProjectIndex()
        window.dispatchEvent(new Event(WORKSPACE_CHANGED_EVENT))
        vi.mocked(getProjects).mockRejectedValueOnce(new Error('offline'))
        answerFirst(page('Alpha'))

        // The re-read failed, but the workspace was read successfully a moment ago: show that rather than an error.
        expect((await inflight).projects.map(project => project.name)).toEqual(['Alpha'])

        // The failure is not remembered as the answer either — the next read asks again.
        vi.mocked(getProjects).mockResolvedValue(page('Alpha', 'Beta') as never)
        expect((await getProjectIndex()).projects.map(project => project.name)).toEqual(['Alpha', 'Beta'])
    })

    it('does not remember a failed read as the answer', async () => {
        vi.mocked(getProjects).mockRejectedValueOnce(new Error('offline'))

        await expect(getProjectIndex()).rejects.toThrow('offline')
        await expect(getProjectIndex()).resolves.toMatchObject({ projects: [{ name: 'Alpha' }] })
    })

    describe('the staleness policy', () => {
        afterEach(() => {
            vi.useRealTimers()
        })

        it('re-reads a snapshot that outlived its trust window, even with no invalidation', async () => {
            vi.useFakeTimers()
            await getProjectIndex()
            expect(isProjectIndexStale()).toBe(false)

            // Pings can be lost while a laptop sleeps: age alone must not be trusted forever.
            vi.setSystemTime(Date.now() + 5 * 60_000 + 1)

            expect(isProjectIndexStale()).toBe(true)
            await getProjectIndex()
            expect(getProjects).toHaveBeenCalledTimes(2)
        })

        it('keeps serving a snapshot inside its trust window', async () => {
            vi.useFakeTimers()
            await getProjectIndex()

            vi.setSystemTime(Date.now() + 60_000)

            await getProjectIndex()
            expect(getProjects).toHaveBeenCalledTimes(1)
        })
    })
})
