package org.openl.generated.epbds8099;

import lombok.Setter;

@Setter
public class SuperBeanA implements ISuperBeanA {

    private String superField1;
    private Integer superField2;

    @Override
    public String getSuperField1() {
        return superField1;
    }

    @Override
    public Integer getSuperField2() {
        return superField2;
    }
}
