package org.openl.generated.epbds6830;

import lombok.Getter;
import lombok.Setter;
import java.util.Objects;
import jakarta.xml.bind.annotation.XmlTransient;

public class BeanA {
    @Getter
    private int a = 1;
    @Getter
    @Setter
    protected int B = 2;
    @Getter
    @Setter
    private int aa = 4;
    @Setter
    protected int aB = 8;
    @Getter
    @Setter
    @XmlTransient
    protected transient int Ba = 16;
    protected int xB = 64;

    protected void setA(int a) {
        this.a = a;
    }

    private int getAB() {
        return aB;
    }

    public int getxB() {
        return xB;
    }

    public void setxB(int xB) {
        this.xB = xB;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof BeanA)) {
            return false;
        }
        BeanA beanA = (BeanA) o;
        return a == beanA.a && B == beanA.B && aa == beanA.aa && aB == beanA.aB && Ba == beanA.Ba && xB == beanA.xB;
    }

    @Override
    public int hashCode() {
        return Objects.hash(a, B, aa, aB, Ba, xB);
    }
}
