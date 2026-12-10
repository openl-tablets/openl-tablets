export interface FsNode {
    path: string
    type: 'file' | 'folder'
    /**
     * A technical file of the project, such as `rules.xml` or `pom.xml`, hidden from the screens unless **Show All
     * Files** is on. Present only when true.
     */
    hidden?: boolean
    /** File size in bytes (present for files). */
    size?: number
    /** Last modification timestamp (ISO). */
    lastModified?: string
}
