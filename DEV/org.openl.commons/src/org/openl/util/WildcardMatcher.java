package org.openl.util;

import java.util.function.IntPredicate;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Matches a pattern from right to left. Each non-null entry in {@code suffix} represents a match of the
 * remaining pattern at that offset. The value can carry captured properties or simply mark a match.
 * Both operations write matches through the last possible start into {@code result}, which may be {@code suffix}.
 */
@NullMarked
public final class WildcardMatcher {

    private WildcardMatcher() {
    }

    /** Matches the longest sequence of allowed characters that leaves a matching suffix, including an empty one. */
    public static <T> void star(String text, int last, @Nullable T[] suffix, @Nullable T[] result,
                                IntPredicate allowed) {
        result[last] = suffix[last];
        int next = last;
        while (next > 0) {
            int ch = text.codePointBefore(next);
            int i = next - Character.charCount(ch);
            result[i] = result[next] != null && allowed.test(ch) ? result[next] : suffix[i];
            next = i;
        }
    }

    /** Matches a literal immediately before the suffix. The last possible start is {@code last - literal.length()}. */
    public static <T> void literal(String text, int last, @Nullable T[] suffix, @Nullable T[] result, String literal) {
        for (int i = 0; i <= last - literal.length(); i++) {
            var tail = suffix[i + literal.length()];
            result[i] = tail != null && text.startsWith(literal, i) ? tail : null;
        }
    }
}
