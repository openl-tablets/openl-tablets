package org.openl.rules.dt;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class DTInfo {

    private final int numberHConditions;
    private final int numberVConditions;
    private final DTScale scale;
    private final boolean transposed;

    DTInfo(int numberHConditions, int numberVConditions, boolean transposed) {
        this(numberHConditions, numberVConditions, DTScale.STANDARD, transposed);
    }
}
