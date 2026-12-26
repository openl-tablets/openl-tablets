package org.openl.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.classloader.OpenLClassLoader;
import org.openl.dependency.AmbiguousDependencyException;
import org.openl.dependency.CompiledDependency;
import org.openl.dependency.DependencyBindingContext;
import org.openl.dependency.DependencyReference;
import org.openl.dependency.IDependencyManager;
import org.openl.dependency.ResolvedDependency;
import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.message.OpenLWarnMessage;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.code.IDependency;
import org.openl.syntax.code.IParsedCode;
import org.openl.syntax.code.ProcessedCode;
import org.openl.util.CollectionUtils;

/**
 * Class that defines OpenL engine manager implementation for compilation operations.
 */
public class OpenLCompileManager {
    public static final String EXTERNAL_DEPENDENCIES_KEY = "external-dependencies";
    public static final String ADDITIONAL_WARN_MESSAGES_KEY = "additional-warn-messages";
    public static final String ADDITIONAL_ERROR_MESSAGES_KEY = "additional-error-messages";

    private final OpenL openl;

    /**
     * Construct new instance of manager.
     *
     * @param openl {@link OpenL} instance
     */
    OpenLCompileManager(OpenL openl) {
        this.openl = openl;
    }

    /**
     * Compiles module. As a result a module open class will be returned by engine. All errors that occurred during
     * compilation are suppressed.
     *
     * @param executionMode <code>true</code> if module should be compiled in memory optimized mode for only execution
     * @return {@link CompiledOpenClass} instance
     */
    CompiledOpenClass compileModuleWithErrors(IOpenSourceCodeModule source,
                                              boolean executionMode,
                                              IDependencyManager dependencyManager,
                                              @Nullable Map<String, Object> externalParams) {
        var processedCode = getProcessedCode(source, executionMode, dependencyManager, externalParams);
        var openClass = processedCode.getBoundCode().getTopNode().getType();
        return new CompiledOpenClass(openClass, processedCode.getAllMessages(), processedCode.getMessages());
    }

    private ProcessedCode getProcessedCode(IOpenSourceCodeModule source,
                                           boolean executionMode,
                                           IDependencyManager dependencyManager,
                                           @Nullable Map<String, Object> externalParams) {
        IBindingContext bindingContext = null;
        if (executionMode) {
            bindingContext = openl.getBinder().makeBindingContext();
            bindingContext.setExecutionMode(true);
        }
        return processSource(source, bindingContext, dependencyManager, externalParams);
    }

    private static final Comparator<IDependency> COMP = Comparator.comparing(a -> a.getNode().getIdentifier());

    /**
     * Parses and binds source.
     *
     * @return processed code descriptor
     */
    private ProcessedCode processSource(IOpenSourceCodeModule source,
                                        IBindingContext bindingContext,
                                        IDependencyManager dependencyManager,
                                        @Nullable Map<String, Object> externalParams) {

        var parsedCode = openl.getParser().parseAsModule(source);

        var allMessages = new LinkedHashSet<OpenLMessage>();
        // What the parser could not read, such as an include that is not found, is an error of the module
        var messages = new LinkedHashSet<>(OpenLMessagesUtils.newErrorMessages(parsedCode.getErrors()));

        // compile source dependencies
        var failures = new LinkedHashSet<OpenLMessage>();
        var references = new ArrayList<DependencyReference>();
        var dependencies = resolveDependencies(externalParams, parsedCode, dependencyManager, failures, references);
        allMessages.addAll(failures);

        var sortedResolvedDependencies = new ArrayList<>(dependencies);
        sortedResolvedDependencies.sort(COMP);

        var compiledDependencies = loadDependencies(sortedResolvedDependencies,
                parsedCode,
                dependencyManager,
                allMessages,
                failures);

        parsedCode.setCompiledDependencies(compiledDependencies);

        if (externalParams != null) {
            parsedCode.setExternalParams(externalParams);
            addExternalMessages(externalParams, messages);
        }

        var binder = openl.getBinder();
        if (bindingContext == null) {
            bindingContext = binder.makeBindingContext();
        }
        if (dependencyManager != null) {
            bindingContext = new DependencyBindingContext(bindingContext, dependencyManager);
        }

        // Requires to support java packages. BEX grammar does not support to use binding context to define java
        // packages.
        FullClassnameSupport.transformIdentifierBindersWithBindingContextInfo(bindingContext, parsedCode);

        var boundCode = binder.bind(parsedCode, bindingContext);
        var executionMode = bindingContext.isExecutionMode();
        if (boundCode.getTopNode().getType() instanceof XlsModuleOpenClass module) {
            // The binding may have set the mark already, for a dependency named only in a formula
            if (!failures.isEmpty()) {
                module.setDependencyMissing(true);
            }
            if (!executionMode) {
                module.setDependencyReferences(List.copyOf(references));
            }
        }
        // What the parser warns about, such as an unknown keyword of an Environment table, is a message of the module
        allMessages.addAll(executionMode ? clearOpenLMessagesForExecutionMode(parsedCode.getMessages())
                : parsedCode.getMessages());
        allMessages.addAll(executionMode ? clearOpenLMessagesForExecutionMode(boundCode.getMessages())
                : boundCode.getMessages());

        var bindingErrors = boundCode.getErrors();

        messages.addAll(OpenLMessagesUtils.newErrorMessages(bindingErrors));
        allMessages.addAll(messages);

        return new ProcessedCode(boundCode, allMessages, messages);
    }

    /**
     * Finds the modules and the projects the source depends on.
     *
     * <p>A name written in several rows is looked up once. Its failure is told once, and each row has its reference.
     *
     * @param failures   takes the errors of the names that find nothing, or too much
     * @param references takes what each {@code dependency} row of the source finds
     */
    private Set<ResolvedDependency> resolveDependencies(@Nullable Map<String, Object> externalParams,
                                                        IParsedCode parsedCode,
                                                        IDependencyManager dependencyManager,
                                                        Set<OpenLMessage> failures,
                                                        List<DependencyReference> references) {
        var dependencies = new LinkedHashSet<ResolvedDependency>();
        if (dependencyManager != null) {
            var rows = Arrays.asList(parsedCode.getDependencies());
            var allDeps = new LinkedHashSet<>(rows);
            allDeps.addAll(getExternalDependencies(externalParams));
            for (IDependency dependency : allDeps) {
                Collection<ResolvedDependency> found = List.of();
                var ambiguous = false;
                try {
                    found = dependencyManager.resolveDependency(dependency, true);
                    dependencies.addAll(found);
                } catch (OpenLCompilationException e) {
                    ambiguous = e instanceof AmbiguousDependencyException;
                    failures.add(OpenLMessagesUtils.newErrorMessage(e));
                }
                for (IDependency row : rows) {
                    if (row.equals(dependency)) {
                        references.add(new DependencyReference(row.getNode(), found, ambiguous));
                    }
                }
            }
        }
        return dependencies;
    }

    private static Set<CompiledDependency> loadDependencies(List<ResolvedDependency> sortedResolvedDependencies,
                                                            IParsedCode parsedCode,
                                                            IDependencyManager dependencyManager,
                                                            Set<OpenLMessage> allMessages,
                                                            Set<OpenLMessage> failures) {
        var compiledDependencies = new LinkedHashSet<CompiledDependency>();
        if (CollectionUtils.isNotEmpty(sortedResolvedDependencies)) {
            if (dependencyManager != null) {
                for (ResolvedDependency dependency : sortedResolvedDependencies) {
                    try {
                        loadDependency(dependency, parsedCode, dependencyManager, compiledDependencies, allMessages);
                    } catch (Exception e) {
                        var errors = OpenLMessagesUtils.newErrorMessages(e);
                        failures.addAll(errors);
                        allMessages.addAll(errors);
                    }
                }
            } else {
                allMessages.add(
                        OpenLMessagesUtils.newErrorMessage("Cannot load dependencies. Dependency manager is not defined."));
            }
        }
        return compiledDependencies;
    }

    /**
     * Loads the dependency, adds its class loader to the current one, applies it to the parsed code and keeps its
     * messages.
     */
    private static void loadDependency(ResolvedDependency dependency,
                                       IParsedCode parsedCode,
                                       IDependencyManager dependencyManager,
                                       Set<CompiledDependency> compiledDependencies,
                                       Set<OpenLMessage> allMessages) throws OpenLCompilationException {
        var loadedDependency = dependencyManager.loadDependency(dependency);
        var currentClassLoader = (OpenLClassLoader) Thread.currentThread()
                .getContextClassLoader();
        var dependencyClassLoader = loadedDependency.getClassLoader();
        if (dependencyClassLoader != currentClassLoader
                && !(dependencyClassLoader instanceof OpenLClassLoader loader
                && loader
                .containsClassLoader(currentClassLoader))) {

            currentClassLoader.addClassLoader(dependencyClassLoader);
        }
        compiledDependencies.add(loadedDependency);

        var compiledOpenClass = loadedDependency.getCompiledOpenClass();
        var openClass = compiledOpenClass.getOpenClassWithErrors();
        if (openClass instanceof XlsModuleOpenClass moduleOpenClass) {
            moduleOpenClass.applyToDependentParsedCode(parsedCode);
        }

        // Save messages from dependencies
        allMessages.addAll(compiledOpenClass.getAllMessages());
    }

    private static void addExternalMessages(Map<String, Object> externalParams, Set<OpenLMessage> messages) {
        if (externalParams.containsKey(ADDITIONAL_WARN_MESSAGES_KEY)) {
            @SuppressWarnings("unchecked")
            var warnMessages = (Set<String>) externalParams.get(ADDITIONAL_WARN_MESSAGES_KEY);
            for (String message : warnMessages) {
                messages.add(OpenLMessagesUtils.newWarnMessage(message));
            }
        }
        if (externalParams.containsKey(ADDITIONAL_ERROR_MESSAGES_KEY)) {
            @SuppressWarnings("unchecked")
            var errorMessage = (Set<String>) externalParams.get(ADDITIONAL_ERROR_MESSAGES_KEY);
            for (String message : errorMessage) {
                messages.add(OpenLMessagesUtils.newErrorMessage(message));
            }
        }
    }

    private Collection<OpenLMessage> clearOpenLMessagesForExecutionMode(Collection<OpenLMessage> messages) {
        // OpenLWarnMessage has a ref to TableSyntaxNode, this is workaround to clean this data in execution mode
        var ret = new ArrayList<OpenLMessage>();
        for (OpenLMessage message : messages) {
            if (message instanceof OpenLWarnMessage) {
                ret.add(OpenLMessagesUtils.newWarnMessage(message.getSummary()));
            } else {
                ret.add(message);
            }
        }
        return ret;
    }

    @SuppressWarnings("unchecked")
    private Collection<IDependency> getExternalDependencies(@Nullable Map<String, Object> params) {
        List<IDependency> dependencies = null;
        if (params != null) {
            dependencies = (List<IDependency>) params.get(EXTERNAL_DEPENDENCIES_KEY);

        }
        return dependencies == null ? List.of() : dependencies;
    }
}
