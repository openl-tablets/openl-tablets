package org.openl.rules.binding;

import java.util.Objects;

import lombok.Getter;
import lombok.Setter;

public class BeanA {
    @Getter
    @Setter
    private String name;

    @Getter
    @Setter
    private BeanB[] beansB;

    @Override
    public int hashCode() {
        final var prime = 31;
        var result = 1;
        result = prime * result + (name == null ? 0 : name.hashCode());
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        return this == obj || obj != null && getClass() == obj.getClass() && Objects.equals(name, ((BeanA) obj).name);
    }
}
