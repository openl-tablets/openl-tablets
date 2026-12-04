package org.openl.studio.projects.model.tables;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.jackson.Jacksonized;

/**
 * Arguments model for executable tables
 *
 * @author Vladyslav Pikus
 */
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class ArgumentView {

    @Schema(description = "Name of the argument")
    public final String name;

    @Schema(description = "Data type of the argument (e.g., String, Integer, etc.)")
    public final String type;
}
