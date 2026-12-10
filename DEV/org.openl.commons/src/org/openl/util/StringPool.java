package org.openl.util;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import lombok.Synchronized;

/**
 * A cache pool for strings. This util is a replacement for Java's String.intern() but it does not use Perm Gen. All
 * strings in this pool are weak referenced, so they can be garbage collected.
 * <p>
 * The pool may be used from many threads at once.
 *
 * @author Yury Mmolchan
 */
public final class StringPool {
    static final WeakHashMap<String, WeakReference<String>> STRING_POOL = WeakHashMap.newWeakHashMap(5000);

    /**
     * No instantiation.
     */
    private StringPool() {
    }

    /**
     * Returns a canonical representation for the string object. It works like {@link String#intern()} but it uses own
     * pool for collecting unique strings.
     *
     * @see String#intern()
     */
    @Synchronized("STRING_POOL")
    public static String intern(String value) {
        if (value == null) {
            return null;
        }
        var ref = STRING_POOL.get(value);
        var cached = ref == null ? null : ref.get();
        if (cached != null) {
            return cached;
        }
        STRING_POOL.put(value, new WeakReference<>(value));
        return value;
    }
}
