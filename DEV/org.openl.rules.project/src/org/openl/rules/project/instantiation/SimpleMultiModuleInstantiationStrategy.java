package org.openl.rules.project.instantiation;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.classloader.OpenLClassLoader;
import org.openl.dependency.CompiledDependency;
import org.openl.dependency.IDependencyManager;
import org.openl.engine.OpenLCompileManager;
import org.openl.exception.OpenLCompilationException;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.runtime.InterfaceClassGenerator;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.source.impl.VirtualSourceCodeModule;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.code.IDependency;
import org.openl.util.IOUtils;
import org.openl.util.StringUtils;

/**
 * The simplest way of multimodule instantiation strategy. There will be created virtual module that depends on each
 * predefined module(means virtual module will have dependency for each module).
 *
 * @author PUdalau
 */
public class SimpleMultiModuleInstantiationStrategy implements RulesInstantiationStrategy {

    /**
     * <code>Class</code> object of interface or class corresponding to rules with all published methods and fields.
     */
    private @Nullable Class<?> serviceClass;

    private final Collection<Module> modules;
    /**
     * Flag indicating is it execution mode or not. In execution mode all meta info that is not used in rules running is
     * being cleaned.
     */
    private final boolean executionMode;

    /**
     * <code>ClassLoader</code> that is used in strategy to compile and instantiate Openl rules.
     */
    private ClassLoader classLoader;

    private RulesEngineFactory<?> engineFactory;

    /**
     * {@link IDependencyManager} for projects that have dependent modules.
     */
    @Getter(AccessLevel.PROTECTED)
    private final IDependencyManager dependencyManager;

    @Getter(AccessLevel.PROTECTED)
    @Setter
    private Map<String, Object> externalParameters;

    /**
     * Whether the generated interface takes the runtime context as the first argument of every rule method.
     *
     * <p>A value set here wins over the {@code isProvideRuntimeContext} tag of the project's {@code rules-deploy.xml}.
     * Without it, the tag decides, and an absent tag or {@code rules-deploy.xml} means no runtime context.
     *
     * <p>Set it before the rules are compiled or instantiated.
     */
    @Setter
    private @Nullable Boolean provideRuntimeContext;

    public SimpleMultiModuleInstantiationStrategy(Collection<Module> modules,
                                                  IDependencyManager dependencyManager,
                                                  ClassLoader classLoader,
                                                  boolean executionMode) {
        this.modules = modules;
        this.dependencyManager = Objects.requireNonNull(dependencyManager, "dependencyManager cannot be null");
        this.executionMode = executionMode;
        this.classLoader = classLoader;
    }

    public SimpleMultiModuleInstantiationStrategy(Collection<Module> modules,
                                                  IDependencyManager dependencyManager,
                                                  boolean executionMode) {
        this(modules, dependencyManager, null, executionMode);
    }

    @Override
    public Object instantiate() throws RulesInstantiationException {
        return instantiate(false);
    }

    @Override
    public Object instantiate(boolean ignoreCompilationErrors) throws RulesInstantiationException {
        var oldClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(getClassLoader());
            return getEngineFactory().newEngineInstance(ignoreCompilationErrors);
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }

    @Override
    public ClassLoader getClassLoader() throws RulesInstantiationException {
        if (classLoader == null) {
            classLoader = initClassLoader();
        }
        return classLoader;
    }

    protected ClassLoader initClassLoader() throws RulesInstantiationException {
        var modulesClassLoader = new OpenLClassLoader(Thread.currentThread().getContextClassLoader());
        try {
            modules.stream()
                    .map(Module::getProject)
                    .map(AbstractDependencyManager::buildResolvedDependency)
                    .map(x -> {
                        try {
                            return getDependencyManager().loadDependency(x);
                        } catch (OpenLCompilationException e) {
                            throw new RuntimeException(e.getMessage(), e);
                        }
                    })
                    .map(CompiledDependency::getCompiledOpenClass)
                    .map(CompiledOpenClass::getClassLoader)
                    .forEach(modulesClassLoader::addClassLoader);
        } catch (Exception e) {
            // If exception is thrown, we must close classLoader in this method and rethrow exception.
            // If no exception, classLoader will be closed later.
            IOUtils.closeQuietly(modulesClassLoader);
            throw new RulesInstantiationException(e.getMessage(), e);
        }
        return modulesClassLoader;
    }

    @Override
    public Class<?> getInstanceClass() throws RulesInstantiationException {
        var oldClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(getClassLoader());
            return serviceClass != null ? serviceClass : getEngineFactory().getInterfaceClass();
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }

    @Override
    public void setServiceClass(Class<?> serviceClass) {
        this.serviceClass = serviceClass;
        if (engineFactory != null) {
            engineFactory.setInterfaceClass((Class) serviceClass);
        }
    }

    @Override
    public CompiledOpenClass compile() throws RulesInstantiationException {
        var oldClassLoader = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(getClassLoader());
        try {
            return getEngineFactory().getCompiledOpenClass();
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }

    // The factory is built for a service class that is known only at run time.
    @SuppressWarnings("java:S1452")
    protected RulesEngineFactory<?> getEngineFactory() {
        if (engineFactory == null) {
            engineFactory = new RulesEngineFactory<>(createSource(), serviceClass);
            engineFactory.setInterfaceClassGenerator(interfaceClassGeneratorOf(modules, isProvideRuntimeContext()));
            engineFactory.setExecutionMode(executionMode);
            engineFactory.setDependencyManager(getDependencyManager());
        }

        return engineFactory;
    }

    /**
     * Creates the generator of the interface that serves the modules of a project.
     *
     * <p>The generator exposes the members that the filters of the project let through. The {@code exposed-methods}
     * of its {@code rules.xml} filter by name. The deprecated {@code method-filter} of its modules filters by
     * signature. Without a filter, the generator exposes every member.
     *
     * <p>The method compiles nothing, so a caller that only asks what the project exposes can use it too.
     *
     * @param modules               the modules of one project
     * @param provideRuntimeContext whether each generated method takes the runtime context first
     */
    public static InterfaceClassGenerator interfaceClassGeneratorOf(Collection<Module> modules,
                                                                    boolean provideRuntimeContext) {
        var allIncludes = new HashSet<String>();
        var allExcludes = new HashSet<String>();
        collectMethodFilters(modules, allIncludes, allExcludes);
        var includes = allIncludes.toArray(StringUtils.EMPTY_STRING_ARRAY);
        var excludes = allExcludes.toArray(StringUtils.EMPTY_STRING_ARRAY);

        // Project-level exposed methods filter (glob on method name only)
        var exposedMethods = modules.isEmpty() ? null : modules.iterator().next().getProject().getExposedMethods();
        var nameIncludes = exposedMethods == null ? null : exposedMethods.getIncludes();
        var nameExcludes = exposedMethods == null ? null : exposedMethods.getExcludes();
        return new InterfaceClassGenerator(includes, excludes, nameIncludes, nameExcludes, provideRuntimeContext);
    }

    private static void collectMethodFilters(Collection<Module> modules,
                                             Collection<String> allIncludes,
                                             Collection<String> allExcludes) {
        for (Module m : modules) {
            var methodFilter = m.getMethodFilter();
            if (methodFilter != null) {
                if (methodFilter.getIncludes() != null) {
                    allIncludes.addAll(methodFilter.getIncludes());
                }
                if (methodFilter.getExcludes() != null) {
                    allExcludes.addAll(methodFilter.getExcludes());
                }
            }
        }
    }

    private boolean isProvideRuntimeContext() {
        if (provideRuntimeContext != null) {
            return provideRuntimeContext;
        }
        if (!modules.isEmpty()) {
            try {
                var rulesDeploy = RulesDeploy.read(modules.iterator().next().getProject().getProjectFolder());
                return rulesDeploy != null && Boolean.TRUE.equals(rulesDeploy.isProvideRuntimeContext());
            } catch (Exception ignored) {
                // Failed to read rules-deploy.xml, fallback to default
            }
        }
        return false;
    }

    /**
     * Gives the virtual module the business properties of the project of its modules. Without them it would take
     * the model of one of the projects it depends on, which lacks what the other ones declare.
     */
    private void putPropertyModel(Map<String, Object> params) {
        if (!modules.isEmpty() && dependencyManager instanceof AbstractDependencyManager manager) {
            params.computeIfAbsent(PropertyModel.EXTERNAL_PARAMETER,
                key -> manager.getPropertyModel(modules.iterator().next().getProject()));
        }
    }

    /**
     * @return Special empty virtual {@link IOpenSourceCodeModule} with dependencies on all modules.
     */
    protected IOpenSourceCodeModule createSource() {
        List<IDependency> dependencies = modules.stream()
                .map(AbstractDependencyManager::buildResolvedDependency)
                .distinct()
                .collect(Collectors.toList());

        var params = new HashMap<String, Object>();
        if (getExternalParameters() != null) {
            params.putAll(getExternalParameters());
        }
        if (params.get(OpenLCompileManager.EXTERNAL_DEPENDENCIES_KEY) != null) {
            @SuppressWarnings("unchecked")
            var externalDependencies = (Collection<? extends IDependency>) params
                    .get(OpenLCompileManager.EXTERNAL_DEPENDENCIES_KEY);
            dependencies.addAll(externalDependencies);
        }
        params.put(OpenLCompileManager.EXTERNAL_DEPENDENCIES_KEY, dependencies);
        putPropertyModel(params);

        var source = new VirtualSourceCodeModule();
        source.setParams(params);
        return source;
    }
}
