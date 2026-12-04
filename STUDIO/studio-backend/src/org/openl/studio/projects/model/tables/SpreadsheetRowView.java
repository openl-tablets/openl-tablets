package org.openl.studio.projects.model.tables;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.jackson.Jacksonized;

/**
 * Row view model for spreadsheet tables
 *
 * @author Vladyslav Pikus
 */
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class SpreadsheetRowView {

    @Schema(description = "Name of the row")
    public final String name;

    @Schema(description = "Type of the row (e.g., String, Integer, etc.)")
    public final String type;
}
