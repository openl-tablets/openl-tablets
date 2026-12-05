package org.openl.rules.fuzzy;

import java.util.Objects;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@Getter
public class Token {

    private final String value;
    private final int distance;
    private final int minMatchedTokens;

    public Token(String value, int distance) {
        this(value, distance, 0);
    }

    @Override
    public int hashCode() {
        return Objects.hash(distance, value);
    }

    @Override
    public boolean equals(Object obj) {
        return this == obj || obj instanceof Token other && getClass() == other.getClass()
                && distance == other.distance && Objects.equals(value, other.value);
    }

    @Override
    public String toString() {
        return "Token [value=" + value + "]";
    }

}
