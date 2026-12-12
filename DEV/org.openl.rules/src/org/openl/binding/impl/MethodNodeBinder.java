package org.openl.binding.impl;

import java.util.Objects;
import java.util.function.Supplier;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.MethodUtil;
import org.openl.binding.exception.AmbiguousMethodException;
import org.openl.binding.exception.AmbiguousTypeException;
import org.openl.binding.exception.FieldNotFoundException;
import org.openl.binding.exception.MethodNotFoundException;
import org.openl.binding.impl.method.MultiCallOpenMethod;
import org.openl.binding.impl.method.MultiCallOpenMethodMT;
import org.openl.binding.impl.module.ModuleSpecificOpenField;
import org.openl.binding.impl.module.ModuleSpecificOpenMethod;
import org.openl.binding.impl.module.ModuleSpecificType;
import org.openl.binding.impl.module.WrapModuleSpecificTypes;
import org.openl.dependency.DependencyOpenClass;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.binding.CompiledArguments;
import org.openl.rules.binding.MessageSourceResourceMethod;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.calc.SpreadsheetStructureBuilder;
import org.openl.rules.method.ITablePropertiesMethod;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.syntax.ISyntaxNode;
import org.openl.syntax.impl.ISyntaxConstants;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;


/**
 * @author snshor, Yury Molchan
 */
@Slf4j
public class MethodNodeBinder extends ANodeBinder {


    private static IMethodCaller processFoundMethodCaller(IMethodCaller methodCaller) {
        if (methodCaller instanceof MultiCallOpenMethod multiCall && isParallel(multiCall.getSourceMethod())) {
            return new MultiCallOpenMethodMT(multiCall);
        }
        return methodCaller;
    }

    @Override
    public IBoundNode bind(ISyntaxNode node, IBindingContext bindingContext) throws Exception {
        var errorNode = validateNode(node, bindingContext);
        if (errorNode != null) {
            return errorNode;
        }

        var methodName = ((IdentifierNode) node.getChild(node.getNumberOfChildren() - 1)).getIdentifier();
        var namedArguments = namedArgumentsOf(node);
        if (namedArguments == null) {
            return bindCall(node, methodName, null, null, bindingContext);
        }
        // The values of named arguments are bound once, for a rule that takes them or for the constructor of a type
        var type = typeToCreate(methodName, bindingContext);
        try (var namedValues = ConstructorSugarSupport.NamedValues.bind(namedArguments, type, bindingContext)) {
            return bindCall(node, methodName, type, namedValues, bindingContext);
        }
    }

    /**
     * The arguments of a call when each names a field of a new object, as {@code Type(field = value)}, or
     * {@code null} for other arguments or none. Few calls have named arguments: the arguments are collected only for
     * a call whose first argument names a field.
     */
    private static ISyntaxNode @Nullable [] namedArgumentsOf(ISyntaxNode node) {
        if (node.getNumberOfChildren() < 2 || !ConstructorSugarSupport.isAssignment(node.getChild(0))) {
            return null;
        }
        var arguments = argumentNodes(node);
        return ConstructorSugarSupport.isNamedArguments(arguments) ? arguments : null;
    }

    /**
     * The type a call with named arguments creates when no rule takes them, or {@code null} when none is known. A name
     * of several types is reported when the type is looked up for the constructor, after the rules.
     */
    private static @Nullable IOpenClass typeToCreate(String name, IBindingContext bindingContext) {
        try {
            return bindingContext.findType(name);
        } catch (AmbiguousTypeException e) {
            return null;
        }
    }

    /**
     * The method that takes the built values as they are, or {@code null} when there is none or more than one. The
     * call then keeps the method it found for the values as they are written, which builds them when it runs.
     */
    static @Nullable IMethodCaller callerOfBuilt(Supplier<@Nullable IMethodCaller> search) {
        try {
            return search.get();
        } catch (AmbiguousMethodException e) {
            return null;
        }
    }

    /**
     * Binds a call as the call of a rule, as an access to a field of its argument, or as the creation of an object of
     * the type it names.
     *
     * @param namedType   the type the named arguments are bound for, or {@code null} to look it up
     * @param namedValues the values of the named arguments, bound already, or {@code null} for other arguments
     */
    private IBoundNode bindCall(ISyntaxNode node,
                                String methodName,
                                @Nullable IOpenClass namedType,
                                ConstructorSugarSupport.@Nullable NamedValues namedValues,
                                IBindingContext bindingContext) throws FieldNotFoundException {
        var childrenCount = node.getNumberOfChildren();
        var funcNode = node.getChild(childrenCount - 1);
        var argumentTypes = IOpenClass.EMPTY;

        bindingContext.pushErrors();
        bindingContext.pushMessages();
        var errorsAndMessagesPopped = false;
        try {
            IBoundNode[] children;
            if (namedValues == null) {
                children = bindChildren(node, bindingContext, 0, childrenCount - 1);
            } else {
                // what binding the values reported counts as reported here, as if they were bound here
                namedValues.report();
                children = namedValues.assignments(bindingContext);
            }
            var syntaxNodeExceptions = bindingContext.popErrors();
            var openLMessages = bindingContext.popMessages();
            errorsAndMessagesPopped = true;

            if (syntaxNodeExceptions.isEmpty()) {

                argumentTypes = getTypes(children);

                var methodCaller = bindingContext
                        .findMethodCaller(ISyntaxConstants.THIS_NAMESPACE, methodName, argumentTypes);
                BindHelper.checkOnDeprecation(node, bindingContext, methodCaller);
                if (methodCaller != null) {
                    var reported = bindingContext.getErrors().length;
                    var built = CompiledArguments.build(methodCaller, children, bindingContext);
                    var builtCaller = built == children ? null
                            : callerOfBuilt(() -> bindingContext
                                    .findMethodCaller(ISyntaxConstants.THIS_NAMESPACE, methodName, getTypes(built)));
                    if (builtCaller != null) {
                        // The call takes the built values as they are
                        methodCaller = builtCaller;
                        children = built;
                    }
                    var call = ConstantFolding.convert(methodCaller, children, bindingContext);
                    children = call.arguments();
                    methodCaller = processFoundMethodCaller(call.caller());
                    validateMethodArguments(methodCaller, children, bindingContext);
                    MessageSourceResourceMethod.keepCall(node, methodCaller, children, bindingContext);
                    bindingContext.addMessages(openLMessages);
                    log(methodName, argumentTypes, "entirely appropriate by signature method");
                    var bound = new MethodBoundNode(node, methodCaller, children);
                    if (bindingContext.getErrors().length != reported) {
                        // A call with an argument reported as not valid is not computed: its failure is known already
                        return bound;
                    }
                    var folded = ConstantFolding.fold(bound, bindingContext);
                    var shared = folded == bound ? ConstantFolding.share(methodCaller, children, bindingContext)
                            : children;
                    return shared == children ? folded : new MethodBoundNode(node, methodCaller, shared);
                }

                // can`t find directly the method with given name and parameters. so,
                // if there are any parameters, try to bind it some additional ways
                // someMethod( parameter1, ... )
                //
                var field = bindAsFieldAccess(node, methodName, argumentTypes, children, bindingContext);
                if (field != null) {
                    bindingContext.addMessages(openLMessages);
                    return field;
                }
            }

            var type = namedType != null ? namedType : bindingContext.findType(methodName);
            if (type != null && namedValues != null) {
                // The names are the fields of the type, not the variables of the caller
                return ConstructorSugarSupport.makeNamedConstructor(node, namedValues, type, funcNode);
            }
            var constructor = type == null ? null
                    : ConstructorSugarSupport
                            .makeConstructor(node, argumentNodes(node), children, bindingContext, type, funcNode);
            if (constructor != null) {
                bindingContext.addMessages(openLMessages);
                syntaxNodeExceptions.forEach(bindingContext::addError);
                return constructor;
            }

            bindingContext.addMessages(openLMessages);
            if (!syntaxNodeExceptions.isEmpty()) {
                syntaxNodeExceptions.forEach(bindingContext::addError);
                return new ErrorBoundNode(node);
            }

            throw new MethodNotFoundException(methodName, argumentTypes);
        } finally {
            if (!errorsAndMessagesPopped) {
                bindingContext.popErrors();
                bindingContext.popMessages();
            }
        }
    }

    /** The arguments of a call, the name of the called method left aside. */
    private static ISyntaxNode[] argumentNodes(ISyntaxNode node) {
        var argumentNodes = new ISyntaxNode[node.getNumberOfChildren() - 1];
        for (var i = 0; i < argumentNodes.length; i++) {
            argumentNodes[i] = node.getChild(i);
        }
        return argumentNodes;
    }

    /**
     * Binds a call with parameters as an access to the field of the first argument, or of its root component type
     * when the argument is an array.
     */
    private FieldBoundNode bindAsFieldAccess(ISyntaxNode node,
                                             String methodName,
                                             IOpenClass[] argumentTypes,
                                             IBoundNode[] children,
                                             IBindingContext bindingContext) throws FieldNotFoundException {
        if (children.length > 0) {
            // Get the root component type and dimension of the array.
            var argumentType = argumentTypes[0];
            var dims = 0;
            while (argumentType.isArray()) {
                dims++;
                argumentType = argumentType.getComponentClass();
            }
            return bindAsFieldBoundNode(node, methodName, argumentTypes, children, argumentType, dims, bindingContext);
        }
        return null;
    }

    private static boolean isParallel(IOpenMethod openMethod) {
        var parallel = false;
        if (openMethod instanceof ITablePropertiesMethod) {
            var tablePropertiesMethod = (ITablePropertiesMethod) openMethod.getMethod();
            if (Boolean.TRUE.equals(tablePropertiesMethod.getMethodProperties().getParallel())) {
                parallel = true;
            }
        }
        if (openMethod instanceof OpenMethodDispatcher openMethodDispatcher) {
            var f = true;
            for (IOpenMethod method : openMethodDispatcher.getCandidates()) {
                if (!(method instanceof ITablePropertiesMethod tablePropertiesMethod)
                        || !Boolean.TRUE.equals(tablePropertiesMethod.getMethodProperties().getParallel())) {
                    f = false;
                    break;
                }
            }
            if (f) {
                parallel = true;
            }
        }
        return parallel;
    }

    private void validateMethodArguments(IMethodCaller methodCaller,
                                         IBoundNode[] methodArguments,
                                         IBindingContext bindingContext) {
        var parameterTypes = methodCaller.getMethod().getSignature().getParameterTypes();
        var childrenAmount = methodArguments.length;
        var parametersAmount = Math.min(parameterTypes.length, childrenAmount);
        for (var index = 0; index < parametersAmount; index++) {
            BindHelper.validateDomainValue(methodArguments[index], parameterTypes[index], bindingContext);
        }
        // In case if last parameter is var args, validate extra arguments against the component type
        if (childrenAmount > parametersAmount) {
            var lastParamType = parameterTypes[parametersAmount - 1];
            var varargType = lastParamType.isArray() ? lastParamType.getComponentClass() : lastParamType;
            for (var j = parametersAmount; j < childrenAmount; j++) {
                BindHelper.validateDomainValue(methodArguments[j], varargType, bindingContext);
            }
        }
    }

    private FieldBoundNode bindAsFieldBoundNode(ISyntaxNode methodNode,
                                                String methodName,
                                                IOpenClass[] argumentTypes,
                                                IBoundNode[] children,
                                                IOpenClass argumentType,
                                                int dims,
                                                IBindingContext bindingContext) throws FieldNotFoundException {
        // Try to bind method call Name(driver) as driver.Name;
        //
        if (children.length == 1) {
            var field = argumentType.getField(methodName, false);
            if (field != null) {
                if (!Objects.equals(field.getName(), methodName)) {
                    bindingContext.addMessage(OpenLMessagesUtils
                            .newWarnMessage("Case insensitive matching to '%s'.".formatted(methodName), methodNode));
                }
                field = toModuleSpecificField(field, argumentType, bindingContext);
                log(methodName, argumentTypes, "field access method");
                return new FieldBoundNode(methodNode, field, children[0], dims);
            }
        }
        if (methodName
                .startsWith(SpreadsheetStructureBuilder.DOLLAR_SIGN) && SpreadsheetResult.class
                .equals(argumentType.getInstanceClass())) {
            throw new FieldNotFoundException("", methodName, argumentType);
        }
        return null;
    }

    /**
     * Retypes a field of a module specific type to the type with the same name found in the binding context.
     */
    private static IOpenField toModuleSpecificField(IOpenField field,
                                                    IOpenClass argumentType,
                                                    IBindingContext bindingContext) {
        if (argumentType instanceof WrapModuleSpecificTypes && field.getType() instanceof ModuleSpecificType) {
            var t = bindingContext.findType(field.getType().getName());
            if (t != null) {
                return new ModuleSpecificOpenField(field, t);
            }
        }
        return field;
    }

    private void log(String methodName, IOpenClass[] argumentTypes, String bindingType) {
        if (log.isTraceEnabled()) {
            var method = MethodUtil.printMethod(methodName, argumentTypes);
            log.trace("Method {} has been binded as {}.", method, bindingType);
        }
    }

    @Override
    public IBoundNode bindTarget(ISyntaxNode node, IBindingContext bindingContext, IBoundNode target) {

        var errorNode = validateNode(node, bindingContext);
        if (errorNode != null) {
            return errorNode;
        }

        var childrenCount = node.getNumberOfChildren();
        var lastNode = node.getChild(childrenCount - 1);

        var methodName = ((IdentifierNode) lastNode).getIdentifier();

        var type = target.getType();
        var argumentNodes = argumentNodes(node);
        // `Dependency`.Type(field = value, ...) builds the type of the dependency, as Type(...) does in the module.
        // The named arguments are the fields of the type when no rule of the dependency takes them: a matching rule
        // comes first, as it does in the module. Their values are bound once, for either.
        if (ConstructorSugarSupport.isNamedArguments(argumentNodes)) {
            var constructedType = dependencyType(type, methodName, bindingContext);
            if (constructedType != null) {
                try (var values = ConstructorSugarSupport.NamedValues
                        .bind(argumentNodes, constructedType, bindingContext)) {
                    var ruleCall = matchingRuleCall(node, values, target, methodName);
                    return ruleCall != null ? ruleCall
                            : ConstructorSugarSupport.makeNamedConstructor(node, values, constructedType, lastNode);
                }
            }
        }

        var children = bindChildren(node, bindingContext, 0, childrenCount - 1);
        var paramTypes = getTypes(children);
        var methodCaller = ModuleSpecificOpenMethod.findMethodCaller(type, methodName, paramTypes, bindingContext);
        if (methodCaller == null) {
            // `Dependency`.Type(value, ...) without a rule of that name builds the type from the bound arguments
            var constructedType = dependencyType(type, methodName, bindingContext);
            var constructor = constructedType == null ? null
                    : ConstructorSugarSupport.makePositionalConstructor(node, children, bindingContext, constructedType);
            if (constructor != null) {
                return constructor;
            }
        }
        if (methodCaller == null) {
            throw new MethodNotFoundException(type, methodName, paramTypes);
        }
        var built = CompiledArguments.build(methodCaller, children, bindingContext);
        var builtCaller = built == children ? null
                : callerOfBuilt(() -> ModuleSpecificOpenMethod
                        .findMethodCaller(type, methodName, getTypes(built), bindingContext));
        return builtCaller == null ? ruleCall(node, bindingContext, target, methodCaller, children)
                : ruleCall(node, bindingContext, target, builtCaller, built);
    }

    /**
     * The call of the rule of the target that takes the named arguments as the caller binds them, or {@code null}
     * when no rule takes them. Nothing is reported for arguments that no rule takes.
     *
     * @param values the values of the arguments, bound already
     */
    private @Nullable IBoundNode matchingRuleCall(ISyntaxNode node,
                                                  ConstructorSugarSupport.NamedValues values,
                                                  IBoundNode target,
                                                  String methodName) {
        var type = target.getType();
        if (!type.methods(methodName).iterator().hasNext()) {
            return null;
        }
        var bindingContext = values.bindingContext();
        bindingContext.pushErrors();
        bindingContext.pushMessages();
        values.report();
        var children = values.assignments(bindingContext);
        var errors = bindingContext.popErrors();
        var messages = bindingContext.popMessages();
        var methodCaller = errors.isEmpty()
                ? ModuleSpecificOpenMethod.findMethodCaller(type, methodName, getTypes(children), bindingContext)
                : null;
        if (methodCaller == null) {
            return null;
        }
        bindingContext.addMessages(messages);
        return ruleCall(node, bindingContext, target, methodCaller, children);
    }

    private IBoundNode ruleCall(ISyntaxNode node,
                                IBindingContext bindingContext,
                                IBoundNode target,
                                IMethodCaller methodCaller,
                                IBoundNode[] children) {
        BindHelper.checkOnDeprecation(node, bindingContext, methodCaller);
        var errorNode = validateMethod(node, bindingContext, target, methodCaller);
        return errorNode == null ? new MethodBoundNode(node, target, methodCaller, children) : errorNode;
    }

    /** The type of the given name declared in the dependency, or {@code null} when the target is no dependency. */
    private static @Nullable IOpenClass dependencyType(IOpenClass target, String name, IBindingContext bindingContext) {
        return target instanceof DependencyOpenClass dependency
                ? bindingContext.findType(dependency.getName() + "." + name)
                : null;
    }

    private IBoundNode validateMethod(ISyntaxNode node,
                                      IBindingContext bindingContext,
                                      IBoundNode target,
                                      IMethodCaller methodCaller) {
        var methodIsStatic = methodCaller.getMethod().isStatic();
        if (target.isStaticTarget() != methodIsStatic) {
            if (methodIsStatic) {
                BindHelper
                        .processWarn("Accessing to static method '%s' from non-static object of type '%s'.".formatted(
                        methodCaller.getMethod().getName(),
                        target.getType().getName()), node, bindingContext);
            } else {
                return makeErrorNode("Accessing to non-static method '%s' of static type '%s'.".formatted(
                        methodCaller.getMethod().getName(),
                        target.getType().getName()), node, bindingContext);
            }
        }
        return null;
    }

    private IBoundNode validateNode(ISyntaxNode node, IBindingContext bindingContext) {
        if (node.getNumberOfChildren() < 1) {
            return makeErrorNode("New node should have at least one subnode.", node, bindingContext);
        }
        return null;
    }
}
