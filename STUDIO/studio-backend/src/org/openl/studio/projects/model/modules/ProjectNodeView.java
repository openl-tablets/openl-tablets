package org.openl.studio.projects.model.modules;

import java.util.List;
import java.util.Set;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * A project of the module dependency graph.
 *
 * @param projectId    identifier the project is opened by, absent when the workspace has none for it
 * @param dependencies the projects its {@code rules.xml} names
 * @param dependents   names of the projects of the graph that depend on it
 * @param modules      its modules that take part in the compilation
 *
 * @author Vladyslav Pikus
 */
@Schema(description = "Project of the module dependency graph")
public record ProjectNodeView(

        @Parameter(description = "Name of the project")
        String name,

        @Parameter(description = "Identifier of the project, absent when the workspace has none for it")
        @Nullable String projectId,

        @Parameter(description = "Projects this one declares a dependency on in its rules.xml")
        List<ProjectLinkView> dependencies,

        @Parameter(description = "Names of the projects of the graph that depend on this one")
        Set<String> dependents,

        @Parameter(description = """
                Modules of the project compiled with the project asked about. A project that is not included \
                automatically has only the modules the others use""")
        List<ModuleNodeView> modules
) {
}
