package org.openl.engine;

import org.openl.CompiledOpenClass;
import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundMethodNode;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.ANodeBinder;
import org.openl.binding.impl.MethodCastNode;
import org.openl.binding.impl.MethodHeaderNode;
import org.openl.binding.impl.ParameterDeclarationNode;
import org.openl.binding.impl.TypeBoundNode;
import org.openl.binding.impl.TypeCastException;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.module.MethodBindingContext;
import org.openl.dependency.IDependencyManager;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.source.impl.SubTextSourceCodeModule;
import org.openl.syntax.code.IParsedCode;
import org.openl.syntax.exception.CompositeOpenlException;
import org.openl.syntax.exception.SyntaxNodeException;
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
                                             IOpenSourceCodeModule source,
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
                                                     IOpenSourceCodeModule source,
                                                     IBindingContext bindingContext) {
        var parsedCode = openl.getParser().parseAsMethodHeader(source);
        IBoundNode topNode = getBoundNode(openl, bindingContext, parsedCode, true);
        if (topNode instanceof MethodHeaderNode header) {
            return header.getMethodHeader();
        }
        return null;
    }

    public static IParameterDeclaration makeParameterDeclaration(OpenL openl,
                                                                 IOpenSourceCodeModule source,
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
                                      IOpenSourceCodeModule source,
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
     * Makes the type the text names, read from the last place of the source that holds the text, so an error about the
     * type points at that place. It suits a type that ends the source, as in {@code Step : Type} or
     * {@code Datatype Name <Type>}, where the name before the type may hold the same text.
     *
     * <p>A text the source does not hold is read on its own, and an error about it points at the whole source.
     */
    public static IOpenClass makeTypeNamedLast(OpenL openl,
                                               String text,
                                               IOpenSourceCodeModule source,
                                               IBindingContext bindingContext) {
        var start = source.getCode().lastIndexOf(text);
        if (start < 0) {
            return makeType(openl, text, source, bindingContext);
        }
        var named = new SubTextSourceCodeModule(source, start, start + text.length());
        return makeType(openl, null, named, bindingContext);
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
                                                            IOpenSourceCodeModule source,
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
        if (topNode instanceof IBoundMethodNode node) {
            compositeMethod.setBodyType(topNode.getType());
            IBoundMethodNode boundMethodNode = bindMethod(node, header, bindingContext);
            compositeMethod.setMethodBodyBoundNode(boundMethodNode);
        }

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
                                     IOpenSourceCodeModule source,
                                     CompositeMethod compositeMethod,
                                     IBindingContext bindingContext) {

        var header = compositeMethod.getHeader();
        var methodBindingContext = new MethodBindingContext(header, bindingContext);
        var parsedCode = openl.getParser().parseAsMethodBody(source);
        IBoundNode topNode = getBoundNode(openl, methodBindingContext, parsedCode, true);

        if (topNode instanceof IBoundMethodNode node) {
            compositeMethod.setBodyType(topNode.getType());
            IBoundMethodNode boundMethodNode = bindMethod(node, header, bindingContext);
            compositeMethod.setMethodBodyBoundNode(boundMethodNode);
        }
    }

    public static CompiledOpenClass compileModuleWithErrors(OpenL openl,
                                                            IOpenSourceCodeModule source,
                                                            boolean executionMode,
                                                            IDependencyManager dependencyManager) {
        var compileManager = new OpenLCompileManager(openl);
        return compileManager.compileModuleWithErrors(source, executionMode, dependencyManager);
    }

    /**
     * Compiles and runs OpenL script.
     *
     * @param openl  OpenL engine context
     * @return result of script execution
     * @throws CompositeOpenlException if errors in the source code
     */
    public static Object run(OpenL openl, IOpenSourceCodeModule source) throws CompositeOpenlException {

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

    public static IBoundNode getBoundNode(OpenL openl,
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
