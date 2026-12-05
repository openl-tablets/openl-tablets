package org.openl.studio.projects.model.tables;

import java.util.LinkedHashMap;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * Request model for appending rows to SmartLookup table
 *
 * @author Vladyslav Pikus
 */
@Getter
@Setter
public class LookupAppend implements AppendTableView {

    @Schema(description = "Type of lookup table (SmartLookup or SimpleLookup)")
    public String tableType;

    @Schema(description = "Data rows with hierarchical structure to append")
    private List<LinkedHashMap<String, Object>> rows;
}
