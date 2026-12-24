package org.openl.studio.projects.model;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A calculated spreadsheet laid out the way its author wrote it.
 *
 * <p>A spreadsheet result travels as the bean OpenL publishes for it, whose properties are named after the cells.
 * This view says which cell each value belongs to, so that a client can show the result as the table it comes
 * from instead of a flat list of properties.
 *
 * <p>The values are given row by row, in the order the rows and the columns are named. Every row holds one value
 * per column, and a cell without a value carries none.
 *
 * <p>A cell has no value either because its author left it empty or because its formula returned nothing. The cells of
 * the first kind are listed, so that a client tells the two apart.
 *
 * @param columns    names of the spreadsheet columns
 * @param rows       names of the spreadsheet rows, also called steps
 * @param cells      calculated values, row by row
 * @param emptyCells cells left empty in the spreadsheet table, none when the spreadsheet of the result is not known
 */
@Schema(description = "A calculated spreadsheet laid out by its rows and columns")
public record SpreadsheetResultView(
        @Schema(description = "Names of the spreadsheet columns")
        List<String> columns,

        @Schema(description = "Names of the spreadsheet rows, also called steps")
        List<String> rows,

        @Schema(description = "Calculated cell values, row by row")
        List<List<JsonNode>> cells,

        @Parameter(description = "Cells left empty in the table, absent when there are none. A formula that "
                + "returned nothing is not listed")
        List<CellPosition> emptyCells
) {

    /**
     * The place of a cell in the layout.
     *
     * @param row    index of the row, from zero
     * @param column index of the column, from zero
     */
    @Schema(description = "The place of a cell in a calculated spreadsheet")
    public record CellPosition(
            @Parameter(description = "Index of the row, from zero")
            int row,

            @Parameter(description = "Index of the column, from zero")
            int column
    ) {
    }
}
