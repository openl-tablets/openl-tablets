package org.openl.rules.table.constraints;

/**
 * @author Andrei Astrouski
 */
public class MoreThanConstraint extends AbstractConstraint {

    public static final String CONSTRAINT_KEY = ">";

    public static final String CONSTRAINT_MATCH = "^\\s*([_a-zA-Z\\d\\$]+\\s*)?" + CONSTRAINT_KEY + "\\s*[_a-zA-Z\\d\\$]+\\s*$";

    public MoreThanConstraint(String value) {
        super(value);
    }

}
