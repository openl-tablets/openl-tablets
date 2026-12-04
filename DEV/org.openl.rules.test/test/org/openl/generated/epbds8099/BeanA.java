package org.openl.generated.epbds8099;

import lombok.Setter;

@Setter
public class BeanA extends SuperBeanA implements IBeanA {

    private String childField1;
    private Integer childField2;

    @Override
    public String getChildField1() {
        return childField1;
    }

    @Override
    public Integer getChildField2() {
        return childField2;
    }
}
