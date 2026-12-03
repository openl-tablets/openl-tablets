package org.openl.rules.table.constraints;

import org.openl.util.StringUtils;

/**
 * @author Andrei Astrouski
 */
public class MoreThanConstraint extends AbstractConstraint {

    public static final String CONSTRAINT_KEY = ">";

    public static final String CONSTRAINT_MATCH = "^\\s*([_a-zA-Z\\d\\$]+\\s*)?" + CONSTRAINT_KEY + "\\s*[_a-zA-Z\\d\\$]+\\s*$";

    private Object[] params;

    public MoreThanConstraint(String value) {
        super(value);
    }

    private Object[] parseParams() {
        var mathes = getValue().replaceAll("\\s", "").split(CONSTRAINT_KEY);
        if (mathes.length > 1) {
            return new String[]{mathes[1]};
        }
        return StringUtils.EMPTY_STRING_ARRAY;
    }

    @Override
    public Object[] getParams() {
        if (params == null) {
            params = parseParams();
        }
        return params;
    }

}
