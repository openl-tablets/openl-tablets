package org.openl.studio.projects.model.tables;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.jackson.Jacksonized;

/**
 * Column view model for spreadsheet tables
 *
 * @author Vladyslav Pikus
 */
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class SpreadsheetColumnView {

    @Schema(description = "Name of the column")
    public final String name;

    @Schema(description = "Type of the column (e.g., String, Integer, etc.)")
    public final String type;
}
