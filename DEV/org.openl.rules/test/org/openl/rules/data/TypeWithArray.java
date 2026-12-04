package org.openl.rules.data;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TypeWithArray {

    private String stringValue;
    private double doubleValue;
    private int[] intArray;
    private double[] doubleArray;
    private String[] stringArray;

    private ClassForStringConstructorLoadingTests classValues;
}
