package org.openl.rules.binding;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import org.openl.types.IOpenMethodHeader;

class PreBinderMethods {
    // LinkedHashMap is used for keeping the same order of compilation. This helps to reproduce the bugs in compilation.
    private final Map<IOpenMethodHeader, RecursiveOpenMethodPreBinder> binderMethods = new LinkedHashMap<>();
    /** The binders of each method name, in the order they were put. */
    private final Map<String, Map<IOpenMethodHeader, RecursiveOpenMethodPreBinder>> binderMethodsByName =
            new HashMap<>();

    public Collection<RecursiveOpenMethodPreBinder> findByMethodName(String methodName) {
        var binders = binderMethodsByName.get(methodName);
        return binders == null ? List.of() : List.copyOf(binders.values());
    }

    public RecursiveOpenMethodPreBinder get(IOpenMethodHeader header) {
        return binderMethods.get(header);
    }

    public void put(IOpenMethodHeader header, RecursiveOpenMethodPreBinder method) {
        var replaced = binderMethods.put(header, method);
        if (replaced != null && !Objects.equals(replaced.getName(), method.getName())) {
            removeByName(header, replaced);
        }
        binderMethodsByName.computeIfAbsent(method.getName(), name -> new LinkedHashMap<>()).put(header, method);
    }

    public void remove(IOpenMethodHeader header) {
        removeByName(header, binderMethods.remove(header));
    }

    private void removeByName(IOpenMethodHeader header, @Nullable RecursiveOpenMethodPreBinder removed) {
        if (removed != null) {
            var binders = binderMethodsByName.get(removed.getName());
            binders.remove(header);
            if (binders.isEmpty()) {
                binderMethodsByName.remove(removed.getName());
            }
        }
    }

    public Collection<RecursiveOpenMethodPreBinder> values() {
        return binderMethods.values();
    }

}
