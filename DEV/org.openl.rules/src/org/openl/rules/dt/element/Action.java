package org.openl.rules.dt.element;

import java.lang.reflect.Array;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.rules.calc.CustomSpreadsheetResultOpenClass;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.calc.SpreadsheetResultOpenClass;
import org.openl.rules.dt.DTScale;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.dt.data.RuleExecutionObject;
import org.openl.rules.dt.storage.StorageUtils;
import org.openl.rules.enumeration.DTEmptyResultProcessingEnum;
import org.openl.rules.lang.xls.binding.wrapper.WrapperLogic;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.ILogicalTable;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.ISyntaxNode;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.types.IDynamicObject;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethodHeader;
import org.openl.types.IParameterDeclaration;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.impl.ParameterDeclaration;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ArrayElements;
import org.openl.util.ClassUtils;
import org.openl.util.DateTool;
import org.openl.util.StringUtils;
import org.openl.vm.IRuntimeEnv;
import org.openl.vm.SimpleRuntimeEnv;

public class Action extends FunctionalRow implements IAction {

    private static final String EXTRA_RET = "e$x$t$r$a$R$e$t";
    private boolean isSingleReturnParam;
    private IOpenClass returnType;
    private IOpenClass singleActionReturnType;
    private int singleActionReturnTypeDim;
    private final ActionType actionType;
    private final boolean skipEmptyResult;

    public Action(String name,
                  int row,
                  ILogicalTable decisionTable,
                  ActionType actionType,
                  DTScale.RowScale scale,
                  DecisionTable decisionTableInvocableMethod) {
        super(name, row, decisionTable, scale);
        this.actionType = actionType;
        var methodProperties = decisionTableInvocableMethod.getMethodProperties();
        this.skipEmptyResult = methodProperties != null
                && DTEmptyResultProcessingEnum.SKIP == methodProperties.getEmptyResultProcessing();
    }

    @Override
    public boolean isCondition() {
        return false;
    }

    @Override
    public boolean isReturnAction() {
        return ActionType.RETURN == actionType;
    }

    @Override
    public boolean isCollectReturnKeyAction() {
        return ActionType.COLLECT_RETURN_KEY == actionType;
    }

    @Override
    public boolean isCollectReturnAction() {
        return ActionType.COLLECT_RETURN == actionType;
    }

    @Override
    public @Nullable Object executeAction(int ruleN, Object target, Object[] params, IRuntimeEnv env) {

        if (isSingleReturnParam) {
            if (skipEmptyResult && isEmpty(ruleN)) {
                return null;
            }

            var returnValue = getStorageValue(0, ruleN);
            if (StorageUtils.isFormula(returnValue)) {
                // only a formula reads the rule it runs for
                returnValue = loadValue(0, ruleN, ruleOf(target, ruleN, env), params, env);
            } else {
                returnValue = DateTool.copyDates(returnValue);
            }
            var method = getMethod();
            var methodType = method.getType();

            // Check that returnValue object has the same type as a return type
            // of method. If they are same return returnValue as result of
            // execution.
            //
            if (returnValue == null || ClassUtils.isAssignable(returnValue.getClass(), methodType.getInstanceClass())) {
                return ifSpreadsheetResultUseDTSprType(returnValue, env);
            }

            // At this point of action execution we have the result value, but it
            // has different type than return type of method. We should skip
            // optimization for this step and invoke method.
            //
        }

        return ifSpreadsheetResultUseDTSprType(
                executeActionInternal(ruleN, ruleOf(target, ruleN, env), params, env), env);
    }

    /** The target that knows the rule, for a formula reading the rule or its parameters. */
    private Object ruleOf(Object target, int ruleN, IRuntimeEnv env) {
        return target instanceof IDynamicObject object
                ? new RuleExecutionObject(ruleExecutionType, object, ruleN, poolOf(env))
                : target;
    }

    private void setCustomSpreadsheetResultOpenClassToArray(Object o,
                                                            int dimension,
                                                            CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass) {
        if (o == null) {
            return;
        }
        if (dimension > 0) {
            var size = Array.getLength(o);
            if (dimension == 1) {
                for (var i = 0; i < size; i++) {
                    Object v = ArrayElements.get(o, i);
                    var g = setCustomSpreadsheetResultOpenClassToArray(v, customSpreadsheetResultOpenClass);
                    ArrayElements.set(o, i, g);
                }
            } else {
                for (var i = 0; i < size; i++) {
                    setCustomSpreadsheetResultOpenClassToArray(ArrayElements.get(o, i),
                            dimension - 1,
                            customSpreadsheetResultOpenClass);
                }
            }
        }
    }

    private Object setCustomSpreadsheetResultOpenClassToArray(Object e,
                                                              CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass) {
        if (e instanceof SpreadsheetResult spreadsheetResult) {
            var newSpreadsheetResult = new SpreadsheetResult(spreadsheetResult);
            newSpreadsheetResult.setCustomSpreadsheetResultOpenClass(customSpreadsheetResultOpenClass);
            return newSpreadsheetResult;
        }
        return e;
    }

    private Object ifSpreadsheetResultUseDTSprType(Object value, IRuntimeEnv env) {
        if (singleActionReturnType instanceof CustomSpreadsheetResultOpenClass) {
            SimpleRuntimeEnv simpleRuntimeEnv = WrapperLogic.extractSimpleRulesRuntimeEnv(env);
            var methodWrapper = simpleRuntimeEnv.getMethodWrapper();
            var t = methodWrapper.getType();
            if (t.isArray()) {
                t = t.getComponentClass();
            }
            if (singleActionReturnTypeDim == 0) {
                return setCustomSpreadsheetResultOpenClassToArray(value, (CustomSpreadsheetResultOpenClass) t);
            }
            setCustomSpreadsheetResultOpenClassToArray(value,
                    singleActionReturnTypeDim,
                    (CustomSpreadsheetResultOpenClass) t);
            return value;
        }
        return value;
    }

    private Object executeActionInternal(int ruleN, Object target, Object[] params, IRuntimeEnv env) {
        if (skipEmptyResult && isEmpty(ruleN)) {
            return null;
        }

        return getMethod().invoke(target, mergeParams(target, params, env, ruleN), env);
    }

    private static IOpenClass extractMethodTypeForCollectReturnKeyAction(TableSyntaxNode tableSyntaxNode,
                                                                         IBindingContext bindingContext) {
        IOpenClass cType = null;
        if (tableSyntaxNode.getHeader().getCollectParameters().length > 0) {
            cType = bindingContext.findType(
                    tableSyntaxNode.getHeader().getCollectParameters()[0]);
        }
        return cType != null ? cType : JavaOpenClass.OBJECT;
    }

    private static IOpenClass extractMethodTypeForCollectReturnAction(TableSyntaxNode tableSyntaxNode,
                                                                      IOpenClass type,
                                                                      IBindingContext bindingContext) {
        if (type.isArray()) {
            return type.getComponentClass();
        }
        if (ClassUtils.isAssignable(type.getInstanceClass(), Collection.class)) {
            IOpenClass cType = null;
            if (tableSyntaxNode.getHeader().getCollectParameters().length > 0) {
                cType = bindingContext.findType(
                        tableSyntaxNode.getHeader().getCollectParameters()[0]);
            }
            return cType != null ? cType : JavaOpenClass.OBJECT;
        }
        if (ClassUtils.isAssignable(type.getInstanceClass(), Map.class)) {
            IOpenClass cType = null;
            if (tableSyntaxNode.getHeader().getCollectParameters().length > 1) {
                cType = bindingContext.findType(
                        tableSyntaxNode.getHeader().getCollectParameters()[1]);
            }
            return cType != null ? cType : JavaOpenClass.OBJECT;
        }
        return type;
    }

    @Override
    public void prepareAction(DecisionTable decisionTable,
                              IOpenMethodHeader header,
                              IMethodSignature signature,
                              OpenL openl,
                              IBindingContext bindingContext,
                              IOpenClass ruleExecutionType,
                              TableSyntaxNode tableSyntaxNode) throws SyntaxNodeException {

        var methodType = getActionMethodType(decisionTable, header, bindingContext, tableSyntaxNode);

        prepare(decisionTable,
                methodType,
                signature,
                openl,
                bindingContext,
                ruleExecutionType,
                tableSyntaxNode);

        var params = getParams();
        var method = getMethod();
        var code = Optional.ofNullable(method.getMethodBodyBoundNode())
                .map(IBoundNode::getSyntaxNode)
                .map(ISyntaxNode::getModule)
                .map(IOpenSourceCodeModule::getCode)
                .orElse(null);

        isSingleReturnParam = params.length == 1 && params[0]
                .getName()
                .equals(code);

        if ((isReturnAction() || isCollectReturnAction()) && decisionTable.isTypeCustomSpreadsheetResult()) {
            deferCustomSpreadsheetResultTypeUpdate(decisionTable, method);
        }

        this.returnType = decisionTable.getType();
        if (isReturnAction()) {
            this.singleActionReturnType = decisionTable.getType();
        } else {
            if (isCollectReturnAction()) {
                this.singleActionReturnType = extractMethodTypeForCollectReturnAction(tableSyntaxNode,
                        decisionTable.getType(),
                        bindingContext);
            }
        }
        singleActionReturnTypeDim = 0;
        while (singleActionReturnType != null && singleActionReturnType.isArray()) {
            singleActionReturnType = singleActionReturnType.getComponentClass();
            singleActionReturnTypeDim++;
        }
    }

    private IOpenClass getActionMethodType(DecisionTable decisionTable,
                                           IOpenMethodHeader header,
                                           IBindingContext bindingContext,
                                           TableSyntaxNode tableSyntaxNode) {
        IOpenClass methodType = JavaOpenClass.VOID;
        if (isReturnAction()) {
            methodType = header.getType();
            if (decisionTable.isTypeCustomSpreadsheetResult()) {
                if (decisionTable.getDim() > 0) {
                    methodType = DTColumnSpreadsheetResultOpenClass.INSTANCE.getArrayType(decisionTable.getDim());
                } else {
                    methodType = DTColumnSpreadsheetResultOpenClass.INSTANCE;
                }
            }
        } else {
            if (isCollectReturnAction()) {
                methodType = extractMethodTypeForCollectReturnAction(tableSyntaxNode, header.getType(), bindingContext);
            } else {
                if (isCollectReturnKeyAction()) {
                    methodType = extractMethodTypeForCollectReturnKeyAction(tableSyntaxNode, bindingContext);
                }
            }
        }
        return methodType;
    }

    private static void deferCustomSpreadsheetResultTypeUpdate(DecisionTable decisionTable, CompositeMethod method) {
        var t = method.getBodyType();
        if (t != null) {
            while (t.isArray()) {
                t = t.getComponentClass();
            }
            var g = t;
            decisionTable.getDeferredChanges().add(() -> {
                if (g instanceof CustomSpreadsheetResultOpenClass || g instanceof SpreadsheetResultOpenClass) {
                    decisionTable.getCustomSpreadsheetResultType().updateWithType(g);
                }
            });
        }
    }

    @Override
    public IOpenClass getType() {
        return returnType;
    }

    @Override
    protected void prepareParams(IOpenClass declaringClass,
                                 IMethodSignature signature,
                                 IOpenClass methodType,
                                 IOpenSourceCodeModule methodSource,
                                 OpenL openl,
                                 IBindingContext bindingContext) {

        if (EXTRA_RET.equals(
                methodSource.getCode()) && (isReturnAction() || isCollectReturnAction() || isCollectReturnKeyAction())) {
            var extraParam = new ParameterDeclaration(methodType, EXTRA_RET);
            params = new IParameterDeclaration[]{extraParam};
            paramInitialized = new BitSet(1);
            paramInitialized.set(0);
            paramsUniqueNames = new HashSet<>();
            paramsUniqueNames.add(extraParam.getName());
        } else {
            super.prepareParams(declaringClass, signature, methodType, methodSource, openl, bindingContext);
        }
    }

    @Override
    protected IOpenSourceCodeModule getExpressionSource(TableSyntaxNode tableSyntaxNode,
                                                        IMethodSignature signature,
                                                        IOpenClass methodType,
                                                        IOpenClass declaringClass,
                                                        OpenL openl,
                                                        IBindingContext bindingContext) throws SyntaxNodeException {

        var source = super.getExpressionSource(tableSyntaxNode,
                signature,
                methodType,
                declaringClass,
                openl,
                bindingContext);

        if ((isReturnAction() || isCollectReturnAction() || isCollectReturnKeyAction()) && StringUtils
                .isEmpty(source.getCode())) {
            if (hasDeclaredParams()) {
                // trigger parameter compilation & initialization
                super.prepareParams(declaringClass, signature, methodType, null, openl, bindingContext);
                // generate return statement to return parameter
                return new StringSourceCodeModule(params[0].getName() != null ? params[0].getName() : EXTRA_RET,
                        source.getUri());
            }
            return new StringSourceCodeModule(EXTRA_RET, source.getUri());
        }
        return source;
    }
}
