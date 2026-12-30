package org.openl.util;

import java.util.function.IntPredicate;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Matches a pattern from right to left. Each non-null entry in {@code suffix} represents a match of the
 * remaining pattern at that offset. The value can carry captured properties or simply mark a match.
 * Each operation writes into an empty result array with one slot per UTF-16 offset, including the end.
 * Star and literal may also reuse the suffix array through the last possible start.
 */
public final class WildcardMatcher {

    private WildcardMatcher() {
    }

    /** Returns the last matching offset at or before the limit, or -1 if no suffix matches. */
    @NullMarked
    public static int lastMatch(@Nullable Object[] suffix, int limit) {
        while (limit >= 0 && suffix[limit] == null) {
            limit--;
        }
        return limit;
    }

    /** Matches any character except a line terminator, as in project and deployment names. */
    public static boolean isNameCharacter(int ch) {
        return "\n\r\u0085\u2028\u2029".indexOf(ch) < 0;
    }

    /** Matches a single name character, including a supplementary Unicode character. */
    @NullMarked
    public static <T> void single(String text, @Nullable T[] suffix, @Nullable T[] result) {
        single(text, text.length(), suffix, result);
    }

    /** Matches one name character ending at or before the last possible suffix. */
    @NullMarked
    public static <T> void single(String text, int last, @Nullable T[] suffix, @Nullable T[] result) {
        int next = last;
        while (next > 0) {
            int ch = text.codePointBefore(next);
            int i = next - Character.charCount(ch);
            if (isNameCharacter(ch)) {
                result[i] = suffix[next];
            }
            next = i;
        }
    }

    @NullMarked
    @FunctionalInterface
    public interface CaptureFactory<T> {
        T create(int start, int end, T suffix);
    }

    /**
     * Captures a non-empty sequence of allowed characters that leaves a matching suffix.
     * A greedy capture takes the longest such sequence, otherwise it takes the shortest.
     */
    @NullMarked
    public static <T> void capture(String text, int last, @Nullable T[] suffix,
                                   @Nullable T[] result, IntPredicate allowed,
                                   boolean greedy, CaptureFactory<T> factory) {
        int end = -1;
        int next = last;
        while (next > 0) {
            int ch = text.codePointBefore(next);
            int start = next - Character.charCount(ch);
            if (!allowed.test(ch)) {
                end = -1;
            } else if ((!greedy || end < 0) && suffix[next] != null) {
                end = next;
            }
            if (end >= 0) {
                result[start] = factory.create(start, end, suffix[end]);
            }
            next = start;
        }
    }

    /** Matches the longest sequence of allowed characters that leaves a matching suffix, including an empty one. */
    @NullMarked
    public static <T> void star(String text, int last, @Nullable T[] suffix,
                                @Nullable T[] result, IntPredicate allowed) {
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
    @NullMarked
    public static <T> void literal(String text, int last, @Nullable T[] suffix, @Nullable T[] result, String literal) {
        for (int i = 0; i <= last - literal.length(); i++) {
            var tail = suffix[i + literal.length()];
            result[i] = tail != null && text.startsWith(literal, i) ? tail : null;
        }
    }
}
