package org.openl.rules.dt;

import lombok.Getter;

@Getter
public class DTInfo {

    private final int numberHConditions;
    private final int numberVConditions;
    private DTScale scale = DTScale.STANDARD;
    private boolean transposed;

    DTInfo(int numberHConditions, int numberVConditions, DTScale scale, boolean transposed) {
        this.numberHConditions = numberHConditions;
        this.numberVConditions = numberVConditions;
        this.scale = scale;
        this.transposed = transposed;
    }

    DTInfo(int numberHConditions, int numberVConditions, boolean transposed) {
        this.numberHConditions = numberHConditions;
        this.numberVConditions = numberVConditions;
        this.transposed = transposed;
    }
}
