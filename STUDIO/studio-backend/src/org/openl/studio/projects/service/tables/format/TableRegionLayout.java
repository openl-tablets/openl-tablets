package org.openl.studio.projects.service.tables.format;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import java.util.function.ToIntFunction;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.SingleTableBinder;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableIds;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNodeAdapter;
import org.openl.rules.table.GridTable;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.rules.table.properties.PropertiesHelper;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.xls.ReadOnceSheetGrid;
import org.openl.rules.table.xls.XlsSheetGridModel;
import org.openl.studio.projects.model.tables.RawTableGroups;
import org.openl.studio.projects.model.tables.RawTableRegion;
import org.openl.studio.projects.model.tables.RawTableRole;
import org.openl.studio.projects.model.tables.RawTableSignaturePiece;
import org.openl.studio.projects.model.tables.RawTableValueType;
import org.openl.studio.projects.model.tables.TableKind;
import org.openl.studio.projects.service.tables.OpenLTableUtils;
import org.openl.util.StringUtils;

/**
 * Lays a table out in regions: the rectangles of its cells that take one role, whatever its kind.
 *
 * <p>The screen draws a table from this layout, and the formatter writes the OpenL table style from it, so both read a
 * table alike. The body of a table is laid out by what the compiler read of it, see {@link CompiledReads}: each part
 * stands where the compiler found it. A table the compiler read none of, because a type or a table it names is
 * missing, is laid out by the parts its text writes where its kind writes them, see {@link GuessedReads}.
 *
 * <p>The kind of a table, {@link LayoutKind}, tells which {@link BodyLayout} lays out its body. A table of no kind
 * OpenL Studio formats, which it shows as of the type Other, is not laid out. Each layout tells what a place of the
 * body is; every cell of the sheet a place takes is that.
 *
 * <p>Every kind lays out its header the same way: the header reaches across the table as its signature, and its text
 * is split into pieces. The rows of properties a table declares between its header and its body take the
 * properties.
 *
 * <p>A value takes the type the compiler bound it to ({@link ValueTypes}). The values of a role in one line of the
 * table — a column, or a row of a table written the other way round — share the type most of them have, which their
 * region takes; a value of another type names its own.
 *
 * <p>A layout depends on the compiled table and on its cells, so the layout of a compiled table is kept until the
 * table is compiled again ({@link #regionsOf}). Every page of a large table reuses it.
 */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TableRegionLayout {

    /** How many rows of a table a probe binds: the header, the titles and the first lines of the body. */
    public static final int PROBE_ROWS = 64;

    /** The layouts of the compiled tables, kept until a compilation replaces the table. */
    private static final Map<TableSyntaxNode, TableRegions> LAYOUTS = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Whether a table is of a kind OpenL Studio formats: every kind of table but a part of a table split into several
     * ({@code TablePart}) and a table of no kind OpenL knows, which OpenL Studio shows as of the type Other.
     *
     * @return {@code true} when the table is laid out in roles
     */
    public static boolean formats(IOpenLTable table) {
        return OpenLTableUtils.kindOf(table) != TableKind.OTHER;
    }

    /**
     * The regions of a table as it stands on its grid, laid out once for each compilation of the table.
     *
     * <p>The layout of the compiled table is reused while the workbook of the table was not saved since the
     * compilation read it. A workbook saved since then may hold cells the compiled table does not know, so the table
     * is laid out again for each such call, as it stands.
     *
     * @param table the table, which tells its kind
     * @return the regions of the table, or {@code null} for a table of a kind OpenL Studio does not format
     */
    public static @Nullable TableRegions regionsOf(IOpenLTable table) {
        return regionsOf(table, table.getGridTable());
    }

    /**
     * The regions of a table as it stands on a grid, laid out once for each compilation of the table when the grid is
     * the one the table was compiled from, see {@link #regionsOf(IOpenLTable)}.
     *
     * @param table the table, which tells its kind
     * @param grid  the table as it stands on its grid, header included
     * @return the regions of the table, or {@code null} for a table of a kind OpenL Studio does not format
     */
    static @Nullable TableRegions regionsOf(IOpenLTable table, IGridTable grid) {
        var node = table.getSyntaxNode();
        if (!sameRegion(grid.getRegion(), node.getGridTable().getRegion()) || isSavedSinceRead(node)) {
            return of(table, grid);
        }
        var regions = LAYOUTS.get(node);
        if (regions == null) {
            regions = of(table, grid);
            if (regions != null) {
                LAYOUTS.put(node, regions);
            }
        }
        return regions;
    }

    /**
     * The regions of a table written but not compiled yet, laid out from its text as a table the compiler read none of
     * is laid out, see {@link GuessedReads}.
     *
     * <p>The header tells the kind of the table, and the parts of its body are found where the kind writes them. A
     * created table no builder laid out is formatted in these regions, with no compile.
     *
     * @param written the table as it stands on its sheet, header included
     * @return the regions, or {@code null} for a table of a kind OpenL Studio does not format, and for one that is not
     *         on a sheet of a workbook or whose header cannot be read
     */
    static @Nullable TableRegions writtenRegionsOf(IGridTable written) {
        var node = TableIds.nodeOf(written);
        return node == null ? null : of(new TableSyntaxNodeAdapter(node), written);
    }

    /**
     * The regions of a table written but not saved yet, laid out in the roles the compiler gives it as it stands now.
     *
     * <p>Only the table is bound, against the module compiled before (see {@link SingleTableBinder}): an edit of its
     * header, its titles or its properties takes the roles it gives at once, with no compile of the module. The tables
     * it uses are read as the module compiled them.
     *
     * <p>Given the regions of the last compile, a table taller than a probe is first bound in its first rows alone.
     * When they take the roles the regions already give them, the regions serve as they are, and the rest of the table
     * is neither bound nor laid out: an edit that changes no role costs a bind of a few rows, whatever the size of the
     * table. A bind that fails leaves the table to the regions it had, and formatting never fails a save.
     *
     * @param written the table as it stands on its sheet, header included
     * @param module  the compiled module that holds the table, or that a new table is written to
     * @param shifted the regions of the last compile, moved along the lines the edit inserted and removed, which a
     *                probe of the first rows is checked against; {@code null} binds the whole table
     * @return the regions, {@code shifted} itself when the table keeps their roles, or {@code null} for a table of a
     *         kind OpenL Studio does not format, one whose header cannot be read, one that cannot be bound alone, such
     *         as a Datatype table, and one whose bind failed
     */
    public static @Nullable TableRegions boundRegionsOf(IGridTable written, XlsModuleOpenClass module,
                                                        @Nullable TableRegions shifted) {
        if (!(written.getGrid() instanceof XlsSheetGridModel sheet)) {
            return null;
        }
        try {
            // One grid for the probe and the whole table: a cell the probe read is not read again.
            var read = new ReadOnceSheetGrid(sheet.getSheetSource());
            var whole = TableIds.nodeOf(new GridTable(written.getRegion(), read));
            if (whole == null) {
                return null;
            }
            if (shifted != null && written.getHeight() > PROBE_ROWS && rolesShownByFirstRows(whole)) {
                var probe = written.getSubtable(0, 0, written.getWidth(), PROBE_ROWS);
                var probed = bind(probe, read, module);
                if (probed != null && sameRoles(probed, clipped(shifted, PROBE_ROWS))) {
                    return shifted;
                }
            }
            var bound = SingleTableBinder.bind(whole, module);
            return bound == null ? null : of(new TableSyntaxNodeAdapter(bound), written);
        } catch (RuntimeException e) {
            log.warn("The table at {} is formatted in the roles it had before it was written.", written.getUri(), e);
            return null;
        }
    }

    /** Whether the first rows of a table tell the roles of the rest of it, by its kind. */
    private static boolean rolesShownByFirstRows(TableSyntaxNode node) {
        var kind = LayoutKind.of(new TableSyntaxNodeAdapter(node));
        return kind != null && kind.rolesShownByFirstRows();
    }

    /** Binds a table alone and lays it out, its cells read from the workbook once for the bind. */
    private static @Nullable TableRegions bind(IGridTable table, ReadOnceSheetGrid read, XlsModuleOpenClass module) {
        var node = TableIds.nodeOf(new GridTable(table.getRegion(), read));
        var bound = node == null ? null : SingleTableBinder.bind(node, module);
        return bound == null ? null : of(new TableSyntaxNodeAdapter(bound), table);
    }

    /**
     * Whether two layouts of a table give each of its cells the same role, returned, local or neither, and start the
     * same groups. The types of the values and how the cells are cut into regions do not count: the look of a cell
     * follows its role.
     *
     * @param one   a layout
     * @param other another layout of the same table
     * @return whether they give the same roles
     */
    static boolean sameRoles(TableRegions one, TableRegions other) {
        if (one == other) {
            return true;
        }
        if (!one.groups().equals(other.groups())) {
            return false;
        }
        var rows = Math.max(extentOf(one, RawTableRegion::bottom), extentOf(other, RawTableRegion::bottom));
        var columns = Math.max(extentOf(one, RawTableRegion::right), extentOf(other, RawTableRegion::right));
        var first = new RowRoles(one, columns);
        var second = new RowRoles(other, columns);
        for (var row = 0; row < rows; row++) {
            if (!Arrays.equals(first.at(row), second.at(row))) {
                return false;
            }
        }
        return true;
    }

    /** How many rows or columns the regions of a layout reach, by the last of them each region takes. */
    private static int extentOf(TableRegions layout, ToIntFunction<RawTableRegion> last) {
        return layout.regions().stream().mapToInt(last).max().orElse(-1) + 1;
    }

    /** The role of each cell of a row of a layout, read row after row down the table, a cell no region covers 0. */
    private static final class RowRoles {

        private final List<RawTableRegion> regions;
        private final List<RawTableRegion> open = new ArrayList<>();
        private final int[] roles;
        private int next;

        RowRoles(TableRegions layout, int columns) {
            regions = layout.regions().stream().sorted(Comparator.comparingInt(RawTableRegion::top)).toList();
            roles = new int[columns];
        }

        /** The roles of a row, asked for after the rows above it. */
        int[] at(int row) {
            while (next < regions.size() && regions.get(next).top() <= row) {
                open.add(regions.get(next++));
            }
            open.removeIf(region -> region.bottom() < row);
            Arrays.fill(roles, 0);
            for (var region : open) {
                var emphasis = TableStyle.Emphasis.of(region);
                var role = 1 + region.role().ordinal() * TableStyle.Emphasis.values().length + emphasis.ordinal();
                Arrays.fill(roles, region.left(), region.right() + 1, role);
            }
            return roles;
        }
    }

    /** The regions of the first rows of a table, as a table of those rows alone is laid out. */
    private static TableRegions clipped(TableRegions regions, int rows) {
        var kept = regions.regions()
                .stream()
                .filter(region -> region.top() < rows)
                .map(region -> region.bottom() < rows ? region : region.withBounds(region.top(), region.left(),
                        rows - 1, region.right()))
                .toList();
        var groups = new RawTableGroups(regions.groups().rows().stream().filter(row -> row < rows).toList(),
                regions.groups().columns());
        return new TableRegions(kept, groups, regions.signature(), Map.of());
    }

    /** Whether the workbook of a compiled table was saved since the compilation read it. */
    private static boolean isSavedSinceRead(TableSyntaxNode node) {
        var sheet = node.getXlsSheetSourceCodeModule();
        return sheet == null || sheet.getWorkbookSource().isSavedSinceRead();
    }

    private static boolean sameRegion(IGridRegion one, IGridRegion other) {
        return one.getTop() == other.getTop() && one.getLeft() == other.getLeft()
                && one.getBottom() == other.getBottom() && one.getRight() == other.getRight();
    }

    /**
     * Lays out the regions of a table, as it stands on its grid.
     *
     * @param table the table, which tells its kind
     * @param grid  the table as it stands on its grid, header included
     * @return the regions of the table, or {@code null} for a table of a kind OpenL Studio does not format
     */
    static @Nullable TableRegions of(IOpenLTable table, IGridTable grid) {
        var kind = LayoutKind.of(table);
        if (kind == null) {
            return null;
        }
        var region = grid.getRegion();
        var cells = new Place[grid.getHeight()][grid.getWidth()];
        var logical = LogicalTableHelper.logicalTable(grid);
        layOutHead(cells, region, grid, logical);
        var rows = bodyOf(logical);
        var node = table.getSyntaxNode();
        var transposed = false;
        var groups = RawTableGroups.NONE;
        if (rows != null) {
            // A table the compiler read none of is laid out from its text.
            var read = kind.readOf(node);
            var text = kind.getText();
            transposed = read.orElseGet(() -> text.turned().test(rows));
            var body = TableBody.builder()
                    .rows(rows)
                    .transposed(transposed)
                    .compiled(new CompiledTable(node))
                    .build();
            var placed = (read.isPresent() ? kind.getLayout() : text.layout()).layOut(body);
            var bottom = rows.getSource().getRegion().getBottom();
            layOutPlaces(cells, region, placed);
            groups = groupsOf(placed, region, bottom);
        }
        var types = typesOf(cells, grid, ValueTypes.of(node, region));
        var text = Objects.requireNonNullElse(logical.getCell(0, 0).getStringValue(), "");
        var regions = new Roles(cells, types, transposed).regions(groups, SignatureSplitter.split(text));
        return withPropertyDates(regions, region, logical, OpenLTableUtils.definitionsOf(table));
    }

    /**
     * Marks the values of the date properties a table declares as dates.
     *
     * <p>The properties take no type of their own, so a date one of them holds is told by its definition. The screen
     * then writes it in the formats of the reader, as it writes a date of the body.
     *
     * @param regions the regions of the table
     * @param region  where the table stands on its sheet
     * @param logical the table read with its merged cells
     * @return the regions, the values of the date properties typed as dates
     */
    private static TableRegions withPropertyDates(TableRegions regions, IGridRegion region, ILogicalTable logical,
            PropertyDefinitions definitions) {
        var section = PropertiesHelper.getPropertiesTableSection(logical);
        if (section == null) {
            return regions;
        }
        // The section starts with the names of the properties, the keyword before them left out. It is read with its
        // merged cells, as the compiler reads it, so a name merged over two columns is one cell.
        var rows = LogicalTableHelper.logicalTable(section.getSource());
        if (rows.getWidth() < 2) {
            return regions;
        }
        var types = new HashMap<>(regions.types());
        for (var row = 0; row < rows.getHeight(); row++) {
            var value = rows.getCell(1, row);
            if (isDateProperty(definitions, rows.getCell(0, row).getStringValue())
                    && !StringUtils.isBlank(value.getStringValue())) {
                types.put(new TableRegions.Cell(value.getAbsoluteRow() - region.getTop(),
                        value.getAbsoluteColumn() - region.getLeft()), RawTableValueType.DATE);
            }
        }
        return new TableRegions(regions.regions(), regions.groups(), regions.signature(), types);
    }

    /** Whether a property of the given name holds a date. */
    private static boolean isDateProperty(PropertyDefinitions definitions, @Nullable String name) {
        var definition = name == null ? null : definitions.byName(name.trim());
        return definition != null && Date.class.equals(definition.getType().getInstanceClass());
    }

    /**
     * The header and the properties of a table, laid out from its grid alone: the header reaches across the table, and
     * the properties take the rows of the section that declares them.
     *
     * @param grid the table as it stands on its grid, header included
     * @return the rows the header and the properties take, and their regions
     */
    static Head headOf(IGridTable grid) {
        var logical = LogicalTableHelper.logicalTable(grid);
        var right = grid.getWidth() - 1;
        var signature = logical.getRows(0, 0).getSource().getHeight();
        var regions = new ArrayList<RawTableRegion>(2);
        regions.add(new RawTableRegion(RawTableRole.SIGNATURE, null, 0, 0, signature - 1, right));
        var properties = PropertiesHelper.getPropertiesTableSection(logical);
        var height = signature;
        if (properties != null) {
            height += properties.getSource().getHeight();
            regions.add(new RawTableRegion(RawTableRole.PROPERTIES, null, signature, 0, height - 1, right));
        }
        return new Head(height, regions);
    }

    /**
     * The header and the properties of a table.
     *
     * @param height  how many rows they take
     * @param regions their regions
     */
    public record Head(int height, List<RawTableRegion> regions) {

        /**
         * A header of one row reaching across the table, and the rows of properties under it.
         *
         * @param width      how many columns the table has
         * @param properties how many rows the properties take: {@code 0} for a table without them
         * @return the header and the properties
         */
        public static Head of(int width, int properties) {
            var signature = new RawTableRegion(RawTableRole.SIGNATURE, null, 0, 0, 0, width - 1);
            return properties == 0
                    ? new Head(1, List.of(signature))
                    : new Head(1 + properties, List.of(signature,
                    new RawTableRegion(RawTableRole.PROPERTIES, null, 1, 0, properties, width - 1)));
        }
    }

    /**
     * The regions of a table as its last compile laid it out, which a save of it is formatted with when the save does
     * not compile.
     *
     * @param table the table, as the last compile read it
     * @return the regions, or {@code null} for a table of a kind OpenL Studio does not format, or one whose workbook
     *         was written to since the compile read it, when what the compile read no longer answers for the sheet
     */
    public static @Nullable TableRegions compiledRegionsOf(IOpenLTable table) {
        return isSavedSinceRead(table.getSyntaxNode()) ? null : regionsOf(table);
    }

    /**
     * Lays out the header row and the properties under it.
     *
     * @param cells   what each cell of the table is, in table coordinates, which the body adds its cells to
     * @param region  where the table stands on its sheet
     * @param table   the table as it stands on its grid
     * @param logical the same table read with its merged cells
     */
    private static void layOutHead(Place[][] cells, IGridRegion region, IGridTable table, ILogicalTable logical) {
        // The header reaches across the table, whether the header is merged over it or not.
        var header = Place.of(RawTableRole.SIGNATURE);
        for (var cell : holdersOf(table.getSubtable(0, 0, table.getWidth(), 1))) {
            cover(cells, region, cell, header);
        }
        if (PropertiesHelper.getPropertiesTableSection(logical) != null) {
            // The whole row of the section: the keyword, and the properties it names.
            layOutProperties(cells, region, logical.getRows(1, 1).getSource());
        }
    }

    /**
     * Lays out the rows of table properties.
     *
     * <p>The section is one row of the table, though each property stands on a row of the sheet of its own.
     */
    private static void layOutProperties(Place[][] cells, IGridRegion region, IGridTable rows) {
        var properties = Place.of(RawTableRole.PROPERTIES);
        for (var cell : holdersOf(rows)) {
            cover(cells, region, cell, properties);
        }
    }

    /**
     * The body of a table: its rows under the header and the properties it declares.
     *
     * @param logical the table read with its merged cells
     * @return the body, or {@code null} for a table that has none
     */
    private static @Nullable ILogicalTable bodyOf(ILogicalTable logical) {
        var bodyStart = PropertiesHelper.getPropertiesTableSection(logical) == null ? 1 : 2;
        return logical.getHeight() > bodyStart ? logical.getRows(bodyStart) : null;
    }

    /**
     * Gives every cell of the sheet a body takes what its place is.
     *
     * <p>A place can take several cells of the sheet: a row written over several rows of the sheet, or a column over
     * several columns. Every one of them takes what the place is. A cell inside a merged region takes what the cell
     * that holds the region is.
     *
     * @param cells  what each cell of the table is, which the body adds its cells to
     * @param region where the table stands on its sheet
     * @param placed the body as its layout reads it, a place in each of its cells, and what each place is
     */
    private static void layOutPlaces(Place[][] cells, IGridRegion region, BodyLayout.Placed placed) {
        var places = placed.places();
        for (var row = 0; row < places.getHeight(); row++) {
            for (var column = 0; column < places.getWidth(); column++) {
                for (var cell : holdersOf(places.getSubtable(column, row, 1, 1).getSource())) {
                    cover(cells, region, cell, placed.roles().at(cell, column, row));
                }
            }
        }
    }

    /** The lines of the body that start a group, in table coordinates, inside the table. */
    private static RawTableGroups groupsOf(BodyLayout.Placed placed, IGridRegion region, int bottom) {
        var rows = placed.groupRows()
                .stream()
                .filter(row -> row > region.getTop() && row <= bottom)
                .map(row -> row - region.getTop())
                .sorted()
                .toList();
        var columns = placed.groupColumns()
                .stream()
                .filter(column -> column > region.getLeft() && column <= region.getRight())
                .map(column -> column - region.getLeft())
                .sorted()
                .toList();
        return new RawTableGroups(rows, columns);
    }

    /** The type of the value of each cell holding a merged region, or merged with none. */
    private static @Nullable RawTableValueType[][] typesOf(Place[][] cells, IGridTable grid, ValueTypes values) {
        var types = new RawTableValueType[cells.length][];
        for (var row = 0; row < cells.length; row++) {
            types[row] = new RawTableValueType[cells[row].length];
            for (var column = 0; column < cells[row].length; column++) {
                var place = cells[row][column];
                var cell = grid.getCell(column, row);
                if (place != null && holdsRegion(cell)) {
                    types[row][column] = values.of(cell, place.typing());
                }
            }
        }
        return types;
    }

    /** A run of cells of one row taking the same key. */
    private record Run<K>(int left, int right, K key) {
    }

    /** A rectangle of cells, in table coordinates, that grows down the rows. */
    private static final class Rectangle {
        private final int top;
        private final int left;
        private final int right;
        private int bottom;

        Rectangle(int top, int left, int bottom, int right) {
            this.top = top;
            this.left = left;
            this.bottom = bottom;
            this.right = right;
        }
    }

    /**
     * The roles of the cells of a table and the types of their values, made into regions. Nothing compares two of
     * them, so they are not a record: a record of arrays would compare the arrays by identity.
     */
    @RequiredArgsConstructor
    private static final class Roles {

        /** What each cell of the table is, in table coordinates. */
        private final @Nullable Place[][] cells;

        /** The type of the value of each cell holding one. */
        private final @Nullable RawTableValueType[][] types;

        /** Whether the lines of the table are its columns, rather than its rows. */
        private final boolean transposed;

        /**
         * The rectangles of the cells of a table that take an equal key: each row cut into runs of cells taking one
         * key, and a run joined to the rectangle above it when that rectangle spans the same columns with the same
         * key.
         *
         * @param cells  the cells of the table, in table coordinates, for their size
         * @param keyAt  the key of a cell, or {@code null} for a cell no rectangle takes
         * @param result the rectangle made of a key and its place
         * @return the rectangles, in the order of their top rows
         */
        private static <K, R> List<R> rectangles(Object[][] cells, BiFunction<Integer, Integer, @Nullable K> keyAt,
                                                BiFunction<K, Rectangle, R> result) {
            var found = new ArrayList<Rectangle>();
            var keys = new ArrayList<K>();
            // The rectangles reaching the row above, by the columns they span and their key.
            var open = new HashMap<Run<K>, Integer>();
            for (var row = 0; row < cells.length; row++) {
                var reached = new HashMap<Run<K>, Integer>();
                var width = cells[row].length;
                var column = 0;
                while (column < width) {
                    var key = keyAt.apply(row, column);
                    var end = runEnd(keyAt, row, column, width, key);
                    if (key != null) {
                        var run = new Run<>(column, end, key);
                        var above = open.get(run);
                        if (above == null) {
                            found.add(new Rectangle(row, column, row, end));
                            keys.add(key);
                            reached.put(run, found.size() - 1);
                        } else {
                            found.get(above).bottom = row;
                            reached.put(run, above);
                        }
                    }
                    column = end + 1;
                }
                open = reached;
            }
            var results = new ArrayList<R>(found.size());
            for (var at = 0; at < found.size(); at++) {
                results.add(result.apply(keys.get(at), found.get(at)));
            }
            return results;
        }

        /** The last column of the run of cells of a row that take the key the run starts with. */
        private static <K> int runEnd(BiFunction<Integer, Integer, @Nullable K> keyAt, int row, int column, int width,
                                      @Nullable K key) {
            var end = column;
            while (end + 1 < width && Objects.equals(keyAt.apply(row, end + 1), key)) {
                end++;
            }
            return end;
        }


        /** The regions of the roles, each taking the type most of the values of its role in its line have. */
        TableRegions regions(RawTableGroups groups, List<RawTableSignaturePiece> signature) {
            var lineTypes = lineTypes();
            var regions = rectangles(cells, (row, column) -> {
                var place = cells[row][column];
                if (place == null) {
                    return null;
                }
                return new RoleKey(place.role(), lineTypes.get(lineKey(place, row, column)),
                        place.byRow() ? row : null, place.returned(), place.local());
            }, (key, rectangle) -> new RawTableRegion(key.role(), key.type(), rectangle.top, rectangle.left,
                    rectangle.bottom, rectangle.right, key.returned(), key.local()));
            var own = new HashMap<TableRegions.Cell, RawTableValueType>();
            for (var row = 0; row < cells.length; row++) {
                for (var column = 0; column < cells[row].length; column++) {
                    var type = types[row][column];
                    var place = cells[row][column];
                    if (type != null && place != null && type != lineTypes.get(lineKey(place, row, column))) {
                        own.put(new TableRegions.Cell(row, column), type);
                    }
                }
            }
            return new TableRegions(regions, groups, signature, own);
        }

        /** The type most of the values of each role in each line have, ties going to the type declared first. */
        private Map<LineKey, RawTableValueType> lineTypes() {
            var counts = new HashMap<LineKey, Map<RawTableValueType, Integer>>();
            for (var row = 0; row < cells.length; row++) {
                for (var column = 0; column < cells[row].length; column++) {
                    var type = types[row][column];
                    var place = cells[row][column];
                    if (type != null && place != null) {
                        counts.computeIfAbsent(lineKey(place, row, column),
                                key -> new EnumMap<>(RawTableValueType.class)).merge(type, 1, Integer::sum);
                    }
                }
            }
            var lineTypes = new HashMap<LineKey, RawTableValueType>();
            counts.forEach((line, byType) -> lineTypes.put(line, byType.entrySet()
                    .stream()
                    .max(Map.Entry.comparingByValue())
                    .orElseThrow()
                    .getKey()));
            return lineTypes;
        }

        private LineKey lineKey(Place place, int row, int column) {
            return new LineKey(place.role(), transposed ? row : column);
        }
    }

    /** A role in a line of the table: a column, or a row of a table written the other way round. */
    private record LineKey(RawTableRole role, int line) {
    }

    /**
     * The key of a region of a role: the role, the type of its values, the row of a place each row of which is a
     * region of its own, and whether its cells are returned or local.
     */
    private record RoleKey(RawTableRole role, @Nullable RawTableValueType type, @Nullable Integer row,
                           boolean returned, boolean local) {
    }

    /**
     * The ids a TBasic or a ColumnMatch table names its columns by, in the first row of its body.
     *
     * <p>The ids are read as the compiler reads them: trimmed and in lower case. A column the table names nothing has
     * an empty id.
     *
     * @param body the body of the table: its rows under the header and the properties
     * @return the id of each column of the body, in the order of the columns
     */
    static List<String> idsOf(ILogicalTable body) {
        var ids = new ArrayList<String>(body.getWidth());
        for (var column = 0; column < body.getWidth(); column++) {
            var text = Objects.requireNonNullElse(body.getCell(column, 0).getStringValue(), "");
            ids.add(text.trim().toLowerCase(Locale.ROOT));
        }
        return ids;
    }

    /**
     * The cells of the sheet a place takes that hold a merged region, or are merged with none. Covering them lays out
     * each region once, whichever of its cells the place takes.
     */
    private static List<ICell> holdersOf(IGridTable place) {
        var holders = new ArrayList<ICell>(place.getWidth() * place.getHeight());
        for (var row = 0; row < place.getHeight(); row++) {
            for (var column = 0; column < place.getWidth(); column++) {
                var cell = place.getCell(column, row);
                if (holdsRegion(cell)) {
                    holders.add(cell);
                }
            }
        }
        return holders;
    }

    /** Whether the cell is the one a merged region is held by, or a cell merged with none. */
    private static boolean holdsRegion(ICell cell) {
        var region = cell.getAbsoluteRegion();
        return region.getLeft() == cell.getAbsoluteColumn() && region.getTop() == cell.getAbsoluteRow();
    }

    /**
     * Gives every cell of the merged region a cell covers the same place. A region of empty cells does not widen the
     * table, so it may be merged past the edge of the table: the cells beyond the edge are not the table's.
     */
    private static void cover(Place[][] cells, IGridRegion table, ICell cell, Place place) {
        var region = cell.getAbsoluteRegion();
        var top = Math.max(region.getTop(), table.getTop());
        var bottom = Math.min(region.getBottom(), table.getBottom());
        var left = Math.max(region.getLeft(), table.getLeft());
        var right = Math.min(region.getRight(), table.getRight());
        for (var row = top; row <= bottom; row++) {
            for (var column = left; column <= right; column++) {
                cells[row - table.getTop()][column - table.getLeft()] = place;
            }
        }
    }

    /** What a layout tells a place of the body is. */
    @FunctionalInterface
    interface PlaceRoles {

        /**
         * What a place is.
         *
         * @param cell   a cell of the sheet the place takes, holding a merged region or merged with none
         * @param column the column of the place in the body as the compiler reads it
         * @param row    the row of the place in the body as the compiler reads it
         * @return what the place is
         */
        Place at(ICell cell, int column, int row);
    }
}
