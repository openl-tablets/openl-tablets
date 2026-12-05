package org.openl.rules.dt.storage;

import static org.openl.rules.dt.storage.IStorage.StorageType.ELSE;
import static org.openl.rules.dt.storage.IStorage.StorageType.SPACE;
import static org.openl.rules.dt.storage.StorageUtils.isFormula;

import java.util.Map;

import lombok.Getter;

public class ObjectStorageBuilder implements IStorageBuilder {

    private static final int MIN_MAPPED_SIZE = 16;
    final ObjectStorage storage;
    @Getter
    final StorageInfo info = new StorageInfo();

    ObjectStorageBuilder(int size) {
        this.storage = new ObjectStorage(size);
    }

    @Override
    public void writeObject(Object loadedValue, int index) {
        if (loadedValue == null || loadedValue == SPACE) {
            storage.setSpace(index);
            info.addSpaceIndex();
        } else if (loadedValue == ELSE) {
            storage.setElse(index);
            info.addElseIndex();
        } else if (isFormula(loadedValue)) {
            storage.setFormula(index, loadedValue);
            info.addFormulaIndex();
        } else {
            Map<Object, Integer> diffValues = info.getUniqueIndex();
            diffValues.putIfAbsent(loadedValue, diffValues.size());

            storage.setValue(index, loadedValue);
        }
    }

    @Override
    public IStorage optimizeAndBuild() {
        if (storage.size() == 0) {
            return new EmptyStorage(info);
        }

        if (!shouldUseMappedStorage()) {
            storage.setInfo(info);
            return storage;
        }

        int size = storage.size();

        int[] map = new int[size];

        Object[] uniqueValues = new Object[info.getTotalNumberOfUniqueValues()];

        int firstFormulaIndex = info.getUniqueIndex().size();

        int spaceIndex = info.getNumberOfFormulas() + firstFormulaIndex;

        int elseIndex = info.getNumberOfSpaces() == 0 ? spaceIndex : spaceIndex + 1;

        for (Map.Entry<Object, Integer> e : info.getUniqueIndex().entrySet()) {
            uniqueValues[e.getValue()] = e.getKey();
        }

        mapValues(map, uniqueValues, firstFormulaIndex, spaceIndex, elseIndex);

        int mapMaxValue = uniqueValues.length - 1;

        if (mapMaxValue <= Byte.MAX_VALUE) {
            return new ByteMappedStorage(map, uniqueValues, storage, info);
        }

        if (mapMaxValue <= Byte.MAX_VALUE - Byte.MIN_VALUE) {
            return new ByteExtMappedStorage(map, uniqueValues, storage, info);
        }

        if (mapMaxValue <= Short.MAX_VALUE) {
            return new ShortMappedStorage(map, uniqueValues, storage, info);
        }

        if (mapMaxValue <= Short.MAX_VALUE - Short.MIN_VALUE) {
            return new ShortExtMappedStorage(map, uniqueValues, storage, info);
        }

        return new IntMappedStorage(map, uniqueValues, storage, info);
    }

    /**
     * Fills the map with the positions of the stored values in the array of unique values, and puts the formulas and
     * the special values into that array.
     */
    private void mapValues(int[] map, Object[] uniqueValues, int firstFormulaIndex, int spaceIndex, int elseIndex) {
        int formulaCnt = 0;

        for (int i = 0; i < map.length; i++) {
            if (storage.isElse(i)) {
                map[i] = elseIndex;
                if (elseIndex < uniqueValues.length) {
                    uniqueValues[elseIndex] = IStorage.StorageType.ELSE;
                }
            } else if (storage.isSpace(i)) {
                map[i] = spaceIndex;
                if (spaceIndex < uniqueValues.length) {
                    uniqueValues[spaceIndex] = null;
                }
            } else if (storage.isFormula(i)) {
                map[i] = firstFormulaIndex + formulaCnt++;
                if (map[i] < uniqueValues.length) {
                    uniqueValues[map[i]] = storage.getValue(i);
                }
            } else {
                Object value = storage.getValue(i);
                map[i] = info.getUniqueIndex().get(value);
            }

        }
    }

    private boolean shouldUseMappedStorage() {

        if (size() < MIN_MAPPED_SIZE) {
            return false;
        }

        double uniqueValues = info.getTotalNumberOfUniqueValues();

        return uniqueValues / size() < 0.7 && uniqueValues > 0;
    }

    @Override
    public int size() {
        return storage.size();
    }

}
