package org.openl.rules.dt.storage;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.openl.rules.dt.DTScale.RowScale;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ScaleStorageBuilder implements IStorageBuilder {

    private final RowScale scale;
    private final ObjectStorageBuilder sb;

    @Override
    public void writeObject(Object loadedValue, int index) {
        sb.writeObject(loadedValue, getStorageIndex(index));
    }

    private int getStorageIndex(int index) {
        return scale.getActualIndex(index);
    }

    @Override
    public int size() {
        return sb.size() * scale.getMultiplier();
    }

    @Override
    public IStorage optimizeAndBuild() {
        var storage = sb.optimizeAndBuild();

        return new ScaledStorage(scale, storage, sb.getInfo());
    }
}
