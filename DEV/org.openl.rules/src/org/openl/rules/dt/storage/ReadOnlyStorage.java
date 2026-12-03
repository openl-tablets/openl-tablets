package org.openl.rules.dt.storage;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public abstract class ReadOnlyStorage implements IStorage {

    @Getter
    private final StorageInfo info;
}
