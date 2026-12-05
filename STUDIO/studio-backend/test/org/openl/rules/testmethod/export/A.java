package org.openl.rules.testmethod.export;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class A {
    private String name;
    private Integer[] values;

    public A(String name, Integer... values) {
        this.name = name;
        this.values = values;
    }
}
