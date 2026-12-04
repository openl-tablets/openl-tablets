package org.openl.rules.testmethod.export;

import lombok.Getter;
import lombok.Setter;

public class B {
    @Getter
    @Setter
    private String id;
    private A[] aValues;
    @Getter
    private B[] childBValues;

    public B(String id, A... aValues) {
        this.id = id;
        this.aValues = aValues;
    }

    public A[] getaValues() {
        return aValues;
    }

    public void setaValues(A[] aValues) {
        this.aValues = aValues;
    }

    public void setChildBValues(B... childBValues) {
        this.childBValues = childBValues;
    }
}
