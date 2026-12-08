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
    private volatile Entry[] entries = EMPTY;

    @Synchronized("lock")
    void put(IOpenClass openClass, IOpenMethod openMethod) {
        var kept = new ArrayList<Entry>(entries.length + 1);
        for (var entry : entries) {
            var type = entry.type().get();
            if (type != null && !type.equals(openClass)) {
                kept.add(entry);
            }
        }
        kept.add(new Entry(new WeakReference<>(openClass), new WeakReference<>(openMethod)));
        entries = kept.toArray(EMPTY);
    }

    @Nullable IOpenMethod get(IOpenClass openClass) {
        for (var entry : entries) {
            if (openClass.equals(entry.type().get())) {
                return entry.method().get();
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

    public IOpenMethod getTopOpenClassMethod(IOpenClass topOpenClass) {
        var openMethod = get(topOpenClass);
        if (openMethod == null) {
            openMethod = topOpenClass.getMethod(methodWrapper.getDelegate().getName(),
                    methodWrapper.getDelegate().getSignature().getParameterTypes());
            put(topOpenClass, openMethod);
        }
        return openMethod;
    }

    private record Entry(WeakReference<IOpenClass> type, WeakReference<IOpenMethod> method) {
    }
}
