package org.openl.studio.projects.model.modules;

import java.util.Set;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A dependency as an Environment table writes it, with its place and the modules it finds.
 *
 * @param text    the name as written, which can hold wildcards
 * @param modules ids of the modules it finds
 * @param problem why it finds none, absent when it finds some
 *
 * @author Vladyslav Pikus
 */
@Builder
@Schema(description = "Dependency written in an Environment table")
public record ModuleReferenceView(

        @Parameter(description = "Name of the dependency as written. May hold the wildcards * and ?")
        String text,

        @Parameter(description = "Identifiers of the modules the name finds")
        Set<String> modules,

        @Parameter(description = "Why the name finds no module, absent when it finds one")
        @Nullable ModuleReferenceProblem problem,

        @Parameter(description = "File the Environment table is written in")
        String file,

        @Parameter(description = "Sheet of the file, absent when the file has none")
        @Nullable String sheet,

        @Parameter(description = "Cell the name is written in, for example C5")
        @Nullable String cell,

        @Parameter(description = "Identifier of the Environment table")
        @Nullable String tableId
) {
}
