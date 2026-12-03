package org.openl.rules.table.constraints;

public class DataEnumConstraint extends AbstractConstraint {

    public static final String CONSTRAINT_MATCH = "^\\s*data\\s*:\\s*(\\w+)\\s*$";

    public DataEnumConstraint(String value) {
        super(value);
    }

}
