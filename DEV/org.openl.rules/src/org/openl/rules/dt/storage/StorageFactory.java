package org.openl.rules.dt.storage;

import org.openl.rules.dt.DTScale;

public final class StorageFactory {

    private StorageFactory() {
        // Utility class
    }

    public static IStorageBuilder makeStorageBuilder(int size, DTScale.RowScale scale) {

        var newSize = scale.getActualSize(size);

        var sb = new ObjectStorageBuilder(newSize);

        if (newSize == size) {
            return sb;
        }

        return new ScaleStorageBuilder(scale, sb);
    }

}
