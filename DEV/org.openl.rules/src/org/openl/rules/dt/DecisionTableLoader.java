package org.openl.rules.dt;

import static org.openl.rules.dt.DecisionTableHelper.isLookup;
import static org.openl.rules.dt.DecisionTableHelper.isRulesTable;
import static org.openl.rules.dt.DecisionTableHelper.isSimple;
import static org.openl.rules.dt.DecisionTableHelper.isSmart;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;

import lombok.Getter;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.NonNull;

import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.impl.BindHelper;
import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.dt.DTScale.RowScale;
import org.openl.rules.dt.element.Action;
import org.openl.rules.dt.element.ActionType;
import org.openl.rules.dt.element.Condition;
import org.openl.rules.dt.element.RuleRow;
import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.meta.DecisionTableMetaInfoReader;
import org.openl.rules.table.GridTableUtils;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.rules.table.xls.XlsUrlParser;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.types.IOpenClass;
import org.openl.types.NullOpenClass;
import org.openl.util.ClassUtils;
import org.openl.util.ParserUtils;

/**
 * @author snshor
 */
public class DecisionTableLoader {

    /**
     * protected modified is for tests access.
     */
    static final String EMPTY_BODY = "Decision table must contain body section.";

    private static final String EXPRESSION_WITHOUT_HEADER = """
            The table ignores this column: it has an expression but no header. \
            Write a header, such as 'C1' or 'RET1', or remove the expression.""";

    private static final String UNTITLED_RETURN = """
            This column has no title, so the table returns its values instead of the values of the result column. \
            Write a title. If the column is the upper limit of a range, \
            merge the title of the range over both columns.""";

    private static final int MAX_COLUMNS_IN_DT = 100;

    private static final class TableStructure {
        private final List<IBaseCondition> conditions = new ArrayList<>();
        private final List<IBaseAction> actions = new ArrayList<>();
        private boolean hasReturnAction;
        private boolean hasCollectReturnAction;
        private boolean hasCollectReturnKeyAction;
        private String firstUsedReturnActionHeader;
        private RuleRow ruleRow;
        private DTInfo info;
        private int columnsNumber;
    }

    private RowScale getConditionScale(TableStructure tableStructure, String name) {
        if (DecisionTableHelper.isValidHConditionHeader(name.toUpperCase(Locale.ROOT))) {
            return tableStructure.info.getScale().getHScale();
        }
        return tableStructure.info.getScale().getVScale();
    }

    private void addRule(int row,
                         ILogicalTable table,
                         TableStructure tableStructure,
                         IBindingContext bindingContext) throws SyntaxNodeException {
        if (tableStructure.ruleRow != null) {
            throw SyntaxNodeExceptionUtils.createError("Only one rule row/column allowed.",
                    headerSource(table, row, bindingContext));
        }
        tableStructure.ruleRow = new RuleRow(row, table);
    }

    private static GridCellSourceCodeModule headerSource(ILogicalTable table, int row, IBindingContext bindingContext) {
        return new GridCellSourceCodeModule(table.getRow(row).getSource(),
                IDecisionTableConstants.INFO_COLUMN_INDEX,
                0,
                bindingContext);
    }

    /**
     * Reads the table in one direction.
     *
     * @return the empty titles of the first return columns of a SmartRules table
     */
    private List<ILogicalTable> loadAndBind(TableSyntaxNode tableSyntaxNode,
                                            DecisionTable decisionTable,
                                            OpenL openl,
                                            ModuleOpenClass module,
                                            boolean transpose,
                                            IBindingContext bindingContext) throws SyntaxNodeException {
        TableStructure tableStructure = loadTableStructure(tableSyntaxNode,
                decisionTable,
                transpose,
                (XlsModuleOpenClass) module,
                bindingContext);
        IBaseCondition[] conditionsArray = tableStructure.conditions.toArray(IBaseCondition.EMPTY);
        IBaseAction[] actionsArray = tableStructure.actions.toArray(IBaseAction.EMPTY);
        // The columns lose their titles in the binding in the execution mode.
        var emptyReturnTitles = DecisionTableHelper.isSmartDecisionTable(tableSyntaxNode)
                ? findEmptyReturnTitles(actionsArray)
                : List.<ILogicalTable>of();
        decisionTable.bindTable(conditionsArray,
                actionsArray,
                tableStructure.ruleRow,
                openl,
                module,
                bindingContext,
                tableStructure.columnsNumber);
        return emptyReturnTitles;
    }

    private enum Direction {
        UNKNOWN,
        TRANSPOSED,
        NORMAL
    }

    private boolean isLookupByHConditions(ILogicalTable tableBody, boolean isSmart) {
        int numberOfHCondition = DecisionTableHelper.getNumberOfHConditions(tableBody);
        int firstColumnHeight = tableBody.getSource().getCell(0, 0).getHeight();
        int firstColumnForHCondition = DecisionTableHelper
                .getFirstColumnForHCondition(tableBody, numberOfHCondition, firstColumnHeight, isSmart)
                .getLeft();
        if (firstColumnForHCondition > 0 && firstColumnHeight != tableBody.getSource()
                .getCell(firstColumnForHCondition, 0)
                .getHeight()) {
            final DecisionTableHelper.NumberOfColumnsUnderTitleCounter numberOfColumnsUnderTitleCounter = new DecisionTableHelper.NumberOfColumnsUnderTitleCounter(
                    tableBody,
                    firstColumnHeight);
            int i = firstColumnForHCondition;
            while (i < tableBody.getSource().getWidth()) {
                int c = numberOfColumnsUnderTitleCounter.get(i);
                if (c > 1) {
                    return true;
                }
                i += tableBody.getSource().getCell(i, 0).getWidth();
            }
        }
        return false;
    }

    private boolean isLookupByHConditions(TableSyntaxNode tableSyntaxNode, ILogicalTable tableBody, boolean isSmart) {
        if (isSmart && DecisionTableHelper.isSmartLookupAndResultTitleInFirstRow(tableSyntaxNode, tableBody)) {
            return isLookupByHConditions(DecisionTableHelper.cutResultTitleInFirstRow(tableBody), true);
        }
        return isLookupByHConditions(tableBody, isSmart);
    }

    private Direction detectTableDirection(TableSyntaxNode tableSyntaxNode) {
        if (isLookup(tableSyntaxNode)) {
            return detectLookupTableDirection(tableSyntaxNode);
        } else if (isRulesTable(tableSyntaxNode)) {
            return detectRulesTableDirection(tableSyntaxNode);
        }
        return Direction.UNKNOWN;
    }

    private Direction detectLookupTableDirection(TableSyntaxNode tableSyntaxNode) {
        Direction direction = Direction.UNKNOWN;
        boolean isSmart = isSmart(tableSyntaxNode);
        ILogicalTable tableBody = tableSyntaxNode.getTableBody();
        if (tableBody != null) {
            if (isLookupByHConditions(tableSyntaxNode, tableBody, isSmart)) {
                direction = Direction.NORMAL;
            }
            if (isLookupByHConditions(tableSyntaxNode, tableBody.transpose(), isSmart)) {
                if (Direction.UNKNOWN.equals(direction)) {
                    direction = Direction.TRANSPOSED;
                } else {
                    direction = Direction.UNKNOWN;
                }
            }
        }
        return direction;
    }

    private static Direction detectRulesTableDirection(TableSyntaxNode tableSyntaxNode) {
        ILogicalTable tableBody = tableSyntaxNode.getTableBody();
        if (tableBody != null) {
            Pair<Integer, Integer> tableBodyCounts = DecisionTableHelper.countAllHeaderTypes(tableBody);
            final int originalHeadersCnt = tableBodyCounts.getLeft();
            final int originalNonHeadersCnt = tableBodyCounts.getRight();
            if (originalNonHeadersCnt == 0) {
                return Direction.NORMAL;
            }
            ILogicalTable tableBodyT = tableBody.transpose();
            Pair<Integer, Integer> transposedTableBodyCounts = DecisionTableHelper.countAllHeaderTypes(tableBodyT);
            final int transposedHeadersCnt = transposedTableBodyCounts.getLeft();
            final int transposedNonHeadersCnt = transposedTableBodyCounts.getRight();
            if (transposedNonHeadersCnt == 0 || originalNonHeadersCnt > transposedNonHeadersCnt) {
                return Direction.TRANSPOSED;
            } else if (originalNonHeadersCnt < transposedNonHeadersCnt) {
                return Direction.NORMAL;
            } else if (originalHeadersCnt > transposedHeadersCnt) {
                return Direction.NORMAL;
            } else if (originalHeadersCnt < transposedHeadersCnt) {
                return Direction.TRANSPOSED;
            }
            return Direction.UNKNOWN;
        }
        return Direction.UNKNOWN;
    }

    /**
     * Loads and binds a decision table in the orientation it is written in.
     *
     * <p>A table whose orientation the compiler cannot tell from its headers is read first as it is written, or
     * transposed when it is at least 100 columns wide and wider than tall. When that reading fails, the table is read
     * the other way round as well: a lookup always, another table only when it is no more than 100 lines long the way
     * it was first read. The reading without errors wins. When both have errors, the first one wins, with one
     * exception each. A Simple and a Smart table takes the other reading when it has fewer errors and its failure is
     * no worse: it matched the titles, and failed no more unexpectedly. Any other table takes the other reading when
     * its headers look written that way.
     *
     * <p>The table holds the rows, the rules, the layout and the cell meta info of the reading its errors come from,
     * as far as that reading got, never those of the reading dropped.
     *
     * <p>The spreadsheet result type the table returns stays as it is. The table keeps the steps of its results until
     * {@link DecisionTable#applyDeferredChanges()}.
     */
    public void loadAndBind(TableSyntaxNode tableSyntaxNode,
                            DecisionTable decisionTable,
                            OpenL openl,
                            ModuleOpenClass module,
                            IBindingContext bindingContext) throws Exception {
        ILogicalTable tableBody = tableSyntaxNode.getTableBody();
        int height = tableBody == null ? 0 : tableBody.getHeight();
        int width = tableBody == null ? 0 : tableBody.getWidth();
        Direction direction = detectTableDirection(tableSyntaxNode);
        final boolean firstTransposedThenNormal = isFirstTransposed(direction, width, height);
        CompilationErrors loadAndBindErrors = compileAndRevertIfFails(tableSyntaxNode,
                decisionTable,
                () -> loadAndBind(tableSyntaxNode,
                        decisionTable,
                        openl,
                        module,
                        firstTransposedThenNormal,
                        bindingContext),
                bindingContext);
        if (loadAndBindErrors != null) {
            // If table have errors, try to compile transposed variant.
            // Note that compiling transposed table consumes memory twice and for big tables it does not make any
            // sense
            // for smart tables
            if (canCompileOtherDirection(direction,
                    tableSyntaxNode,
                    tableBody,
                    firstTransposedThenNormal,
                    width,
                    height)) {
                CompilationErrors altLoadAndBindErrors = compileAndRevertIfFails(tableSyntaxNode,
                        decisionTable,
                        () -> loadAndBind(tableSyntaxNode,
                                decisionTable,
                                openl,
                                module,
                                !firstTransposedThenNormal,
                                bindingContext),
                        bindingContext);
                if (altLoadAndBindErrors == null) {
                    return;
                } else if (isOtherDirectionBetter(tableSyntaxNode,
                        tableBody,
                        firstTransposedThenNormal,
                        loadAndBindErrors,
                        altLoadAndBindErrors)) {
                    applyErrors(tableSyntaxNode,
                            decisionTable,
                            altLoadAndBindErrors,
                            !firstTransposedThenNormal,
                            bindingContext);
                    return;
                }
            }
            applyErrors(tableSyntaxNode,
                    decisionTable,
                    loadAndBindErrors,
                    firstTransposedThenNormal,
                    bindingContext);
        }
    }

    private static List<ILogicalTable> findEmptyReturnTitles(IBaseAction[] actions) {
        return Arrays.stream(actions)
                .filter(DecisionTableLoader::returnsValue)
                .map(action -> ((Action) action).getPresentationTable())
                .takeWhile(DecisionTableLoader::isBlank)
                .toList();
    }

    /** Whether the column gives the result, or an element of the collected result. The keys of a map are no result. */
    private static boolean returnsValue(IBaseAction action) {
        return action.isReturnAction() || action.isCollectReturnAction();
    }

    /** Whether each cell of the title is blank. The columns of the title are its rows as the table is written. */
    private static boolean isBlank(ILogicalTable title) {
        var source = title.getSource();
        return IntStream.range(0, source.getWidth())
                .allMatch(column -> DecisionTableLookupConvertor.isEmptyColumn(source, column));
    }

    /**
     * Reports the return columns without a title that hide the values of the return columns after them.
     *
     * <p>A table returns the first value that is not empty. So a value in a column without a title hides the result of
     * its rule. When the column hides the result of each rule, it is most likely a condition with a missing title, and
     * it gets an error. When it hides the result of some rules, it can be a return column, and it gets a warning.
     *
     * <p>A formula hides nothing, because it can give an empty value.
     */
    private static void reportHiddenResults(DecisionTable decisionTable,
                                            List<ILogicalTable> emptyReturnTitles,
                                            IBindingContext bindingContext) {
        var returns = Arrays.stream(decisionTable.getActionRows()).filter(DecisionTableLoader::returnsValue).toList();
        var rules = decisionTable.getNumberOfRules();
        for (var i = 0; i < emptyReturnTitles.size(); i++) {
            var untitled = returns.get(i);
            var results = returns.subList(i + 1, returns.size());
            var hiddenResults = IntStream.range(0, rules)
                    .filter(rule -> !untitled.hasNoValue(rule))
                    .filter(rule -> results.stream().anyMatch(result -> !result.isEmpty(rule)))
                    .count();
            if (hiddenResults > 0) {
                reportEmptyReturnTitle(emptyReturnTitles.get(i), hiddenResults == rules, bindingContext);
            }
        }
    }

    private static void reportEmptyReturnTitle(ILogicalTable title,
                                               boolean hidesAllResults,
                                               IBindingContext bindingContext) {
        var source = new GridCellSourceCodeModule(title.getSource(),
                title.getSource().getWidth() - 1,
                0,
                bindingContext);
        if (hidesAllResults) {
            BindHelper.processError(DecisionTableHelper.UNMATCHED_TITLE.formatted(source.getCode()),
                    source,
                    bindingContext);
        } else if (!bindingContext.isExecutionMode()) {
            BindHelper.processWarn(UNTITLED_RETURN, source, bindingContext);
        }
    }

    private static boolean isFirstTransposed(Direction direction, int width, int height) {
        boolean f = width > height && width >= MAX_COLUMNS_IN_DT;
        if (Direction.TRANSPOSED.equals(direction)) {
            f = true;
        } else if (Direction.NORMAL.equals(direction)) {
            f = false;
        }
        return f;
    }

    private static boolean canCompileOtherDirection(Direction direction,
                                                    TableSyntaxNode tableSyntaxNode,
                                                    ILogicalTable tableBody,
                                                    boolean firstTransposedThenNormal,
                                                    int width,
                                                    int height) {
        return Direction.UNKNOWN.equals(direction) && (tableBody == null || isLookup(
                tableSyntaxNode) || (firstTransposedThenNormal ? width : height) <= MAX_COLUMNS_IN_DT);
    }

    private boolean isOtherDirectionBetter(TableSyntaxNode tableSyntaxNode,
                                           ILogicalTable tableBody,
                                           boolean firstTransposedThenNormal,
                                           CompilationErrors loadAndBindErrors,
                                           CompilationErrors altLoadAndBindErrors) {
        if (tableBody == null || isSmart(tableSyntaxNode) || isSimple(tableSyntaxNode)) {
            // Select compilation with fewer errors count for smart tables
            return isNotUnmatchedTableError(
                    altLoadAndBindErrors) && loadAndBindErrors.getBindingSyntaxNodeException()
                    .size() > altLoadAndBindErrors.getBindingSyntaxNodeException()
                    .size() && isExceptionIsNotWorse(loadAndBindErrors, altLoadAndBindErrors);
        }
        // Try to analyze what errors are better to use based on table headers
        return looksLike(firstTransposedThenNormal, tableBody);
    }

    private void applyErrors(TableSyntaxNode tableSyntaxNode,
                             DecisionTable decisionTable,
                             CompilationErrors errors,
                             boolean transpose,
                             IBindingContext bindingContext) throws Exception {
        putTableForBusinessView(tableSyntaxNode, transpose);
        errors.apply(tableSyntaxNode, decisionTable, bindingContext);
        if (errors.getEx() != null) {
            throw errors.getEx();
        }
    }

    private boolean isExceptionIsNotWorse(CompilationErrors loadAndBindErrors, CompilationErrors altLoadAndBindErrors) {
        boolean alt = altLoadAndBindErrors
                .getEx() != null && !(altLoadAndBindErrors.getEx() instanceof OpenLCompilationException);
        boolean orig = loadAndBindErrors
                .getEx() != null && !(loadAndBindErrors.getEx() instanceof OpenLCompilationException);
        return orig || !alt;
    }

    private boolean isNotUnmatchedTableError(CompilationErrors altLoadAndBindErrors) {
        Throwable ex = altLoadAndBindErrors.getEx();
        if (ex != null) {
            if (ex instanceof SyntaxNodeException) {
                ex = ex.getCause();
            }
            return !(ex instanceof DTUnmatchedCompilationException);
        }
        return true;
    }

    private static boolean looksLike(boolean horizontal, ILogicalTable table) {
        int size = horizontal ? table.getWidth() : table.getHeight();
        if (size < IDecisionTableConstants.SERVICE_COLUMNS_NUMBER) {
            return true;
        }

        if ((horizontal ? table.getHeight() : table.getWidth()) < IDecisionTableConstants.SERVICE_COLUMNS_NUMBER) {
            return false;
        }

        int validCnt1 = countValidHeaders(table);
        int validCnt2 = countValidHeaders(table.transpose());

        int invalidCnt1 = table.getWidth() - validCnt1 - countEmptyHeaders(table);
        int invalidCnt2 = table.getHeight() - validCnt2 - countEmptyHeaders(table.transpose());

        if (invalidCnt1 != invalidCnt2) {
            return horizontal == invalidCnt1 < invalidCnt2;
        }
        if (validCnt1 != validCnt2) {
            return horizontal == validCnt1 > validCnt2;
        }
        return size <= IDecisionTableConstants.SERVICE_COLUMNS_NUMBER;
    }

    private static int countValidHeaders(ILogicalTable table) {
        return DecisionTableHelper.countHeaders(table,
                value -> DecisionTableHelper.isValidConditionHeader(value) || DecisionTableHelper
                        .isValidActionHeader(value) || DecisionTableHelper.isValidRetHeader(value) || DecisionTableHelper
                        .isValidCRetHeader(value) || DecisionTableHelper.isValidKeyHeader(value));
    }

    private static int countEmptyHeaders(ILogicalTable table) {
        int width = table.getWidth();
        int count = 0;
        for (int i = 0; i < width; i++) {
            String value = table.getColumn(i).getSource().getCell(0, 0).getStringValue();
            if (StringUtils.isBlank(value)) {
                count++;
            }
        }
        return count;
    }

    private static boolean returnsArray(@NonNull DecisionTable decisionTable) {
        var type = decisionTable.getType();
        return type != null && type.isArray();
    }

    private static void validateCollectSyntaxNode(TableSyntaxNode tableSyntaxNode,
                                                  DecisionTable decisionTable,
                                                  IBindingContext bindingContext) throws SyntaxNodeException {
        int parametersCount = tableSyntaxNode.getHeader().getCollectParameters().length;
        IOpenClass type = decisionTable.getType();
        if (NullOpenClass.isAnyNull(type)) {
            return;
        }
        if ((type.isArray() || ClassUtils.isAssignable(type.getInstanceClass(),
                Collection.class)) && parametersCount > 1) {
            throw SyntaxNodeExceptionUtils
                    .createError("Expected exactly one parameter for return type '%s'.".formatted(
                    type.getDisplayName(0)), tableSyntaxNode.getHeader().getCellSource());
        }
        if (ClassUtils.isAssignable(type.getInstanceClass(), Map.class) && parametersCount != 2) {
            throw SyntaxNodeExceptionUtils
                    .createError("Expected two parameters for return type '%s'.".formatted(
                    type.getDisplayName(0)), tableSyntaxNode.getHeader().getCellSource());
        }
        for (String parameterType : tableSyntaxNode.getHeader().getCollectParameters()) {
            IOpenClass t = bindingContext.findType(parameterType);
            if (t == null) {
                throw SyntaxNodeExceptionUtils.createError("Type '%s' is not found.".formatted(parameterType),
                        tableSyntaxNode.getHeader().getCellSource());
            }
            if (type.isArray() && bindingContext.getCast(t, type.getComponentClass()) == null) {
                throw SyntaxNodeExceptionUtils.createError("Incompatible types: '%s' and '%s'.".formatted(
                        type.getComponentClass().getDisplayName(0),
                        t.getDisplayName(0)), tableSyntaxNode.getHeader().getCellSource());
            }
        }
    }

    /**
     * Converts a lookup decision table, which has horizontal conditions, to the table of rules.
     */
    private ILogicalTable convertLookupTable(TableSyntaxNode tableSyntaxNode,
                                             DecisionTable decisionTable,
                                             ILogicalTable toParse,
                                             TableStructure tableStructure,
                                             int nHConditions,
                                             int nVConditions,
                                             boolean transpose) throws SyntaxNodeException {
        try {
            DecisionTableLookupConvertor dtlc = new DecisionTableLookupConvertor(
                    !DecisionTableHelper.isSmart(tableSyntaxNode) && !DecisionTableHelper.isSimple(tableSyntaxNode),
                    returnsArray(decisionTable));
            IGridTable convertedTable = dtlc.convertTable(toParse);
            tableStructure.info = new DTInfo(nHConditions, nVConditions, dtlc.getScale(), transpose);
            return LogicalTableHelper.logicalTable(convertedTable);
        } catch (SyntaxNodeException e) {
            // Already points to the cell at fault.
            throw e;
        } catch (OpenLCompilationException e) {
            throw SyntaxNodeExceptionUtils.createError(e, tableSyntaxNode);
        } catch (Exception e) {
            throw SyntaxNodeExceptionUtils.createError("Cannot convert table.", e, tableSyntaxNode);
        }
    }

    private TableStructure loadTableStructure(TableSyntaxNode tableSyntaxNode,
                                              DecisionTable decisionTable,
                                              boolean transpose,
                                              XlsModuleOpenClass module,
                                              IBindingContext bindingContext) throws SyntaxNodeException {

        if (DecisionTableHelper.isCollect(tableSyntaxNode)) {
            validateCollectSyntaxNode(tableSyntaxNode, decisionTable, bindingContext);
        }

        ILogicalTable tableBody = tableSyntaxNode.getTableBody();

        if (tableBody == null) {
            throw SyntaxNodeExceptionUtils.createError(EMPTY_BODY, tableSyntaxNode);
        }
        if (transpose) {
            tableBody = tableBody.transpose();
        }
        // preprocess decision tables (without conditions and return headers)
        // add virtual headers to the table body.
        //
        tableBody = preprocessTableWithoutHeaders(tableSyntaxNode, decisionTable, tableBody, module, bindingContext);
        int height = tableBody.getHeight();
        if (height < IDecisionTableConstants.SERVICE_COLUMNS_NUMBER) {
            throw SyntaxNodeExceptionUtils.createError("Invalid structure of decision table.", tableSyntaxNode);
        }
        if (height == IDecisionTableConstants.SERVICE_COLUMNS_NUMBER) {
            bindingContext
                    .addMessage(OpenLMessagesUtils.newWarnMessage("There are no rule rows in the table.", tableSyntaxNode));
        }
        ILogicalTable toParse = tableBody;

        if (!bindingContext.isExecutionMode() && isRulesTable(tableSyntaxNode)) {
            warnAboutExpressionsWithoutHeader(tableBody, bindingContext);
        }

        // process lookup decision table.
        //
        int nHConditions = DecisionTableHelper.countHConditionsByHeaders(toParse);
        int nVConditions = DecisionTableHelper.countVConditionsByHeaders(toParse);
        TableStructure tableStructure = new TableStructure();
        if (nHConditions > 0 && height > IDecisionTableConstants.SERVICE_COLUMNS_NUMBER) {
            toParse = convertLookupTable(tableSyntaxNode,
                    decisionTable,
                    toParse,
                    tableStructure,
                    nHConditions,
                    nVConditions,
                    transpose);
        }
        toParse = toParse.transpose();

        if (needToUnmergeFirstRow(toParse)) {
            toParse = unmergeFirstRow(toParse);
        }

        if (tableStructure.info == null) {
            tableStructure.info = new DTInfo(nHConditions, nVConditions, transpose);
        }
        decisionTable.setDtInfo(tableStructure.info);
        tableStructure.columnsNumber = toParse.getWidth() - IDecisionTableConstants.SERVICE_COLUMNS_NUMBER;

        // NOTE! this method call depends on upper stacks calls, don`t move it upper.
        //
        putTableForBusinessView(tableSyntaxNode, transpose);
        for (int i = 0; i < toParse.getHeight(); i++) {
            loadRow(decisionTable, tableStructure, toParse, i, bindingContext);
        }

        validateReturnType(tableSyntaxNode, decisionTable, tableStructure);
        return tableStructure;
    }

    /**
     * Warns about each column that has an expression but no header. The table ignores such a column.
     *
     * <p>A column with a commented header or a commented expression gets no warning. A column that the merged
     * expression of the column before it covers gets no warning too.
     */
    private static void warnAboutExpressionsWithoutHeader(ILogicalTable tableBody, IBindingContext bindingContext) {
        var headers = tableBody.getRow(IDecisionTableConstants.INFO_COLUMN_INDEX).getSource();
        var expressions = tableBody.getRow(IDecisionTableConstants.CODE_COLUMN_INDEX).getSource();
        IntStream.range(0, headers.getWidth())
                .filter(column -> isExpressionWithoutHeader(headers, expressions, column))
                .mapToObj(column -> new GridCellSourceCodeModule(expressions, column, 0, bindingContext))
                .forEach(source -> BindHelper.processWarn(EXPRESSION_WITHOUT_HEADER, source, bindingContext));
    }

    private static boolean isExpressionWithoutHeader(IGridTable headers, IGridTable expressions, int column) {
        var header = headers.getCell(column, 0);
        var expression = expressions.getCell(column, 0);
        return StringUtils.isBlank(header.getStringValue())
                && !ParserUtils.isBlankOrCommented(expression.getStringValue())
                && !startsBefore(headers, column) && !startsBefore(expressions, column);
    }

    /** Whether the cell of the column belongs to a merged cell that starts in a column before it. */
    private static boolean startsBefore(IGridTable row, int column) {
        return column > 0 && GridTableUtils.isSameMergedCell(row.getCell(column - 1, 0), row.getCell(column, 0));
    }

    private static ILogicalTable preprocessTableWithoutHeaders(
            TableSyntaxNode tableSyntaxNode,
            DecisionTable decisionTable,
            ILogicalTable tableBody,
            XlsModuleOpenClass module,
            IBindingContext bindingContext) throws SyntaxNodeException {
        if (DecisionTableHelper.isSmartDecisionTable(tableSyntaxNode) || DecisionTableHelper
                .isSimpleDecisionTable(tableSyntaxNode) || DecisionTableHelper
                .isSimpleLookupTable(tableSyntaxNode) || DecisionTableHelper.isSmartLookupTable(tableSyntaxNode)) {
            try {
                return DecisionTableHelper.preprocessDecisionTableWithoutHeaders(tableSyntaxNode,
                        decisionTable,
                        tableBody,
                        module,
                        bindingContext);
            } catch (OpenLCompilationException e) {
                throw SyntaxNodeExceptionUtils.createError(
                        "Cannot create a header for a Simple Rules, Lookup Table or Smart Table.",
                        e,
                        tableSyntaxNode);
            }
        }
        return tableBody;
    }

    private static final class CompilationErrors {
        @Getter
        private final List<SyntaxNodeException> bindingSyntaxNodeException;
        private final Collection<OpenLMessage> openLMessages;
        @Getter
        private final Exception ex;
        private final DecisionTableMetaInfoReader.MetaInfoHolder metaInfos;
        private final List<DecisionTable.DeferredChange> deferredChanges;
        /** What the reading loaded into the table, put back when its errors are kept. */
        private final DecisionTable.@NonNull Loaded loaded;

        private CompilationErrors(List<SyntaxNodeException> bindingSyntaxNodeException,
                                  Collection<OpenLMessage> openLMessages,
                                  DecisionTableMetaInfoReader.MetaInfoHolder metaInfos,
                                  Exception ex,
                                  List<DecisionTable.DeferredChange> deferredChanges,
                                  DecisionTable.@NonNull Loaded loaded) {
            this.bindingSyntaxNodeException = Objects.requireNonNull(bindingSyntaxNodeException,
                    "bindingSyntaxNodeException cannot be null");
            this.openLMessages = Objects.requireNonNull(openLMessages, "openLMessages cannot be null");
            this.metaInfos = metaInfos;
            this.ex = ex;
            this.deferredChanges = deferredChanges;
            this.loaded = loaded;
        }

        private void apply(TableSyntaxNode tableSyntaxNode,
                           DecisionTable decisionTable,
                           IBindingContext bindingContext) {
            decisionTable.restore(loaded);
            bindingSyntaxNodeException.forEach(bindingContext::addError);
            openLMessages.forEach(bindingContext::addMessage);
            if (!bindingContext.isExecutionMode()) {
                DecisionTableMetaInfoReader decisionTableMetaInfoReader = (DecisionTableMetaInfoReader) tableSyntaxNode
                        .getMetaInfoReader();
                decisionTableMetaInfoReader.getMetaInfos().merge(metaInfos);
            }
            decisionTable.getDeferredChanges().clear();
            decisionTable.getDeferredChanges().addAll(deferredChanges);
        }
    }

    @FunctionalInterface
    interface Supplier {
        // Runs the binding of a table, whose failure is kept and rethrown as it is when no direction compiles.
        @SuppressWarnings("java:S112")
        void get() throws Exception;
    }

    private CompilationErrors compileAndRevertIfFails(TableSyntaxNode tableSyntaxNode,
                                                      DecisionTable decisionTable,
                                                      Callable<List<ILogicalTable>> reading,
                                                      IBindingContext bindingContext) {
        DecisionTableMetaInfoReader decisionTableMetaInfoReader = null;
        if (!bindingContext.isExecutionMode()) {
            decisionTableMetaInfoReader = (DecisionTableMetaInfoReader) tableSyntaxNode.getMetaInfoReader();
            decisionTableMetaInfoReader.pushMetaInfos();
        }
        bindingContext.pushErrors();
        bindingContext.pushMessages();
        Exception ex = null;
        var emptyReturnTitles = List.<ILogicalTable>of();
        // Each reading starts from a table holding nothing, so what the table holds after it is its own.
        decisionTable.restore(DecisionTable.Loaded.NONE);
        try {
            emptyReturnTitles = reading.call();
        } catch (Exception e) {
            ex = e;
        } catch (LinkageError e) {
            // the scopes go back as they were, and the tables bound meanwhile keep their errors
            // the caller reports the error on this table
            filterErrorsAndMessagesNotRelatedToThisTable(tableSyntaxNode,
                    bindingContext.popErrors(),
                    bindingContext.popMessages(),
                    bindingContext);
            if (decisionTableMetaInfoReader != null) {
                decisionTableMetaInfoReader.popMetaInfos();
            }
            throw e;
        }
        List<SyntaxNodeException> errors = bindingContext.popErrors();
        Collection<OpenLMessage> messages = bindingContext.popMessages();

        filterErrorsAndMessagesNotRelatedToThisTable(tableSyntaxNode, errors, messages, bindingContext);

        DecisionTableMetaInfoReader.MetaInfoHolder metaInfos = null;
        if (decisionTableMetaInfoReader != null) {
            metaInfos = decisionTableMetaInfoReader.popMetaInfos();
        }
        if (errors.isEmpty() && ex == null) {
            messages.forEach(bindingContext::addMessage);
            if (decisionTableMetaInfoReader != null) {
                decisionTableMetaInfoReader.getMetaInfos().merge(metaInfos);
            }
            reportHiddenResults(decisionTable, emptyReturnTitles, bindingContext);
            return null;
        }
        CompilationErrors compilationErrors = new CompilationErrors(errors,
                messages,
                metaInfos,
                ex,
                new ArrayList<>(decisionTable.getDeferredChanges()),
                decisionTable.loaded());

        decisionTable.getDeferredChanges().clear();
        return compilationErrors;
    }

    private void filterErrorsAndMessagesNotRelatedToThisTable(TableSyntaxNode tableSyntaxNode,
                                                              List<SyntaxNodeException> errors,
                                                              Collection<OpenLMessage> messages,
                                                              IBindingContext bindingContext) {
        Iterator<SyntaxNodeException> errorItr = errors.iterator();
        while (errorItr.hasNext()) {
            SyntaxNodeException error = errorItr.next();
            try {
                XlsUrlParser xlsUrlParser = new XlsUrlParser(error.getSourceLocation());
                if (!tableSyntaxNode.getUriParser().intersects(xlsUrlParser)) {
                    bindingContext.addError(error);
                    errorItr.remove();
                }
            } catch (Exception ignored) {
                // an error without a location in a workbook stays with this table
            }
        }
        Iterator<OpenLMessage> messagesItr = messages.iterator();
        while (messagesItr.hasNext()) {
            OpenLMessage message = messagesItr.next();
            try {
                XlsUrlParser xlsUrlParser = new XlsUrlParser(message.getSourceLocation());
                if (!tableSyntaxNode.getUriParser().intersects(xlsUrlParser)) {
                    bindingContext.addMessage(message);
                    messagesItr.remove();
                }
            } catch (Exception ignored) {
                // a message without a location in a workbook stays with this table
            }
        }
    }

    private void validateReturnType(TableSyntaxNode tableSyntaxNode,
                                    DecisionTable decisionTable,
                                    TableStructure tableStructure) throws SyntaxNodeException {
        if (tableStructure.actions.isEmpty()) {
            throw SyntaxNodeExceptionUtils.createError(
                    "Invalid Decision Table headers: At least one return column header is required.",
                    tableSyntaxNode);
        }
        if (NullOpenClass.isAnyNull(decisionTable.getType())) {
            return;
        }
        if (ClassUtils.isAssignable(decisionTable.getType().getInstanceClass(), Map.class)) {
            if (tableStructure.hasCollectReturnAction && !tableStructure.hasCollectReturnKeyAction) {
                throw SyntaxNodeExceptionUtils.createError(
                        "Invalid Decision Table headers: At least one KEY header is required.",
                        tableSyntaxNode);
            }
            if (tableStructure.hasCollectReturnKeyAction && !tableStructure.hasCollectReturnAction) {
                throw SyntaxNodeExceptionUtils.createError(
                        "Invalid Decision Table headers: At least one CRET header is required.",
                        tableSyntaxNode);
            }
        }
    }

    private ILogicalTable unmergeFirstRow(ILogicalTable toParse) {
        return LogicalTableHelper
                .unmergeColumns(toParse, IDecisionTableConstants.SERVICE_COLUMNS_NUMBER, toParse.getWidth());
    }

    private boolean needToUnmergeFirstRow(ILogicalTable toParse) {
        String header = getHeaderStr(0, toParse);

        return DecisionTableHelper
                .isConditionHeader(header) && !DecisionTableHelper.isValidMergedConditionHeader(header);
    }

    /**
     * Put subtable, that will be displayed at the business view.<br>
     * It must be without method header, properties section, conditions and return headers.
     */
    @SuppressWarnings("StatementWithEmptyBody")
    private void putTableForBusinessView(TableSyntaxNode tableSyntaxNode, boolean transpose) {
        ILogicalTable tableBody = tableSyntaxNode.getTableBody();
        if (tableBody == null) {
            return;
        }

        if (DecisionTableHelper.isSmartDecisionTable(tableSyntaxNode) || DecisionTableHelper
                .isSimpleDecisionTable(tableSyntaxNode) || DecisionTableHelper
                .isSimpleLookupTable(tableSyntaxNode) || DecisionTableHelper.isSmartLookupTable(tableSyntaxNode)) {
            // if DT is simple, its body does not contain conditions and return headers.
            // so put the body as it is.
        } else if (transpose) {
            // table is horizontal, so remove service columns.
            tableBody = tableBody.getColumns(IDecisionTableConstants.SERVICE_COLUMNS_NUMBER - 1);
        } else {
            // if table is vertical, remove service rows.
            tableBody = tableBody.getRows(IDecisionTableConstants.SERVICE_COLUMNS_NUMBER - 1);
        }

        tableSyntaxNode.getSubTables().put(IXlsTableNames.VIEW_BUSINESS, tableBody);
    }

    private String getHeaderStr(int row, ILogicalTable table) {
        String headerStr = table.getRow(row)
                .getSource()
                .getCell(IDecisionTableConstants.INFO_COLUMN_INDEX, 0)
                .getStringValue();

        if (headerStr == null) {
            return StringUtils.EMPTY;
        }

        return headerStr.toUpperCase(Locale.ROOT).intern();
    }

    private void loadRow(DecisionTable decisionTable,
                         TableStructure tableStructure,
                         ILogicalTable table,
                         int row,
                         IBindingContext bindingContext) throws SyntaxNodeException {

        String header = getHeaderStr(row, table);

        if (DecisionTableHelper.isConditionHeader(header)) {
            tableStructure.conditions.add(new Condition(header, row, table, getConditionScale(tableStructure, header)));
        } else if (DecisionTableHelper.isValidActionHeader(header)) {
            tableStructure.actions
                    .add(new Action(header, row, table, ActionType.ACTION, DTScale.getStandardScale(), decisionTable));
        } else if (DecisionTableHelper.isValidRuleHeader(header)) {
            addRule(row, table, tableStructure, bindingContext);
        } else if (DecisionTableHelper.isValidKeyHeader(header)) {
            tableStructure.actions.add(new Action(header,
                    row,
                    table,
                    ActionType.COLLECT_RETURN_KEY,
                    DTScale.getStandardScale(),
                    decisionTable));
            tableStructure.hasCollectReturnKeyAction = true;
        } else if (DecisionTableHelper.isValidRetHeader(header)) {
            if (tableStructure.hasCollectReturnAction) {
                throw SyntaxNodeExceptionUtils.createError(
                        "Invalid Decision Table header '%s'. Headers '%s' and '%s' cannot be used together.".formatted(
                                header,
                                tableStructure.firstUsedReturnActionHeader,
                                header),
                        headerSource(table, row, bindingContext));
            }
            tableStructure.actions
                    .add(new Action(header, row, table, ActionType.RETURN, DTScale.getStandardScale(), decisionTable));
            if (tableStructure.firstUsedReturnActionHeader == null) {
                tableStructure.firstUsedReturnActionHeader = header;
            }
            tableStructure.hasReturnAction = true;
        } else if (DecisionTableHelper.isValidCRetHeader(header)) {
            addCollectReturnAction(header, decisionTable, tableStructure, table, row, bindingContext);
        } else if (!ParserUtils.isBlankOrCommented(header)) {
            throw SyntaxNodeExceptionUtils.createError("Invalid Decision Table header '%s'.".formatted(header),
                    headerSource(table, row, bindingContext));
        }
    }

    private void addCollectReturnAction(String header,
                                        DecisionTable decisionTable,
                                        TableStructure tableStructure,
                                        ILogicalTable table,
                                        int row,
                                        IBindingContext bindingContext) throws SyntaxNodeException {
        if (tableStructure.hasReturnAction) {
            throw SyntaxNodeExceptionUtils.createError(
                    "Invalid Decision Table header '%s'. Headers '%s' and '%s' cannot be used together.".formatted(
                            header,
                            tableStructure.firstUsedReturnActionHeader,
                            header),
                    headerSource(table, row, bindingContext));
        }
        tableStructure.hasCollectReturnAction = true;
        if (tableStructure.firstUsedReturnActionHeader == null) {
            tableStructure.firstUsedReturnActionHeader = header;
        }
        if (validateCollectReturnType(decisionTable)) {
            tableStructure.actions.add(new Action(header,
                    row,
                    table,
                    ActionType.COLLECT_RETURN,
                    DTScale.getStandardScale(),
                    decisionTable));
        } else {
            if (isSmart(decisionTable.getSyntaxNode()) || isSimple(decisionTable.getSyntaxNode())) {
                boolean isMap = decisionTable.getSyntaxNode().getHeader().getCollectParameters().length > 0;
                final String errorMsg = "Decision table return type '%s' is incompatible with keyword 'Collect' in the table header, expected %s.".formatted(
                        decisionTable.getType().getName(),
                        isMap ? "a map" : "an array or a collection");
                throw SyntaxNodeExceptionUtils.createError(errorMsg, decisionTable.getSyntaxNode());
            }
            throw SyntaxNodeExceptionUtils.createError(
                    "Decision table return type '%s' is incompatible with column header '%s'.".formatted(
                            decisionTable.getType().getName(),
                            header),
                    headerSource(table, row, bindingContext));
        }
    }

    private boolean validateCollectReturnType(DecisionTable decisionTable) {
        IOpenClass type = decisionTable.getType();

        return type.isArray() || ClassUtils.isAssignable(type.getInstanceClass(), Collection.class)
                || ClassUtils.isAssignable(type.getInstanceClass(), Map.class);

    }

}
