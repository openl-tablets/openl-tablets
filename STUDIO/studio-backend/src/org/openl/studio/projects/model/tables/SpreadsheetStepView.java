package org.openl.studio.projects.model.tables;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.jackson.Jacksonized;

/**
 * Step view model for spreadsheet tables
 *
 * @author Vladyslav Pikus
 */
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class SpreadsheetStepView {

    @Schema(description = "Name of the step")
    public final String name;

    @Schema(description = "Type of the step (e.g., String, Integer, etc.)")
    public final String type;

    @Schema(description = "Value of the step")
    public final Object value;
}
