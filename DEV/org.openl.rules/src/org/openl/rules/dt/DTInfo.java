package org.openl.rules.dt;

import lombok.Getter;

@Getter
public class DTInfo {

    private final int numberHConditions;
    private final int numberVConditions;
    private final DTScale scale;
    private final boolean transposed;

    DTInfo(int numberHConditions, int numberVConditions, DTScale scale, boolean transposed) {
        this.numberHConditions = numberHConditions;
        this.numberVConditions = numberVConditions;
        this.scale = scale;
        this.transposed = transposed;
    }

    DTInfo(int numberHConditions, int numberVConditions, boolean transposed) {
        this(numberHConditions, numberVConditions, DTScale.STANDARD, transposed);
    }
}
