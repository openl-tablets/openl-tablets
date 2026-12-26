package org.openl.rules.runtime;

import java.lang.reflect.Method;
import java.net.URL;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.classloader.OpenLClassLoader;
import org.openl.dependency.IDependencyManager;
import org.openl.engine.OpenLManager;
import org.openl.exception.OpenlNotCheckedException;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.lang.xls.XlsBinder;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.validation.Linter;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.runtime.ASMProxyFactory;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.impl.URLSourceCodeModule;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMember;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ClassUtils;
import org.openl.validation.ValidatedCompiledOpenClass;
import org.openl.validation.ValidationManager;
import org.openl.vm.IRuntimeEnv;
import org.openl.xls.Parser;
import org.openl.xls.RulesCompileContext;

/**
 * Simple engine factory Requiring only source of rules and generates interface for it if service interface not defined.
 *
 * @author PUdalau, Marat Kamalov
 */
@Slf4j
public class RulesEngineFactory<T> {


    private static final String INCORRECT_RET_TYPE_MSG = "Expected return type '%s' for method '%s', but found '%s'.";
    private final IOpenSourceCodeModule sourceCode;

    @Setter
    private InterfaceClassGenerator interfaceClassGenerator = new InterfaceClassGenerator();
    @Setter
    private @Nullable Class<T> interfaceClass;
    private @Nullable CompiledOpenClass compiledOpenClass;
    @Getter
    @Setter
    private boolean executionMode;
    @Setter
    private @Nullable IDependencyManager dependencyManager;
    /**
     * The external parameters of the compilation: the properties of the module and the dependencies that the project
     * adds to the ones the module declares.
     */
    @Setter
    private @Nullable Map<String, Object> externalParams;
    private final Supplier<IRuntimeEnv> runtimeEnvBuilder = () -> new SimpleRulesVM().getRuntimeEnv();
    private @Nullable OpenL openl;

    public RulesEngineFactory(String sourceFile) {
        sourceCode = new URLSourceCodeModule(sourceFile);
    }

    public RulesEngineFactory(String sourceFile, @Nullable Class<T> interfaceClass) {
        this.sourceCode = new URLSourceCodeModule(sourceFile);
        this.interfaceClass = interfaceClass;
    }

    public RulesEngineFactory(IOpenSourceCodeModule sourceCodeModule) {
        this.sourceCode = sourceCodeModule;
    }

    public RulesEngineFactory(IOpenSourceCodeModule sourceCodeModule, @Nullable Class<T> interfaceClass) {
        this.sourceCode = sourceCodeModule;
        this.interfaceClass = interfaceClass;
    }

    public RulesEngineFactory(URL source) {
        this.sourceCode = new URLSourceCodeModule(source);
    }

    public RulesEngineFactory(URL source, @Nullable Class<T> interfaceClass) {
        this.sourceCode = new URLSourceCodeModule(source);
        this.interfaceClass = interfaceClass;
    }

    /**
     * Creates java interface for rules project.
     *
     * @return interface for rules project.
     */
    public Class<T> getInterfaceClass() {
        if (interfaceClass == null) {
            IOpenClass openClass = getCompiledOpenClass().getOpenClassWithErrors();
            String className = openClass.getName();
            ClassLoader classLoader = getCompiledOpenClass().getClassLoader();
            try {
                Class<?> previouslyGenerated = loadPreviouslyGenerated(classLoader, className);
                if (previouslyGenerated != null) {
                    interfaceClass = (Class<T>) previouslyGenerated;
                } else {
                    interfaceClass = (Class<T>) interfaceClassGenerator.generateInterface(className, openClass, classLoader);
                }
            } catch (Exception | LinkageError e) {
                throw new OpenlNotCheckedException("Failed to generate the interface '" + className + "'", e);
            }
        }
        return interfaceClass;
    }

    private static @Nullable Class<?> loadPreviouslyGenerated(ClassLoader classLoader, String className) {
        try {
            var previouslyGenerated = classLoader.loadClass(className);
            log.warn("Previously generated interface '{}' has been used as a service class.", className);
            return previouslyGenerated;
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    // The class loader must stay open: the classes it defines are used after the method returns.
    @SuppressWarnings("java:S2093")
    private CompiledOpenClass initializeOpenClass() {
        boolean oldValidationState = ValidationManager.isValidationEnabled();
        CompiledOpenClass compiledModule;
        try {
            ValidationManager.turnOffValidation();
            CompiledOpenClass result;
            // Change class loader to OpenLBundleClassLoader
            //
            //
            ClassLoader oldClassLoader = Thread.currentThread().getContextClassLoader();

            try {
                // if current bundle is dependency of parent bundle it must be
                // visible
                // for parent bundle
                //
                if (!(oldClassLoader instanceof OpenLClassLoader)) {
                    ClassLoader newClassLoader = new OpenLClassLoader(oldClassLoader);
                    Thread.currentThread().setContextClassLoader(newClassLoader);
                }

                result = OpenLManager.compileModuleWithErrors(getOpenL(),
                        sourceCode,
                        executionMode,
                        dependencyManager,
                        externalParams);
            } finally {
                Thread.currentThread().setContextClassLoader(oldClassLoader);
            }
            compiledModule = result;
        } finally {
            if (oldValidationState) {
                ValidationManager.turnOnValidation();
            }
        }
        try {
            if (oldValidationState) {
                IBindingContext bindingContext = getOpenL().getBinder().makeBindingContext();
                bindingContext.setExecutionMode(isExecutionMode());
                ValidationManager
                        .validate(new RulesCompileContext(), compiledModule.getOpenClassWithErrors(), bindingContext);
                ValidatedCompiledOpenClass validatedCompiledOpenClass = ValidatedCompiledOpenClass
                        .instanceOf(compiledModule);
                if (bindingContext.getMessages() != null) {
                    bindingContext.getMessages().forEach(validatedCompiledOpenClass::addMessage);
                }
                if (!isExecutionMode()) {
                    Linter.check(compiledModule).forEach(validatedCompiledOpenClass::addMessage);
                }
                return validatedCompiledOpenClass;
            }
            return compiledModule;
        } finally {
            // Turning off validation disables cleaning up, because validation works with tsn nodes
            if (isExecutionMode()) {
                ((XlsModuleOpenClass) compiledModule.getOpenClassWithErrors()).clearForExecutionMode();
            }
        }
    }

    public CompiledOpenClass getCompiledOpenClass() {
        if (compiledOpenClass == null) {
            compiledOpenClass = initializeOpenClass();
        }
        return compiledOpenClass;
    }

    private OpenL getOpenL() {
        var instance = openl;
        if (instance == null) {
            instance = new OpenL();
            instance.setParser(new Parser());
            instance.setBinder(new XlsBinder(new RulesCompileContext()));
            instance.setVm(new SimpleRulesVM());
            openl = instance;
        }
        return instance;
    }

    public T newEngineInstance() {
        return newEngineInstance(false);
    }

    public T newEngineInstance(boolean ignoreCompilationErrors) {
        try {
            var compiled = getCompiledOpenClass();
            var openClass = ignoreCompilationErrors ? compiled.getOpenClassWithErrors() : compiled.getOpenClass();
            var clz = getInterfaceClass();
            var methodMap = prepareMethodMap(clz, openClass);
            var openClassInstance = openClass.newInstance(runtimeEnvBuilder.get());
            var handler = new OpenLRulesMethodHandler(openClassInstance, methodMap, runtimeEnvBuilder);
            return ASMProxyFactory.newProxyInstance(clz.getClassLoader(), handler, clz);
        } catch (OpenlNotCheckedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OpenlNotCheckedException("Failed to instantiate engine instance.", ex);
        }
    }

    /**
     * Creates methods map that contains interface's methods as key and appropriate open class's members as value.
     *
     * @param engineInterface interface that provides method for engine
     * @param openClass       open class that used by engine to invoke appropriate rules
     * @return methods map
     */
    private static Map<Method, IOpenMember> prepareMethodMap(Class<?> engineInterface, IOpenClass openClass) {

        var methodMap = new HashMap<Method, IOpenMember>();

        for (Method interfaceMethod : engineInterface.getDeclaredMethods()) {
            var methodName = interfaceMethod.getName();
            var parameterTypes = interfaceMethod.getParameterTypes();
            if (parameterTypes.length > 0 && parameterTypes[0] == IRulesRuntimeContext.class) {
                // Skip first parameter if it is of IRulesRuntimeContext type.
                //
                parameterTypes = Arrays.copyOfRange(parameterTypes, 1, parameterTypes.length);
            }

            // Try to find openClass's method with appropriate name and
            // parameter types.
            //
            var args = new IOpenClass[parameterTypes.length];
            for (int i = 0; i < parameterTypes.length; i++) {
                args[i] = JavaOpenClass.getOpenClass(parameterTypes[i]);
            }
            IOpenMember rulesMethod = openClass.getMethod(methodName, args);

            if (rulesMethod == null && methodName.startsWith("get") && parameterTypes.length == 0) {
                // Try to find appropriate method candidate in openClass's
                // fields.
                //
                var fieldName = methodName.substring(3);
                rulesMethod = openClass.getField(fieldName);
                if (rulesMethod == null) {
                    rulesMethod = openClass.getField(ClassUtils.decapitalize(fieldName));
                }
            }

            if (rulesMethod == null) {
                // If openClass does not have appropriate method or field then
                // throw runtime exception.
                //
                String message = "There is no implementation in rules for interface method '%s'".formatted(
                        interfaceMethod);

                throw new OpenlNotCheckedException(message);
            }

            validateReturnType(rulesMethod, interfaceMethod);
            // If openClass has appropriate method then add new entry to
            // methods map.
            //
            methodMap.put(interfaceMethod, rulesMethod);
        }

        return methodMap;
    }

    private static void validateReturnType(IOpenMember openMethod, Method interfaceMethod) {
        Class<?> openClassReturnType = openMethod.getType().getInstanceClass();
        if (openClassReturnType == Void.class || openClassReturnType == void.class) {
            return;
        }
        Class<?> interfaceReturnType = interfaceMethod.getReturnType();
        boolean isAssignable = ClassUtils.isAssignable(openClassReturnType, interfaceReturnType);
        if (!isAssignable) {
            String message = INCORRECT_RET_TYPE_MSG.formatted(
                    openClassReturnType.getName(),
                    interfaceMethod.getName(),
                    interfaceReturnType.getName());
            throw new ClassCastException(message);
        }
    }
}
