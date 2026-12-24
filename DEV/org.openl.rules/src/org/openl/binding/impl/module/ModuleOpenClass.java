/*
 * Created on Jul 25, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.binding.impl.module;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.OpenL;
import org.openl.binding.exception.DuplicatedTypeException;
import org.openl.binding.impl.component.ComponentOpenClass;
import org.openl.dependency.CompiledDependency;
import org.openl.types.IOpenClass;

/**
 * {@link IOpenClass} implementation for full module.<br>
 * It is a common class for different sources module implementations.
 *
 * @author snshor
 */
// OpenL types are equal by their instance class, which binding and casts rely on; the state added here is not identity.
@SuppressWarnings("java:S2160")
public class ModuleOpenClass extends ComponentOpenClass {

    /**
     * Map of internal types. XLS document can have internal types defined using <code>Datatype</code> tables, e.g.
     * domain model.<br>
     * <p>
     * Key: type name.<br>
     * Value: {@link IOpenClass} for datatype.
     */
    private final ConcurrentHashMap<String, IOpenClass> internalTypes = new ConcurrentHashMap<>();

    /** Counts the types added, so that a set of the types gathered before an addition is not given after it. */
    private final AtomicInteger typesAdded = new AtomicInteger();

    /** The set of the internal types as it was after the given number of additions. */
    // A snapshot is immutable and replaced whole, so the volatile reference alone publishes it safely.
    @SuppressWarnings("java:S3077")
    private volatile @Nullable Types types;

    private record Types(int added, Set<IOpenClass> all) {
    }

    /**
     * Set of dependencies for current module.
     * <p>
     * NOTE!!! Be careful when calling {@link CompiledOpenClass#getOpenClass()} as it throws errors when there are any
     * ones in {@link CompiledOpenClass}. Check if there are errors: {@link CompiledOpenClass#hasErrors()}
     */
    private Set<CompiledDependency> usingModules = new LinkedHashSet<>();

    /**
     * This module and all the modules it depends on, directly or through the others, gathered when asked for first.
     * A module holds all of them through its dependencies anyway.
     */
    // The set is not changed once it is here, so the volatile reference alone publishes it safely.
    @SuppressWarnings("java:S3077")
    private volatile @Nullable Set<ModuleOpenClass> reachableModules;

    // This field is used to refer to correct module name that is used in the system, the name of XlsModuleOpenClass can
    // be different if the module name is not matched to the java naming restrictions.
    @Getter
    private final String moduleName;

    public ModuleOpenClass(String moduleName, OpenL openl) {
        super(makeJavaIdentifier(moduleName), openl);
        this.moduleName = moduleName;
    }

    private static String makeJavaIdentifier(String src) {
        var buf = new StringBuilder();
        for (var i = 0; i < src.length(); i++) {
            var c = src.charAt(i);
            if (i == 0) {
                buf.append(Character.isJavaIdentifierStart(c) ? c : '_');
            } else {
                buf.append(Character.isJavaIdentifierPart(c) ? c : '_');
            }
        }

        return buf.toString();
    }

    /**
     * Set compiled module dependencies for current module.
     */
    public void setDependencies(Set<CompiledDependency> moduleDependencies) {
        if (moduleDependencies != null) {
            this.usingModules = new LinkedHashSet<>(moduleDependencies);
            this.reachableModules = null;
        }
    }

    /**
     * Gets compiled module dependencies for current module.
     *
     * @return compiled module dependencies for current module.
     */
    public Set<CompiledDependency> getDependencies() {
        return Collections.unmodifiableSet(usingModules);
    }

    protected IOpenClass processDependencyTypeBeforeAdding(IOpenClass type) {
        return type;
    }

    /**
     * The internal types of the module, each once, as an unmodifiable set.
     *
     * <p>The set is gathered when a type has been added since it was asked for last, and given as it is otherwise:
     * the fields of a generic {@code SpreadsheetResult} ask for it once for each field.
     */
    @Override
    public Collection<IOpenClass> getTypes() {
        var added = typesAdded.get();
        var known = types;
        if (known == null || known.added() != added) {
            known = new Types(added, Set.copyOf(internalTypes.values()));
            types = known;
        }
        return known.all();
    }

    /**
     * Add new type to internal types list. If the type with the same name already exists exception will be thrown.
     *
     * @param type IOpenClass instance
     */
    public void addType(IOpenClass type) {
        addType(type.getName(), type, true);
        addType(type.getJavaName(), type, false);
    }

    protected void addType(String name, IOpenClass type, boolean overwrite) {
        var openClass = internalTypes.put(name, type);
        typesAdded.incrementAndGet();
        if (!overwrite && openClass != null && !openClass.equals(type)) {
            throw new DuplicatedTypeException(type.getName());
        }
    }

    @Override
    public IOpenClass findType(String name) {
        return internalTypes.get(name);
    }

    /** Whether the given module is this one or one it depends on, directly or through other modules. */
    public boolean isDependencyModule(ModuleOpenClass module) {
        if (module == this) {
            return true;
        }
        var modules = reachableModules;
        if (modules == null) {
            modules = gatherReachableModules();
            reachableModules = modules;
        }
        return modules.contains(module);
    }

    private Set<ModuleOpenClass> gatherReachableModules() {
        Set<ModuleOpenClass> modules = Collections.newSetFromMap(new IdentityHashMap<>());
        modules.add(this);
        var left = new ArrayDeque<ModuleOpenClass>();
        left.add(this);
        while (!left.isEmpty()) {
            for (var dependency : left.remove().getDependencies()) {
                if (dependency.getCompiledOpenClass()
                        .getOpenClassWithErrors() instanceof ModuleOpenClass module && modules.add(module)) {
                    left.add(module);
                }
            }
        }
        return modules;
    }
}
