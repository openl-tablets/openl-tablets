package org.openl.engine;

import java.util.Map;

import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundMethodNode;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.ANodeBinder;
import org.openl.binding.impl.BlockNode;
import org.openl.binding.impl.ErrorBoundNode;
import org.openl.binding.impl.MethodCastNode;
import org.openl.binding.impl.MethodHeaderNode;
import org.openl.binding.impl.ParameterDeclarationNode;
import org.openl.binding.impl.TypeBoundNode;
import org.openl.binding.impl.TypeCastException;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.module.MethodBindingContext;
import org.openl.dependency.IDependencyManager;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.ITextSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.code.IParsedCode;
import org.openl.syntax.exception.CompositeOpenlException;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.impl.EmptyNode;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethodHeader;
import org.openl.types.IParameterDeclaration;
import org.openl.types.NullOpenClass;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.impl.OpenMethodHeader;
import org.openl.util.OpenClassUtils;

/**
 * Helper class that encapsulates several OpenL engine methods.
 */
public final class OpenLManager {

    private OpenLManager() {
    }

    /**
     * Makes a method from source using method header descriptor.
     *
     * @param openl          OpenL engine context
     * @param methodHeader   method header descriptor
     * @return {@link CompositeMethod} instance
     */
    public static CompositeMethod makeMethod(OpenL openl,
                                             ITextSourceCodeModule source,
                                             IOpenMethodHeader methodHeader,
                                             IBindingContext bindingContext) {

        var compositeMethod = new CompositeMethod(methodHeader, null);

        compileMethod(openl, source, compositeMethod, bindingContext);

        return compositeMethod;
    }

    /**
     * Makes a method header from source.
     *
     * @param openl          OpenL engine context
     * @return {@link IOpenMethodHeader} instance
     */
    public static IOpenMethodHeader makeMethodHeader(OpenL openl,
                                                     ITextSourceCodeModule source,
                                                     IBindingContext bindingContext) {
        var parsedCode = openl.getParser().parseAsMethodHeader(source);
        IBoundNode topNode = getBoundNode(openl, bindingContext, parsedCode, true);
        if (topNode instanceof MethodHeaderNode header) {
            return header.getMethodHeader();
        }
        return null;
    }

    public static IParameterDeclaration makeParameterDeclaration(OpenL openl,
                                                                 ITextSourceCodeModule source,
                                                                 IBindingContext bindingContext) {
        var parsedCode = openl.getParser().parseAsParameterDeclaration(source);
        IBoundNode topNode = getBoundNode(openl, bindingContext, parsedCode, false);
        if (topNode instanceof ParameterDeclarationNode node) {
            return node.getParameterDeclaration();
        }
        return null;
    }

    public static IOpenClass makeType(OpenL openl,
                                      String code,
                                      ITextSourceCodeModule source,
                                      IBindingContext bindingContext) {
        var parsedCode = openl.getParser()
                .parseAsType(code != null ? new StringSourceCodeModule(code, source.getUri()) : source);
        IBoundNode topNode = getBoundNode(openl, bindingContext, parsedCode, false);
        if (topNode instanceof TypeBoundNode) {
            return topNode.getType();
        }
        return NullOpenClass.the;
    }

    /**
     * Makes method with unknown return type from source using method name and method signature. This method used to
     * create open class that hasn't information of return type at compile time. Return type can be recognized at
     * runtime time.
     *
     * @param openl          OpenL engine context
     * @param signature      method signature
     * @param declaringClass open class that declare method
     * @return {@link IOpenMethodHeader} instance
     */
    public static CompositeMethod makeMethodWithUnknownType(OpenL openl,
                                                            ITextSourceCodeModule source,
                                                            String methodName,
                                                            IMethodSignature signature,
                                                            IOpenClass declaringClass,
                                                            IBindingContext bindingContext) {

        var header = new OpenMethodHeader(methodName, NullOpenClass.the, signature, declaringClass);
        var compositeMethod = new CompositeMethod(header, null);

        var methodBindingContext = new MethodBindingContext(header, bindingContext);
        var parsedCode = openl.getParser().parseAsMethodBody(source);
        IBoundNode topNode = getBoundNode(openl, methodBindingContext, parsedCode, true);

        var retType = methodBindingContext.getReturnType();
        if (retType == NullOpenClass.the && topNode != null) {
            retType = topNode.getType();
        }
        header.setTypeClass(retType);
        setMethodBody(compositeMethod, topNode, source, bindingContext);

        return compositeMethod;
    }

    /**
     * Compiles a method and sets meta info to the cells.
     *
     * @param openl           OpenL engine context
     * @param source          method source
     * @param compositeMethod {@link CompositeMethod} instance
     */
    public static void compileMethod(OpenL openl,
                                     ITextSourceCodeModule source,
                                     CompositeMethod compositeMethod,
                                     IBindingContext bindingContext) {

        var header = compositeMethod.getHeader();
        var methodBindingContext = new MethodBindingContext(header, bindingContext);
        var parsedCode = openl.getParser().parseAsMethodBody(source);
        IBoundNode topNode = getBoundNode(openl, methodBindingContext, parsedCode, true);

        setMethodBody(compositeMethod, topNode, source, bindingContext);
    }

    public static CompiledOpenClass compileModuleWithErrors(OpenL openl,
                                                            IOpenSourceCodeModule source,
                                                            boolean executionMode,
                                                            IDependencyManager dependencyManager,
                                                            @Nullable Map<String, Object> externalParams) {
        var compileManager = new OpenLCompileManager(openl);
        return compileManager.compileModuleWithErrors(source, executionMode, dependencyManager, externalParams);
    }

    /**
     * Compiles and runs OpenL script.
     *
     * @param openl  OpenL engine context
     * @return result of script execution
     * @throws CompositeOpenlException if errors in the source code
     */
    public static Object run(OpenL openl, ITextSourceCodeModule source) throws CompositeOpenlException {

        var parsedCode = openl.getParser().parseAsMethodBody(source);
        var parsingErrors = parsedCode.getErrors();
        if (parsingErrors.length > 0) {
            throw new CompositeOpenlException("Parsing Error:", parsingErrors, null);
        }
        var binder = openl.getBinder();
        var boundCode = binder.bind(parsedCode, null);
        var bindingErrors = boundCode.getErrors();

        if (bindingErrors.length > 0) {
            throw new CompositeOpenlException("Binding Error:", bindingErrors, boundCode.getMessages());
        }

        var boundNode = boundCode.getTopNode();

        var vm = openl.getVm();

        return vm.getRunner().run((IBoundMethodNode) boundNode, new Object[0]);
    }

    /**
     * Binds method which defines by header descriptor.
     *
     * @param boundMethodNode method bound node
     * @param header          method header descriptor
     * @return node of bound code that contains information about method
     */
    private static IBoundMethodNode bindMethod(IBoundMethodNode boundMethodNode,
                                               IOpenMethodHeader header,
                                               IBindingContext bindingContext) {

        var type = header.getType();

        if (!OpenClassUtils.isVoid(type) && !NullOpenClass.isAnyNull(type)) {

            IOpenCast cast = null;
            try {
                cast = ANodeBinder.getCast(boundMethodNode, type, bindingContext);
            } catch (TypeCastException e) {
                bindingContext.addError(e);
            }

            if (cast != null) {
                boundMethodNode = new MethodCastNode(boundMethodNode, cast, type);
            }
        }
        return boundMethodNode;
    }

    /**
     * Sets the bound body to the method.
     *
     * <p>A code that does not parse gives nothing to bind. The method takes then a body that fails when it runs, like
     * the body of a code that parses and does not bind. So a call of the method reports the compile error in both
     * cases.
     */
    private static void setMethodBody(CompositeMethod compositeMethod,
                                      IBoundNode topNode,
                                      IOpenSourceCodeModule source,
                                      IBindingContext bindingContext) {
        var header = compositeMethod.getHeader();
        if (topNode instanceof IBoundMethodNode node) {
            compositeMethod.setBodyType(topNode.getType());
            compositeMethod.setMethodBodyBoundNode(bindMethod(node, header, bindingContext));
        } else {
            var code = new EmptyNode("block.top", null, source);
            var parameters = header.getSignature().getNumberOfParameters();
            compositeMethod.setMethodBodyBoundNode(new BlockNode(code, parameters, new ErrorBoundNode(code)));
        }
    }

    private static IBoundNode getBoundNode(OpenL openl,
                                           IBindingContext bindingContext,
                                           IParsedCode parsedCode,
                                           boolean allowParsingErrors) {
        var parsingErrors = parsedCode.getErrors();
        if (parsingErrors.length > 0) {
            for (SyntaxNodeException parsingError : parsingErrors) {
                bindingContext.addError(parsingError);
            }
            if (!allowParsingErrors) {
                return null;
            }
        }
        FullClassnameSupport.transformIdentifierBindersWithBindingContextInfo(bindingContext, parsedCode);

        var binder = openl.getBinder();
        var boundCode = binder.bind(parsedCode, bindingContext);

        return boundCode.getTopNode();
    }
}
