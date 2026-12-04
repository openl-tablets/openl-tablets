package org.openl.generated.epbds7084;

import lombok.Getter;
import lombok.Setter;
import java.util.Objects;

public class BeanA {
    @Getter
    @Setter
    protected int a = 1;
    @Getter
    @Setter
    protected int B = 2;
    @Getter
    @Setter
    protected int aa = 4;
    @Getter
    @Setter
    protected int aB = 8;
    @Getter
    @Setter
    protected int Ba = 16;
    @Getter
    @Setter
    protected int BB = 32;
    protected int xB = 64;

    public BeanA() {
    }

    public BeanA(int a, int b, int aa, int aB, int ba, int BB, int xB) {
        this.a = a;
        B = b;
        this.aa = aa;
        this.aB = aB;
        Ba = ba;
        this.BB = BB;
        this.xB = xB;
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
        return a == beanA.a && B == beanA.B && aa == beanA.aa && aB == beanA.aB && Ba == beanA.Ba && BB == beanA.BB && xB == beanA.xB;
    }

    @Override
    public int hashCode() {
        return Objects.hash(a, B, aa, aB, Ba, BB, xB);
    }
}
