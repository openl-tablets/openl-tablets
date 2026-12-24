package org.openl.studio.projects.model.modules;

import java.util.List;
import java.util.Set;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * How the modules of a compiled project, and the projects they belong to, depend on each other.
 *
 * @param projects      the projects of the graph, each with its modules
 * @param projectCycles the projects that depend on each other in a circle, a group for each circle
 * @param moduleCycles  the modules that depend on each other in a circle, a group for each circle
 *
 * @author Vladyslav Pikus
 */
@Schema(description = "Dependency graph of the modules of a compiled project and of the projects they belong to")
public record ModuleGraphView(

        @Parameter(description = "Projects of the graph, the project asked about first")
        List<ProjectNodeView> projects,

        @Parameter(description = "Groups of projects that depend on each other in a circle, by name")
        List<Set<String>> projectCycles,

        @Parameter(description = "Groups of modules that depend on each other in a circle, by identifier")
        List<Set<String>> moduleCycles
) {
}
