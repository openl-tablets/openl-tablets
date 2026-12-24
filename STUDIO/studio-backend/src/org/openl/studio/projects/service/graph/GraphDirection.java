package org.openl.studio.projects.service.graph;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Direction in which a dependency graph is traversed.
 *
 * <p>The code of each direction is written in lower case. The upper-case names that earlier versions of OpenL Studio
 * took are accepted as well.
 *
 * @author Vladyslav Pikus
 */
public enum GraphDirection {

    /**
     * Downstream relations: the nodes a node depends on.
     */
    @JsonProperty("dependencies")
    @JsonAlias("DEPENDENCIES")
    DEPENDENCIES,

    /**
     * Upstream relations: the nodes that depend on a node.
     */
    @JsonProperty("dependents")
    @JsonAlias("DEPENDENTS")
    DEPENDENTS,

    /**
     * Both relations of the root: the nodes it depends on and the nodes that depend on it.
     */
    @JsonProperty("both")
    @JsonAlias("BOTH")
    BOTH;

    public boolean includesDependencies() {
        return this != DEPENDENTS;
    }

    public boolean includesDependents() {
        return this != DEPENDENCIES;
    }
}
