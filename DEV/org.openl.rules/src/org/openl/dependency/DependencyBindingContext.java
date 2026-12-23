package org.openl.dependency;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import org.openl.binding.IBindingContext;
import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.binding.exception.AmbiguousTypeException;
import org.openl.binding.impl.BindingContextDelegator;
import org.openl.classloader.OpenLClassLoader;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.lang.xls.XlsModuleOpenClassHolder;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.syntax.code.Dependency;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.java.JavaOpenClass;

public class DependencyBindingContext extends BindingContextDelegator {

    private final IDependencyManager dependencyManager;

    private final Set<String> loadedDependencies = new HashSet<>();
    private final Map<CompiledDependency, DependencyVar> dependencyVarsCache = new HashMap<>();
    /** The dependency each name asked for stands for, empty for a name that is no dependency. */
    private final Map<String, Optional<ResolvedDependency>> resolvedDependencies = new HashMap<>();

    public DependencyBindingContext(IBindingContext delegate, IDependencyManager dependencyManager) {
        super(delegate);
        this.dependencyManager = Objects.requireNonNull(dependencyManager, "dependencyManager cannot be null");
    }

    @Override
    public IOpenClass findType(String typeName) throws AmbiguousTypeException {
        var type = super.findType(typeName);
        if (type != null) {
            return type;
        }
        if (typeName.contains(".") && !typeName.endsWith(".")) {
            var dependencyName = typeName.substring(0, typeName.indexOf('.'));
            var resolvedDependency = resolveDependency(dependencyName);
            if (resolvedDependency == null) {
                return null;
            }
            var compiledDependency = loadDependency(dependencyName, resolvedDependency);
            if (compiledDependency == null) {
                return null;
            }
            var tName = typeName.substring(typeName.indexOf('.') + 1);
            return findTypeInDependency(compiledDependency, tName);
        }
        return null;
    }

    private IOpenClass findTypeInDependency(CompiledDependency compiledDependency, String tName) {
        var t = buildDependencyVar(compiledDependency).getType().findType(tName);
        if (t != null) {
            return t;
        }
        var module = compiledDependency.getCompiledOpenClass().getOpenClassWithErrors();
        if (module instanceof XlsModuleOpenClass xlsModule && (SpreadsheetResult.class.getName().equals(tName)
                || SpreadsheetResult.class.getSimpleName().equals(tName))) {
            return xlsModule.getSpreadsheetResultOpenClassWithResolvedFieldTypes();
        }
        try {
            t = JavaOpenClass.getOpenClass(compiledDependency.getClassLoader().loadClass(tName));
            var x = compiledDependency.getCompiledOpenClass()
                    .getOpenClassWithErrors()
                    .findType(t.getInstanceClass().getSimpleName());
            if (x != null && x.getInstanceClass() == t.getInstanceClass()) {
                return x;
            }
            return t;
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    // The module of the dependency is registered in the module being bound, which may look dependencies up again,
    // so the cache is not updated inside computeIfAbsent.
    @SuppressWarnings("java:S3824")
    private DependencyVar buildDependencyVar(CompiledDependency compiledDependency) {
        var dependencyVar = dependencyVarsCache.get(compiledDependency);
        if (dependencyVar == null) {
            dependencyVar = new DependencyVar(compiledDependency.getDependency().getNode().getIdentifier(),
                    new DependencyOpenClass(compiledDependency.getDependency().getNode().getIdentifier(),
                            compiledDependency.getCompiledOpenClass().getOpenClassWithErrors()),
                    compiledDependency.getDependencyType());
            ((OpenLClassLoader) Thread.currentThread().getContextClassLoader())
                    .addClassLoader(compiledDependency.getClassLoader());
            dependencyVarsCache.put(compiledDependency, dependencyVar);
            var bound = XlsModuleOpenClassHolder.getInstance().getXlsModuleOpenClass();
            if (bound != null && compiledDependency.getCompiledOpenClass()
                    .getOpenClassWithErrors() instanceof XlsModuleOpenClass dependency) {
                bound.addExternalXlsModuleOpenClass(dependency);
            }
        }
        return dependencyVar;
    }

    @Override
    public IOpenField findVar(String namespace, String name, boolean strictMatch) throws AmbiguousFieldException {
        var field = super.findVar(namespace, name, strictMatch);
        if (field != null) {
            return field;
        }
        var resolvedDependency = resolveDependency(name);
        if (resolvedDependency == null) {
            return null;
        }
        var compiledDependency = loadDependency(name, resolvedDependency);
        if (compiledDependency == null) {
            return null;
        }
        try {
            return buildDependencyVar(compiledDependency);
        } catch (RuntimeException e) {
            // The messages of the dependency are already reported, so a dependency that cannot be used is not a var
            return null;
        }
    }

    /**
     * Loads a dependency. The messages of the dependency, or the error of its loading, are reported once per name.
     *
     * @return the compiled dependency, or {@code null} when it cannot be loaded
     */
    private @Nullable CompiledDependency loadDependency(String dependencyName, ResolvedDependency resolvedDependency) {
        try {
            var compiledDependency = dependencyManager.loadDependency(resolvedDependency);
            if (loadedDependencies.add(dependencyName)) {
                addMessages(compiledDependency.getCompiledOpenClass().getMessages());
            }
            return compiledDependency;
        } catch (Exception e) {
            if (loadedDependencies.add(dependencyName)) {
                addMessages(OpenLMessagesUtils.newErrorMessages(e));
            }
            var bound = XlsModuleOpenClassHolder.getInstance().getXlsModuleOpenClass();
            if (bound != null) {
                bound.setDependencyMissing(true);
            }
            return null;
        }
    }

    /**
     * Finds the project or the module of a name, once for each name: the dependencies do not change while a module is
     * bound, and a name that is none costs two exceptions with their stack traces.
     */
    private @Nullable ResolvedDependency resolveDependency(String dependencyName) {
        return resolvedDependencies.computeIfAbsent(dependencyName, name -> Optional.ofNullable(findDependency(name)))
                .orElse(null);
    }

    private @Nullable ResolvedDependency findDependency(String dependencyName) {
        try {
            return firstOf(DependencyType.PROJECT, dependencyName);
        } catch (AmbiguousDependencyException e) {
            throw new AmbiguousFieldException(dependencyName, null);
        } catch (DependencyNotFoundException e) {
            try {
                return firstOf(DependencyType.MODULE, dependencyName);
            } catch (AmbiguousDependencyException e1) {
                throw new AmbiguousFieldException(dependencyName, null);
            } catch (DependencyNotFoundException e1) {
                return null;
            }
        }
    }

    private @Nullable ResolvedDependency firstOf(DependencyType type, String name)
            throws AmbiguousDependencyException, DependencyNotFoundException {
        var found = dependencyManager
                .resolveDependency(new Dependency(type, new IdentifierNode(null, null, name, null)), false);
        return found.isEmpty() ? null : found.iterator().next();
    }
}
