package org.openl.rules.data;

import java.util.Date;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MyProp {

    private String displayName;
    private String category;
    private Date effectiveDate;
    private int age;
    private Byte byteVal;
    private Short shortVal;
    private Float floatVal;
    private byte simpleByte;

}
