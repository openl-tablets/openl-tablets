package org.openl.studio.projects.service.tables.write;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.studio.projects.model.tables.ExecutableView;
import org.openl.util.CollectionUtils;

/**
 * Base writer for executable tables
 *
 * @author Vladyslav Pikus
 */
public abstract class ExecutableTableWriter<T extends ExecutableView> extends TableWriter<T> {

    protected ExecutableTableWriter(IOpenLTable table) {
        super(table);
    }

    protected ExecutableTableWriter(IGridTable gridTable, MetaInfoWriter metaInfoWriter) {
        super(gridTable, metaInfoWriter);
    }

    @Override
    protected void updateHeader(T tableView) {
        var header = new StringBuilder(getBusinessTableType(tableView)).append(' ')
                .append(tableView.returnType)
                .append(' ')
                .append(tableView.name)
                .append('(');
        if (CollectionUtils.isNotEmpty(tableView.args)) {
            var args = tableView.args.stream().map(arg -> arg.type + ' ' + arg.name).collect(Collectors.joining(", "));
            header.append(args);
        }
        header.append(')');
        createOrUpdateCell(getGridTable(), buildCellKey(0, 0), header.toString());
        mergeHeaderCells(tableView);
    }

    protected abstract void mergeHeaderCells(T tableView);

    /**
     * How many rows the titles of the columns take at the top of the body. A title merged down several rows takes
     * them all, and the rules are read under its last one, so they are written there too. A new table takes one row.
     *
     * @param tableBody the body of the table
     */
    protected int titleRows(IGridTable tableBody) {
        if (!isUpdateMode() || tableBody.getHeight() == 0) {
            return 1;
        }
        return LogicalTableHelper.logicalTable(tableBody).getRow(0).getSource().getHeight();
    }

    /**
     * Unmerges a value merged over several rules when the written rules give them different values, so that each rule
     * keeps its own. A value merged over rules that keep one value stays merged. A list of values is compared value
     * by value.
     *
     * @param tableBody the body of the table
     * @param firstRule the row of the body the first rule is written into
     * @param rules     the rules written
     * @param columns   the value of a rule each column of the body is written with, by the column
     */
    protected void unmergeSplitValues(IGridTable tableBody,
                                      int firstRule,
                                      List<? extends Map<String, Object>> rules,
                                      Map<Integer, Function<Map<String, Object>, @Nullable Object>> columns) {
        var grid = tableBody.getGrid();
        var table = tableBody.getRegion();
        var height = GridRegionUtils.height(table);
        columns.forEach((column, valueOf) -> {
            var row = firstRule;
            while (row < height) {
                var merged = grid.getRegionContaining(table.getLeft() + column, table.getTop() + row);
                var rows = merged == null ? 1 : GridRegionUtils.height(merged);
                if (rows > 1 && !sameValue(rules, valueOf, row - firstRule, rows)) {
                    removeMergedRegions(tableBody, merged);
                }
                row += rows;
            }
        });
    }

    /** Whether the rules from the first one on give a column one value, a missing rule giving none. */
    private static boolean sameValue(List<? extends Map<String, Object>> rules,
                                     Function<Map<String, Object>, @Nullable Object> valueOf,
                                     int first,
                                     int count) {
        var value = valueOf(rules, valueOf, first);
        return IntStream.range(first + 1, first + count)
                .allMatch(i -> sameValue(valueOf(rules, valueOf, i), value));
    }

    private static @Nullable Object valueOf(List<? extends Map<String, Object>> rules,
                                            Function<Map<String, Object>, @Nullable Object> valueOf,
                                            int index) {
        return index < rules.size() ? valueOf.apply(rules.get(index)) : null;
    }
}
