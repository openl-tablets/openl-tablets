package org.openl.rules.data;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Customer {

    private String firstName;
    private String lastName;
    private int age;
    private String[] products;
    private String[] problems;

}
