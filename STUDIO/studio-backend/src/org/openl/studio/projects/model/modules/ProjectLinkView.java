package org.openl.studio.projects.model.modules;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A dependency of a project on another one, as its {@code rules.xml} declares it.
 *
 * @param autoIncluded whether every module of the project sees every module of the other one
 * @param notOpened    whether no open project has the name: the project is closed, or there is none
 *
 * @author Vladyslav Pikus
 */
@Schema(description = "Dependency of a project on another project")
public record ProjectLinkView(

        @Parameter(description = "Name of the project depended on")
        String name,

        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        @Parameter(description = """
                Whether the project is included automatically: every module sees all its modules without an \
                Environment table naming them""")
        boolean autoIncluded,

        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        @Parameter(description = "Whether no open project has the name: the project is closed, or there is none")
        boolean notOpened
) {
}
