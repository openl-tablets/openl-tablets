package org.openl.binding;

/** A type with an operator {@code <=} of its own, which is false even for the same object. */
public class OwnComparison {

    public boolean le(OwnComparison other) {
        return false;
    }
}
