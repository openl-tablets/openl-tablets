package org.openl.rules.table.constraints;

import java.util.ArrayList;
import java.util.List;

import lombok.Getter;

import org.openl.util.CollectionUtils;

/**
 * @author Andrei Astrouski
 */
public class Constraints {

    private final List<Constraint> items = new ArrayList<>();
    @Getter
    private final String constraintsStr;

    public Constraints(String constraintsStr) {
        this.constraintsStr = constraintsStr;
        var constraints = ConstraintsParser.parse(constraintsStr);
        if (CollectionUtils.isNotEmpty(constraints)) {
            items.addAll(constraints);
        }
    }

    public List<Constraint> getAll() {
        return new ArrayList<>(items);
    }
}
