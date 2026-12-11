package org.openl.rules.lang.xls;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;

import lombok.Getter;

import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.table.CompositeGrid;
import org.openl.rules.table.GridTable;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.impl.IdentifierNode;

public class TablePartProcessor {

    private static final String TABLE_PART_NUMBER = "TablePart number ";
    private static final Comparator<TablePart> BY_PART = Comparator.comparingInt(TablePart::getPart);

    @Getter
    private final Collection<OpenLMessage> messages = new LinkedHashSet<>();

    /**
     * @return a list of TableParts with tables merged
     */
    public List<TablePart> mergeAllNodes() {
        var tables = new ArrayList<TablePart>();
        for (SortedSet<TablePart> set : tableParts.values()) {
            try {
                var mergedTable = validateAndMerge(set);
                tables.add(mergedTable);
            } catch (OpenLCompilationException e) {
                messages.add(OpenLMessagesUtils.newErrorMessage(e));
            }
        }

        return tables;
    }

    private TablePart validateAndMerge(SortedSet<TablePart> set) throws OpenLCompilationException {

        var cnt = 0;
        var n = set.size();

        IGridTable[] tables = new IGridTable[n];

        var vertical = false;
        var dimension = 0;
        TablePart first = null;

        for (TablePart tablePart : set) {

            var table = getPartTable(tablePart, cnt, n);
            var myVert = tablePart.isVertical();
            int myDim = myVert ? table.getWidth() : table.getHeight();

            if (cnt == 0) {
                first = tablePart;
                vertical = myVert;
                dimension = myDim;
            } else {
                validateLayout(tablePart, myVert, myDim, vertical, dimension);
            }
            tables[cnt++] = table;
        }
        CompositeGrid grid;
        if (vertical) {
            grid = new CompositeGrid(tables, true);
        } else {
            // Ignore table header and headers from all tables except first and expand width of cells to table total
            // width if horizontal merge is used. This is special behaviour for table parts and special composite grid
            // is used here.
            grid = new HorizontalTablePartsCompositeGrid(tables);
        }

        var table = new GridTable(0, 0, grid.getHeight() - 1, grid.getWidth() - 1, grid);

        return new TablePart(table, first.source);
    }

    /**
     * Returns the table of the part without its header.
     *
     * @throws OpenLCompilationException when the part is out of order, has a wrong number of parts, or has no content
     */
    private static IGridTable getPartTable(TablePart tablePart, int cnt, int n) throws OpenLCompilationException {
        if (tablePart.getPart() != cnt + 1) {
            var message = TABLE_PART_NUMBER + tablePart.getPart() + " is out of order";
            throw new OpenLCompilationException(message, null, null, makeSourceModule(tablePart.getTable()));
        }

        if (tablePart.getSize() != n) {
            var message = "TablePart " + tablePart.getPartName() + " number " + tablePart.getPart() + " has wrong number of parts: " + tablePart
                    .getSize() + ". There are " + n + " parts with the same name";
            throw new OpenLCompilationException(message, null, null, makeSourceModule(tablePart.getTable()));
        }

        var cell00 = tablePart.getTable().getCell(0, 0);

        var table = tablePart.getTable().getRows(cell00.getHeight());
        if (table == null) {
            var message = "TablePart " + tablePart.getPartName() + " number " + tablePart.getPart() + " has wrong content.";
            throw new OpenLCompilationException(message, null, null, makeSourceModule(tablePart.getTable()));

        }
        return table;
    }

    /**
     * Checks that the part is merged in the direction of the first part and has its size across that direction. A
     * horizontal part of another height is reported as a warning only.
     *
     * @throws OpenLCompilationException when the direction differs, or a vertical part has another width
     */
    private void validateLayout(TablePart tablePart,
                                boolean myVert,
                                int myDim,
                                boolean vertical,
                                int dimension) throws OpenLCompilationException {
        if (myVert != vertical) {
            var message = TABLE_PART_NUMBER + tablePart.getPart() + " must use " + (vertical ?
                    "row" :
                    "column");
            throw new OpenLCompilationException(message, null, null, makeSourceModule(tablePart.getTable()));
        }

        if (myDim != dimension) {
            var message = TABLE_PART_NUMBER + tablePart.getPart() + " has " + (vertical ?
                    "width" :
                    "height") + " = " + myDim + " instead of " + dimension;
            if (vertical) {
                throw new OpenLCompilationException(message,
                        null,
                        null,
                        makeSourceModule(tablePart.getTable()));
            }
            var header = makeSourceModule(tablePart.getTable());
            messages.add(OpenLMessagesUtils.newWarnMessage(message,
                    new IdentifierNode(null, null, header.getCode(), header)));
        }
    }

    /**
     * The source an error about a part points to: the header of the part, which an error message can quote.
     */
    private static IOpenSourceCodeModule makeSourceModule(IGridTable table) {
        return new GridCellSourceCodeModule(table);
    }

    private final Map<String, TreeSet<TablePart>> tableParts = new HashMap<>();

    public void register(IGridTable table, XlsSheetSourceCodeModule source) throws OpenLCompilationException {
        var tablePart = new TablePart(table, source);
        parseHeader(tablePart);
        addToParts(tablePart);
    }

    private static final Pattern PATTERN = Pattern
            .compile("\\w+\\s+(\\w+)\\s+(column|row)\\s+(\\d+)\\s+of\\s+(\\d+)\\s*($)");

    private void parseHeader(TablePart tablePart) throws OpenLCompilationException {

        var src = new GridCellSourceCodeModule(tablePart.getTable());

        var header = src.getCode();

        var m = PATTERN.matcher(header);

        if (!m.matches()) {
            var message = "Valid Syntax: TablePart <table_id> <row|column> <npart(1 to total_number_of_parts)> of <total_number_of_parts>";
            throw new OpenLCompilationException(message, null, null, makeSourceModule(tablePart.getTable()));
        }

        var tableId = m.group(1);
        var colOrRow = m.group(2);
        var npart = m.group(3);
        var totalParts = m.group(4);

        tablePart.setPartName(tableId);
        tablePart.setPart(Integer.parseInt(npart));
        tablePart.setSize(Integer.parseInt(totalParts));
        tablePart.setVertical(colOrRow.equals("row"));
    }

    private void addToParts(TablePart tablePart) throws OpenLCompilationException {
        var key = tablePart.getPartName();
        var set = tableParts.computeIfAbsent(key, e -> new TreeSet<>(BY_PART));
        var res = set.add(tablePart);
        if (!res) {
            var message = "Duplicated TablePart part # = " + tablePart.getPart();
            throw new OpenLCompilationException(message, null, null, makeSourceModule(tablePart.getTable()));
        }
    }
}
