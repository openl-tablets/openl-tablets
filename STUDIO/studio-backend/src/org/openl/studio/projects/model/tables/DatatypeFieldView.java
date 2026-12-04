package org.openl.studio.projects.model.tables;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.extern.jackson.Jacksonized;

/**
 * Field model for datatype tables
 *
 * @author Vladyslav Pikus
 */
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class DatatypeFieldView {

    @Parameter(description = "Name of the datatype field")
    public final String name;

    @Parameter(description = "Data type of the datatype field (e.g., String, Integer, etc.)")
    public final String type;

    @Parameter(description = "Default value of the datatype field")
    public final Object defaultValue;

    @Parameter(description = "Whether the datatype field must be filled in, from the Mandatory column")
    public final String mandatory;

    @Parameter(description = "Free-text description of the datatype field, from the Description column")
    public final String description;

    @Parameter(description = "Example value of the datatype field, from the Example column")
    public final Object example;
}
