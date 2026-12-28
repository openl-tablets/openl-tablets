package org.openl.rules.util;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.CompiledValue;

/**
 * A pattern of {@link Strings#like(String, LikePattern)}, parsed once.
 *
 * <p>A pattern that converts to no valid regular expression, such as {@code [a-A]} with a reversed range, cannot match
 * any text. Rules that write such a pattern as text are reported when they compile.
 *
 * <p>The time of a match grows at most with the length of the pattern times the length of the text, whatever wildcards
 * the pattern holds.
 *
 * @author Yury Molchan
 */
@CompiledValue("Pattern")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class LikePattern {

    static final String ANY = ".";
    static final String DIGIT = "\\d";
    static final String LETTER = "\\p{L}";
    static final String SPACE = "\\s";

    /** The most ways to share a text between the repeated characters that {@link #regex} can try. */
    private static final int MAX_ATTEMPTS = 10_000;
    /** The {@link #regexLimit} of a pattern that never goes to {@link #regex}, not even for an empty text. */
    private static final int NO_REGEX = -1;

    @EqualsAndHashCode.Include
    private final String text;
    private final Pattern regex;
    /**
     * The regular expression engine of Java tries every way to share the text between the repeated characters. Each
     * repeated character after the first one multiplies the time. Thus a text longer than {@link #regexLimit} goes to
     * this matcher. The engine is faster for a shorter text. A pattern with one repeated character or none needs only
     * the engine.
     */
    private final @Nullable StepMatcher steps;
    private final int regexLimit;

    /**
     * Parses a pattern of {@code like}. An empty pattern matches an empty text only.
     *
     * @throws IllegalArgumentException when the pattern is not valid, with the reason as its message
     */
    public static LikePattern of(String text) {
        try {
            var expression = text.isEmpty() ? "" : toRegex(text);
            var regex = Pattern.compile(expression);
            var repeats = StepMatcher.countRepeats(expression);
            if (repeats < 2) {
                return new LikePattern(text, regex, null, Integer.MAX_VALUE);
            }
            var limit = (int) Math.pow(MAX_ATTEMPTS, 1.0 / repeats);
            // The engine is slow with hundreds of repeated characters even for a text of one character
            var regexLimit = limit > 1 ? limit : NO_REGEX;
            return new LikePattern(text, regex, new StepMatcher(expression), regexLimit);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException(e.getDescription(), e);
        }
    }

    /** Whether the whole text matches the pattern. */
    public boolean matches(String str) {
        return steps == null || str.length() <= regexLimit ? regex.matcher(str).matches() : steps.matches(str);
    }

    /** The pattern as it is written. */
    @Override
    public String toString() {
        return text;
    }

    private static String toRegex(String pattern) {
        final var size = pattern.length();
        var regex = new StringBuilder(size * 2);

        var i = 0;
        var prevCh = 0;
        var nextCh = pattern.charAt(i);
        var inSet = false;
        while (i < size) {
            final var ch = nextCh;
            i++;
            nextCh = i < size ? pattern.charAt(i) : 0;
            switch (ch) {
                case '?', '*', '#', '@' -> regex.append(inSet ? String.valueOf(ch) : wildcardToRegex(ch));
                case '!' -> regex.append(inSet && prevCh == '[' && nextCh != ']' ? '^' : ch);
                case '[' -> {
                    if (inSet) {
                        regex.append('\\');
                    }
                    regex.append(ch);
                    inSet = true;
                }
                case ']' -> {
                    regex.append(ch);
                    inSet = false;
                }
                default -> appendLiteral(regex, ch, prevCh, inSet);
            }
            prevCh = ch;
        }

        return regex.toString();
    }

    private static String wildcardToRegex(char ch) {
        return switch (ch) {
            case '?' -> ANY;
            case '*' -> ANY + '*';
            case '#' -> DIGIT;
            default -> LETTER; // '@'
        };
    }

    // A when guard is allowed only on a pattern label, not on the constant labels this switch dispatches on.
    @SuppressWarnings("java:S6916")
    private static void appendLiteral(StringBuilder regex, char ch, int prevCh, boolean inSet) {
        switch (ch) {
            case ' ' -> {
                if (prevCh != ' ') {
                    regex.append(SPACE).append('+');
                }
            }
            case '+' -> {
                if (prevCh != '?' && prevCh != '@' && prevCh != '#' && prevCh != ']') {
                    regex.append('\\');
                }
                regex.append(ch);
            }
            case '\\', '^', '&' -> regex.append('\\').append(ch);
            case '{', '}', '(', ')', '.', '$', '|' -> {
                if (!inSet) {
                    regex.append('\\');
                }
                regex.append(ch);
            }
            default -> regex.append(ch);
        }
    }
}
