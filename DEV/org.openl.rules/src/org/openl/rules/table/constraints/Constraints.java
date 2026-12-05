package org.openl.rules.table.constraints;

import java.util.ArrayList;
import java.util.List;

import lombok.Getter;

import org.openl.util.StringUtils;

/**
 * @author Andrei Astrouski
 */
public class Constraints {

    private final List<Constraint> items = new ArrayList<>();
    @Getter
    private final String constraintsStr;

    public Constraints(String constraintsStr) {
        this.constraintsStr = constraintsStr;
        if (StringUtils.isNotBlank(constraintsStr)) {
            for (String expression : constraintsStr.split("&")) {
                var constraint = constraintOf(expression);
                if (constraint != null) {
                    items.add(constraint);
                }
            }
        }
    }

    private static Constraint constraintOf(String value) {
        if (value.matches(LessThanConstraint.CONSTRAINT_MATCH)) {
            return new LessThanConstraint(value);
        } else if (value.matches(MoreThanConstraint.CONSTRAINT_MATCH)) {
            return new MoreThanConstraint(value);
        } else if (value.matches(UniqueInModuleConstraint.CONSTRAINT_MATCH)) {
            return new UniqueInModuleConstraint(value);
        } else if (value.matches(UniqueActiveTableConstraint.CONSTRAINT_MATCH)) {
            return new UniqueActiveTableConstraint(value);
        } else if (value.matches(DataEnumConstraint.CONSTRAINT_MATCH)) {
            return new DataEnumConstraint(value);
        } else if (value.matches(RegexpValueConstraint.CONSTRAINT_MATCH)) {
            return new RegexpValueConstraint(value);
        }
        return null;
    }

    public List<Constraint> getAll() {
        return new ArrayList<>(items);
    }
}
