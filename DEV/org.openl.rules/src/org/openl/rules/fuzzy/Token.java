package org.openl.rules.fuzzy;

import java.util.Objects;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
@Getter
public class Token {

    private final String value;
    private final int distance;
    private final int minMatchedTokens;
    /** The words of the value, split at the first match: every title of a table is compared with every token. */
    @Getter(AccessLevel.NONE)
    private String @Nullable [] words;

    public Token(String value, int distance) {
        this(value, distance, 0);
    }

    String[] words() {
        var split = words;
        if (split == null) {
            split = value.split(" ");
            words = split;
        }
        return split;
    }

    @Override
    public int hashCode() {
        // As Objects.hash(distance, value), which the order of the tokens in the maps follows, without an array
        return 31 * (31 + distance) + Objects.hashCode(value);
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
