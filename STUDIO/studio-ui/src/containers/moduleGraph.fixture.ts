import type { GraphModule, ModuleGraph } from './moduleGraph'

const module = (project: string, name: string, rest: Partial<GraphModule> = {}): GraphModule => ({
    id: `${project}/${name}`,
    name,
    path: `rules/${name}.xlsx`,
    dependencies: [],
    dependents: [],
    references: [],
    ...rest,
})

/**
 * Quotes uses modules of Rates, includes Common automatically and names a project nobody has. Its modules Main and
 * Helper use each other. Common is not used by name.
 */
export const MODULE_GRAPH: ModuleGraph = {
    projects: [
        {
            name: 'Quotes',
            projectId: 'QUOTES',
            dependencies: [{ name: 'Rates' }, { name: 'Common', autoIncluded: true }, { name: 'Lost', notOpened: true }],
            dependents: [],
            modules: [
                module('Quotes', 'Main', {
                    dependencies: ['Quotes/Helper', 'Rates/Zone'],
                    dependents: ['Quotes/Helper'],
                    references: [
                        { text: 'Rates/Z*', modules: ['Rates/Zone'], file: 'rules/Main.xlsx', sheet: 'Env', cell: 'C5', tableId: 'ENV1' },
                        { text: 'Helper', modules: ['Quotes/Helper'], file: 'rules/Main.xlsx', sheet: 'Env', cell: 'C6', tableId: 'ENV1' },
                        { text: 'Nowhere', modules: [], problem: 'notFound', file: 'rules/Main.xlsx', sheet: 'Env', cell: 'C7', tableId: 'ENV1' },
                        { text: 'Same', modules: [], problem: 'ambiguous', file: 'rules/Main.xlsx' },
                    ],
                }),
                module('Quotes', 'Helper', { dependencies: ['Quotes/Main'], dependents: ['Quotes/Main'] }),
            ],
        },
        {
            name: 'Rates',
            projectId: 'RATES',
            dependencies: [],
            dependents: ['Quotes'],
            modules: [module('Rates', 'Zone', { dependents: ['Quotes/Main'] })],
        },
        {
            name: 'Common',
            dependencies: [],
            dependents: ['Quotes'],
            modules: [module('Common', 'Types'), module('Common', 'Consts', { notCompiled: true })],
        },
    ],
    projectCycles: [],
    moduleCycles: [['Quotes/Helper', 'Quotes/Main']],
}
