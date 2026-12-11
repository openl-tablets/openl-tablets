package org.openl.studio.projects.service.tables.read;

import java.util.function.Supplier;
import java.util.stream.IntStream;

import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.model.tables.TableView;

public abstract class EditableTableReader<T extends TableView, R extends TableView.Builder<?>> extends TableReader<T, R> {

    protected EditableTableReader(Supplier<R> builderCreator) {
        super(builderCreator);
    }

    public abstract boolean supports(IOpenLTable table);

    /**
     * Whether a merged cell reaches into the body of the table: the titles, steps or records under its header.
     *
     * <p>A view of a table names its cells as if each took one row and one column. A table with a merged cell in
     * its body would be read with values missing, and writing the view back would put them into the wrong cells,
     * so such a table is read as the grid it is. A table with no body has no merged cell in it.
     */
    protected static boolean hasMergedBodyCell(IOpenLTable table) {
        var body = table.getSyntaxNode().getTableBody();
        if (body == null) {
            return false;
        }
        var region = body.getSource().getRegion();
        var grid = body.getSource().getGrid();
        return IntStream.range(0, grid.getNumberOfMergedRegions())
                .anyMatch(i -> GridRegionUtils.intersects(region, grid.getMergedRegion(i)));
    }
}
