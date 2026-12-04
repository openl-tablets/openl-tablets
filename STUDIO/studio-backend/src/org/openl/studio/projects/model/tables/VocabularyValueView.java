package org.openl.studio.projects.model.tables;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.jackson.Jacksonized;

/**
 * Value model for vocabulary tables
 *
 * @author Vladyslav Pikus
 */
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class VocabularyValueView {

    @Schema(description = "Value of the vocabulary entry")
    public final Object value;
}
