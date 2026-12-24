import { openModuleGraphWindow } from './moduleGraphWindow'

vi.mock('../services/config', () => ({ default: { CONTEXT: '/studio' } }))

describe('openModuleGraphWindow', () => {
    it.each([
        ['P1', 'Zone & Area', '/studio/projects/P1/graph?module=Zone+%26+Area'],
        ['P1', undefined, '/studio/projects/P1/graph?level=projects'],
        ['maven:com.example:domain:1.0', undefined, '/studio/projects/maven%3Acom.example%3Adomain%3A1.0/graph?level=projects'],
    ])('opens the graph of %s at %s in one window and brings it forward', (projectId, moduleName, address) => {
        const focus = vi.fn()
        const open = vi.spyOn(window, 'open').mockReturnValue({ focus } as unknown as Window)

        openModuleGraphWindow(projectId, moduleName)

        expect(open).toHaveBeenCalledWith(address, 'graph_win', expect.any(String))
        expect(focus).toHaveBeenCalledOnce()
    })
})
