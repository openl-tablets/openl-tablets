package org.openl.generated.nodefaultconstructor;

import lombok.Getter;
import lombok.Setter;

/**
 * A class of a datatype that has no default constructor.
 */
@Getter
@Setter
public class Bean {

    private int a;

    public Bean(int a) {
        this.a = a;
    }
}
