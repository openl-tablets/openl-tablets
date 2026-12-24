package org.openl.rules.calc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.Stack;
import java.util.function.Predicate;

import lombok.Getter;
import org.apache.commons.collections4.BidiMap;
import org.apache.commons.collections4.bidimap.DualHashBidiMap;
import org.apache.commons.collections4.bidimap.UnmodifiableBidiMap;
import org.apache.commons.collections4.map.LinkedMap;
import org.jspecify.annotations.Nullable;

import org.openl.base.INamedThing;
import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundMethodNode;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.BindHelper;
import org.openl.binding.impl.NodeType;
import org.openl.binding.impl.NodeUsage;
import org.openl.binding.impl.SimpleNodeUsage;
import org.openl.binding.impl.cast.IOneElementArrayCast;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.component.ComponentOpenClass;
import org.openl.engine.OpenLManager;
import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.binding.RuleRowHelper;
import org.openl.rules.calc.element.SpreadsheetCell;
import org.openl.rules.calc.element.SpreadsheetCellField;
import org.openl.rules.calc.element.SpreadsheetCellType;
import org.openl.rules.calc.element.SpreadsheetExpressionMarker;
import org.openl.rules.calc.element.SpreadsheetRangeField;
import org.openl.rules.calc.element.SpreadsheetStructureBuilderHolder;
import org.openl.rules.calc.result.ArrayResultBuilder;
import org.openl.rules.calc.result.IResultBuilder;
import org.openl.rules.calc.result.ScalarResultBuilder;
import org.openl.rules.constants.ConstantOpenField;
import org.openl.rules.convertor.String2DataConvertorFactory;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.CellMetaInfo;
import org.openl.rules.lang.xls.types.meta.SpreadsheetMetaInfoReader;
import org.openl.rules.table.CompositeGrid;
import org.openl.rules.table.GridRegion;
import org.openl.rules.table.ICell;
import org.openl.rules.table.ILogicalTable;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.source.impl.SubTextSourceCodeModule;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.impl.ISyntaxConstants;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.syntax.impl.Tokenizer;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethodHeader;
import org.openl.types.NullOpenClass;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.impl.OpenMethodHeader;
import org.openl.types.impl.ThisField;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.JavaKeywordUtils;
import org.openl.util.MessageUtils;
import org.openl.util.OpenClassUtils;
import org.openl.util.ParserUtils;
import org.openl.util.StringUtils;
import org.openl.util.text.AbsolutePosition;
import org.openl.util.text.LocationUtils;
import org.openl.util.text.TextInterval;

public class SpreadsheetStructureBuilder {

    private static final String NAMELESS_ROW = "The row has no step name, so it is not calculated.";
    private static final String CANNOT_PARSE_HEADER = "Cannot parse header.";

    private static final SpreadsheetHeaderDefinition[] EMPTY_SPREADSHEET_HEADER_DEFINITION_ARRAY = new SpreadsheetHeaderDefinition[0];

    public static final String DOLLAR_SIGN = "$";

    private IBindingContext spreadsheetBindingContext;

    private final IOpenMethodHeader spreadsheetHeader;

    private final XlsModuleOpenClass xlsModuleOpenClass;

    @Getter
    private final SpreadsheetStructureBuilderHolder spreadsheetStructureBuilderHolder = new SpreadsheetStructureBuilderHolder(
            this);

    public static final ThreadLocal<Stack<Set<SpreadsheetCell>>> preventCellsLoopingOnThis = new ThreadLocal<>();

    /**
     * The cells whose formulas are being compiled now, the one compiled last at the end: a formula that reads a cell
     * further down the table compiles that cell before its turn.
     */
    private final Deque<SpreadsheetCell> formulasInCompilation = new ArrayDeque<>();

    /**
     * The fields that can read a step of this spreadsheet for an array element without the cell, with the formula of
     * each, until the cells are extracted.
     */
    private final List<StandIn> standIns = new ArrayList<>();

    /**
     * tableSyntaxNode of the spreadsheet
     **/
    private final TableSyntaxNode tableSyntaxNode;

    @Getter
    private final ILogicalTable tableBody;

    public SpreadsheetStructureBuilder(TableSyntaxNode tableSyntaxNode, IBindingContext bindingContext,
                                       IOpenMethodHeader spreadsheetHeader,
                                       XlsModuleOpenClass xlsModuleOpenClass) {
        this.tableSyntaxNode = tableSyntaxNode;
        this.tableBody = Objects.requireNonNull(tableSyntaxNode.getTableBody(), "The spreadsheet table has no body");
        this.bindingContext = bindingContext;
        this.spreadsheetHeader = spreadsheetHeader;
        this.xlsModuleOpenClass = xlsModuleOpenClass;
        this.rowHeaders = new LinkedMap<>();
        this.columnHeaders = new LinkedMap<>();
        this.rowDescriptions = new DualHashBidiMap<>();
        this.columnDescriptions = new DualHashBidiMap<>();
        addHeaders();
    }

    /**
     * binding context for indicating execution mode
     **/
    private final IBindingContext bindingContext;
    private final Map<Integer, IBindingContext> rowContexts = new HashMap<>();
    private final Map<Integer, SpreadsheetOpenClass> colComponentOpenClasses = new HashMap<>();
    private final Map<Integer, Map<Integer, SpreadsheetContext>> spreadsheetResultContexts = new HashMap<>();

    private final Map<Integer, SpreadsheetHeaderDefinition> rowHeaders;
    private final Map<Integer, SpreadsheetHeaderDefinition> columnHeaders;

    private final BidiMap<Integer, Integer> rowDescriptions;
    private final BidiMap<Integer, Integer> columnDescriptions;

    // Mappings from physical to logical indices (built after headers are parsed)
    private Map<Integer, Integer> physicalToLogicalRow;
    private Map<Integer, Integer> physicalToLogicalColumn;
    private Integer[] logicalToPhysicalRow;
    private Integer[] logicalToPhysicalColumn;

    /**
     * The header of the step or the column whose value the Spreadsheet returns: the one named {@code RETURN}, or else
     * the last step.
     *
     * <p>A Spreadsheet that returns {@code SpreadsheetResult} and names no {@code RETURN} returns every step, and has
     * no such header. Neither has a Spreadsheet none of whose steps has a name.
     *
     * <p>It is {@code null} for a Spreadsheet that returns every step or names no step.
     */
    @Getter
    private SpreadsheetHeaderDefinition returnHeaderDefinition;
    private SpreadsheetCell[][] cells;

    /**
     * Whether the value of each cell is extracted, in its turn or before it, by logical row and column.
     */
    private boolean[][] extracted;

    private final List<SyntaxNodeException> onDemandErrors = new ArrayList<>();
    private final Collection<OpenLMessage> onDemandMessages = new LinkedHashSet<>();

    private volatile boolean cellsExtracted;

    /**
     * Extract cell values from the source spreadsheet table.
     *
     * @return cells of spreadsheet with its values
     */
    public SpreadsheetCell[][] getCells() {
        if (!cellsExtracted) {
            synchronized (this) {
                if (!cellsExtracted) {
                    try {
                        extractCellValues();
                        extractCellDescriptions();
                    } finally {
                        cellsExtracted = true;
                        decideStandIns();
                        reportOnDemandDiagnostics();
                    }
                }
            }
        }
        return cells;
    }

    /**
     * Add to {@link SpreadsheetOpenClass} fields that are represented by spreadsheet cells.
     *
     * @param spreadsheetType open class of the spreadsheet
     */
    public void addCellFields(SpreadsheetOpenClass spreadsheetType, boolean autoType) {

        // create cells according to the logical size (excluding description rows/columns)
        var logicalHeight = this.rowHeaders.size();
        var logicalWidth = this.columnHeaders.size();
        cells = new SpreadsheetCell[logicalHeight][logicalWidth];
        extracted = new boolean[logicalHeight][logicalWidth];

        // create the binding context for the spreadsheet level
        spreadsheetBindingContext = new SpreadsheetContext(bindingContext, spreadsheetType, xlsModuleOpenClass);

        // Build mappings between physical and logical indices
        logicalToPhysicalRow = this.rowHeaders.keySet().toArray(new Integer[0]);
        logicalToPhysicalColumn = this.columnHeaders.keySet().toArray(new Integer[0]);
        physicalToLogicalRow = new HashMap<>();
        physicalToLogicalColumn = new HashMap<>();
        for (var logical = 0; logical < logicalHeight; logical++) {
            physicalToLogicalRow.put(logicalToPhysicalRow[logical], logical);
        }
        for (var logical = 0; logical < logicalWidth; logical++) {
            physicalToLogicalColumn.put(logicalToPhysicalColumn[logical], logical);
        }

        for (var logicalRow = 0; logicalRow < logicalHeight; logicalRow++) {
            var physicalRow = logicalToPhysicalRow[logicalRow];
            for (var logicalCol = 0; logicalCol < logicalWidth; logicalCol++) {
                var physicalCol = logicalToPhysicalColumn[logicalCol];
                // build spreadsheet cell using physical indices to read from table,
                // but store logical indices in the cell
                var spreadsheetCell = buildCell(physicalRow, physicalCol, logicalRow, logicalCol, autoType);

                // init cells array with logical indices
                cells[logicalRow][logicalCol] = spreadsheetCell;

                // create and add field of the cell to the spreadsheetType
                addSpreadsheetFields(spreadsheetType, physicalRow, physicalCol);
            }
        }
    }

    private void extractCellValues() {
        // Guard against empty cells array (no valid headers)
        if (cells.length == 0) {
            return;
        }
        // Iterate over logical indices since cells[][] uses logical indexing
        for (var logicalRow = 0; logicalRow < cells.length; logicalRow++) {
            var physicalRow = logicalToPhysicalRow[logicalRow];
            var rowBindingContext = getRowContext(physicalRow);

            for (var logicalCol = 0; logicalCol < cells[0].length; logicalCol++) {
                var physicalCol = logicalToPhysicalColumn[logicalCol];
                if (!extracted[logicalRow][logicalCol]) {
                    extractCellValue(rowBindingContext, logicalRow, logicalCol, physicalRow, physicalCol);
                }
            }
        }
    }

    private void extractCellDescriptions() {
        // Guard against empty cells array (no valid headers)
        if (cells.length == 0) {
            return;
        }
        // cells[][] now uses logical indexing, so this method works correctly
        for (var logicalRow = 0; logicalRow < cells.length; logicalRow++) {
            for (var logicalCol = 0; logicalCol < cells[0].length; logicalCol++) {
                // cells[i][j] can be null if the cell is empty, meta info is not working in this case
                if (cells[logicalRow][logicalCol] == null) {
                    var physicalRow = logicalToPhysicalRow[logicalRow];
                    var physicalCol = logicalToPhysicalColumn[logicalCol];
                    var sourceCell = tableBody.getCell(physicalCol + 1, physicalRow + 1);
                    cells[logicalRow][logicalCol] = new SpreadsheetCell(logicalRow, logicalCol, sourceCell, SpreadsheetCellType.DESCRIPTION);
                }
            }
        }
    }

    public IOpenClass makeType(SpreadsheetCell cell) {
        if (cell.getType() == null) {
            Stack<Set<SpreadsheetCell>> stack = preventCellsLoopingOnThis.get();
            var f = stack == null;
            try {
                if (f) {
                    stack = new Stack<>();
                    preventCellsLoopingOnThis.set(stack);
                }
                Set<SpreadsheetCell> cellInProgressSet;
                if (stack.isEmpty()) {
                    cellInProgressSet = new HashSet<>();
                    stack.push(cellInProgressSet);
                } else {
                    cellInProgressSet = stack.peek();
                }
                if (!cellInProgressSet.contains(cell)) {
                    try {
                        cellInProgressSet.add(cell);
                        // SpreadsheetCell stores logical indices
                        var logicalRow = cell.getRowIndex();
                        var logicalCol = cell.getColumnIndex();
                        // Convert to physical indices for table access
                        var physicalRow = logicalToPhysicalRow[logicalRow];
                        var physicalCol = logicalToPhysicalColumn[logicalCol];
                        var rowContext = getRowContext(physicalRow);
                        extractCellValueOnDemand(rowContext, logicalRow, logicalCol, physicalRow, physicalCol);
                    } finally {
                        cellInProgressSet.remove(cell);
                    }
                } else {
                    return JavaOpenClass.OBJECT;
                }
            } finally {
                if (f) {
                    preventCellsLoopingOnThis.remove();
                }
            }
        }
        return cell.getType();
    }

    /**
     * Compiles a single cell requested by an expression of another table.
     *
     * <p>Such a request arrives while the other table is still choosing how to bind its own expression. Everything
     * reported during that attempt is dropped as soon as another way of binding succeeds. Errors and warnings of the
     * cell are therefore kept aside and reported when this spreadsheet compiles its own cells.
     */
    private void extractCellValueOnDemand(IBindingContext rowBindingContext,
                                          int logicalRow,
                                          int logicalCol,
                                          int physicalRow,
                                          int physicalCol) {
        if (cellsExtracted) {
            // this spreadsheet has already reported its own cells, so there is no later moment to report at
            extractCellValue(rowBindingContext, logicalRow, logicalCol, physicalRow, physicalCol);
            return;
        }
        spreadsheetBindingContext.pushErrors();
        spreadsheetBindingContext.pushMessages();
        try {
            extractCellValue(rowBindingContext, logicalRow, logicalCol, physicalRow, physicalCol);
        } finally {
            onDemandErrors.addAll(spreadsheetBindingContext.popErrors());
            onDemandMessages.addAll(spreadsheetBindingContext.popMessages());
        }
    }

    /**
     * Reports errors and warnings kept aside by {@link #extractCellValueOnDemand} and forgets them.
     */
    private void reportOnDemandDiagnostics() {
        if (onDemandErrors.isEmpty() && onDemandMessages.isEmpty()) {
            return;
        }
        onDemandErrors.forEach(spreadsheetBindingContext::addError);
        onDemandErrors.clear();
        spreadsheetBindingContext.addMessages(onDemandMessages);
        onDemandMessages.clear();
    }

    private void extractCellValue(IBindingContext rowBindingContext, int logicalRow, int logicalCol, int physicalRow, int physicalCol) {
        var spreadsheetCell = cells[logicalRow][logicalCol];

        var cell = tableBody.getCell(physicalCol + 1, physicalRow + 1);
        var source = new CellSourceCodeModule(cell, tableBody);
        var code = source.getCode();

        String name = getSpreadsheetCellFieldName(columnHeaders.get(physicalCol).getDefinitionName(),
                rowHeaders.get(physicalRow).getDefinitionName());

        var type = spreadsheetCell.getType();

        if (StringUtils.isBlank(code)) {
            spreadsheetCell.setValue(type.nullObject());
        } else if (SpreadsheetExpressionMarker.isFormula(code)) {
            extractFormulaValue(spreadsheetCell, source, name, rowBindingContext, physicalRow, physicalCol);
        } else if (spreadsheetCell.isConstantCell()) {
            try {
                var openField = rowBindingContext.findVar(ISyntaxConstants.THIS_NAMESPACE, code, true);
                var constOpenField = (ConstantOpenField) openField;
                spreadsheetCell.setValue(constOpenField.getValue());
            } catch (Exception e) {
                var message = "Cannot parse cell value.";
                spreadsheetBindingContext.addError(SyntaxNodeExceptionUtils.createError(message, e, null, source));
            }
        } else {
            extractValue(spreadsheetCell, cell, source, rowBindingContext, physicalRow, physicalCol);
        }
        extracted[logicalRow][logicalCol] = true;
    }

    /**
     * Compiles the formula of a cell into a method, and sets the type of the cell from it when the cell has no type.
     */
    private void extractFormulaValue(SpreadsheetCell spreadsheetCell,
                                     CellSourceCodeModule source,
                                     String name,
                                     IBindingContext rowBindingContext,
                                     int physicalRow,
                                     int physicalCol) {
        var code = source.getCode();
        var type = spreadsheetCell.getType();
        var end = 0;
        if (code.startsWith(SpreadsheetExpressionMarker.OPEN_CURLY_BRACKET.getSymbol())) {
            end = -1;
        }

        var srcCode = new SubTextSourceCodeModule(source, 1, end);
        var signature = spreadsheetHeader.getSignature();
        var declaringClass = spreadsheetHeader.getDeclaringClass();
        var header = new OpenMethodHeader(name, type, signature, declaringClass);
        var columnBindingContext = getColumnContext(physicalCol, physicalRow, rowBindingContext);
        var openl = columnBindingContext.getOpenL();
        formulasInCompilation.addLast(spreadsheetCell);
        // columnBindingContext - is never null
        try {
            CompositeMethod method;
            if (header.getType() == null) {
                method = OpenLManager.makeMethodWithUnknownType(openl,
                        srcCode,
                        name,
                        signature,
                        declaringClass,
                        columnBindingContext);
                spreadsheetCell.setType(method.getType() != null ? method.getType() : NullOpenClass.the);
            } else {
                method = OpenLManager.makeMethod(openl, srcCode, header, columnBindingContext);
            }
            spreadsheetCell.setValue(method);
            // Validate literal expressions against domain type
            if (type instanceof DomainOpenClass) {
                var bodyNode = method.getMethodBodyBoundNode();
                if (bodyNode != null && bodyNode.getChildren() != null) {
                    for (var child : bodyNode.getChildren()) {
                        BindHelper.validateDomainValue(child, type, columnBindingContext);
                    }
                }
            }
        } catch (Exception | LinkageError e) {
            spreadsheetCell.setType(NullOpenClass.the);
            var message = "Cannot parse cell value '%s' to the necessary type.".formatted(code);
            spreadsheetBindingContext.addError(SyntaxNodeExceptionUtils
                    .createError(message, e, LocationUtils.createTextInterval(code), source));
        } finally {
            formulasInCompilation.removeLast();
        }
    }

    /**
     * A field that can read a step for an array element without the cell, and the formula with the operator.
     */
    private record StandIn(ElementOrStepField field, SpreadsheetCell formula) {
    }

    /**
     * Lets a field of the formula being compiled now read its step for an array element that has no cell of the same
     * name, when the step can stand in for that cell.
     *
     * <p>It can when only this spreadsheet has a cell of that name, the step fits the type of the cell, and the step
     * and every cell it reads, directly or through other cells, come before the formula in the table. Such a step
     * never reads the formula, so reading it never calculates the formula again.
     *
     * <p>The answer depends on the formulas of the other cells, so it is given once all cells of the spreadsheet are
     * compiled. It is the same whichever table compiles the formula first.
     *
     * @param resultType the only type of spreadsheet results that has a cell of that name
     * @return {@code false} when the step cannot stand in for the cell whatever the other cells are
     */
    boolean standInForElements(ElementOrStepField field, IOpenClass resultType) {
        var formula = formulasInCompilation.peekLast();
        if (formula == null || !isBefore(field.getStep().getCell(), formula) || !resultType.getName()
                .equals(Spreadsheet.SPREADSHEETRESULT_TYPE_PREFIX + spreadsheetHeader.getName())) {
            return false;
        }
        var standIn = new StandIn(field, formula);
        if (cellsExtracted) {
            decide(standIn, new HashMap<>());
        } else {
            standIns.add(standIn);
        }
        return true;
    }

    private void decideStandIns() {
        var cellsRead = new HashMap<SpreadsheetCell, @Nullable List<SpreadsheetCell>>();
        standIns.forEach(standIn -> decide(standIn, cellsRead));
        standIns.clear();
    }

    /**
     * @param cellsRead the cells each formula reads, shared by the decisions of one spreadsheet
     */
    private void decide(StandIn standIn, Map<SpreadsheetCell, @Nullable List<SpreadsheetCell>> cellsRead) {
        var field = standIn.field();
        var step = field.getStep();
        if (readsOnlyCellsBefore(step.getCell(), standIn.formula(), cellsRead)
                && field.getType().isAssignableFrom(step.getType())) {
            field.standIn();
        }
    }

    /**
     * Tells whether the cell and every cell it reads come before the formula and are compiled, none of them being
     * compiled now. A formula that uses the spreadsheet itself as a value, which the check cannot follow, makes the
     * answer {@code false}.
     */
    private boolean readsOnlyCellsBefore(SpreadsheetCell start,
                                         SpreadsheetCell formula,
                                         Map<SpreadsheetCell, @Nullable List<SpreadsheetCell>> cellsRead) {
        var seen = new HashSet<SpreadsheetCell>();
        seen.add(start);
        var cellsToCheck = new ArrayDeque<SpreadsheetCell>();
        cellsToCheck.push(start);
        while (!cellsToCheck.isEmpty()) {
            var cell = cellsToCheck.pop();
            if (!isBefore(cell, formula) || !extracted[cell.getRowIndex()][cell.getColumnIndex()]
                    || formulasInCompilation.contains(cell)) {
                return false;
            }
            var readCells = cellsRead.computeIfAbsent(cell, this::cellsReadBy);
            if (readCells == null) {
                return false;
            }
            readCells.stream().filter(seen::add).forEach(cellsToCheck::push);
        }
        return true;
    }

    private static boolean isBefore(SpreadsheetCell cell, SpreadsheetCell other) {
        return cell.getRowIndex() < other.getRowIndex()
                || cell.getRowIndex() == other.getRowIndex() && cell.getColumnIndex() < other.getColumnIndex();
    }

    /**
     * Returns the cells of this spreadsheet the formula of the cell reads, or {@code null} when the formula uses the
     * spreadsheet itself as a value, as {@code this} not followed by a cell, so it can read any cell.
     */
    private @Nullable List<SpreadsheetCell> cellsReadBy(SpreadsheetCell cell) {
        if (!(cell.getMethod() instanceof CompositeMethod method)) {
            return List.of();
        }
        var fields = method.getDependencies().getFieldsMap();
        if (usesThisAsValue(fields)) {
            return null;
        }
        return fields.values().stream().map(this::cellsOf).flatMap(List::stream).toList();
    }

    /**
     * Tells whether a formula uses the spreadsheet itself as a value. {@code this.$Step} does not: it reads the step,
     * which is a dependency of its own.
     */
    private static boolean usesThisAsValue(Map<IBoundNode, IOpenField> fields) {
        return fields.entrySet()
                .stream()
                .filter(dependency -> isThis(dependency.getValue()))
                .anyMatch(dependency -> fields.keySet()
                        .stream()
                        .noneMatch(node -> dependency.getKey().equals(node.getTargetNode())));
    }

    private static boolean isThis(IOpenField field) {
        return field instanceof ComponentOpenClass.ThisField || field instanceof ThisField;
    }

    /**
     * Returns the cells a field of this spreadsheet reads: the cell of a step, the cells of a range, or the step an
     * element without the cell reads.
     */
    private List<SpreadsheetCell> cellsOf(IOpenField field) {
        return switch (field) {
            case SpreadsheetCellField cellField -> List.of(cellField.getCell());
            case SpreadsheetRangeField range -> Arrays
                    .stream(cells, range.getStartRowIndex(), range.getEndRowIndex() + 1)
                    .flatMap(row -> Arrays.stream(row, range.getStartColumnIndex(), range.getEndColumnIndex() + 1))
                    .toList();
            case ElementOrStepField step -> List.of(step.getStep().getCell());
            default -> List.of();
        };
    }

    /**
     * Parses the value of a cell to the type of the cell.
     */
    private void extractValue(SpreadsheetCell spreadsheetCell,
                              ICell cell,
                              CellSourceCodeModule source,
                              IBindingContext rowBindingContext,
                              int physicalRow,
                              int physicalCol) {
        var code = source.getCode();
        var type = spreadsheetCell.getType();
        Class<?> instanceClass = type.getInstanceClass();
        if (instanceClass == null) {
            String message = MessageUtils.getTypeDefinedErrorMessage(type.getName());
            spreadsheetBindingContext.addError(SyntaxNodeExceptionUtils.createError(message, source));
        }

        try {
            var columnBindingContext = getColumnContext(physicalCol, physicalRow, rowBindingContext);
            Object result = null;
            if (String.class == instanceClass) {
                result = String2DataConvertorFactory.parse(instanceClass, code, columnBindingContext);
            } else {
                if (cell.hasNativeType()) {
                    result = RuleRowHelper.loadNativeValue(cell, type);
                }
                if (result == null) {
                    result = String2DataConvertorFactory.parse(instanceClass, code, columnBindingContext);
                }
            }

            var openCast = columnBindingContext.getCast(JavaOpenClass.getOpenClass(instanceClass), type);
            spreadsheetCell.setValue(openCast.convert(result));
        } catch (Exception t) {
            var message = "Cannot parse cell value '%s' to the necessary type.".formatted(code);
            spreadsheetBindingContext.addError(SyntaxNodeExceptionUtils.createError(message, t, null, source));
        }
    }

    /**
     * Creates a field from the spreadsheet cell and add it to the spreadsheetType
     *
     * @param physicalRow physical row index (in the source table)
     * @param physicalCol physical column index (in the source table)
     */
    private void addSpreadsheetFields(SpreadsheetOpenClass spreadsheetType, int physicalRow, int physicalCol) {
        var columnHeader = this.columnHeaders.get(physicalCol);
        var rowHeader = this.rowHeaders.get(physicalRow);

        if (columnHeader == null || rowHeader == null) {
            return;
        }

        var oneColumnSpreadsheet = columnHeaders.values().stream().filter(Objects::nonNull).limit(2).count() == 1;
        var oneRowSpreadsheet = rowHeaders.values().stream().filter(Objects::nonNull).limit(2).count() == 1;

        var columnDefinition = columnHeader.getDefinition();
        var rowDefinition = rowHeader.getDefinition();

        // get column name from the column definition
        var columnName = columnDefinition.getName().getIdentifier();

        // get row name from the row definition
        var rowName = rowDefinition.getName().getIdentifier();

        // Convert physical indices to logical indices for accessing cells array
        var logicalRow = physicalToLogicalRow.get(physicalRow);
        var logicalCol = physicalToLogicalColumn.get(physicalCol);
        var spreadsheetCell = cells[logicalRow][logicalCol];
        // create spreadsheet cell field
        createSpreadsheetCellField(spreadsheetType, spreadsheetCell, columnName, rowName);

        if (oneColumnSpreadsheet) {
            // add simplified field name
            createSpreadsheetCellField(spreadsheetType, spreadsheetCell, null, rowName);
        } else if (oneRowSpreadsheet) {
            // add simplified field name
            createSpreadsheetCellField(spreadsheetType, spreadsheetCell, columnName, null);
        }
    }

    /**
     * Gets the name of the spreadsheet cell field. <br>
     * Is represented as {@link #DOLLAR_SIGN}columnName{@link #DOLLAR_SIGN} rowName, e.g. $Value$Final
     *
     * @param columnName name of cell column
     * @param rowName    name of the row column
     * @return {@link #DOLLAR_SIGN}columnName{@link #DOLLAR_SIGN}rowName, e.g. $Value$Final
     */
    public static String getSpreadsheetCellFieldName(String columnName, String rowName) {
        return (DOLLAR_SIGN + columnName + DOLLAR_SIGN + rowName).intern();
    }

    private SpreadsheetCell buildCell(int physicalRow, int physicalCol, int logicalRow, int logicalCol, boolean autoType) {
        var sourceCell = tableBody.getCell(physicalCol + 1, physicalRow + 1);

        var cellCode = sourceCell.getStringValue();

        IOpenField openField = null;

        var columnHeader = columnHeaders.get(physicalCol);
        var rowHeader = rowHeaders.get(physicalRow);
        SpreadsheetCellType spreadsheetCellType;
        if (cellCode == null || cellCode.isEmpty() || columnHeader == null || rowHeader == null) {
            spreadsheetCellType = SpreadsheetCellType.EMPTY;
        } else if (SpreadsheetExpressionMarker.isFormula(cellCode)) {
            spreadsheetCellType = SpreadsheetCellType.METHOD;
        } else {
            spreadsheetCellType = SpreadsheetCellType.VALUE;
            openField = RuleRowHelper.findConstantField(spreadsheetBindingContext, cellCode);
            if (openField != null) {
                spreadsheetCellType = SpreadsheetCellType.CONSTANT;
            }
        }

        ICell sourceCellForExecutionMode = spreadsheetBindingContext.isExecutionMode() ? null : sourceCell;
        // Store logical indices in SpreadsheetCell for consistent indexing with results array
        var spreadsheetCell =
                new SpreadsheetCell(logicalRow, logicalCol, sourceCellForExecutionMode, spreadsheetCellType);

        IOpenClass cellType;
        if (openField != null) {
            cellType = openField.getType();
        } else if (columnHeader != null && columnHeader.getType() != null) {
            cellType = columnHeader.getType();
        } else if (rowHeader != null && rowHeader.getType() != null) {
            cellType = rowHeader.getType();
        } else {
            cellType = deriveCellType(sourceCell, cellCode, autoType);
        }
        spreadsheetCell.setType(cellType);

        return spreadsheetCell;
    }

    /**
     * Derives the type of a cell whose headers have no type. A value that cannot be parsed as a number gives the
     * {@code String} type.
     */
    private static IOpenClass deriveCellType(ICell sourceCell, String cellCode, boolean autoType) {
        IOpenClass cellType;
        // Try to derive cell type as double.
        //
        try {
            // Try to parse cell value.
            // If parse process will be finished with success then return
            // double type else string type.
            //
            if (autoType) {
                if (SpreadsheetExpressionMarker.isFormula(cellCode)) {
                    cellType = null;
                } else if (cellCode != null) {
                    var objectValue = sourceCell.getObjectValue();
                    if (objectValue instanceof String) {
                        String2DataConvertorFactory.getConvertor(Double.class).parse(cellCode, null);
                        cellType = JavaOpenClass.getOpenClass(Double.class);
                    } else {
                        cellType = JavaOpenClass.getOpenClass(objectValue.getClass());
                    }
                } else {
                    cellType = NullOpenClass.the;
                }
            } else {
                if (!SpreadsheetExpressionMarker.isFormula(cellCode)) {
                    String2DataConvertorFactory.getConvertor(Double.class).parse(cellCode, null);
                }
                cellType = JavaOpenClass.getOpenClass(Double.class);
            }
        } catch (Exception t) {
            cellType = JavaOpenClass.getOpenClass(String.class);
        }
        return cellType;
    }

    private IBindingContext getRowContext(int rowIndex) {
        var rowContext = rowContexts.get(rowIndex);

        if (rowContext == null) {
            rowContext = makeRowContext(rowIndex);
            rowContexts.put(rowIndex, rowContext);
        }

        return rowContext;
    }

    private SpreadsheetContext getColumnContext(int columnIndex, int rowIndex, IBindingContext
            rowBindingContext) {
        Map<Integer, SpreadsheetContext> contexts = spreadsheetResultContexts.computeIfAbsent(columnIndex,
                e -> new HashMap<>());
        return contexts.computeIfAbsent(rowIndex, e -> makeSpreadsheetResultContext(columnIndex, rowBindingContext));
    }

    private SpreadsheetContext makeSpreadsheetResultContext(int columnIndex, IBindingContext rowBindingContext) {
        var columnOpenClass = colComponentOpenClasses.computeIfAbsent(columnIndex,
                e -> makeColumnComponentOpenClass(columnIndex));
        return new SpreadsheetContext(rowBindingContext, columnOpenClass, xlsModuleOpenClass);
    }

    private SpreadsheetOpenClass makeColumnComponentOpenClass(int physicalColumnIndex) {
        // create name for the column open class
        var columnOpenClassName = spreadsheetHeader.getName() + "ColType" + physicalColumnIndex;

        var columnOpenClass = new SpreadsheetOpenClass(columnOpenClassName, bindingContext.getOpenL());

        // Iterate over logical row indices
        for (var logicalRow = 0; logicalRow < cells.length; logicalRow++) {
            // Convert logical to physical to get header from map
            var physicalRow = logicalToPhysicalRow[logicalRow];
            var headerDefinition = rowHeaders.get(physicalRow);
            // Convert physical column to logical for cells access
            var logicalCol = physicalToLogicalColumn.get(physicalColumnIndex);
            proc(logicalRow, columnOpenClass, logicalCol, headerDefinition);
        }
        return columnOpenClass;
    }

    private IBindingContext makeRowContext(int physicalRowIndex) {

        /* create name for the row open class */
        var rowOpenClassName = spreadsheetHeader.getName() + "RowType" + physicalRowIndex;

        // create row open class for current row
        var rowOpenClass = new SpreadsheetOpenClass(rowOpenClassName, bindingContext.getOpenL());

        // get the width of the whole spreadsheet (logical width)
        // Guard against empty cells array (no valid headers)
        int width = cells.length > 0 ? cells[0].length : 0;

        // Convert physical row to logical for cells access
        var logicalRow = physicalToLogicalRow.get(physicalRowIndex);

        // create for each column in row its field
        for (var logicalCol = 0; logicalCol < width; logicalCol++) {
            // Convert logical to physical to get header from map
            var physicalCol = logicalToPhysicalColumn[logicalCol];
            var columnHeader = columnHeaders.get(physicalCol);

            proc(logicalRow, rowOpenClass, logicalCol, columnHeader);
        }

        /* create row binding context */
        return new SpreadsheetContext(spreadsheetBindingContext, rowOpenClass, xlsModuleOpenClass);
    }

    private void proc(int rowIndex,
                      ComponentOpenClass rowOpenClass,
                      int columnIndex,
                      SpreadsheetHeaderDefinition columnHeader) {
        if (columnHeader == null) {
            return;
        }

        var cell = cells[rowIndex][columnIndex];

        var fieldName = columnHeader.getDefinition().getName().getIdentifier();
        createSpreadsheetCellField(rowOpenClass, cell, fieldName, null);
    }

    private void createSpreadsheetCellField(ComponentOpenClass rowOpenClass,
                                            SpreadsheetCell cell,
                                            String columnName, String rowName) {
        var structureBuilderContainer = getSpreadsheetStructureBuilderHolder();
        SpreadsheetCellField field;
        if (cell.getSpreadsheetCellType() == SpreadsheetCellType.METHOD) {
            field = new SpreadsheetCellField(structureBuilderContainer,
                    rowOpenClass,
                    columnName,
                    rowName,
                    cell
            );
        } else {
            field = new SpreadsheetCellField.ConstSpreadsheetCellField(structureBuilderContainer,
                    rowOpenClass,
                    columnName,
                    rowName,
                    cell);
        }
        rowOpenClass.addField(field);
    }

    public String[] getRowNamesForResultModel() {
        return getNamesForResultModel(rowHeaders);
    }

    public String[] getColumnNamesForResultModel() {
        return getNamesForResultModel(columnHeaders);
    }

    private String[] getNamesForResultModel(Map<Integer, SpreadsheetHeaderDefinition> headers) {
        final var rowsWithAsteriskCount = headers.values().stream()
                .filter(Objects::nonNull)
                .filter(e -> e.getDefinition().isAsteriskPresented())
                .count();
        String[] ret;
        if (rowsWithAsteriskCount > 0) {
            ret = buildArrayForHeaders(headers.values().toArray(EMPTY_SPREADSHEET_HEADER_DEFINITION_ARRAY), e -> e.getDefinition().isAsteriskPresented());
        } else {
            ret = buildArrayForHeaders(headers.values().toArray(EMPTY_SPREADSHEET_HEADER_DEFINITION_ARRAY), e -> !e.getDefinition().isTildePresented());
        }
        for (var i = 0; i < ret.length; i++) {
            // A row or a column left out of the result model has no name
            if (ret[i] != null) {
                ret[i] = JavaKeywordUtils.toJavaIdentifier(ret[i]).intern();
            }
        }
        return ret;
    }

    public String[] getRowNames() {
        return buildArrayForHeaders(rowHeaders.values().toArray(EMPTY_SPREADSHEET_HEADER_DEFINITION_ARRAY), e -> true);
    }

    public String[] getColumnNames() {
        return buildArrayForHeaders(columnHeaders.values().toArray(EMPTY_SPREADSHEET_HEADER_DEFINITION_ARRAY), e -> true);
    }

    private String[] buildArrayForHeaders(SpreadsheetHeaderDefinition[] headers,
                                          Predicate<SpreadsheetHeaderDefinition> predicate) {

        var size = headers.length;
        String[] ret = new String[size];
        for (var i = 0; i < size; i++) {
            if (headers[i] != null && predicate.test(headers[i])) {
                ret[i] = headers[i].getDefinitionName();
            }
        }
        return ret;
    }

    private void addHeaders() {
        var height = tableBody.getHeight() - 1;
        var width = tableBody.getWidth() - 1;
        var registered = new HashSet<String>();
        var descriptionRows = parseHeaders(true, height, registered);
        // First we parse headers and then descriptions, because descriptions need to be validated by headers
        var rowNames = new HashMap<String, Integer>();
        rowHeaders.values().forEach(e -> rowNames.put(e.getDefinitionName(), e.getRow()));
        var rowNamesForDescription = new HashSet<String>();
        descriptionRows.forEach(e -> parseDescription(e, true, rowNames, rowNamesForDescription));

        var descriptionColumns = parseHeaders(false, width, registered);
        // First we parse headers and then descriptions, because descriptions need to be validated by headers
        var columnNames = new HashMap<String, Integer>();
        columnHeaders.values().forEach(e -> columnNames.put(e.getDefinitionName(), e.getColumn()));
        var columnNamesForDescription = new HashSet<String>();
        descriptionColumns.forEach(e -> parseDescription(e, false, columnNames, columnNamesForDescription));

        var spreadsheetHeaderType = spreadsheetHeader.getType();

        if (returnHeaderDefinition == null) {
            if (bindingContext.findType(SpreadsheetResult.class.getSimpleName()).equals(spreadsheetHeaderType)) {
                // No RETURN and SpreadsheetResult is in the return
                return;
            }
            // No RETURN, so the last row is returned: the row with the max key
            returnHeaderDefinition = rowHeaders.keySet()
                    .stream()
                    .max(Integer::compareTo)
                    .map(rowHeaders::get)
                    .orElse(null);
            if (returnHeaderDefinition == null) {
                // No step has a name, so there is no step to return: reported when the result is built
                return;
            }
        }

        //  Spreadsheet auto type is disabled and no type is defined in the cell name like  RowName:Double,
        //  or there is no Java array in the return method signature
        if (Boolean.FALSE.equals(tableSyntaxNode.getTableProperties().getAutoType())
                && returnHeaderDefinition.getType() == null
                || isNotArray(spreadsheetHeaderType) && hasOnlyOneEmptyCell(returnHeaderDefinition)) {
            returnHeaderDefinition.setType(spreadsheetHeaderType);
        }
    }

    private static boolean isNotArray(IOpenClass type) {
        var aggregateInfo = type.getAggregateInfo();
        return aggregateInfo == null || aggregateInfo.getComponentType(type) == null;
    }

    /**
     * Parses the headers of the rows or of the columns.
     *
     * <p>A blank name makes no header, and neither does a caption of the steps: such a row or column is not a step.
     *
     * @return the indexes of the description rows or columns, which are parsed after the headers
     */
    private List<Integer> parseHeaders(boolean row, int count, Set<String> registered) {
        var descriptions = new ArrayList<Integer>();
        for (var index = 0; index < count; index++) {
            var cell = row ? tableBody.getCell(0, index + 1) : tableBody.getCell(index + 1, 0);
            var value = cell.getStringValue();
            if (StringUtils.isBlank(value)) {
                if (row && !bindingContext.isExecutionMode()) {
                    warnIfNamelessRowHasValues(index);
                }
            } else if (!(row && isCaption(tableBody, cell))) {
                if (value.trim().startsWith("//")) {
                    descriptions.add(index);
                } else {
                    parseHeader(cell, index, row, registered);
                }
            }
        }
        return descriptions;
    }

    /**
     * Warns about a row that holds values but has no step name. Such a row is not calculated, so neither a formula nor
     * a RETURN can use its values. A comment, which starts with {@code //}, is no value. The warning points at the first
     * value of the row.
     */
    private void warnIfNamelessRowHasValues(int index) {
        for (var column = 1; column < tableBody.getWidth(); column++) {
            var cell = tableBody.getCell(column, index + 1);
            var value = cell.getStringValue();
            if (!ParserUtils.isBlankOrCommented(value)) {
                var node = new IdentifierNode(null, null, value, new CellSourceCodeModule(cell, tableBody));
                bindingContext.addMessage(OpenLMessagesUtils.newWarnMessage(NAMELESS_ROW, node));
                return;
            }
        }
    }

    /**
     * Checks whether a step name is a caption of the steps that follow it.
     *
     * <p>A name merged to the right over every column that has a title is a caption. A caption is drawn with the table
     * but holds no value: it is neither a step, nor a field of the result, nor a name a formula can refer to.
     *
     * <p>A name merged over only some of the titled columns stays a step, and its cells to the right are its values.
     * Columns without a title are no part of the Spreadsheet: a name need not cover them, and a name merged over them
     * alone stays a step.
     *
     * @param body the body of the Spreadsheet, the titles of its columns in its first row
     * @param name the cell of the first column that names a step
     * @return {@code true} when the name is a caption
     */
    private static boolean isCaption(ILogicalTable body, ICell name) {
        var titles = body.getSource();
        var width = name.getWidth();
        var column = titles.getCell(0, 0).getWidth();
        var coversTitled = false;
        var leavesTitled = false;
        while (column < titles.getWidth() && !leavesTitled) {
            var title = titles.getCell(column, 0);
            var titled = StringUtils.isNotBlank(title.getStringValue());
            coversTitled |= titled && column < width;
            leavesTitled = titled && column >= width;
            column += title.getWidth();
        }
        return coversTitled && !leavesTitled;
    }

    private void parseDescription(int index, boolean row, Map<String, Integer> names, Set<String> used) {
        ICell cell;
        Map<Integer, Integer> descriptions;
        if (row) {
            cell = tableBody.getCell(0, index + 1);
            descriptions = rowDescriptions;
        } else {
            cell = tableBody.getCell(index + 1, 0);
            descriptions = columnDescriptions;
        }
        var text = cell.getStringValue();
        if (text != null && text.trim().startsWith("//")) {
            var value = text.trim().substring(2).trim();
            var kind = row ? "row" : "column";
            // A description is reported on its own cell
            var node = new IdentifierNode(null, null, text, new CellSourceCodeModule(cell, tableBody));
            var mappedRowIndex = names.get(value);
            if (mappedRowIndex != null) {
                if (used.contains(value)) {
                    bindingContext.addMessage(OpenLMessagesUtils.newWarnMessage(
                            "The description %s '%s' is already defined.".formatted(kind, value), node));
                } else {
                    used.add(value);
                    descriptions.put(index, mappedRowIndex);
                }
            } else {
                bindingContext.addMessage(OpenLMessagesUtils.newWarnMessage(
                        "The description %s '%s' does not correspond to any existing %s in the table.".formatted(kind,
                                text,
                                kind),
                        node));
            }
        }
    }

    private void parseHeader(ICell cell, int index, boolean row, Set<String> registered) {
        IdentifierNode[] nodes;
        var source = new CellSourceCodeModule(cell, tableBody);

        try {
            nodes = Tokenizer.tokenize(source, SpreadsheetSymbols.TYPE_DELIMITER.toString());
        } catch (OpenLCompilationException e) {
            bindingContext.addError(SyntaxNodeExceptionUtils.createError(CANNOT_PARSE_HEADER, source));
            return;
        }
        if (nodes.length == 0) {
            bindingContext.addError(SyntaxNodeExceptionUtils.createError(CANNOT_PARSE_HEADER, source));
            return;
        }
        if (nodes.length > 2) {
            bindingContext.addError(SyntaxNodeExceptionUtils.createError("Valid header format: name [: type].", nodes[2]));
            return;
        }

        var headerNameNode = nodes[0];
        var typeIdentifierNode = nodes.length == 1 ? null : nodes[1];
        var headerName = headerNameNode.getIdentifier();

        var endsWithAsterisk = headerName.endsWith(SpreadsheetSymbols.ASTERISK.toString());
        var endsWithTilde = headerName.endsWith(SpreadsheetSymbols.TILDE.toString());
        if (endsWithAsterisk || endsWithTilde) {
            headerName = StringUtils.trim(headerName.substring(0, headerName.length() - 1));
            var end = new AbsolutePosition(headerName.length());
            var location = new TextInterval(headerNameNode.getLocation().getStart(), end);
            headerNameNode = new IdentifierNode(headerNameNode.getType(), location, headerName, headerNameNode.getModule());
        }

        var parsed = new SymbolicTypeDefinition(headerNameNode, typeIdentifierNode, endsWithAsterisk, endsWithTilde);

        if (!registered.add(headerName)) {
            // Register error if the Step name was already registered for the Spreadsheet.
            bindingContext.addError(SyntaxNodeExceptionUtils.createError("The header '%s' is already defined.".formatted(headerName),
                    headerNameNode));
            return;
        }

        SpreadsheetHeaderDefinition header;
        if (row) {
            header = new SpreadsheetHeaderDefinition(parsed, index, -1);
            rowHeaders.put(index, header);
        } else {
            header = new SpreadsheetHeaderDefinition(parsed, -1, index);
            columnHeaders.put(index, header);
        }

        if (typeIdentifierNode != null) {
            var typeIdentifier = typeIdentifierNode.getOriginalText();
            var headerType = OpenLManager.makeType(bindingContext.getOpenL(), typeIdentifier, source, bindingContext);
            header.setType(headerType);
        }

        addMetaInfo(header, cell);

        if ("RETURN".equals(headerName)) {
            // If the Spreadsheet Step name is "RETURN" keyword
            returnHeaderDefinition = header;
        }
    }

    private void addMetaInfo(SpreadsheetHeaderDefinition headerDefinition, ICell cell) {
        if (!bindingContext.isExecutionMode() && tableSyntaxNode
                .getMetaInfoReader() instanceof SpreadsheetMetaInfoReader metaInfoReader) {
            var headerType = headerDefinition.getType();
            var symbolicTypeDefinition = headerDefinition.getDefinition();
            var typeIdentifierNode = symbolicTypeDefinition.getType();
            var nodeUsages = new ArrayList<NodeUsage>();
            if (headerDefinition.getDefinition().isAsteriskPresented()) {
                String s = JavaKeywordUtils.toJavaIdentifier(headerDefinition.getDefinitionName());
                if (org.apache.commons.lang3.StringUtils.isEmpty(s)) {
                    s = "Empty string";
                }
                var stringValue = cell.getStringValue();
                var d = stringValue.lastIndexOf(SpreadsheetSymbols.ASTERISK.toString());
                var nodeUsage = new SimpleNodeUsage(0, d, s, null, NodeType.OTHER);
                nodeUsages.add(nodeUsage);
            }
            if (headerType != null) {
                addTypeNodeUsage(nodeUsages, headerType, typeIdentifierNode);
            }
            if (!nodeUsages.isEmpty()) {
                var cellMetaInfo = new CellMetaInfo(JavaOpenClass.STRING, false, nodeUsages);
                metaInfoReader.addHeaderMetaInfo(cell.getAbsoluteRow(), cell.getAbsoluteColumn(), cellMetaInfo);
            }
        }
    }

    /**
     * Adds a link to the definition of the header type, or of its component type for an array type.
     */
    private void addTypeNodeUsage(List<NodeUsage> nodeUsages,
                                  IOpenClass headerType,
                                  IdentifierNode typeIdentifierNode) {
        var identifier = cutTypeIdentifier(typeIdentifierNode);
        if (identifier != null) {
            var type = headerType;
            while (type.getMetaInfo() == null && type.isArray()) {
                type = type.getComponentClass();
            }
            var typeMeta = type.getMetaInfo();
            if (typeMeta != null) {
                var nodeUsage = new SimpleNodeUsage(identifier,
                        typeMeta.getDisplayName(INamedThing.SHORT),
                        typeMeta.getSourceUrl(),
                        NodeType.DATATYPE);
                nodeUsages.add(nodeUsage);
            }
        }
    }

    /**
     * Cut a type identifier from a type identifier containing array symbols and whitespace.
     *
     * @param typeIdentifierNode identifier with additional info
     * @return cleaned type identifier
     */
    private IdentifierNode cutTypeIdentifier(IdentifierNode typeIdentifierNode) {
        var typeSource = Objects.requireNonNull(typeIdentifierNode.getModule(), "The type has no source module");
        try {
            IdentifierNode[] variableAndType = Tokenizer.tokenize(typeSource,
                    SpreadsheetSymbols.TYPE_DELIMITER.toString());
            if (variableAndType.length > 1) {
                IdentifierNode[] nodes = Tokenizer
                        .tokenize(typeSource, " []\n\r", variableAndType[1].getLocation());
                if (nodes.length > 0) {
                    return nodes[0];
                }
            }
        } catch (OpenLCompilationException e) {
            BindHelper.processError(CANNOT_PARSE_HEADER,
                    typeIdentifierNode, bindingContext);
        }

        return null;
    }

    private boolean hasOnlyOneEmptyCell(SpreadsheetHeaderDefinition headerDefinition) {
        var fromRow = 0;
        var toRow = tableBody.getHeight();

        var fromColumn = 0;
        var toColumn = tableBody.getWidth();

        if (headerDefinition.isRow()) {
            fromRow = headerDefinition.getRow();
            toRow = fromRow + 1;
        } else {
            fromColumn = headerDefinition.getColumn();
            toColumn = fromColumn + 1;
        }

        var nonEmptyCellsCount = 0;

        for (var columnIndex = fromColumn; columnIndex < toColumn; columnIndex++) {
            for (var rowIndex = fromRow; rowIndex < toRow; rowIndex++) {
                if (isNonEmptyValueCell(headerDefinition, columnIndex, rowIndex)) {
                    nonEmptyCellsCount += 1;
                    if (nonEmptyCellsCount > 1) {
                        return false;
                    }
                }
            }
        }
        return nonEmptyCellsCount == 1;
    }

    /**
     * Checks whether a cell of the header is under a header of the other direction, and has a value that is neither
     * blank nor a formula.
     */
    private boolean isNonEmptyValueCell(SpreadsheetHeaderDefinition headerDefinition, int columnIndex, int rowIndex) {
        if (headerDefinition.isRow() && columnHeaders.containsKey(columnIndex)
                || !headerDefinition.isRow() && rowHeaders.containsKey(rowIndex)) {
            var value = tableBody.getCell(columnIndex + 1, rowIndex + 1).getStringValue();
            var isFormula = SpreadsheetExpressionMarker.isFormula(value);
            return StringUtils.isNotBlank(value) && !isFormula;
        }
        return false;
    }

    public boolean isExistsReturnHeader() {
        return returnHeaderDefinition != null;
    }

    /**
     * The header of each step, by the row of the body it names.
     *
     * <p>The rows are counted under the titles of the columns, so the row under them is row 0. A row whose name is
     * empty, cannot be read, repeats another name or describes another row is not a step, and neither is a caption:
     * a row whose name is merged to the right over every column that has a title.
     *
     * @return the headers of the steps
     */
    public Map<Integer, SpreadsheetHeaderDefinition> getRowHeaders() {
        return Collections.unmodifiableMap(rowHeaders);
    }

    /**
     * The header of each column, by the column of the body it names.
     *
     * <p>The columns are counted after the column of the steps, so the column after it is column 0. A column whose
     * name is empty, cannot be read, repeats another name or describes another column is not among them.
     *
     * @return the headers of the columns
     */
    public Map<Integer, SpreadsheetHeaderDefinition> getColumnHeaders() {
        return Collections.unmodifiableMap(columnHeaders);
    }

    private static SpreadsheetResult toSpreadsheetResult(SpreadsheetResultCalculator calculator) {
        var spreadsheet = calculator.getSpreadsheet();
        return new SpreadsheetResult(calculator.getValues(),
                spreadsheet.getRowNames(),
                spreadsheet.getColumnNames(),
                spreadsheet.getRowNamesForResultModel(),
                spreadsheet.getColumnNamesForResultModel(),
                spreadsheet.getFieldsCoordinates());
    }

    public IResultBuilder buildResultBuilder(Spreadsheet spreadsheet,
                                             IBindingContext bindingContext) throws SyntaxNodeException {

        if (OpenClassUtils.isVoid(spreadsheet.getHeader().getType())) {
            // the cells are calculated, and nothing is returned
            return calculator -> {
                calculator.getValues();
                return null;
            };
        }

        IResultBuilder resultBuilder;

        if (!isExistsReturnHeader() && bindingContext
                .findType(SpreadsheetResult.class.getSimpleName())
                .equals(spreadsheet.getHeader().getType())) {
            resultBuilder = SpreadsheetStructureBuilder::toSpreadsheetResult;
        } else if (returnHeaderDefinition == null) {
            // No step has a name, so there is no step to return
            throw SyntaxNodeExceptionUtils.createError(
                    "There is no step to return: no step of the Spreadsheet has a name.",
                    tableSyntaxNode);
        } else {
            // real return type
            //
            resultBuilder = buildReturnCellsResultBuilder(spreadsheet, bindingContext);
        }
        return resultBuilder;
    }

    /**
     * Builds the result from the cells of the return header. The cells convertible to the return type are preferred
     * to the cells convertible to its component type, which are returned as an array.
     */
    private IResultBuilder buildReturnCellsResultBuilder(Spreadsheet spreadsheet,
                                                         IBindingContext bindingContext) throws SyntaxNodeException {
        List<SpreadsheetCell> returnSpreadsheetCells = new ArrayList<>();
        List<IOpenCast> casts = new ArrayList<>();
        var returnSpreadsheetCellsAsArray = new ArrayList<SpreadsheetCell>();
        var castsAsArray = new ArrayList<IOpenCast>();

        var type = spreadsheet.getType();
        var aggregateInfo = type.getAggregateInfo();
        var componentType = aggregateInfo.getComponentType(type);
        var asArray = false;

        var sprCells = getReturnHeaderCells(spreadsheet);

        var nonEmptySpreadsheetCells = new ArrayList<SpreadsheetCell>();
        for (SpreadsheetCell cell : sprCells) {
            if (cell != null && !cell.isEmpty()) {
                nonEmptySpreadsheetCells.add(cell);
                if (cell.getType() != null) {
                    var cast = bindingContext.getCast(cell.getType(), type);
                    addIfImplicitCast(cell, cast, returnSpreadsheetCells, casts);

                    if (returnSpreadsheetCells.isEmpty() && componentType != null) {
                        cast = bindingContext.getCast(cell.getType(), componentType);
                        addIfImplicitCast(cell, cast, returnSpreadsheetCellsAsArray, castsAsArray);
                    }
                }
            }
        }

        if (componentType != null && returnSpreadsheetCells.isEmpty()) {
            returnSpreadsheetCells = returnSpreadsheetCellsAsArray;
            returnHeaderDefinition.setType(componentType);
            casts = castsAsArray;
            asArray = true;
        } else {
            returnHeaderDefinition.setType(type);
        }

        return createResultBuilder(spreadsheet,
                type,
                returnSpreadsheetCells,
                casts,
                nonEmptySpreadsheetCells,
                asArray);
    }

    private List<SpreadsheetCell> getReturnHeaderCells(Spreadsheet spreadsheet) {
        var sprCells = new ArrayList<SpreadsheetCell>();
        var physicalIndex = returnHeaderDefinition.getRow();
        if (physicalIndex < 0) {
            // Return header is a column, convert physical to logical
            physicalIndex = returnHeaderDefinition.getColumn();
            var logicalCol = physicalToLogicalColumn.get(physicalIndex);
            for (var i = 0; i < spreadsheet.getCells().length; i++) {
                sprCells.add(spreadsheet.getCells()[i][logicalCol]);
            }
        } else {
            // Return header is a row, convert physical to logical
            var logicalRow = physicalToLogicalRow.get(physicalIndex);
            sprCells.addAll(Arrays.asList(spreadsheet.getCells()[logicalRow]));
        }
        return sprCells;
    }

    private static void addIfImplicitCast(SpreadsheetCell cell,
                                          IOpenCast cast,
                                          List<SpreadsheetCell> cells,
                                          List<IOpenCast> casts) {
        if (cast != null && cast.isImplicit() && !(cast instanceof IOneElementArrayCast)) {
            cells.add(cell);
            casts.add(cast);
        }
    }

    /**
     * Marks the return cells and creates the result builder for them.
     *
     * <p>When no cell is convertible to the return type, an error is thrown for the last non-empty cell of the return
     * header, or for the header itself when all its cells are empty. A last non-empty cell without a type gives no
     * result builder.
     */
    private IResultBuilder createResultBuilder(Spreadsheet spreadsheet,
                                               IOpenClass type,
                                               List<SpreadsheetCell> returnSpreadsheetCells,
                                               List<IOpenCast> casts,
                                               List<SpreadsheetCell> nonEmptySpreadsheetCells,
                                               boolean asArray) throws SyntaxNodeException {
        if (!returnSpreadsheetCells.isEmpty()) {
            markReturnCells(returnSpreadsheetCells, asArray);
        } else if (!nonEmptySpreadsheetCells.isEmpty()) {
            markReturnCells(nonEmptySpreadsheetCells, asArray);
        }

        if (returnSpreadsheetCells.isEmpty()) {
            var symbolicTypeDefinitionName = Optional.ofNullable(returnHeaderDefinition)
                    .map(SpreadsheetHeaderDefinition::getDefinition)
                    .map(SymbolicTypeDefinition::getName)
                    .orElse(null);
            if (!nonEmptySpreadsheetCells.isEmpty()) {
                var nonEmptySpreadsheetCell = nonEmptySpreadsheetCells.getLast();
                if (nonEmptySpreadsheetCell.getType() != null) {
                    throw SyntaxNodeExceptionUtils.createError(
                            "Cannot convert from '%s' to '%s'.".formatted(
                                    nonEmptySpreadsheetCell.getType().getName(),
                                    spreadsheet.getHeader().getType().getName()),
                            Optional.ofNullable(nonEmptySpreadsheetCell.getMethod())
                                    .filter(CompositeMethod.class::isInstance)
                                    .map(CompositeMethod.class::cast)
                                    .map(CompositeMethod::getMethodBodyBoundNode)
                                    .map(IBoundMethodNode::getSyntaxNode)
                                    .orElse(symbolicTypeDefinitionName));
                }
                return null;
            }
            throw SyntaxNodeExceptionUtils.createError("There is no return expression cell.",
                    symbolicTypeDefinitionName);
        }
        if (asArray) {
            return new ArrayResultBuilder(returnSpreadsheetCells.toArray(new SpreadsheetCell[0]),
                    casts.toArray(new IOpenCast[]{}),
                    type,
                    isCalculateAllCellsInSpreadsheet(spreadsheet));
        }
        return new ScalarResultBuilder(
                returnSpreadsheetCells.getLast(),
                casts.getLast(),
                isCalculateAllCellsInSpreadsheet(spreadsheet));
    }

    /**
     * Marks all the cells as return cells for an array result, or only the last cell otherwise.
     */
    private static void markReturnCells(List<SpreadsheetCell> cells, boolean asArray) {
        if (asArray) {
            for (SpreadsheetCell cell : cells) {
                cell.setReturnCell(true);
            }
        } else {
            var spreadsheetCell = cells.getLast();
            spreadsheetCell.setReturnCell(true);
        }
    }

    private boolean isCalculateAllCellsInSpreadsheet(Spreadsheet spreadsheet) {
        return !Boolean.FALSE.equals(spreadsheet.getMethodProperties().getCalculateAllCells());
    }

    public BidiMap<Integer, Integer> getRowOffsets() {
        return offsets(rowHeaders.keySet());
    }

    public BidiMap<Integer, Integer> getColumnOffsets() {
        return offsets(columnHeaders.keySet());
    }

    private static BidiMap<Integer, Integer> offsets(Collection<Integer> headerIndexes) {
        var offsets = new DualHashBidiMap<Integer, Integer>();
        for (Integer headerIndex : headerIndexes) {
            offsets.put(offsets.size(), headerIndex);
        }
        return offsets;
    }

    public BidiMap<Integer, Integer> getRowDescriptions() {
        return UnmodifiableBidiMap.unmodifiableBidiMap(rowDescriptions);
    }

    public BidiMap<Integer, Integer> getColumnDescriptions() {
        return UnmodifiableBidiMap.unmodifiableBidiMap(columnDescriptions);
    }

    /**
     * Keeps a spreadsheet diagnostic linked to the exact workbook cell range, including after table properties and
     * across table parts.
     */
    private static final class CellSourceCodeModule extends StringSourceCodeModule {

        private CellSourceCodeModule(ICell cell, ILogicalTable table) {
            super(cell.getStringValue(), getSourceUri(cell, table));
        }

        private static String getSourceUri(ICell cell, ILogicalTable table) {
            var grid = table.getSource().getGrid();
            var region = grid instanceof CompositeGrid ? cell.getRegion() : cell.getAbsoluteRegion();
            if (region == null) {
                region = new GridRegion(cell.getRow(), cell.getColumn(), cell.getRow(), cell.getColumn());
            }
            return grid.getRangeUri(region.getLeft(), region.getTop(), region.getRight(), region.getBottom());
        }
    }

}
