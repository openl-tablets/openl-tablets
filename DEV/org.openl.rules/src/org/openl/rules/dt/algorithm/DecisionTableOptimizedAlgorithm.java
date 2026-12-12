package org.openl.rules.dt.algorithm;

import java.util.ArrayList;
import java.util.Date;
import java.util.Objects;

import lombok.Getter;

import org.openl.binding.BindingDependencies;
import org.openl.binding.IBindingContext;
import org.openl.binding.impl.BindHelper;
import org.openl.domain.IIntIterator;
import org.openl.domain.IIntSelector;
import org.openl.rules.binding.RulesBindingDependencies;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.dt.DecisionTableRuleNode;
import org.openl.rules.dt.algorithm.evaluator.CombinedRangeIndexEvaluator;
import org.openl.rules.dt.algorithm.evaluator.ContainsInArrayIndexedEvaluator;
import org.openl.rules.dt.algorithm.evaluator.ContainsInArrayIndexedEvaluatorV2;
import org.openl.rules.dt.algorithm.evaluator.ContainsInOrNotInArrayIndexedEvaluator;
import org.openl.rules.dt.algorithm.evaluator.DefaultConditionEvaluator;
import org.openl.rules.dt.algorithm.evaluator.EqualsIndexedEvaluator;
import org.openl.rules.dt.algorithm.evaluator.EqualsIndexedEvaluatorV2;
import org.openl.rules.dt.algorithm.evaluator.IConditionEvaluator;
import org.openl.rules.dt.data.ConditionOrActionDirectParameterField;
import org.openl.rules.dt.data.ConditionOrActionParameterField;
import org.openl.rules.dt.element.ConditionCasts;
import org.openl.rules.dt.element.ConditionHelper;
import org.openl.rules.dt.element.ICondition;
import org.openl.rules.dt.index.IRuleIndex;
import org.openl.rules.dt.type.BooleanAdaptorFactory;
import org.openl.rules.dt.type.BooleanTypeAdaptor;
import org.openl.rules.dt.type.CharRangeAdaptor;
import org.openl.rules.dt.type.DateRangeAdaptor;
import org.openl.rules.dt.type.DoubleRangeAdaptor;
import org.openl.rules.dt.type.DoubleRangeForIntRangeAdaptor;
import org.openl.rules.dt.type.IRangeAdaptor;
import org.openl.rules.dt.type.IntRangeAdaptor;
import org.openl.rules.dt.type.StringRangeAdaptor;
import org.openl.rules.helpers.CharRange;
import org.openl.rules.helpers.DateRange;
import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;
import org.openl.rules.helpers.NumberUtils;
import org.openl.rules.helpers.StringRange;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IParameterDeclaration;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ClassUtils;
import org.openl.vm.IRuntimeEnv;

/**
 * The basic algorithm for decision table (DT) evaluation is straightforward (let's consider table with conditions and
 * actions as columns and rules as rows - you remember that OpenL Tablets allow both this and transposed orientation):
 *
 * <ol>
 * <li>For each rule (row) from the top to the bottom of the table evaluate conditions from the left to the right</li>
 * <li>If all conditions are true, execute all the actions in the rule from the left to the right, if any condition is
 * false stop evaluating conditions, go to the next rule</li>
 * <li>If the action is non-empty return action then return the value of the action (stops the evaluation)</li>
 * <li>If no rules left then return <code>null</code></li>
 * </ol>
 * The logic of the algorithm must be kept intact in all optimization implementations, unless some permutations are
 * explicitly allowed.
 *
 * <p>
 * The goal of optimizations is to decrease the number of condition checking required to determine which rule actions
 * need to be executed. Action optimizations are not considered, even though some improvements could be possible.
 * Sometimes the best results may be achieved by changing the order of conditions(columns) and rules(rows) but these
 * approaches will change the algorithm's logic and must be used with caution. We are not going to implement these
 * approaches at this point, but will give some guidelines to users on how to re-arrange rule tables to achieve better
 * performance.
 *
 * <p>
 * Out of the class of optimization algorithms that do not change the order of conditions or rules we are going to
 * consider ones that optimize condition checking in one condition (column) at the time. In decision table with multiple
 * conditions the algorithm will create a tree of the optimized nodes. The time of the of the tree traversing will equal
 * the sum of times required to calculate each node.
 *
 * <p>
 * The optimization algorithms that deal with single condition can be classified as follows:
 * <li>Condition Sharing algorithm.<br>
 * Merge all the rows that share the same condition data into one node. Then calculate condition only once for all rules
 * that share the same condition. The algorithm can be extended to achieve even better results if we allow the
 * pseudo-data keyword <i>else</i>. The advantage of this algorithm is in it's universal applicability - it does not
 * depend on the nature of condition expression. The disadvantage is in it's low performance improvement - it's expected
 * average performance is n/s - where n is the total number of conditions and s = n/u where u is the number of unique
 * conditions. We see that the more unique conditions the column has, the less is performance advantage of this method.
 *
 * <p>
 * <li>Indexing<br>
 * Calculate condition input value and determine which rules to fire using some kind of index. The performance will be
 * determined by the index speed. For example, if index is implemented as a HashMap (for equality checks) the
 * performance is expected to be constant, if as a TreeMap - log (u), where u is number of unique conditions.
 * Interestingly, for indexing algorithms, the more is the number of shared conditions or empty conditions, the less is
 * performance improvement - quite the opposite to the Condition Sharing algorithm.<br>
 *
 * <h3>Applicability of the Algorithms</h3>
 *
 * <p>
 * Both algorithms are single-condition(column) based. Both work only if rule condition expression does not change it's
 * value during the course of DT evaluation. In other words, the Decision Table rules do not change attributes that
 * participate in condition evaluation. For indexing the additional requirement is necessary - the index value should be
 * known at compile time. It excludes conditions with dynamic formulas as cell values.
 *
 * <p>
 * If a Decision Table does not conform to these assumptions, you should not use optimizations. It is also recommended
 * that you take another look at your design and ask yourself: was it really necessary to produce such a twisted
 * logic?</span>
 *
 *
 * <h3>Explicit Indexing Optimization</h3>
 * <p>
 * Generally speaking, it would be nice to have system automatically apply optimizations, when appropriate, would not
 * it? In reality there are always the cases where one does not want optimization happen for some reason, for example
 * condition calls a function with side effects.. This would require us to provide some facility to suppress
 * optimization on column and/or table level, and this might unnecessary complicate DT structure.
 *
 * <p>
 * Fortunately, we were lucky to come up with an approach that gives the developer an explicit control over (indexing)
 * optimization at the same time <i>reducing</i> the total amount of the code in the condition. To understand the
 * approach, one needs to relize that<br/>
 * a) indexing is possible only for some very well defined operations, like equality or range checks<br/>
 * and<br/>
 * b) the index has to be calculated in advance
 *
 * <p>
 * For example we have condition
 * <p/>
 * <code>driver.type == type</code>
 * <p/>
 * <p>
 * where <code>driver.type</code> is tested value and <code>type</code> is rule condition parameter against which the
 * tested value is being checked. We could parse the code and figure it out automatically - but we decided to simplify
 * our task by putting a bit more responsibility (and control too) into developer's hands. If the condition expression
 * will be just
 * <p/>
 * <code>driver.type</code>
 * <p/>
 * the parser will easily recognize that it does not depend on rule parameters at all. This can be used as the hint that
 * the condition needs to be optimized. The structure of parameters will determine the type of index using this table:
 *
 * <table border="1">
 * <tbody>
 * <tr>
 * <th>Expr Type</th>
 * <th>N Params</th>
 * <th>Param Type</th>
 * <th>Condition</th>
 * <th>Index Performance</th>
 * </tr>
 * <tr>
 * <td>any T x</td>
 * <td align="center">1</td>
 * <td>T value</td>
 * <td><code>x == value</code></td>
 * <td>Constant(HashMap) performance</td>
 * </tr>
 * <tr>
 * <td>any T x</td>
 * <td align="center">1</td>
 * <td>T[] ary</td>
 * <td><code>contains(ary, x)</code></td>
 * <td>Constant(HashMap) performance</td>
 * </tr>
 * <tr>
 * <td>any T[] ary</td>
 * <td align="center">1</td>
 * <td>T value</td>
 * <td><code>contains(ary, value)</code></td>
 * <td>Constant(HashMap) performance per array element</td>
 * </tr>
 * <tr>
 * <td>Comparable T x</td>
 * <td align="center">2</td>
 * <td>T min, T max</td>
 * <td><code>min &lt;= x &&amp; x &lt;  max</code></td>
 * <td><code>log(n)</code>(TreeMap) performance</td>
 * </tr>
 * <tr>
 * <td>any T x</td>
 * <td align="center">2</td>
 * <td>&lt;in|not in&gt; Enum isIn, T[] ary</td>
 * <td><code>isIn == in ? contains(ary, x) : !contains(ary, x) </code></td>
 * <td>Constant(HashMap) performance</td>
 * </tr>
 *
 * </tbody>
 * </table>
 * <p>
 * The OpenL Tablets Decision Table Optimizer will automatically recognize these conditions and create indexes for
 * them.<br/>
 * The advantages of the suggested approach are summarized here:
 *
 * <ul>
 * <li>there is less code to type and therefore less to read, less places to make typos etc.</li>
 * <li>there is less to compile and parse, the less work for the compiler or optimizer to determine programmer's
 * intentions == better performance and less errors
 * <li>optimization algorithm is easy to turn on or off for any condition, it is easy to predict what kind of
 * optimization will be used for particular kind of data, there would not be any "black box magic". Eventually we are
 * going not only publish all the optimization algorithms, but also provide formula-based estimates for their expected
 * performance. This will provide the basis for static compile-time performance analysis</li>
 * </ul>
 * <p>
 *
 * @author sshor
 */
public class DecisionTableOptimizedAlgorithm implements IDecisionTableAlgorithm {

    /**
     * There is one evaluator per condition in DT
     */
    private final ConditionToEvaluatorHolder[] evaluators;
    private final IRuleIndex indexRoot;
    private final IndexInfo info;
    private BindingDependencies dependencies;

    DecisionTableOptimizedAlgorithm(IConditionEvaluator[] evaluators, DecisionTable table, IndexInfo info) {
        this.evaluators = initEvaluators(evaluators, table, info);
        this.info = info;
        this.indexRoot = buildIndex(info);
        this.dependencies = new RulesBindingDependencies();
        table.updateDependency(dependencies);
    }

    private static IRangeAdaptor<?, ? extends Comparable<?>> getRangeAdaptor(IOpenClass methodType,
                                                                                            IOpenClass paramType) {
        if (NumberUtils.isNonFloatPointType(methodType.getInstanceClass()) && isIntRangeType(paramType)) {
            return IntRangeAdaptor.getInstance();
        }
        if (NumberUtils.isFloatPointType(methodType.getInstanceClass()) && isIntRangeType(paramType)) {
            return DoubleRangeForIntRangeAdaptor.getInstance();
        }
        if (NumberUtils.isNumberType(methodType.getInstanceClass()) && isDoubleRangeType(paramType)) {
            return DoubleRangeAdaptor.getInstance();
        }
        if (isCharType(methodType) && isCharRangeType(paramType)) {
            return CharRangeAdaptor.getInstance();
        }
        if (isDateType(methodType) && isDateRangeType(paramType)) {
            return DateRangeAdaptor.getInstance();
        }
        if (isStringType(methodType) && isStringRangeType(paramType)) {
            return StringRangeAdaptor.getInstance();
        }
        return null;
    }

    private static boolean isDoubleRangeType(IOpenClass type) {
        return DoubleRange.class == type.getInstanceClass();
    }

    private static boolean isIntRangeType(IOpenClass type) {
        return IntRange.class == type.getInstanceClass();
    }

    private static boolean isCharRangeType(IOpenClass type) {
        return CharRange.class == type.getInstanceClass();
    }

    private static boolean isStringRangeType(IOpenClass type) {
        return StringRange.class == type.getInstanceClass();
    }

    private static boolean isDateRangeType(IOpenClass type) {
        return DateRange.class == type.getInstanceClass();
    }

    private static boolean isCharType(IOpenClass type) {
        return ClassUtils.isAssignable(type.getInstanceClass(), Character.class);
    }

    private static boolean isStringType(IOpenClass type) {
        return ClassUtils.isAssignable(type.getInstanceClass(), CharSequence.class);
    }

    private static boolean isDateType(IOpenClass type) {
        return ClassUtils.isAssignable(type.getInstanceClass(), Date.class);
    }

    public static IConditionEvaluator makeEvaluator(ICondition condition,
                                                    IOpenClass conditionMethodType,
                                                    IBindingContext bindingContext) {
        var params = condition.getParams();
        IConditionEvaluator evaluator = null;
        if (params.length == 1) {
            evaluator = makeOneParameterEvaluator(condition, params, conditionMethodType, bindingContext);
        } else if (params.length == 2) {
            evaluator = makeTwoParametersEvaluator(params, conditionMethodType, bindingContext);
        }
        if (evaluator != null) {
            return evaluator;
        }

        if (JavaOpenClass.BOOLEAN.equals(conditionMethodType) || JavaOpenClass.getOpenClass(Boolean.class)
                .equals(conditionMethodType)) {
            return DefaultConditionEvaluator.INSTANCE;
        }

        var names = new ArrayList<String>();
        for (IParameterDeclaration parameterDeclaration : params) {
            var name = parameterDeclaration.getType().getName();
            names.add(name);
        }

        var message = "Cannot build an evaluator for condition '%s' with parameters '%s' and method parameter '%s'.".formatted(
                condition.getName(),
                String.join(", ", names),
                conditionMethodType.getName());

        BindHelper.processError(message, condition.getUserDefinedExpressionSource(), bindingContext);
        return DefaultConditionEvaluator.INSTANCE;
    }

    /**
     * Builds an indexed evaluator for a condition with one parameter.
     *
     * @return the evaluator, or {@code null} when the condition cannot be indexed
     */
    @SuppressWarnings("unchecked")
    private static IConditionEvaluator makeOneParameterEvaluator(ICondition condition,
                                                                 IParameterDeclaration[] params,
                                                                 IOpenClass conditionMethodType,
                                                                 IBindingContext bindingContext) {
        var conditionParamType = params[0].getType();

        ConditionCasts conditionCasts = ConditionHelper
                .findConditionCasts(conditionParamType, conditionMethodType, bindingContext);

        if (conditionCasts.isCastToInputTypeExists()) {
            return condition.getNumberOfEmptyRules(0) > 1 ? new EqualsIndexedEvaluatorV2(conditionCasts)
                    : new EqualsIndexedEvaluator(conditionCasts);
        }

        var aggregateInfo = conditionParamType.getAggregateInfo();

        if (aggregateInfo.isAggregate(conditionParamType)) {
            ConditionCasts aggregateConditionCasts = ConditionHelper.findConditionCasts(aggregateInfo
                    .getComponentType(conditionParamType), conditionMethodType, bindingContext);
            if (aggregateConditionCasts.isCastToConditionTypeExists() || aggregateConditionCasts
                    .isCastToInputTypeExists() && !conditionMethodType.isArray()) {
                return condition.getNumberOfEmptyRules(0) > 1
                        ? new ContainsInArrayIndexedEvaluatorV2(aggregateConditionCasts)
                        : new ContainsInArrayIndexedEvaluator(aggregateConditionCasts);
            }
        }

        var rangeAdaptor = getRangeAdaptor(conditionMethodType,
                conditionParamType);

        if (rangeAdaptor != null) {
            return new CombinedRangeIndexEvaluator(
                    (IRangeAdaptor<Object, ? extends Comparable<Object>>) rangeAdaptor,
                    1,
                    ConditionHelper.getConditionCastsWithNoCasts());
        }

        if (conditionCasts.isCastToConditionTypeExists()) {
            return condition.getNumberOfEmptyRules(0) > 1
                    ? new EqualsIndexedEvaluatorV2(conditionCasts)
                    : new EqualsIndexedEvaluator(conditionCasts);
        }
        return null;
    }

    /**
     * Builds an indexed evaluator for a condition with two parameters.
     *
     * @return the evaluator, or {@code null} when the condition cannot be indexed
     */
    private static IConditionEvaluator makeTwoParametersEvaluator(IParameterDeclaration[] params,
                                                                  IOpenClass conditionMethodType,
                                                                  IBindingContext bindingContext) {
        var conditionParamType0 = params[0].getType();
        var conditionParamType1 = params[1].getType();

        ConditionCasts conditionCasts = ConditionHelper
                .findConditionCasts(conditionParamType0, conditionMethodType, bindingContext);

        if ((conditionCasts.atLeastOneExists()) && Objects.equals(conditionParamType0, conditionParamType1)) {
            Class<?> clazz = conditionMethodType.getInstanceClass();
            if (clazz == byte.class || clazz == short.class || clazz == int.class || clazz == long.class
                    || clazz == float.class || clazz == double.class || ClassUtils
                    .isAssignable(clazz, Comparable.class)) {
                return new CombinedRangeIndexEvaluator(null, 2, conditionCasts);
            }
        }

        var aggregateInfo = conditionParamType1.getAggregateInfo();
        if (aggregateInfo.isAggregate(
                conditionParamType1) && aggregateInfo.getComponentType(conditionParamType1) == conditionMethodType) {
            BooleanTypeAdaptor booleanTypeAdaptor = BooleanAdaptorFactory.getAdaptor(conditionParamType0);

            if (booleanTypeAdaptor != null) {
                return new ContainsInOrNotInArrayIndexedEvaluator(booleanTypeAdaptor);
            }
        }
        return null;
    }

    private ConditionToEvaluatorHolder[] initEvaluators(IConditionEvaluator[] evaluators,
                                                        DecisionTable table,
                                                        IndexInfo info) {
        if (table.getNumberOfConditions() <= info.fromCondition || info.fromCondition > info.toCondition) {
            return ConditionToEvaluatorHolder.EMPTY_ARRAY;
        }
        var evalToConds = new ArrayList<ConditionToEvaluatorHolder>(evaluators.length);
        for (var j = info.fromCondition; j <= info.toCondition; j++) {
            var eval = evaluators[j];
            var condition = table.getCondition(j);
            if (eval instanceof ContainsInArrayIndexedEvaluatorV2 containsInArrayIndexedEvaluatorV2) {
                final var maxArrayLength = containsInArrayIndexedEvaluatorV2.getMaxArrayLength(condition,
                        info.makeRuleIterator());
                if (maxArrayLength > 1 && !condition.isOptimizedExpression()) {
                    // Replace with more fast evaluator
                    eval = containsInArrayIndexedEvaluatorV2.toV1();
                }
            }
            var pair = new ConditionToEvaluatorHolder(condition, eval, info);
            evalToConds.add(pair);
        }
        evalToConds.sort(ConditionToEvaluatorHolder::compareIndexes);
        return evalToConds.toArray(ConditionToEvaluatorHolder.EMPTY_ARRAY);
    }

    private IRuleIndex buildIndex(IndexInfo info) {
        if (evaluators.length == 0) {
            return null;
        }
        var firstPair = evaluators[0];
        if (!firstPair.isIndexed()) {
            return null;
        }
        var rootIndex = firstPair.makeIndex(info.makeRuleIterator());
        indexNodes(rootIndex, 1, info);
        return rootIndex;
    }

    private void indexNodes(IRuleIndex index, int condN, IndexInfo info) {
        if (index == null || condN >= evaluators.length) {
            return;
        }

        var pair = evaluators[condN];
        if (!pair.isIndexed()) {
            return;
        }

        for (DecisionTableRuleNode node : index.nodes()) {
            indexNode(node, condN, info);
        }
        indexNode(index.getEmptyOrFormulaNodes(), condN, info);
    }

    private void indexNode(DecisionTableRuleNode node, int condN, IndexInfo info) {
        var pair = evaluators[condN];
        var nodeIndex = pair.makeIndex(node.getRulesIterator());
        node.setNextIndex(nodeIndex);

        indexNodes(nodeIndex, condN + 1, info);
    }

    private Object evaluateTestValue(ICondition condition, Object target, Object[] dtparams, IRuntimeEnv env) {
        return condition.getEvaluator().invoke(target, dtparams, env);
    }

    /**
     * Clears condition's param values.
     * <p>
     * Memory optimization: clear condition values because this values will be used in index(only if it condition is not
     * used).
     */
    @Override
    public void cleanParamValuesForIndexedConditions() {
        if (dependencies != null) {
            for (ConditionToEvaluatorHolder eval : evaluators) {
                if (eval.isIndexed() && !eval.getCondition().hasFormulas()
                        && !isDependencyOnConditionExists(eval.getCondition())) {
                    eval.getCondition().clearParamValues();
                }
            }
            // we do not need dependencies after clearing conditions
            dependencies = null;
        }
    }

    private boolean isDependencyOnConditionExists(ICondition condition) {
        for (IOpenField field : dependencies.getFieldsMap().values()) {
            if (field instanceof ConditionOrActionParameterField parameterField && parameterField
                    .getConditionOrAction() == condition) {
                return true;
            }
            if (field instanceof ConditionOrActionDirectParameterField parameterField && parameterField
                    .getConditionOrAction() == condition) {
                return true;
            }
        }
        return false;
    }

    /**
     * This method produces the iterator over the set of rules in DT. It has to retain the order of the rules.
     * <p>
     * An optimized algorithm has 2 distinct steps:
     * <p>
     * 1) Create initial discriminate rules set using indexing in initial conditions.
     * <p>
     * 2) Iterate over the initial set using remaining conditions as selectors; not-optimized algorithm has the whole
     * rules set as initial.
     * <p>
     * Performance. From the algorithm definition it is clear, that step 1 of algorithm is performed with constant or
     * near constant speed with regard to the number of the rules. The performance of the part 2 is largely dependent
     * the size of the resulting rules set.
     *
     * @return iterator over <b>rule indexes</b> - integer iterator.
     */
    @Override
    public IIntIterator checkedRules(Object target, Object[] params, IRuntimeEnv env) {
        IIntIterator iterator = null;
        var conditionNumber = 0;

        if (indexRoot == null) {
            iterator = info.makeRuleIterator();
        } else {
            var index = indexRoot;
            DecisionTableRuleNode node = null;
            while (conditionNumber < evaluators.length) {
                var condition = evaluators[conditionNumber].getCondition();
                Boolean staticResult = null;
                if (index.isBlank()) {
                    // every rule left leaves the cell blank, so the expression is not evaluated
                    staticResult = Boolean.FALSE;
                } else if (condition.isOptimizedExpression()) {
                    staticResult = condition.evaluateStaticDecision(params, env);
                }
                index = env.getTracer().wrap(this, index, condition);
                // a static answer stands for every rule of the index, so there is nothing to look up
                var testValue = staticResult == null ? evaluateTestValue(condition, target, params, env) : null;

                node = index.findNode(testValue, staticResult, node);
                env.getTracer().put(this, "index", condition, node, true);

                if (!node.hasIndex()) {
                    iterator = node.getRulesIterator();
                    conditionNumber += 1;
                    break;
                }

                index = node.getNextIndex();
                conditionNumber++;
            }
        }

        return checkedOneByOne(iterator, conditionNumber, target, params, env);
    }

    /**
     * Checks the rules the indexes have left one by one: the rules with a formula of the indexed conditions, and
     * every rule by the conditions without an index.
     *
     * @param indexed the number of the conditions answered by an index
     */
    private IIntIterator checkedOneByOne(IIntIterator rules,
                                         int indexed,
                                         Object target,
                                         Object[] params,
                                         IRuntimeEnv env) {
        var iterator = rules;
        for (var conditionNumber = 0; conditionNumber < evaluators.length; conditionNumber++) {
            var pair = evaluators[conditionNumber];
            IIntSelector sel = null;
            if (conditionNumber >= indexed) {
                sel = pair.selector(target, params, env);
            } else if (pair.checksFormulasByExpression()) {
                // the index keeps the rules with a formula beside the blank ones, so they are checked here
                sel = pair.formulaRules(target, params, env);
            }
            if (sel != null) {
                iterator = iterator.select(env.getTracer().wrap(this, sel, pair.getCondition()));
            }
        }

        return iterator;
    }

    private static class ConditionToEvaluatorHolder {

        static final ConditionToEvaluatorHolder[] EMPTY_ARRAY = new ConditionToEvaluatorHolder[0];
        private final IndexInfo localInfo;
        private int uniqueKeysSize = -1;
        @Getter
        private final ICondition condition;
        @Getter
        private final IConditionEvaluator evaluator;

        ConditionToEvaluatorHolder(ICondition condition, IConditionEvaluator evaluator, IndexInfo localInfo) {
            this.condition = condition;
            this.evaluator = evaluator;
            this.localInfo = localInfo;
        }

        /**
         * Whether the rules of the condition are found in an index.
         *
         * <p>A condition with formulas is indexed when its expression compares the input with the values of the
         * column. The index takes the rules written as values, and the rules with a formula are checked by the
         * expression one by one.
         */
        public boolean isIndexed() {
            return evaluator.isIndexed() && (!condition.hasFormulas() || evaluator.getOptimizedSourceCode() != null);
        }

        boolean checksFormulasByExpression() {
            return condition.hasFormulas() && evaluator.isIndexed() && evaluator.getOptimizedSourceCode() != null;
        }

        /** Checks the rules one by one: by the expression of the condition when a rule may have a formula. */
        IIntSelector selector(Object target, Object[] params, IRuntimeEnv env) {
            var rowByRow = checksFormulasByExpression() ? DefaultConditionEvaluator.INSTANCE : evaluator;
            return rowByRow.getSelector(condition, target, params, env);
        }

        /** Checks the rules with a formula by the expression of the condition and lets the other rules pass. */
        IIntSelector formulaRules(Object target, Object[] params, IRuntimeEnv env) {
            var byExpression = DefaultConditionEvaluator.INSTANCE.getSelector(condition, target, params, env);
            return ruleN -> !(condition.hasFormula(ruleN) || lacksBound(ruleN)) || byExpression.select(ruleN);
        }

        /**
         * Whether a rule has one of its two bounds blank. The expression of a condition with formulas takes no value
         * for such a rule, and the index every value on that side, so the expression checks it as well.
         */
        private boolean lacksBound(int ruleN) {
            if (!(evaluator instanceof CombinedRangeIndexEvaluator) || condition.isEmpty(ruleN)) {
                return false;
            }
            for (var i = 0; i < condition.getParams().length; i++) {
                if (condition.getParamValue(i, ruleN) == null) {
                    return true;
                }
            }
            return false;
        }

        public IRuleIndex makeIndex(IIntIterator it) {
            return evaluator.makeIndex(condition, it);
        }

        /**
         * Compares the conditions in the order they are evaluated. An indexed condition goes before a not indexed one.
         * <p>
         * Two equality indexes go from the fewer unique keys to the more. Other indexes go by the priorities of their
         * evaluators.
         */
        private int compareIndexes(ConditionToEvaluatorHolder o) {
            if (!this.isIndexed() && !o.isIndexed()) {
                return 0;
            }
            if (this.isIndexed() && !o.isIndexed()) {
                return -1;
            }
            if (!this.isIndexed() && o.isIndexed()) {
                return 1;
            }
            if (this.isEqualsIndex() && o.isEqualsIndex()) {
                return Integer.compare(this.getUniqueKeysSize(), o.getUniqueKeysSize());
            }
            return Integer.compare(this.evaluator.getPriority(), o.evaluator.getPriority());
        }

        private boolean isEqualsIndex() {
            return this.evaluator instanceof EqualsIndexedEvaluator || this.evaluator instanceof ContainsInArrayIndexedEvaluator;
        }

        private int getUniqueKeysSize() {
            if (uniqueKeysSize < 0) {
                uniqueKeysSize = evaluator.countUniqueKeys(condition, localInfo.makeRuleIterator());
            }
            return uniqueKeysSize;
        }
    }
}
