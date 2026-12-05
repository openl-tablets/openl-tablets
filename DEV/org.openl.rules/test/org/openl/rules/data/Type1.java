package org.openl.rules.data;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Type1 {

    private String name;
    private String value;

    public Type1() {
    }

    public Type1(String name, String value) {
        this.name = name;
        this.value = value;
    }

}
