package org.openl.rules.lang.xls.binding.wrapper;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

import lombok.RequiredArgsConstructor;
import lombok.Synchronized;
import org.jspecify.annotations.Nullable;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;

/**
 * The methods that stand for a wrapped method in the modules it is called from.
 *
 * <p>Every call of the rule reads the cache, and calls run at once, so a read takes no lock: a write replaces the
 * whole content. Neither a module nor its method is kept from being unloaded.
 */
@RequiredArgsConstructor
class TopClassOpenMethodWrapperCache {

    private static final Entry[] EMPTY = {};

    private final IRulesMethodWrapper methodWrapper;
    private final Object lock = new Object();
    // A new array is built for every change and never changed after, so the volatile reference alone publishes it.
    @SuppressWarnings("java:S3077")
    private volatile Entry[] entries = EMPTY;

    @Synchronized("lock")
    void put(IOpenClass openClass, @Nullable IOpenMethod openMethod) {
        var kept = new ArrayList<Entry>(entries.length + 1);
        for (var entry : entries) {
            var type = entry.type().get();
            if (type != null && !type.equals(openClass)) {
                kept.add(entry);
            }
        }
        kept.add(new Entry(new WeakReference<>(openClass),
                openMethod == null ? null : new WeakReference<>(openMethod)));
        entries = kept.toArray(EMPTY);
    }

    @Nullable IOpenMethod get(IOpenClass openClass) {
        var entry = find(openClass);
        return entry == null || entry.method() == null ? null : entry.method().get();
    }

    private @Nullable Entry find(IOpenClass openClass) {
        for (var entry : entries) {
            if (openClass.equals(entry.type().get())) {
                return entry;
            }
        }
        return null;
    }

    /** The number of the cached modules that are still in use. */
    int size() {
        var size = 0;
        for (var entry : entries) {
            if (entry.type().get() != null) {
                size++;
            }
        }
        return size;
    }

    /**
     * Gives the method that stands for the wrapped method in the given module, or {@code null} when the module has
     * none. Either answer is looked up once while the module and its method are in use.
     */
    public @Nullable IOpenMethod getTopOpenClassMethod(IOpenClass topOpenClass) {
        var entry = find(topOpenClass);
        if (entry != null && entry.method() == null) {
            return null;
        }
        var openMethod = entry == null ? null : entry.method().get();
        if (openMethod == null) {
            openMethod = topOpenClass.getMethod(methodWrapper.getDelegate().getName(),
                    methodWrapper.getDelegate().getSignature().getParameterTypes());
            put(topOpenClass, openMethod);
        }
        return openMethod;
    }

    /**
     * A module and its method, which is {@code null} when the module has none.
     */
    private record Entry(WeakReference<IOpenClass> type, @Nullable WeakReference<IOpenMethod> method) {
    }
}
