package org.openl.rules.table.constraints;

/**
 * @author Andrei Astrouski
 */
public class LessThanConstraint extends AbstractConstraint {

    public static final String CONSTRAINT_KEY = "<";

    public static final String CONSTRAINT_MATCH = "^\\s*([_a-zA-Z\\d\\$]+\\s*)?" + CONSTRAINT_KEY + "\\s*[_a-zA-Z\\d\\$]+\\s*$";

    public LessThanConstraint(String value) {
        super(value);
    }

}
