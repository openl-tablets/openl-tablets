package org.openl.studio.projects.model.modules;

import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A module of the module dependency graph.
 *
 * @param id           the project and the module, {@code Project/Module}
 * @param dependencies ids of the modules of the graph it depends on
 * @param dependents   ids of the modules of the graph that depend on it
 * @param references   the rows of its Environment tables the dependencies come from, the unresolved ones included
 * @param notCompiled  whether the module is not compiled, so what it depends on is not known
 *
 * @author Vladyslav Pikus
 */
@Schema(description = "Module of the module dependency graph")
public record ModuleNodeView(

        @Parameter(description = "Identifier of the module in the graph: the names of its project and its own, Project/Module")
        String id,

        @Parameter(description = "Name of the module")
        String name,

        @Parameter(description = "Path of the module in its project")
        String path,

        @Parameter(description = "Identifiers of the modules of the graph this one depends on")
        Set<String> dependencies,

        @Parameter(description = "Identifiers of the modules of the graph that depend on this one")
        Set<String> dependents,

        @Parameter(description = "Dependencies as the Environment tables of the module write them, the unresolved ones included")
        List<ModuleReferenceView> references,

        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        @Parameter(description = "Whether the module is not compiled, so its dependencies are not known")
        boolean notCompiled
) {
}
