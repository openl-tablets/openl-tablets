package org.openl.rules.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.regex.Pattern;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * Matches a whole text with a regular expression of {@link LikePattern} in one pass over the text.
 *
 * <p>Such an expression is a row of steps. A step is a character, a wildcard or a set, once or repeated. The matcher
 * follows all the steps that the text can reach at the same time. Thus the time of a match grows at most with the
 * number of the steps times the length of the text.
 */
final class StepMatcher {

    // The codes of the steps that match more than one character. The set with the index n has the code FIRST_SET - n.
    private static final int ANY = -1;
    private static final int DIGIT = -2;
    private static final int LETTER = -3;
    private static final int SPACE = -4;
    private static final int FIRST_SET = -5;

    private static final char ONCE = '1';
    private static final char ZERO_OR_MORE = '*';

    private final int size;
    /** What each step matches: the code point of one character, or one of the codes above. */
    private final int[] characters;
    private final char[] repeats;
    private final IntPredicate[] sets;

    /** Reads the steps of a valid regular expression. */
    StepMatcher(String regex) {
        var codes = new int[regex.length()];
        var signs = new char[regex.length()];
        var predicates = new ArrayList<IntPredicate>();
        var count = 0;
        var start = 0;
        while (start < regex.length()) {
            var end = endOfStep(regex, start);
            codes[count] = toCode(regex.substring(start, end), predicates);
            var repeated = isRepeat(regex, end);
            signs[count] = repeated ? regex.charAt(end) : ONCE;
            count++;
            start = repeated ? end + 1 : end;
        }
        size = count;
        characters = Arrays.copyOf(codes, count);
        repeats = Arrays.copyOf(signs, count);
        sets = predicates.toArray(IntPredicate[]::new);
    }

    /** The number of the repeated steps of a valid regular expression. */
    static int countRepeats(String regex) {
        var count = 0;
        var position = 0;
        while (position < regex.length()) {
            position = endOfStep(regex, position);
            if (isRepeat(regex, position)) {
                count++;
                position++;
            }
        }
        return count;
    }

    /** Whether the whole text matches the regular expression. */
    boolean matches(String text) {
        var lineBreaksEnd = text.length();
        while (lineBreaksEnd > 0 && !isLineBreak(text.charAt(lineBreaksEnd - 1))) {
            lineBreaksEnd--;
        }
        var reading = new Reading();
        var position = 0;
        var open = true;
        while (open && position < text.length()) {
            var ch = text.codePointAt(position);
            position += Character.charCount(ch);
            open = reading.read(ch, position >= lineBreaksEnd);
        }
        return reading.reached[size];
    }

    private static boolean isLineBreak(int ch) {
        return ch == '\n' || ch == '\r' || ch == '\u0085' || ch == '\u2028' || ch == '\u2029';
    }

    private static boolean isRepeat(String regex, int position) {
        return regex.startsWith("*", position) || regex.startsWith("+", position);
    }

    private static int endOfStep(String regex, int start) {
        return switch (regex.charAt(start)) {
            case '\\' -> start + (regex.startsWith(LikePattern.LETTER, start) ? LikePattern.LETTER.length() : 2);
            case '[' -> endOfSet(regex, start);
            default -> regex.offsetByCodePoints(start, 1);
        };
    }

    /** A {@code ]} that opens a set is a character of the set, as in {@code []a]}. A set can hold other sets. */
    private static int endOfSet(String regex, int start) {
        var end = start;
        var depth = 0;
        var empty = false;
        do {
            var ch = regex.charAt(end);
            if (ch == '[') {
                depth++;
            } else if (ch == ']' && !empty) {
                depth--;
            }
            empty = ch == '[';
            end += ch == '\\' ? 2 : 1;
        } while (depth > 0);
        return end;
    }

    private static int toCode(String step, List<IntPredicate> sets) {
        return switch (step) {
            case LikePattern.ANY -> ANY;
            case LikePattern.DIGIT -> DIGIT;
            case LikePattern.LETTER -> LETTER;
            case LikePattern.SPACE -> SPACE;
            default -> {
                if (!step.startsWith("[")) {
                    yield step.codePointBefore(step.length());
                }
                sets.add(toSet(step));
                yield FIRST_SET - sets.size() + 1;
            }
        };
    }

    /**
     * A set that opens with {@code ]} can hold wildcards and other sets, which {@link Pattern} reads. Any other set
     * is a list of characters and ranges.
     */
    private static IntPredicate toSet(String step) {
        if (!step.startsWith("[]")) {
            return Ranges.of(step);
        }
        var pattern = Pattern.compile(step);
        return ch -> pattern.matcher(Character.toString(ch)).matches();
    }

    /** The steps that the text read so far can reach. */
    private final class Reading {

        /** The item {@code i} tells whether the first {@code i} steps match the text read so far. */
        private final boolean[] reached = new boolean[size + 1];
        // The first and the last reached items.
        private int first;
        private int last;

        private Reading() {
            reached[0] = true;
            while (last < size && repeats[last] == ZERO_OR_MORE) {
                last++;
                reached[last] = true;
            }
        }

        /**
         * Reads the next character of the text.
         *
         * <p>A repeated wildcard of any character takes the whole rest of a text without line breaks. Thus the steps
         * before such a wildcard are of no use after the text reaches it.
         *
         * @param lastLine whether the rest of the text has no line breaks
         * @return whether the rest of the text can change the result
         */
        private boolean read(int ch, boolean lastLine) {
            var end = last;
            var step = Math.max(first - 1, 0);
            var previous = reached[step];
            reached[step] = false;
            first = size;
            last = -1;
            while (step < size && (step <= end || reached[step])) {
                var current = reached[step + 1];
                var accepted = (previous || current && repeats[step] != ONCE) && accepts(step, ch);
                var next = accepted || repeats[step] == ZERO_OR_MORE && reached[step];
                step++;
                reached[step] = next;
                if (next) {
                    first = Math.min(first, step);
                    last = step;
                }
                previous = current;
            }
            var takesRest = lastLine && last > 0 && characters[last - 1] == ANY && repeats[last - 1] != ONCE;
            if (takesRest) {
                first = last;
            }
            return last >= 0 && !(takesRest && last == size);
        }

        private boolean accepts(int step, int ch) {
            var code = characters[step];
            if (code >= 0) {
                return code == ch;
            }
            return switch (code) {
                case ANY -> !isLineBreak(ch);
                case DIGIT -> ch >= '0' && ch <= '9';
                case LETTER -> Character.isLetter(ch);
                case SPACE -> ch == ' ' || ch >= '\t' && ch <= '\r';
                default -> sets[FIRST_SET - code].test(ch);
            };
        }
    }

    /** A set of characters as a list of ranges. */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Ranges implements IntPredicate {

        /** The first and the last character of each range in turn. */
        private final int[] bounds;
        /** Whether the set holds all the characters outside the ranges. */
        private final boolean negated;

        private static Ranges of(String set) {
            var end = set.length() - 1;
            var negated = set.startsWith("^", 1);
            var position = negated ? 2 : 1;
            var bounds = new int[2 * set.length()];
            var count = 0;
            while (position < end) {
                if (set.startsWith(LikePattern.SPACE, position)) {
                    position += LikePattern.SPACE.length();
                    bounds[count++] = '\t';
                    bounds[count++] = '\r';
                    bounds[count++] = ' ';
                    bounds[count++] = ' ';
                } else {
                    var from = characterAt(set, position);
                    var to = from;
                    position = afterCharacter(set, position);
                    if (set.charAt(position) == '-' && position + 1 < end) {
                        to = characterAt(set, position + 1);
                        position = afterCharacter(set, position + 1);
                    }
                    bounds[count++] = from;
                    bounds[count++] = to;
                }
            }
            return new Ranges(Arrays.copyOf(bounds, count), negated);
        }

        private static int characterAt(String set, int position) {
            return set.codePointAt(set.charAt(position) == '\\' ? position + 1 : position);
        }

        private static int afterCharacter(String set, int position) {
            return set.offsetByCodePoints(position, set.charAt(position) == '\\' ? 2 : 1);
        }

        @Override
        public boolean test(int ch) {
            var found = false;
            for (var i = 0; i < bounds.length && !found; i += 2) {
                found = bounds[i] <= ch && ch <= bounds[i + 1];
            }
            return found != negated;
        }
    }
}
