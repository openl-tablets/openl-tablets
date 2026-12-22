import { ProjectStatus } from '../constants/project'
import { Role } from '../constants'
import type { ProjectCompileStatus } from '../services/projectStatus'
import type { RepositoryInfo } from './repositories'

export interface Project {
    branch: string
    comment: string
    id: string
    lockInfo?: {
        lockedAt: string
        lockedBy: string
    }
    modifiedAt: string
    modifiedBy?: string
    name: string
    path?: string
    /** Id of the repository the project is stored in. */
    repository: string
    /**
     * The repository the project is stored in. Comes with the project, so it stays readable for a user
     * granted a single project and no access to the repository as a whole. A page of projects tells each repository
     * once, and the project index puts it on each of its projects. Absent for a local project.
     */
    repositoryInfo?: RepositoryInfo
    revision: string
    status: ProjectStatus
    tags?: Record<string, string>
    /** Whether the project's current branch is protected. */
    branchProtected?: boolean
    /** Whether the project's current branch is the repository main branch. */
    branchDefault?: boolean
    /**
     * Whether the repository main branch contains the project, whichever branch the project is on. Absent for a
     * project of a repository without branches.
     */
    inDefaultBranch?: boolean
    /**
     * The repository main branch, named only for a project that branch does not contain once its origin is known.
     * Absent for a project main contains, a local project, a project of a repository without branches and a project
     * whose origin is not known yet.
     */
    defaultBranch?: string
    /**
     * Whether main contained the project where a branch holding it parted from main, and contains it no more.
     * Absent otherwise, as for a project created in a branch.
     */
    removedFromDefaultBranch?: boolean
    /**
     * Whether the copy open in the workspace is an older revision carrying no changes yet, so the first write
     * to it would save it over the revisions that came after.
     */
    overwritesNewerRevision?: boolean
    /**
     * Whether the project can only be read, such as one downloaded from the Maven repository: it is compiled, run and
     * deployed, and never changed. Absent otherwise.
     */
    readOnly?: boolean
    capabilities?: ProjectCapabilities
    /** Other projects this project depends on (from its rules.xml). */
    dependencies?: ProjectDependency[]
    /** Other projects that depend on this one. Only populated on the single-project detail response. */
    usedBy?: ProjectDependency[]
    /** The Maven coordinates of the libraries rules.xml names. */
    libraries?: string[]
    /**
     * The parts of rules.xml the UI cannot work out from the file itself — the resolved modules and the
     * sources — with whether each is an engine default. Only populated when the descriptor is requested.
     */
    descriptor?: ProjectDescriptorInfo
    /** Current compilation status. Only populated when requested. */
    compileStatus?: ProjectCompileStatus
}

/**
 * The parts of a project's rules.xml the backend resolves for the UI: the modules a wildcard expands to,
 * and the source path entries. Each carries whether it is the engine's default because the file declares
 * none — a default is shown as such and is never written back into rules.xml.
 */
interface ProjectDescriptorInfo {
    modules?: ProjectModule[]
    modulesDefault?: boolean
    sources?: string[]
    sourcesDefault?: boolean
}

/** A reference to another project, used for the depends-on / used-by relations. */
export interface ProjectDependency {
    name: string
    /** Absent when the declared project is missing from the workspace. */
    id?: string
    status?: ProjectStatus
    repository?: string
    branch?: string
    /** Whether the branch of the dependency is the repository main branch. */
    branchDefault?: boolean
    /** Whether direct commits to the branch of the dependency are restricted. */
    branchProtected?: boolean
    /** Whether rules.xml declares this project but the workspace has no such project. */
    missing?: boolean
    /** Whether another dependency declares this one instead of the project itself. */
    transitive?: boolean
    /** The Maven coordinates of the project's archive the dependency names. */
    mavenArtifact?: string
    /** Whether the project compiles with the archive downloaded from the Maven repository, as none is open. */
    maven?: boolean
    /**
     * The other dependencies of the name, which ask for other Maven coordinates and are left out: one project of a
     * name is compiled, the one reached first. Absent when there is none.
     */
    conflicts?: ProjectDependencyConflict[]
}

/** A dependency of the same name that asks for other Maven coordinates and is left out. */
export interface ProjectDependencyConflict {
    /** The project declaring it. */
    requestedBy: string
    /** The coordinates it asks for; absent when it names none. */
    mavenArtifact?: string
}

/**
 * A module as rules.xml declares it. A declaration whose path is a pattern stands for the files it
 * matched and carries them as its own modules; every other declaration carries none.
 */
export interface ProjectModule {
    /** Absent when the declaration is a pattern that names no module of its own. */
    name?: string
    path?: string
    modules?: ProjectModule[]
}

/**
 * What the current user may do on a project, computed server-side. Each flag is present only when
 * granted (a denied capability is omitted). Base project capabilities (canWrite/canDelete) are
 * flattened into the project response.
 */
interface ProjectCapabilities {
    canWrite?: boolean
    canDelete?: boolean
    canOpen?: boolean
    canClose?: boolean
    canSave?: boolean
    canUnlock?: boolean
    canDeploy?: boolean
    canCompare?: boolean
    canViewHistory?: boolean
    canManage?: boolean
    canCopy?: boolean
    /** Whether the project branches can be created, merged and deleted. */
    canManageBranches?: boolean
    /** Whether another branch can be merged into this one; a project with unsaved changes cannot take one. */
    canMerge?: boolean
    /** Whether the branch the project sits on can be deleted. The server still refuses it if the branch has unmerged
     *  changes that the user cannot edit. Deleting the only branch holding the project deletes the
     *  project, so that case also takes the permission to delete it. */
    canDeleteBranch?: boolean
    canExport?: boolean
}

export interface ProjectRole {
    id: string
    name: string
    role: Role
}

export interface ProjectStatusSummary {
    local: number
    opened: number
    viewingVersion: number
    editing: number
    closed: number
    deleted: number
}

export interface FacetCount {
    id: string
    name: string
    count: number
}

export interface TagFacetSummary {
    type: string
    values: FacetCount[]
}

export interface ProjectsPage {
    content: Project[]
    pageNumber: number
    pageSize: number
    numberOfElements: number
    total?: number
    /** The repositories the projects of the page are stored in, by the repository id each project names. */
    repositories?: Record<string, RepositoryInfo>
    /** Cross-branch index health keyed by readable design-repository id. */
    projectIndexHealth?: Record<string, ProjectIndexHealth>
}

export interface ProjectIndexHealth {
    state: 'indexing' | 'ready' | 'degraded'
    failedBranches: string[]
    lastError?: string
}
