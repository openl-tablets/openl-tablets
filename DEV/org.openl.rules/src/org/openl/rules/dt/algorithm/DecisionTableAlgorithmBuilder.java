package org.openl.rules.dt.algorithm;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.StringTokenizer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.impl.AsWrittenBindingContext;
import org.openl.binding.impl.BindHelper;
import org.openl.binding.impl.BindingContext;
import org.openl.binding.impl.TypeBoundNode;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.component.ComponentBindingContext;
import org.openl.engine.OpenLManager;
import org.openl.rules.binding.RulesBindingDependencies;
import org.openl.rules.calc.SpreadsheetStructureBuilder;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.dt.DecisionTableUtils;
import org.openl.rules.dt.IBaseAction;
import org.openl.rules.dt.IBaseCondition;
import org.openl.rules.dt.algorithm.evaluator.ContainsInInputArrayIndexedEvaluator;
import org.openl.rules.dt.algorithm.evaluator.DefaultConditionEvaluator;
import org.openl.rules.dt.algorithm.evaluator.IConditionEvaluator;
import org.openl.rules.dt.data.ConditionOrActionDirectParameterField;
import org.openl.rules.dt.data.ConditionOrActionParameterField;
import org.openl.rules.dt.data.DecisionExprFieldDataType;
import org.openl.rules.dt.data.DecisionTableDataType;
import org.openl.rules.dt.element.Condition;
import org.openl.rules.dt.element.IAction;
import org.openl.rules.dt.element.ICondition;
import org.openl.rules.dt.element.IDecisionRow;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.source.ITextSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethodHeader;
import org.openl.types.IParameterDeclaration;
import org.openl.types.Invokable;
import org.openl.types.NullOpenClass;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.impl.OpenMethodHeader;
import org.openl.types.impl.ParameterMethodCaller;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.StringUtils;

public class DecisionTableAlgorithmBuilder {

    /**
     * See also "Using datatype arrays in rules by user defined index" in Reference Guide. Array can be accessed using
     * syntax: drivers[“David”], drivers[“7”].
     *
     * @see org.openl.types.impl.ArrayFieldIndex
     */
    private static final Pattern ARRAY_ACCESS_PATTERN = Pattern.compile(".[^\\[\\n\\r\\u0085\\u2028\\u2029]*+\\[.+]$");

    private IndexInfo baseInfo;
    private final DecisionTable table;
    private IConditionEvaluator[] evaluators;

    private final IOpenMethodHeader header;
    private final OpenL openl;
    private final IMethodSignature signature;

    public DecisionTableAlgorithmBuilder(DecisionTable decisionTable, IOpenMethodHeader header, OpenL openl) {

        this.table = decisionTable;
        this.header = header;
        this.signature = header.getSignature();
        this.openl = openl;
    }

    private static String cutExpressionRoot(String expression) {
        var stringTokenizer = new StringTokenizer(expression, ".");
        if (stringTokenizer.hasMoreTokens()) {
            var v = stringTokenizer.nextToken();
            var arrayAccess = StringUtils.matches(ARRAY_ACCESS_PATTERN, v);
            if (arrayAccess) {
                v = v.substring(0, v.indexOf('['));
            }
            return v;
        }
        return expression;
    }

    static IOpenClass findExpressionType(IOpenClass type, String expression) {
        var stringTokenizer = new StringTokenizer(expression, ".");
        var isFirst = true;
        while (stringTokenizer.hasMoreTokens()) {
            var v = stringTokenizer.nextToken();
            var arrayAccess = StringUtils.matches(ARRAY_ACCESS_PATTERN, v);
            if (isFirst) {
                if (arrayAccess) {
                    type = nestedElementType(type.getComponentClass(), v);
                }
                isFirst = false;
                continue;
            }
            IOpenField field = type.getField(arrayAccess ? v.substring(0, v.indexOf('[')) : v);
            if (field == null) {
                return null;
            }
            type = field.getType();
            if (type.isArray() && arrayAccess) {
                type = nestedElementType(type.getComponentClass(), v);
            }
        }
        return type;
    }

    /**
     * The type a path with several indexes, such as {@code grid[0][1]}, reads from the element at its first index:
     * each further index reads an element of the array before it.
     */
    private static IOpenClass nestedElementType(IOpenClass elementType, String path) {
        var type = elementType;
        for (var i = path.indexOf("]["); i >= 0 && type != null && type.isArray(); i = path.indexOf("][", i + 1)) {
            type = type.getComponentClass();
        }
        return type;
    }

    private IDecisionTableAlgorithm buildAlgorithm() {
        if (table.getDtInfo().getNumberHConditions() > 0) {

            var vInfo = baseInfo.makeVerticalInfo();
            var hInfo = baseInfo.makeHorizontalalInfo();

            var va = new DecisionTableOptimizedAlgorithm(evaluators, table, vInfo);
            var ha = new DecisionTableOptimizedAlgorithm(evaluators, table, hInfo);
            return new TwoDimensionalAlgorithm(va, ha);
        }

        return new DecisionTableOptimizedAlgorithm(evaluators, table, baseInfo);

    }

    private void prepareParams(IDecisionRow decisionRow,
                               IBindingContext bindingContext,
                               Map<String, Boolean> usedHeaderNames) {
        var v = usedHeaderNames.get(decisionRow.getName());
        if (v == null) {
            usedHeaderNames.put(decisionRow.getName(), Boolean.FALSE);
        } else if (Boolean.FALSE.equals(v)) {
            usedHeaderNames.put(decisionRow.getName(), Boolean.TRUE);
            var columnType = "Condition";
            if (decisionRow instanceof IBaseAction baseAction) {
                columnType = baseAction.isReturnAction() ? "Return" : "Action";
            }
            var cellSourceCodeModule = new GridCellSourceCodeModule(
                    decisionRow.getInfoTable().getSource(),
                    bindingContext);
            BindHelper.processError("%s '%s' is already defined.".formatted(columnType, decisionRow.getName()),
                    cellSourceCodeModule,
                    bindingContext);
        }
        decisionRow.prepareParams(openl, bindingContext);
    }

    private void prepareCondAndActionParams(IBindingContext bindingContext) {
        var usedHeaderNames = new HashMap<String, Boolean>();
        for (IBaseCondition condition : table.getConditionRows()) {
            prepareParams((IDecisionRow) condition, bindingContext, usedHeaderNames);
        }
        for (IBaseAction action : table.getActionRows()) {
            prepareParams((IDecisionRow) action, bindingContext, usedHeaderNames);
        }
    }

    public IDecisionTableAlgorithm prepareAndBuildAlgorithm(IBindingContext bindingContext) throws SyntaxNodeException {
        prepareCondAndActionParams(bindingContext);
        var ruleExecutionType = new DecisionTableDataType(table,
                table.getName() + "Type",
                openl,
                false);
        evaluators = prepareConditions(ruleExecutionType, bindingContext);
        prepareActions(ruleExecutionType, bindingContext);

        baseInfo = new IndexInfo().withTable(table);
        var algorithm = buildAlgorithm();
        clearMemoryAfterDTCompilationCompleted(ruleExecutionType, bindingContext);
        return algorithm;
    }

    private void clearMemoryAfterDTCompilationCompleted(DecisionTableDataType ruleExecutionType,
                                                        IBindingContext bindingContext) {
        var exprOpenField = ruleExecutionType.getField(DecisionTableDataType.EXPR_FIELD_NAME);
        if (exprOpenField != null
                && exprOpenField.getType() instanceof DecisionExprFieldDataType decisionExprFieldDataType) {
            // What no expression of the table reads through $Expr is let go of to save memory
            var rows = Stream.concat(Arrays.stream(table.getConditionRows()), Arrays.stream(table.getActionRows()))
                    .map(IDecisionRow.class::cast)
                    .toList();
            // What one does read is the expression as its author wrote it, with no constant of it computed
            var asWritten = new AsWrittenBindingContext(new ComponentBindingContext(bindingContext, ruleExecutionType));
            if (decisionExprFieldDataType.isExprParameterFieldIsUsed()) {
                rows.forEach(row -> row.bindExprsAsWritten(openl, asWritten));
            } else {
                rows.forEach(IDecisionRow::clearExprs);
            }
            if (decisionExprFieldDataType.isExprFieldIsUsed()) {
                rows.forEach(row -> row.bindExprAsWritten(openl, asWritten));
            } else {
                rows.forEach(IDecisionRow::clearExpr);
            }
        }
    }

    private void prepareActions(DecisionTableDataType ruleExecutionType,
                                IBindingContext bindingContext) throws SyntaxNodeException {
        var actionBindingContext = new ComponentBindingContext(bindingContext, ruleExecutionType);
        var nActions = table.getNumberOfActions();
        for (var i = 0; i < nActions; i++) {
            var action = table.getAction(i);
            prepareAction(action, actionBindingContext, ruleExecutionType);
        }
    }

    private void prepareAction(IAction action,
                               IBindingContext actionBindingContext,
                               DecisionTableDataType ruleExecutionType) throws SyntaxNodeException {
        action.prepareAction(table,
                header,
                signature,
                openl,
                actionBindingContext,
                ruleExecutionType,
                table.getSyntaxNode());
    }

    private IConditionEvaluator[] prepareConditions(DecisionTableDataType ruleExecutionType,
                                                    IBindingContext bindingContext) {
        var conditionBindingContext = new ComponentBindingContext(bindingContext, ruleExecutionType);
        var nConditions = table.getNumberOfConditions();
        final IConditionEvaluator[] conditionEvaluators = new IConditionEvaluator[nConditions];
        for (var i = 0; i < nConditions; i++) {
            conditionEvaluators[i] = prepareCondition(ruleExecutionType, conditionBindingContext, i);
        }
        return conditionEvaluators;
    }

    /**
     * Reports a condition whose expression is empty. A column that declares no parameter either has reported its
     * empty expression already.
     */
    private static void reportEmptyExpression(ICondition condition,
                                              ITextSourceCodeModule source,
                                              IBindingContext bindingContext) {
        if (Arrays.stream(condition.getParams()).noneMatch(param -> param.getType() == NullOpenClass.the)) {
            BindHelper.processError("Column '%s' has no expression.".formatted(condition.getName()),
                    source,
                    bindingContext);
        }
    }

    /**
     * Since version 4.0.2 the Condition can have an optimized form. In this case the Condition Expression(CE) can have
     * type that is different from boolean. For details consult DTOptimizedAlgorithm class
     * <p>
     * The algorithm for Condition Expression parsing will work like this:
     * <p>
     * 1) Compile CE as <code>void</code> expression with all the Condition Parameters(CP). Report errors and return, if
     * any
     * <p>
     * 2) Check if the expression depends on any of the condition parameters, if it does, it is not intended to be
     * optimized (at least not in this version). In this case it has to have <code>boolean</code> type.
     * <p>
     * 3) Try to find possible expression/optimization for the combination of CE and CP types. See DTOptimizedAlgorithm
     * for the full set of available optimizations. If not found - raise exception.
     * <p>
     * 4) Attach, expression/optimization to the Condition; change the expression header to remove CP, because they are
     * not needed.
     *
     * @see DecisionTableOptimizedAlgorithm
     * @since 4.0.2
     */

    private IConditionEvaluator prepareCondition(DecisionTableDataType ruleExecutionType,
                                                 IBindingContext bindingContext,
                                                 int index) {
        var condition = table.getCondition(index);

        try {
            condition.prepare(table,
                    NullOpenClass.the,
                    signature,
                    openl,
                    bindingContext,
                    ruleExecutionType,
                    table.getSyntaxNode());
        } catch (Exception e) {
            BindHelper.processError(e, table.getSyntaxNode(), bindingContext);
            return DefaultConditionEvaluator.INSTANCE;
        }
        var methodNode = ((CompositeMethod) condition.getMethod()).getMethodBodyBoundNode();
        if (methodNode == null) {
            // method defined with error
            return DefaultConditionEvaluator.INSTANCE;
        }
        condition.setConditionParametersUsed(checkConditionParameterUsedInExpression(condition));
        condition.setRuleIdOrRuleNameUsed(checkRuleIdOrRuleNameInExpression(condition));
        condition.setDependentOnOtherColumnsParams(checkOtherColumnParametersInExpression((Condition) condition));

        var source = methodNode.getSyntaxNode().getTextModule();
        if (StringUtils.isEmpty(source.getCode())) {
            reportEmptyExpression(condition, source, bindingContext);
            return DefaultConditionEvaluator.INSTANCE;
        }

        // tested in TypeInExpressionTest
        //
        var children = methodNode.getChildren();
        if (children != null && children.length == 1 && children[0].getChildren() != null && children[0]
                .getChildren().length > 0 && children[0].getChildren()[0] instanceof TypeBoundNode) {
            var message = "Cannot execute expression with only type definition '%s'.".formatted(
                    source.getCode());
            BindHelper.processError(message, source, bindingContext);
            return DefaultConditionEvaluator.INSTANCE;
        }
        var methodType = ((CompositeMethod) condition.getMethod()).getMethodBodyBoundNode().getType();
        if (condition.isDependentOnOtherColumnsParams()) {
            return prepareConditionDependentOnOtherColumns(condition, index, methodType, source, bindingContext);
        }

        if (condition.isDependentOnInputParams() || condition.isRuleIdOrRuleNameUsed()) {
            if (!isBooleanType(methodType)) {
                BindHelper.processError(
                        "Condition expression must return a boolean type if it uses condition parameters.",
                        source,
                        bindingContext);
                return DefaultConditionEvaluator.INSTANCE;
            }

            IConditionEvaluator conditionEvaluator = makeDependentParamsEvaluator(condition,
                    index,
                    bindingContext);
            if (conditionEvaluator != null) {
                applyDependentParamsEvaluator(condition, conditionEvaluator);
            } else {
                // fallback to default evaluator
                conditionEvaluator = DefaultConditionEvaluator.INSTANCE;
                condition.setConditionEvaluator(conditionEvaluator);
            }
            return conditionEvaluator;
        }
        return prepareIndexedCondition(condition, methodType, bindingContext);
    }

    /**
     * Prepares a condition that compares the value of its expression with the values of its column.
     *
     * <p>A value of an expression wider than the column, such as {@code map.get("key")}, is brought to the column type
     * when the rules run.
     */
    private IConditionEvaluator prepareIndexedCondition(ICondition condition,
                                                        IOpenClass methodType,
                                                        IBindingContext bindingContext) {
        var valueType = ConditionValueCast.findType(condition, methodType);
        IConditionEvaluator dtcev = DecisionTableOptimizedAlgorithm
                .makeEvaluator(condition, valueType == null ? methodType : valueType, bindingContext);
        condition.setEvaluator(makeOptimizedConditionMethodEvaluator(condition, signature));
        if (valueType != null) {
            var cast = makeValueCast(condition, valueType);
            var expression = condition.getEvaluator();
            condition.setEvaluator((target, params, env) -> cast.convert(expression.invoke(target, params, env)));
        }
        condition.setConditionEvaluator(dtcev);
        return dtcev;
    }

    private IConditionEvaluator prepareConditionDependentOnOtherColumns(ICondition condition,
                                                                        int index,
                                                                        IOpenClass methodType,
                                                                        ITextSourceCodeModule source,
                                                                        IBindingContext bindingContext) {
        if (isBooleanType(methodType)) {
            // a lookup that reads the values of several columns is the only shape indexed here
            var conditionEvaluator = makeDependentParamsEvaluator(condition, index, bindingContext);
            if (conditionEvaluator instanceof ContainsInInputArrayIndexedEvaluator) {
                applyDependentParamsEvaluator(condition, conditionEvaluator);
                return conditionEvaluator;
            }
            condition.resetOptimizedExpression();
        }
        condition.setConditionEvaluator(DefaultConditionEvaluator.INSTANCE);
        if (!isBooleanType(methodType)) {
            if (condition.getParams().length != 1) {
                BindHelper.processError(
                        "Condition expression must return a boolean type if it uses condition parameters.",
                        source,
                        bindingContext);
                return DefaultConditionEvaluator.INSTANCE;
            }
            var valueType = ConditionValueCast.findType(condition, methodType);
            if (valueType != null) {
                condition.setComparisonCast(makeValueCast(condition, valueType));
            } else {
                var openCast = bindingContext.getCast(methodType, condition.getParams()[0].getType());
                if (openCast.isImplicit()) {
                    condition.setComparisonCast(openCast);
                }
            }
        }
        return DefaultConditionEvaluator.INSTANCE;
    }

    private IOpenCast makeValueCast(ICondition condition, IOpenClass valueType) {
        return new ConditionValueCast(valueType,
                condition.getName(),
                table.getName(),
                openl.getBinder().getCastFactory());
    }

    private static boolean isBooleanType(IOpenClass methodType) {
        return JavaOpenClass.BOOLEAN.equals(methodType) || JavaOpenClass.getOpenClass(Boolean.class)
                .equals(methodType);
    }

    /**
     * Builds an evaluator for a condition that mentions the column parameters, splitting a static check off the
     * expression when the expression alone cannot be indexed.
     *
     * <p>Returns {@code null} when the condition has to be evaluated row by row.
     */
    private IConditionEvaluator makeDependentParamsEvaluator(ICondition condition,
                                                             int index,
                                                             IBindingContext bindingContext) {
        var conditions = conditionsOfTheSameDimension(index);
        var conditionEvaluator = DependentParametersOptimizedAlgorithm
                .makeEvaluator(condition, signature, bindingContext, conditions);
        if (conditionEvaluator == null && condition.optimizeExpression(signature, openl, bindingContext)) {
            conditionEvaluator = DependentParametersOptimizedAlgorithm
                    .makeEvaluator(condition, signature, bindingContext, conditions);
            if (conditionEvaluator == null) {
                condition.resetOptimizedExpression();
            }
        }
        return conditionEvaluator;
    }

    /**
     * Returns the columns whose values are numbered by the same rules as the column at the given position.
     *
     * <p>A lookup table evaluates its vertical and its horizontal conditions with rule numbers of their own, so a
     * column of one dimension cannot read the values of a column of the other one.
     */
    private ICondition[] conditionsOfTheSameDimension(int index) {
        var vConditions = table.getDtInfo().getNumberVConditions();
        var from = index < vConditions ? 0 : vConditions;
        var to = index < vConditions ? Math.min(vConditions, table.getNumberOfConditions())
                : table.getNumberOfConditions();
        var conditions = new ICondition[to - from];
        for (var i = from; i < to; i++) {
            conditions[i - from] = table.getCondition(i);
        }
        return conditions;
    }

    /**
     * Attaches the evaluator to the condition and compiles the expression that gives the value to look up.
     */
    private void applyDependentParamsEvaluator(ICondition condition, IConditionEvaluator conditionEvaluator) {
        condition.setConditionEvaluator(conditionEvaluator);
        var evaluator = makeOptimizedConditionMethodEvaluator(signature, conditionEvaluator.getOptimizedSourceCode());
        if (evaluator == null) {
            evaluator = makeDependentParamsIndexedConditionMethodEvaluator(condition,
                    signature,
                    conditionEvaluator.getOptimizedSourceCode());
        }
        condition.setEvaluator(evaluator);
    }

    private boolean checkOtherColumnParametersInExpression(Condition condition) {
        var dependencies = new RulesBindingDependencies();
        condition.getMethod().updateDependency(dependencies);
        for (IOpenField field : dependencies.getFieldsMap().values()) {
            field = Condition.getLocalField(field);
            if (field instanceof ConditionOrActionParameterField || field instanceof ConditionOrActionDirectParameterField) {
                return true;
            }
        }
        return false;
    }

    private static boolean checkConditionParameterUsedInExpression(ICondition condition) {
        var identifiers = DecisionTableUtils.extractIdentifiers(condition);
        for (IParameterDeclaration condParam : condition.getParams()) {
            if (identifiers.stream()
                    .anyMatch(identifierNode -> condParam.getName() != null && condParam.getName()
                            .equalsIgnoreCase(identifierNode.getIdentifier()))) {
                return true;
            }
        }
        return identifiers.stream()
                .anyMatch(identifierNode -> Objects.equals(SpreadsheetStructureBuilder.DOLLAR_SIGN + condition.getName(),
                        identifierNode.getIdentifier()));
    }

    private static boolean checkRuleIdOrRuleNameInExpression(ICondition condition) {
        var identifiers = DecisionTableUtils.extractIdentifiers(condition);
        return identifiers.stream()
                .anyMatch(e -> "$Rule".equals(e.getIdentifier()) || "$RuleId".equals(e.getIdentifier()));
    }

    private Invokable makeOptimizedConditionMethodEvaluator(ICondition condition, IMethodSignature signature) {
        return makeOptimizedConditionMethodEvaluator(signature,
                DecisionTableUtils.getConditionSourceCode(condition));
    }

    private static Invokable makeOptimizedConditionMethodEvaluator(IMethodSignature signature, String code) {
        for (var i = 0; i < signature.getNumberOfParameters(); i++) {
            var pname = signature.getParameterName(i);
            if (pname.equals(code)) {
                return new ParameterMethodCaller(i);
            }
        }
        return null;
    }

    private Invokable makeDependentParamsIndexedConditionMethodEvaluator(ICondition condition,
                                                                                IMethodSignature signature,
                                                                                String optimizedCode) {
        var conditionSource = condition.getSourceCodeModule();
        var v = conditionSource == null ? null : conditionSource.getCode();
        if (optimizedCode != null && !optimizedCode.equals(v)) {
            String p = cutExpressionRoot(optimizedCode);
            for (var i = 0; i < signature.getNumberOfParameters(); i++) {
                var pname = signature.getParameterName(i);
                if (pname.equals(p)) {
                    IOpenClass type = findExpressionType(signature.getParameterType(i), optimizedCode);
                    return invoker(signature, type == null ? JavaOpenClass.VOID : type, optimizedCode);
                }
            }
        }
        return null;
    }

    private Invokable invoker(IMethodSignature signature, IOpenClass resultType, String sourceCode) {
        var methodHeader = new OpenMethodHeader("run",resultType, signature, null);
        var cxt = new BindingContext(openl.getBinder(), null, openl);
        return OpenLManager.makeMethod(openl, new StringSourceCodeModule(sourceCode, null), methodHeader, cxt);
    }
}
