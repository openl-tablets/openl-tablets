package org.openl.studio.projects.model.modules;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Why a dependency of an Environment table finds no module.
 *
 * @author Vladyslav Pikus
 */
public enum ModuleReferenceProblem {

    /** No module of the project, or of a project it depends on, has the name. */
    @JsonProperty("notFound")
    NOT_FOUND,

    /** Several modules have the name, so none of them is taken. */
    @JsonProperty("ambiguous")
    AMBIGUOUS
}
