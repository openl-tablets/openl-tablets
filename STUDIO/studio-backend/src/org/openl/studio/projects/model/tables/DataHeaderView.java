package org.openl.studio.projects.model.tables;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.jackson.Jacksonized;

/**
 * Header definition for Data table column
 *
 * @author Vladyslav Pikus
 */
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class DataHeaderView {


    @Schema(description = "Name of the field in the data type that this column represents")
    public final String fieldName;

    @Schema(description = "Foreign key reference if this field is a foreign key")
    public final String foreignKey;

    @Schema(description = "Display name of the column header")
    public final String displayName;
}
