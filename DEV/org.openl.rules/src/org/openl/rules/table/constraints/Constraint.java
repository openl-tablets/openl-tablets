package org.openl.rules.table.constraints;

import java.util.Objects;

import lombok.Getter;

/**
 * @author Andrei Astrouski
 */
public abstract class Constraint {

    @Getter
    private final String value;

    protected Constraint(String value) {
        this.value = Objects.requireNonNull(value, "value cannot be null");
    }

}
