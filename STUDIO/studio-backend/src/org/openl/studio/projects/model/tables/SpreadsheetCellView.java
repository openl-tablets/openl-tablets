package org.openl.studio.projects.model.tables;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.jackson.Jacksonized;

/**
 * Cell view model for spreadsheet tables
 *
 * @author Vladyslav Pikus
 */
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class SpreadsheetCellView {

    @Schema(description = "Value of the spreadsheet cell")
    public final Object value;
}
