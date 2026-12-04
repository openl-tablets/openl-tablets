package org.openl.studio.projects.model.tables;

import java.util.Collection;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.jackson.Jacksonized;

/**
 * Row view model for Data tables
 *
 * @author Vladyslav Pikus
 */
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class DataRowView {

    @Schema(description = "Collection of values in the data row")
    public final Collection<Object> values;
}
