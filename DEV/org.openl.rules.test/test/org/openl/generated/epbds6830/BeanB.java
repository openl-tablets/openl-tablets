package org.openl.generated.epbds6830;

import lombok.Getter;
import lombok.Setter;
import java.util.Objects;

public class BeanB extends BeanA {
    @Getter
    @Setter
    private String txt = "msg";

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof BeanB)) {
            return false;
        }
        if (!super.equals(o)) {
            return false;
        }
        BeanB beanB = (BeanB) o;
        return Objects.equals(txt, beanB.txt);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), txt);
    }
}
