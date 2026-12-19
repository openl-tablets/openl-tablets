package org.openl.types.impl;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Delegate;
import org.jspecify.annotations.Nullable;

import org.openl.binding.exception.AmbiguousMethodException;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.domain.IDomain;
import org.openl.meta.IMetaInfo;
import org.openl.types.DomainOpenClassAggregateInfo;
import org.openl.types.IAggregateInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;
import org.openl.types.StaticOpenClass;
import org.openl.util.ArrayElements;
import org.openl.util.DomainUtils;

/**
 * {@link IOpenClass} implementation, that adds restriction for instances of this class by {@link IDomain}
 */
public class DomainOpenClass implements IOpenClass, BelongsToModuleOpenClass {
    private final AtomicReference<StaticOpenClass> staticOpenClass = new AtomicReference<>();

    // Never changes: the values found in it are remembered by executions, CheckedAliasValues
    @Getter
    private final IDomain<?> domain;

    // The values in an array of the base type, gathered on the first call: the domain never changes. Never given
    // away, as its taker could change it.
    @Getter(value = AccessLevel.PRIVATE, lazy = true)
    private final Object allValues = gatherValues();

    @Delegate
    @Getter
    private final IOpenClass baseClass;
    @Getter
    private final String name;
    @Getter
    @Setter
    private IMetaInfo metaInfo;
    @Getter
    private final ModuleOpenClass module;

    public DomainOpenClass(String name,
                           IOpenClass baseClass,
                           IDomain<?> domain,
                           ModuleOpenClass module,
                           IMetaInfo metaInfo) {
        this.baseClass = baseClass;
        this.name = Objects.requireNonNull(name, "name cannot be null");
        this.metaInfo = metaInfo;
        this.domain = domain;
        this.module = module;
    }

    /**
     * The values the vocabulary allows, in the order it declares them, as a new array of its base type.
     *
     * <p>The values are gathered once and every call copies them, so the caller may change the array it gets.
     */
    public Object newValuesArray() {
        var all = getAllValues();
        if (all instanceof Object[] objects) {
            return objects.clone();
        }
        var length = Array.getLength(all);
        var copy = Array.newInstance(getInstanceClass(), length);
        System.arraycopy(all, 0, copy, 0, length);
        return copy;
    }

    private Object gatherValues() {
        var gathered = new ArrayList<Object>();
        domain.forEach(gathered::add);
        var all = Array.newInstance(getInstanceClass(), gathered.size());
        for (var i = 0; i < gathered.size(); i++) {
            ArrayElements.set(all, i, gathered.get(i));
        }
        return all;
    }

    /**
     * The values a vocabulary datatype allows, or {@code null} for any other type: a Java enum publishes its own
     * values. An array of a vocabulary answers the values of its elements.
     */
    public static String @Nullable[] vocabularyValues(IOpenClass type) {
        return type instanceof DomainOpenClass vocabulary ? DomainUtils.values(vocabulary.getDomain()) : null;
    }

    @Override
    public String getExternalRefName() {
        if (module == null) {
            throw new IllegalStateException("moduleName is not defined");
        }
        return "`" + module.getModuleName() + "`." + getName();
    }

    /**
     * Overriden to add the possibility to return special aggregate info for DomainOpenClass
     *
     * @author DLiauchuk
     */
    @Override
    public IAggregateInfo getAggregateInfo() {
        return DomainOpenClassAggregateInfo.DOMAIN_AGGREGATE;
    }

    @Override
    public String getDisplayName(int mode) {
        return getName();
    }

    @Override
    public @Nullable IOpenMethod getConstructor(IOpenClass[] params) throws AmbiguousMethodException {
        return null;
    }

    @SuppressWarnings("unchecked")
    public static boolean isFromValuesIncludedToValues(DomainOpenClass from, DomainOpenClass to, IOpenCast openCast) {
        var fromDomain = (IDomain<Object>) from.getDomain();
        var toDomain = (IDomain<Object>) to.getDomain();
        try {
            for (Object value : fromDomain) {
                if (!toDomain.selectObject(openCast != null ? openCast.convert(value) : value)) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean isAssignableFrom(IOpenClass ioc) {
        return baseClass.isAssignableFrom(ioc)
                && ioc instanceof DomainOpenClass domainOpenClass && domainOpenClass.baseClass == baseClass
                && isFromValuesIncludedToValues(domainOpenClass, this, null);
    }

    @Override
    public IOpenClass getComponentClass() {
        return getAggregateInfo().getComponentType(this);
    }

    @Override
    public String toString() {
        return getName();
    }

    @Override
    public @Nullable IOpenClass findType(String typeName) {
        // Default implementation.
        return null;
    }

    @Override
    public Collection<IOpenClass> getTypes() {
        // Default implementation
        return List.of();
    }

    @Override
    public Collection<IOpenMethod> getDeclaredMethods() {
        return baseClass.getMethods();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        var that = (DomainOpenClass) o;

        return name.equals(that.name) && domain.equals(that.domain);
    }

    @Override
    public int hashCode() {
        return name.hashCode();
    }

    @Override
    public Iterable<IOpenMethod> constructors() {
        return List.of();
    }

    @Override
    public IOpenClass getArrayType(int dim) {
        return AOpenClass.getArrayType(this, dim);
    }

    @Override
    public boolean isInterface() {
        return false;
    }

    @Override
    public @Nullable IOpenField getStaticField(String fname) {
        return null;
    }

    @Override
    public @Nullable IOpenField getStaticField(String name, boolean strictMatch) {
        return null;
    }

    @Override
    public Collection<IOpenField> getStaticFields() {
        return List.of();
    }

    @Override
    public IOpenClass toStaticClass() {
        var staticClass = staticOpenClass.get();
        if (staticClass == null) {
            synchronized (this) {
                staticClass = staticOpenClass.get();
                if (staticClass == null) {
                    staticClass = new StaticDomainOpenClass(this);
                    staticOpenClass.set(staticClass);
                }
            }
        }
        return staticClass;
    }

    @Override
    public boolean isStatic() {
        return false;
    }
}
