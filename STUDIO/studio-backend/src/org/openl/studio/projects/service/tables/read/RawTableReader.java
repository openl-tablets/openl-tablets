package org.openl.studio.projects.service.tables.read;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import org.openl.base.INamedThing;
import org.openl.binding.impl.DataKeyUsage;
import org.openl.binding.impl.NodeUsage;
import org.openl.binding.impl.StringLiteralUsage;
import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.types.CellMetaInfo;
import org.openl.rules.lang.xls.types.meta.EmptyMetaInfoReader;
import org.openl.rules.lang.xls.types.meta.MetaInfoReader;
import org.openl.rules.table.AGrid;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.GridTable;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.ui.ICellStyle;
import org.openl.rules.table.ui.TextRun;
import org.openl.rules.table.xls.XlsSheetGridModel;
import org.openl.rules.table.xls.XlsUtil;
import org.openl.rules.tableeditor.model.CellEditorSelector;
import org.openl.rules.tableeditor.model.ui.BorderStyle;
import org.openl.rules.tableeditor.model.ui.CellModel;
import org.openl.rules.tableeditor.model.ui.TableModel;
import org.openl.studio.projects.model.tables.RawTableCell;
import org.openl.studio.projects.model.tables.RawTableCellBorder;
import org.openl.studio.projects.model.tables.RawTableCellBorderSide;
import org.openl.studio.projects.model.tables.RawTableCellMetaInfo;
import org.openl.studio.projects.model.tables.RawTableCellStyle;
import org.openl.studio.projects.model.tables.RawTableCellUsage;
import org.openl.studio.projects.model.tables.RawTableGroups;
import org.openl.studio.projects.model.tables.RawTableHorizontalAlign;
import org.openl.studio.projects.model.tables.RawTableTextRun;
import org.openl.studio.projects.model.tables.RawTableUsageKind;
import org.openl.studio.projects.model.tables.RawTableValueType;
import org.openl.studio.projects.model.tables.RawTableVerticalAlign;
import org.openl.studio.projects.model.tables.RawTableView;
import org.openl.studio.projects.service.tables.MarkdownTables;
import org.openl.studio.projects.service.tables.TableModules;
import org.openl.studio.projects.service.tables.format.StyledGrid;
import org.openl.studio.projects.service.tables.format.TableRegionLayout;
import org.openl.studio.projects.service.tables.format.TableRegions;
import org.openl.util.StringUtils;

/**
 * Reads any table in raw format as a 2D matrix with explicit merge information.
 * <p>
 * This reader works with any table type (Data, Test, Spreadsheet, etc.) without interpreting or parsing
 * the table structure. It preserves the exact layout including merged cells through colspan/rowspan values.
 * <p>
 * Implementation uses {@code TableModel} from TableEditor component to properly handle:
 * <ul>
 *   <li>Row and column spans (merged cells with colspan/rowspan)
 *   <li>Cell content extraction with formula evaluation
 *   <li>Proper table dimensions (height/width)
 *   <li>All table types (works consistently across different table implementations)
 * </ul>
 * <p>
 * The resulting {@code RawTableView} contains:
 * <ul>
 *   <li>A 2D matrix ({@code source}) of {@code RawTableCell} objects
 *   <li>Each cell with explicit colspan/rowspan for merged regions
 *   <li>Covered cells marked with {@code covered=true} to indicate they're masked by another cell's span
 *   <li>No type information or validation - purely structural
 * </ul>
 *
 * @author Vladyslav Pikus
 */
@Component
public class RawTableReader extends TableReader<RawTableView, RawTableView.Builder> {

    /** Picks the editor a cell asks for, the way the Editor picks it. */
    private static final CellEditorSelector EDITOR_SELECTOR = new CellEditorSelector();

    public RawTableReader() {
        super(RawTableView::builder);
    }

    @Override
    protected void initialize(RawTableView.Builder builder, IOpenLTable openLTable) {
        initialize(builder, openLTable, RawTableRead.builder().build());
    }

    /**
     * Read a window of a table in raw format, with what the read asks to report besides the values of the cells:
     * the Excel style of each cell and the roles of the cells, what the compiler knows about each cell.
     * <p>
     * The window is the {@code maxRows} rows starting at {@code startRow}, so a caller can page through a
     * large table in slices — read a chunk, edit it through the table actions API, then read the next chunk.
     * Rows outside the window are cropped while building the grid model, so they are never materialised.
     * <p>
     * Cell addresses stay absolute, so a sliced cell keeps the same address it has in the whole table.
     * {@link RawTableView#totalRows} reports the full row count whenever the window omits rows. The matrix is
     * empty when {@code startRow} is past the last row.
     * <p>
     * A read with the styles names each style its cells use once, and reports the roles of the cells of the whole
     * table, its groups and the pieces of its header, which every window of its rows shares, laid out once for each
     * compilation of the table. A cell whose value is of another type than its region names its own type.
     * <p>
     * A Markdown file keeps no formatting, so a read with the styles reports a table of a Markdown module in the
     * OpenL table style, as a table formatted on save is styled. The style is not written into the file.
     *
     * @param openLTable the table to read
     * @param read       the window of rows to read, and what to report besides the values of the cells
     * @return the raw table view
     */
    public RawTableView read(IOpenLTable openLTable, RawTableRead read) {
        RawTableView.Builder builder = RawTableView.builder();
        initialize(builder, openLTable, read);
        return builder.build();
    }

    /**
     * Reads areas of a sheet as matrices, with their Excel styles.
     *
     * <p>Used where the sheet belongs to a workbook of no project, such as a version of a conflicted file or a side
     * of a comparison, so the cells carry nothing a compilation knows of them. The sheet is prepared once for every
     * area read from it.
     *
     * @return reads the cells of an area of the sheet, row by row, and the styles they name
     */
    public Function<CellRangeAddress, RawTableCells> cellsOf(Sheet sheet) {
        var grid = XlsSheetGridModel.of(sheet);
        return area -> readCells(new GridTable(area.getFirstRow(),
                area.getFirstColumn(),
                area.getLastRow(),
                area.getLastColumn(),
                grid));
    }

    /** Reads the cells of an area of a sheet of no project as a matrix, with their Excel styles. */
    private RawTableCells readCells(IGridTable gridTable) {
        var metaInfoReader = EmptyMetaInfoReader.getInstance();
        var tableModel = TableModel.initializeTableModel(gridTable, TableWindow.EVERY_ROW, metaInfoReader);
        var styled = new Styled(null);
        var source = tableModel == null ? List.<List<RawTableCell>>of()
                : convertTableModelToMatrix(tableModel, metaInfoReader,
                        RawTableRead.builder().withStyles(true).build(), styled);
        return new RawTableCells(source, styled.styles.styles());
    }

    /** The table's meta info, or an empty one when the table carries none. */
    static MetaInfoReader metaInfoReaderOf(IOpenLTable openLTable) {
        var metaInfoReader = openLTable.getSyntaxNode().getMetaInfoReader();
        return metaInfoReader == null ? EmptyMetaInfoReader.getInstance() : metaInfoReader;
    }

    private void initialize(RawTableView.Builder builder, IOpenLTable openLTable, RawTableRead read) {
        super.initialize(builder, openLTable);
        builder.pos(openLTable.getUriParser().getRange());
        var metaInfoReader = metaInfoReaderOf(openLTable);
        var fullHeight = openLTable.getGridTable().getHeight();
        var styled = read.withStyles() ? styledOf(openLTable) : null;
        var drawn = drawnOf(openLTable, styled);
        // Crop from startRow first; TableModel then caps maxRows rows from the slice top. Both act on the grid
        // region, so rows outside the window are never materialised and cell addresses stay absolute.
        var window = read.cutMerges()
                ? TableWindow.exact(drawn, read.startRow(), read.maxRows())
                : TableWindow.of(drawn, read.startRow(), read.maxRows());
        var gridTable = window.slice(drawn);
        var tableModel = gridTable == null ? null
                : TableModel.initializeTableModel(gridTable, window.rows(), metaInfoReader);

        List<List<RawTableCell>> source = tableModel == null ? List.of()
                : convertTableModelToMatrix(tableModel, metaInfoReader, read, styled);
        builder.source(source);
        if (styled != null) {
            builder.styles(styled.styles.styles());
            Optional.ofNullable(styled.layout).map(Layout::regions).ifPresent(regions -> builder
                    .regions(regions.regions())
                    // A table without groups sends none, rather than a group of no lines.
                    .groups(RawTableGroups.NONE.equals(regions.groups()) ? null : regions.groups())
                    .signature(regions.signature()));
        }
        builder.headerHeight(headerHeightOf(openLTable));
        // Report the full height whenever the window omits rows (a non-zero offset or a top cap).
        if (window.partial(fullHeight)) {
            builder.totalRows(fullHeight);
        }
    }

    /** What a read with the styles reports besides the values of the cells, for a table of a project. */
    private static Styled styledOf(IOpenLTable openLTable) {
        var regions = TableRegionLayout.regionsOf(openLTable);
        var region = openLTable.getGridTable().getRegion();
        return new Styled(regions == null ? null : new Layout(regions, region.getTop(), region.getLeft()));
    }

    /**
     * The table as a read draws it. A read with the styles draws a table of a Markdown module, whose file keeps no
     * formatting, in the OpenL table style, as if the table were formatted; any other table is drawn as its file
     * formats it.
     */
    private static IGridTable drawnOf(IOpenLTable openLTable, @Nullable Styled styled) {
        var table = openLTable.getGridTable();
        return Optional.ofNullable(styled)
                .map(read -> read.layout)
                .filter(layout -> MarkdownTables.isMarkdown(openLTable))
                .map(layout -> StyledGrid.of(table, layout.regions()))
                .orElse(table);
    }

    /** What a read with the styles reports besides the values of the cells, gathered as the cells are read. */
    @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
    private static final class Styled {

        /** The styles the cells name. */
        private final RawTableStyleDictionary styles = new RawTableStyleDictionary();

        /** The roles of the cells of the table, or {@code null} for a table that has none. */
        private final @Nullable Layout layout;

        /** The number of the style of a cell. */
        @Nullable
        Integer styleOf(CellModel cellModel) {
            return styles.numberOf(RawTableReader.styleOf(cellModel));
        }
    }

    /**
     * The roles of the cells of a table, and where the table stands on its sheet.
     *
     * @param regions the roles of the cells, in table coordinates
     * @param top     the row of the sheet the table starts at
     * @param left    the column of the sheet the table starts at
     */
    private record Layout(TableRegions regions, int top, int left) {

        /** The type of the value of a cell of the sheet, when it differs from the type of its region. */
        @Nullable
        RawTableValueType typeAt(ICell cell) {
            return regions.typeAt(cell.getAbsoluteRow() - top, cell.getAbsoluteColumn() - left);
        }
    }

    /**
     * How many rows at the top of the table its header takes.
     *
     * <p>The engine keeps a business view of every table it knows — the same table without its header line, its
     * properties section and, in a decision table, the service rows. What that view leaves out at the top is
     * what a screen hiding the header leaves out, so the two agree without the screen knowing any table's shape.
     *
     * <p>A table with no business view of its own — one the engine could not bind, or one whose whole body is
     * its header — has nothing to hide, and the answer is 0.
     */
    private static int headerHeightOf(IOpenLTable openLTable) {
        var business = openLTable.getGridTable(IXlsTableNames.VIEW_BUSINESS);
        var whole = openLTable.getGridTable();
        if (business == null || business == whole) {
            return 0;
        }
        return Math.max(0, whole.getHeight() - business.getHeight());
    }

    /**
     * Convert TableModel to raw 2D matrix representation with explicit span information.
     * <p>
     * Processing:
     * <ul>
     *   <li>Iterates through all cells in the TableModel
     *   <li>Extracts colspan/rowspan for each cell from CellModel
     *   <li>Retrieves cell values using the provided cellValueReader function
     *   <li>Marks cells that are covered by other cells' spans with RawTableCell.COVERED_CELL
     *   <li>Creates RawTableCell objects with explicit colspan/rowspan for origin cells
     * </ul>
     * <p>
     * Covered cells (those within a merged region but not the origin cell) are marked with
     * {@code RawTableCell.COVERED_CELL} to indicate they should be skipped during processing.
     * <p>
     * Each cell reports the borders it has itself; a line two cells share may be reported by both of them, and a
     * screen draws the wider one.
     *
     * @param tableModel The TableModel containing cell layout and span information
     * @param styled     what a read with the styles reports besides the values, or {@code null} for the values alone
     * @return 2D list of RawTableCell objects representing the table matrix
     */
    private List<List<RawTableCell>> convertTableModelToMatrix(TableModel tableModel, MetaInfoReader metaInfoReader,
            RawTableRead read, @Nullable Styled styled) {
        var context = new CellReading(read, metaInfoReader, new CellValueReader(metaInfoReader), styled);
        var matrix = new ArrayList<List<RawTableCell>>();

        var cells = tableModel.getCells();
        var height = tableModel.getHeight();
        int width = height > 0 ? cells[0].length : 0;

        // Track which cells have already been covered as merged cells
        var coveredCells = new CoveredCells(height, width);

        for (var row = 0; row < height; row++) {
            var rowCells = new ArrayList<RawTableCell>();
            for (var col = 0; col < width; col++) {
                // A cell inside a merged region that is not the one it starts at carries nothing of its own.
                if (coveredCells.holds(row, col)) {
                    rowCells.add(RawTableCell.COVERED_CELL);
                    continue;
                }
                var cellModel = (CellModel) cells[row][col];
                // Only a cell at an edge of the window can be the part of a merged cell the window cuts
                var atEdge = row == 0 || row + cellModel.getRowspan() >= height;
                rowCells.add(readCellAt(tableModel, cellModel, atEdge, context));
                coveredCells.mark(row, col, cellModel);
            }
            matrix.add(rowCells);
        }
        return matrix;
    }

    /**
     * What a read reports of each cell, and the readers it takes it with.
     *
     * @param styled what a read with the styles reports besides the values, or {@code null} for the values alone
     */
    private record CellReading(RawTableRead read,
                               MetaInfoReader metaInfoReader,
                               CellValueReader cellValueReader,
                               @Nullable Styled styled) {
    }

    /**
     * One cell of the window. A cell at an edge of the window may be the part of a merged cell the window cuts: it
     * holds what the first cell of the merged cell holds.
     */
    private RawTableCell readCellAt(TableModel tableModel, CellModel cellModel, boolean atEdge, CellReading context) {
        var cell = tableModel.getGridTable().getCell(cellModel.getColumn(), cellModel.getRow());
        var cut = context.read().cutMerges() && atEdge ? cutMergeOf(cell, cellModel) : null;
        if (cut == null) {
            return readCell(cell, cell, null, cellModel, context);
        }
        var holder = tableModel.getGridTable().getGrid().getCell(cut.getLeft(), cut.getTop());
        return readCell(cell, holder, areaOf(cut), cellModel, context);
    }

    /**
     * The merged cell a window cuts at the given cell, or {@code null} for a cell the window holds whole, merged or
     * not.
     */
    private static @Nullable IGridRegion cutMergeOf(ICell cell, CellModel cellModel) {
        var merged = cell.getRegion();
        if (merged == null || cellModel.getRowspan() == GridRegionUtils.height(merged)
                && cellModel.getColspan() == GridRegionUtils.width(merged)) {
            return null;
        }
        return merged;
    }

    /** The area of a merged cell in A1 notation, such as {@code B4:B299}. */
    private static String areaOf(IGridRegion merged) {
        return XlsUtil.xlsCellPresentation(merged.getLeft(), merged.getTop()) + AGrid.RANGE_SEPARATOR
                + XlsUtil.xlsCellPresentation(merged.getRight(), merged.getBottom());
    }

    /**
     * One cell as the API reports it: what it holds, what it was written with, and how far it reaches.
     *
     * <p>The part of a merged cell a window cuts stands at the place of {@code cell}, holds what {@code holder}, the
     * first cell of the merged cell, holds, and names the whole {@code mergedArea}.
     */
    private RawTableCell readCell(ICell cell, ICell holder, @Nullable String mergedArea, CellModel cellModel,
            CellReading context) {
        var read = context.read();
        var metaInfoReader = context.metaInfoReader();
        var styled = context.styled();
        // A cell carries both what it computes and what it was written with, so a screen showing formulas
        // chooses between them without asking for the table again.
        var formula = holder.getFormula();
        var value = context.cellValueReader().apply(holder);
        var builder = RawTableCell.builder()
                // Cell address in A1 notation, matching the address reported by compilation messages
                .cell(cell.getUri())
                .value(value)
                .formula(StringUtils.isBlank(formula) ? null : "=" + formula)
                .comment(commentOf(holder))
                .colspan(cellModel.getColspan())
                .rowspan(cellModel.getRowspan())
                .mergedArea(mergedArea)
                .metaInfo(read.withMetaInfo()
                        ? metaInfoOf(holder, value, metaInfoReader, read.modules(), read.messages())
                        : null);
        if (styled != null) {
            builder.style(styled.styleOf(cellModel))
                    .runs(runsOf(holder, styled.styles))
                    .type(styled.layout == null ? null : styled.layout.typeAt(holder));
        }
        return builder.build();
    }

    /**
     * The pieces of the cell text formatted with fonts of their own, each named by where it ends in the text, or
     * {@code null} when the text takes the cell font.
     *
     * <p>The text is the value of the cell, which leaves out the spaces the workbook writes around it. So the pieces
     * are counted from the first character of the value, and a piece of those spaces alone is left out.
     */
    private static @Nullable List<RawTableTextRun> runsOf(ICell cell, RawTableStyleDictionary styles) {
        var runs = cell.getTextRuns();
        if (runs.isEmpty()) {
            return null;
        }
        var written = runs.stream().map(TextRun::text).collect(Collectors.joining());
        var value = StringUtils.trim(written);
        var start = written.indexOf(value);
        var pieces = new ArrayList<RawTableTextRun>(runs.size());
        var end = 0;
        var from = 0;
        for (var run : runs) {
            end += run.text().length();
            var to = Math.clamp((long) end - start, 0, value.length());
            if (to > from) {
                pieces.add(new RawTableTextRun(to, styles.numberOf(fontOf(run))));
                from = to;
            }
        }
        return pieces.isEmpty() ? null : pieces;
    }

    /** The font of a run, or {@code null} when the run takes the font of the cell. */
    private static @Nullable RawTableCellStyle fontOf(TextRun run) {
        return Optional.ofNullable(run.font())
                .map(font -> RawTableStyles.font(RawTableCellStyle.builder(), font).build())
                .orElse(null);
    }

    /** The note a reader left on the cell in Excel, which a screen marks the cell by. */
    private static @Nullable String commentOf(ICell cell) {
        var comment = cell.getComment();
        return comment == null ? null : StringUtils.trimToNull(comment.getText());
    }

    /**
     * What the compiler knows about the cell, or {@code null} when it knows nothing worth reporting.
     *
     * <p>The pieces of text the compiler resolved are reported as ranges over the text a screen shows for the
     * cell, each with the table it refers to — by the identifier the Tables API addresses a table by, not the
     * location the engine knows it at. That text is the cell's own text, except for a cell answered as an array:
     * a screen shows its elements separated by commas alone.
     */
    private static @Nullable RawTableCellMetaInfo metaInfoOf(ICell cell, @Nullable Object value,
            MetaInfoReader metaInfoReader, TableModules modules, MessageKeys messages) {
        var metaInfo = metaInfoReader.getMetaInfo(cell.getAbsoluteRow(), cell.getAbsoluteColumn());
        if (metaInfo == null) {
            return null;
        }
        var dataType = metaInfo.getDataType();
        var editor = EDITOR_SELECTOR.selectEditor(cell, metaInfo);
        var reported = RawTableCellMetaInfo.builder()
                .usages(shownUsages(usagesOf(cell, metaInfo, modules, messages), cell, value))
                .type(dataType == null ? null : dataType.getDisplayName(INamedThing.SHORT))
                .returnCell(metaInfo.isReturnCell() ? Boolean.TRUE : null)
                .editor(editor == null ? null : editor.editor())
                .build();
        return reported.isEmpty() ? null : reported;
    }

    /** The pieces placed over the text a screen shows for the cell, which differs for a cell answered as an array. */
    private static List<RawTableCellUsage> shownUsages(List<RawTableCellUsage> usages, ICell cell,
            @Nullable Object value) {
        var array = value != null && value.getClass().isArray() && !usages.isEmpty();
        return array ? ArrayCellUsages.placed(usages, cell.getStringValue(), value) : usages;
    }

    /**
     * The pieces of the cell's text the compiler resolved, in the order they appear.
     *
     * <p>A text in quotes is reported only as the key of a message: for sure when a call of {@code msg} gives it as
     * its key, as a possible one when it only equals a key. A text cell is a possible key as a whole.
     */
    private static List<RawTableCellUsage> usagesOf(ICell cell, CellMetaInfo metaInfo, TableModules modules,
            MessageKeys messages) {
        var usedNodes = metaInfo.getUsedNodes();
        if (usedNodes == null) {
            return textCellKey(cell, metaInfo, messages);
        }
        return usedNodes.stream()
                .map(node -> node instanceof StringLiteralUsage literal ? keyUsageOf(literal, messages)
                        : usageOf(node, modules))
                .filter(Objects::nonNull)
                .toList();
    }

    /** The usage of a text in quotes, or {@code null} when it is no key, nor could be one. */
    private static @Nullable RawTableCellUsage keyUsageOf(StringLiteralUsage literal, MessageKeys messages) {
        var key = literal.getValue();
        var text = messages.defaultTextOf(key);
        if (messages.isCallKey(literal.getSyntaxNode())) {
            return keyUsage(literal.getStart(), literal.getEnd(), key, text, null, messages);
        }
        return text == null ? null : keyUsage(literal.getStart(), literal.getEnd(), key, text, Boolean.TRUE, messages);
    }

    /** The whole text of a cell holding text, not an expression, when it equals a key of the messages. */
    private static List<RawTableCellUsage> textCellKey(ICell cell, CellMetaInfo metaInfo, MessageKeys messages) {
        var type = metaInfo.getDataType();
        var value = cell.getFormula() == null ? cell.getStringValue() : null;
        if (type == null || type.getInstanceClass() != String.class || value == null || value.isBlank()) {
            return List.of();
        }
        var key = value.strip();
        var text = messages.defaultTextOf(key);
        if (text == null) {
            return List.of();
        }
        var start = value.indexOf(key);
        return List.of(keyUsage(start, start + key.length(), key, text, Boolean.TRUE, messages));
    }

    /**
     * A key of the messages, told with its default text, which leads to the project its texts are written in. A key
     * no file of the workspace writes, such as one a library of the project gives, is told as such and leads nowhere.
     *
     * @param text the default text of the key, {@code null} when it has none
     * @param soft {@code true} when the text only may be the key, {@code null} when a call of {@code msg} gives it
     */
    private static RawTableCellUsage keyUsage(int start, int end, String key, @Nullable String text,
            @Nullable Boolean soft, MessageKeys messages) {
        var origin = messages.originOf(key);
        var external = origin instanceof MessageKeys.Origin.External;
        var source = external ? " (from an external resource)" : "";
        String told;
        if (text == null) {
            told = key + " is not in the default localization file";
        } else if (soft == null) {
            told = key + " = " + text + source;
        } else {
            told = "May be the localization key \"" + key + "\": " + text + source;
        }
        return RawTableCellUsage.builder()
                .start(start)
                .end(end)
                .description(told)
                .messageKey(external ? null : key)
                .projectId(origin instanceof MessageKeys.Origin.Dependency(var projectId) ? projectId : null)
                .kind(RawTableUsageKind.MESSAGE)
                .soft(soft)
                .build();
    }

    /**
     * A piece the compiler resolved to a rule, a type, a field, a key of a record of a data table or anything else
     * but a text in quotes.
     */
    private static RawTableCellUsage usageOf(NodeUsage node, TableModules modules) {
        var where = modules.locationOf(node.getUri());
        return RawTableCellUsage.builder()
                .start(node.getStart())
                .end(node.getEnd())
                .description(node.getDescription())
                // Named only where a module holds the table. The table the engine built to choose
                // between the versions of an overloaded rule sits in no workbook, and is opened
                // through the module it is reached from. A word naming no table is told what it
                // means and offered no way in.
                .tableId(where == null ? null : modules.tableIdOf(node.getUri()))
                // A key of a record leads to the cell that holds it, the other usages to the table as a whole.
                .cell(where != null && node instanceof DataKeyUsage key ? key.getCell() : null)
                .module(where == null ? null : where.module())
                .projectId(where == null ? null : where.projectId())
                .kind(RawTableUsageKind.of(node.getNodeType()))
                .build();
    }

    /** The cell's Excel style, or {@code null} when every attribute is at its default. */
    private static @Nullable RawTableCellStyle styleOf(CellModel cm) {
        var style = RawTableCellStyle.builder()
                .background(RawTableStyles.hex(cm.getRgbBackground(), RawTableStyles.WHITE))
                .align(horizontalAlign(cm.getHalign()))
                .valign(verticalAlign(cm.getValign()))
                .indent(positive(cm.getIndent()))
                .border(borderOf(cm));
        Optional.ofNullable(cm.getFont()).ifPresent(font -> RawTableStyles.font(style, font));
        var read = style.build();
        return read.isEmpty() ? null : read;
    }

    /** The value when positive, or {@code null} otherwise. */
    private static @Nullable Integer positive(int value) {
        return value > 0 ? value : null;
    }

    /** The horizontal alignment mapped to the API enum, or {@code null} for the default (left). */
    private static @Nullable RawTableHorizontalAlign horizontalAlign(@Nullable String halign) {
        if (halign == null) {
            return null;
        }
        return switch (halign) {
            case "right" -> RawTableHorizontalAlign.RIGHT;
            case "center" -> RawTableHorizontalAlign.CENTER;
            case "justify" -> RawTableHorizontalAlign.JUSTIFY;
            default -> null;
        };
    }

    /** The vertical alignment mapped to the API enum, or {@code null} for the default (bottom). */
    private static @Nullable RawTableVerticalAlign verticalAlign(@Nullable String valign) {
        if (valign == null) {
            return null;
        }
        return switch (valign) {
            case "center" -> RawTableVerticalAlign.CENTER;
            case "top" -> RawTableVerticalAlign.TOP;
            default -> null;
        };
    }

    /** The cell's borders per side, or {@code null} when the cell has no border on any side. */
    private static @Nullable RawTableCellBorder borderOf(CellModel cm) {
        var sides = cm.getBorderStyle();
        if (sides == null) {
            return null;
        }
        var border = RawTableCellBorder.builder()
                .top(borderSide(sides, ICellStyle.TOP))
                .right(borderSide(sides, ICellStyle.RIGHT))
                .bottom(borderSide(sides, ICellStyle.BOTTOM))
                .left(borderSide(sides, ICellStyle.LEFT))
                .build();
        return border.isEmpty() ? null : border;
    }

    /** One border side, or {@code null} when that side has no border. */
    private static @Nullable RawTableCellBorderSide borderSide(BorderStyle[] sides, int side) {
        return side >= sides.length ? null : RawTableStyles.borderSide(sides[side]);
    }

}
