package org.openl.rules.dt.storage;

import org.openl.rules.dt.element.ArrayHolder;
import org.openl.types.IOpenMethod;

public final class StorageUtils {

    private StorageUtils() {
    }

    /** Whether the stored value is a formula or an array holding formulas, so it is computed for every rule. */
    public static boolean isFormula(Object loadedValue) {
        return loadedValue instanceof IOpenMethod || loadedValue instanceof ArrayHolder;
    }
}
