package org.openl.studio.projects.service.graph;

/**
 * Direction in which a dependency graph is traversed.
 *
 * @author Vladyslav Pikus
 */
public enum GraphDirection {

    /**
     * Downstream relations: the nodes a node depends on.
     */
    DEPENDENCIES,

    /**
     * Upstream relations: the nodes that depend on a node.
     */
    DEPENDENTS,

    /**
     * Both relations of the root: the nodes it depends on and the nodes that depend on it.
     */
    BOTH;

    public boolean includesDependencies() {
        return this != DEPENDENTS;
    }

    public boolean includesDependents() {
        return this != DEPENDENCIES;
    }
}
