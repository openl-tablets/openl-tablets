/** The module dependency graph as text, a project and a module a line. */
import { fitLines } from '../markdown-list.js'
import { formatCount } from '../text.js'
import type * as Types from '../types.js'

/** The place a dependency is written at: `[rules/Main.xlsx Env!C5]`. */
function placeText({ file, sheet, cell }: Types.ModuleReferenceView): string {
    const inSheet = [sheet, cell].filter(Boolean).join('!')
    return `[${[file, inSheet].filter(Boolean).join(' ')}]`
}

/** The most names a list of a line holds. The graph around the module has a line for each of the names left out. */
const MAX_NAMES = 50

const namesText = (names: string[]): string => {
    const left = names.length - MAX_NAMES
    return left > 0 ? `${names.slice(0, MAX_NAMES).join(', ')}, … ${left} more` : names.join(', ')
}

/** What a dependency row finds and where it is written; the name written is told where it is not the module's own. */
function referenceText(reference: Types.ModuleReferenceView): string {
    const { text, modules = [], problem } = reference
    const place = placeText(reference)
    if (problem) {
        return `"${text}" ${problem === 'ambiguous' ? 'AMBIGUOUS' : 'NOT FOUND'} ${place}`
    }
    const isName = modules.length === 1 && (modules[0] === text || modules[0].endsWith(`/${text}`))
    const written = isName ? '' : ` by "${text}"`
    return `${namesText(modules)}${written} ${place}`
}

function linkText({ name, autoIncluded, notOpened }: Types.ProjectLinkView): string {
    const marks = [autoIncluded && 'auto-included', notOpened && 'NOT OPEN'].filter(Boolean)
    return marks.length ? `${name} (${marks.join(', ')})` : name
}

/** The names of a module that find nothing. A name written in several cells is one of them. */
const unresolvedNames = ({ references = [] }: Types.ModuleNodeView): Set<string> =>
    new Set(references.filter((reference) => reference.problem).map((reference) => reference.text))

const lineOf = (label: string, parts: (string | false)[]): string => {
    const told = parts.filter(Boolean)
    return told.length ? `${label} ${told.join('; ')}` : label
}

function projectLine({ name, projectId, dependencies = [], dependents = [] }: Types.ProjectNodeView): string {
    const id = projectId ? ` (${projectId})` : ''
    return lineOf(`Project ${name}${id}`, [
        dependencies.length > 0 && `depends on: ${dependencies.map(linkText).join(', ')}`,
        dependents.length > 0 && `used by: ${namesText(dependents)}`,
    ])
}

function moduleLine({ id, path, references = [], dependents = [], notCompiled }: Types.ModuleNodeView): string {
    return lineOf(`${id} (${path})`, [
        notCompiled === true && 'NOT COMPILED, its dependencies are not known',
        references.length > 0 && `uses: ${references.map(referenceText).join(', ')}`,
        dependents.length > 0 && `used by: ${namesText(dependents)}`,
    ])
}

/**
 * The counts, the cycles, then each project followed by its modules, unless only the projects are asked for.
 * Around one module, the modules that use another one are not all known, and the text says so. The link opens the
 * same graph in OpenL Studio.
 */
export function moduleGraphText(
    { projects, projectCycles = [], moduleCycles = [] }: Types.ModuleGraphView,
    { link, level = 'modules', module, direction }: {
        link: string
        level?: 'modules' | 'projects'
        module?: string
        direction?: 'dependencies' | 'dependents' | 'both'
    }
): string {
    const ofModules = level === 'modules'
    const modules = ofModules ? projects.flatMap((project) => project.modules ?? []) : []
    const cycles = [
        ...projectCycles.map((names) => `Project cycle: ${names.join(', ')}`),
        ...(ofModules ? moduleCycles.map((ids) => `Module cycle: ${ids.join(', ')}`) : []),
    ]
    const unresolved = projects.flatMap((project) => project.dependencies ?? []).filter((link) => link.notOpened).length
        + modules.reduce((count, module) => count + unresolvedNames(module).size, 0)
    const counts = [
        formatCount(projects.length, 'project'),
        ofModules && formatCount(modules.length, 'module'),
        cycles.length > 0 && formatCount(cycles.length, 'cycle'),
        unresolved > 0 && `${unresolved} unresolved`,
    ].filter(Boolean)
    const isPartial = module !== undefined && direction !== 'dependencies'
    return fitLines({
        head: [
            `${counts.join(', ')}.${isPartial ? ' "used by" names only what is listed here.' : ''}`,
            `Open in OpenL Studio: ${link}`,
        ],
        lines: [
            ...cycles,
            ...projects.flatMap((project) => [projectLine(project), ...(ofModules ? (project.modules ?? []).map(moduleLine) : [])]),
        ],
        more: (left) => `… ${formatCount(left, 'more line')}: narrow the graph by module, or read level projects.`,
    })
}
