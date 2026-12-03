package org.openl.rules.calc;

import lombok.Getter;

import org.openl.syntax.impl.IdentifierNode;

public class SymbolicTypeDefinition {

    @Getter
    private final IdentifierNode name;
    @Getter
    private final IdentifierNode type;
    private final boolean asterisk;
    private final boolean tilde;

    public SymbolicTypeDefinition(IdentifierNode name,
                                  IdentifierNode type,
                                  boolean asterisk,
                                  boolean tilde) {
        this.name = name;
        this.type = type;
        this.asterisk = asterisk;
        this.tilde = tilde;
        if (asterisk && tilde) {
            throw new IllegalArgumentException("Only ~ or * can be used at the same time.");
        }
    }

    public boolean isAsteriskPresented() {
        return asterisk;
    }

    public boolean isTildePresented() {
        return tilde;
    }
}
