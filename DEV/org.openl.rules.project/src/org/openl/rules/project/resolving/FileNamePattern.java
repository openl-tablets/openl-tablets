package org.openl.rules.project.resolving;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Matches a module path and extracts its properties. Wildcards and counted repetitions take the longest match
 * that leaves a matching suffix. A free-text property takes the shortest non-empty match within a path component.
 * Each counted repetition consumes one Unicode code point per occurrence.
 * Word boundaries refer to the full path. Alternation and backreferences are not supported.
 */
final class FileNamePattern {

    // A count applies to one code point, including a pair of escaped UTF-16 surrogates.
    private static final Pattern SURROGATE_PAIR = Pattern.compile(
            "\\\\u[dD][89aAbB]\\p{XDigit}{2}\\\\u[dD][c-fC-F]\\p{XDigit}{2}");
    private static final Pattern NUMBER_ESCAPE = Pattern.compile(
            "\\\\u\\p{XDigit}{4}|\\\\x\\p{XDigit}{2}|\\\\0[0-3]?[0-7]{1,2}");
    private static final Pattern QUOTED = Pattern.compile("\\\\Q(.*?)(?:\\\\E|\\z)", Pattern.DOTALL);
    private static final Pattern ATOM = Pattern.compile(
            "\\\\[pPxN]\\{[^}]*}|\\\\[pP][a-zA-Z]|\\\\c.|\\\\.|\\Q[^/]\\E|[^\\\\{]",
            Pattern.DOTALL);
    private static final Pattern COUNT = Pattern.compile("\\{(\\d+)(?:,(\\d*))?}");
    private static final Pattern LITERAL = Pattern.compile("[a-zA-Z0-9_ /-]+");

    // Grapheme clusters and line breaks can span several code points. Anchors and boundaries consume none.
    private static final Set<String> NON_SINGLE_CODE_POINT_ESCAPES = Set.of(
            "\\X", "\\R", "\\A", "\\G", "\\Z", "\\z", "\\b", "\\B");

    private record Capture(@NonNull List<String> names, int start, int end, @Nullable Capture next) {
    }

    private static final Capture END = new Capture(List.of(), 0, 0, null);

    @FunctionalInterface
    private interface Step {
        void match(@NonNull Match match);
    }

    private final List<Step> steps = new ArrayList<>();

    @Nullable Map<String, String> match(@NonNull String path) {
        var match = new Match(path);
        for (var step : steps.reversed()) {
            step.match(match);
            if (!match.advance()) {
                return null;
            }
        }
        return match.values();
    }

    void wildcard() {
        steps.add(Match::wildcard);
    }

    /** A single star between slashes requires one folder. A double star allows any depth, including zero. */
    void folders(boolean anyDepth) {
        steps.add(match -> match.folders(anyDepth));
    }

    void text(@NonNull List<String> names) {
        steps.add(match -> match.text(names));
    }

    void enumeration(@NonNull List<String> names, boolean array) {
        steps.add(match -> match.enumeration(names, array));
    }

    /** Keep counted repetitions separate so adjacent ranges never backtrack against each other. */
    void fragment(@NonNull String regex) {
        if (LITERAL.matcher(regex).matches()) {
            steps.add(match -> match.literal(regex));
            return;
        }
        var atoms = List.of(QUOTED.matcher(regex), SURROGATE_PAIR.matcher(regex), NUMBER_ESCAPE.matcher(regex),
                ATOM.matcher(regex));
        var range = COUNT.matcher(regex);
        int start = 0;
        int offset = 0;
        while (offset < regex.length()) {
            var atom = atomAt(regex, offset, atoms);
            var token = atom.group();
            if (token.equals("|")) {
                throw new PatternSyntaxException("Alternation is not supported", regex, offset);
            }
            if (isBackReference(token)) {
                throw new PatternSyntaxException("Backreferences are not supported", regex, offset);
            }
            if (range.region(atom.end(), regex.length()).lookingAt()) {
                addText(regex.substring(start, offset));
                addRepetition(regex, atom, range);
                start = range.end();
                offset = start;
            } else {
                offset = atom.end();
            }
        }
        addText(regex.substring(start));
    }

    private static @NonNull Matcher atomAt(@NonNull String regex, int offset, @NonNull List<Matcher> atoms) {
        for (var atom : atoms) {
            if (atom.region(offset, regex.length()).lookingAt()) {
                return atom;
            }
        }
        throw new PatternSyntaxException("Invalid repetition", regex, offset);
    }

    private void addText(@NonNull String text) {
        if (LITERAL.matcher(text).matches()) {
            steps.add(match -> match.literal(text));
        } else if (!text.isEmpty()) {
            expression(text, List.of());
        }
    }

    private static boolean isBackReference(@NonNull String token) {
        return token.length() == 2 && token.charAt(0) == '\\'
                && (token.charAt(1) == 'k' || token.charAt(1) >= '1' && token.charAt(1) <= '9');
    }

    private void addRepetition(@NonNull String regex, @NonNull Matcher atom, @NonNull Matcher range) {
        if (NON_SINGLE_CODE_POINT_ESCAPES.contains(atom.group())) {
            throw new PatternSyntaxException("Counts require exactly one Unicode code point", regex, atom.start());
        }
        int min = count(range.group(1), regex, atom.start());
        int max = switch (range.group(2)) {
            case null -> min;
            case "" -> Integer.MAX_VALUE;
            default -> count(range.group(2), regex, atom.start());
        };
        if (max < min) {
            throw new PatternSyntaxException("Illegal repetition range", regex, atom.start());
        }
        var character = atom.pattern() == QUOTED ? quotedCharacter(regex, atom) : Pattern.compile(atom.group());
        steps.add(match -> match.repeat(character, min, max));
    }

    /** Only the last character of a quoted sequence is repeated. */
    private @NonNull Pattern quotedCharacter(@NonNull String regex, @NonNull Matcher atom) {
        var quoted = atom.group(1);
        if (quoted.isEmpty()) {
            throw new PatternSyntaxException("Empty quoted repetition", regex, atom.start());
        }
        int last = quoted.length() - Character.charCount(quoted.codePointBefore(quoted.length()));
        var prefix = quoted.substring(0, last);
        if (!prefix.isEmpty()) {
            steps.add(match -> match.literal(prefix));
        }
        return Pattern.compile(quoted.substring(last), Pattern.LITERAL);
    }

    private static int count(@NonNull String digits, @NonNull String regex, int offset) {
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            throw new PatternSyntaxException("Repetition count is too large", regex, offset);
        }
    }

    void expression(@NonNull String regex, @NonNull List<String> names) {
        var pattern = Pattern.compile(regex);
        steps.add(match -> match.expression(pattern, names));
    }

    /**
     * Matches one path from right to left. Each offset holds the properties of the matching suffix or null.
     * All ways of reaching the same offset share that result. No step can extend past the last possible end.
     */
    @NullMarked
    private static final class Match {
        private final String path;
        private @Nullable Capture[] suffix;
        private @Nullable Capture[] result;
        private int last;
        private int @Nullable [] offsets;
        private int @Nullable [] previous;

        private Match(String path) {
            this.path = path;
            last = path.length();
            suffix = new Capture[last + 1];
            result = new Capture[last + 1];
            suffix[last] = END;
            int dot = path.lastIndexOf('.');
            if (dot >= 0) {
                suffix[dot] = END;
            }
        }

        private boolean advance() {
            var old = suffix;
            suffix = result;
            result = old;
            Arrays.fill(result, 0, last + 1, null);
            while (last >= 0 && suffix[last] == null) {
                last--;
            }
            return last >= 0;
        }

        private @Nullable Map<String, String> values() {
            if (suffix[0] == null) {
                return null;
            }
            var values = new HashMap<String, String>();
            for (var capture = suffix[0]; capture != null && capture != END; capture = capture.next) {
                var value = path.substring(capture.start, capture.end);
                for (var name : capture.names) {
                    values.put(name, value);
                }
            }
            return values;
        }

        private void wildcard() {
            result[last] = suffix[last];
            int next = last;
            while (next > 0) {
                int i = path.offsetByCodePoints(next, -1);
                result[i] = path.charAt(i) != '/' && result[next] != null ? result[next] : suffix[i];
                next = i;
            }
        }

        private void folders(boolean anyDepth) {
            Capture deeper = null;
            var afterFolder = anyDepth ? result : suffix;
            if (anyDepth) {
                System.arraycopy(suffix, 0, result, 0, last + 1);
            }
            int next = last;
            while (next > 0) {
                int i = path.offsetByCodePoints(next, -1);
                if (path.charAt(i) == '/') {
                    deeper = afterFolder[next];
                } else if (deeper != null) {
                    result[i] = deeper;
                }
                next = i;
            }
        }

        private void text(List<String> names) {
            int end = -1;
            int next = last;
            while (next > 0) {
                int i = path.offsetByCodePoints(next, -1);
                if (path.charAt(i) == '/') {
                    end = -1;
                } else if (suffix[next] != null) {
                    end = next;
                }
                if (end >= 0) {
                    result[i] = new Capture(names, i, end, suffix[end]);
                }
                next = i;
            }
        }

        private void enumeration(List<String> names, boolean array) {
            int end = -1;
            for (int i = last - 1; i >= 0; i--) {
                char ch = path.charAt(i);
                boolean first = startsIdentifier(ch);
                if (!first && (ch < '0' || ch > '9')) {
                    end = nextValueEnd(array, ch, result[i + 1]);
                } else if (end < 0 && suffix[i + 1] != null) {
                    end = i + 1;
                }
                if (first && end >= 0) {
                    result[i] = new Capture(names, i, end, suffix[end]);
                }
            }
        }

        private static boolean startsIdentifier(char ch) {
            return ch >= 'a' && ch <= 'z' || ch >= 'A' && ch <= 'Z' || ch == '_' || ch == '$';
        }

        private static int nextValueEnd(boolean array, char ch, @Nullable Capture next) {
            return array && ch == ',' && next != null ? next.end : -1;
        }

        // Repetitions count code points, while the matcher and captures use UTF-16 offsets.
        private int[] codePointOffsets() {
            if (offsets == null) {
                offsets = new int[path.codePointCount(0, last) + 1];
                for (int i = 1; i < offsets.length; i++) {
                    offsets[i] = path.offsetByCodePoints(offsets[i - 1], 1);
                }
            }
            return offsets;
        }

        // For each position, find the nearest possible end at or before it.
        private int[] previousEnds() {
            if (previous == null) {
                previous = new int[last + 1];
            }
            int end = -1;
            for (int i = 0; i <= last; i++) {
                if (suffix[i] != null) {
                    end = i;
                }
                previous[i] = end;
            }
            return previous;
        }

        private void repeat(Pattern character, int min, int max) {
            var matcher = character.matcher(path);
            var positions = codePointOffsets();
            var ends = previousEnds();
            int size = Arrays.binarySearch(positions, last);
            int runEnd = size;
            for (int i = size; i >= 0; i--) {
                if (i < size && !matcher.region(positions[i], positions[i + 1]).matches()) {
                    runEnd = i;
                }
                if (runEnd - i >= min) {
                    int end = ends[positions[i + Math.min(max, runEnd - i)]];
                    if (end >= positions[i + min]) {
                        result[positions[i]] = suffix[end];
                    }
                }
            }
        }

        private void literal(String text) {
            for (int i = last - text.length(); i >= 0; i--) {
                var tail = suffix[i + text.length()];
                if (tail != null && path.startsWith(text, i)) {
                    result[i] = tail;
                }
            }
        }

        private void expression(Pattern pattern, List<String> names) {
            var matcher = pattern.matcher(path).useTransparentBounds(true).useAnchoringBounds(false);
            var ends = previousEnds();
            var positions = codePointOffsets();
            for (int i : positions) {
                if (i > last) {
                    break;
                }
                int end = matchingEnd(matcher, i, ends);
                if (end >= 0) {
                    result[i] = names.isEmpty() ? suffix[end] : new Capture(names, i, end, suffix[end]);
                }
            }
        }

        private int matchingEnd(Matcher matcher, int start, int[] ends) {
            int limit = last;
            while (limit >= start && matcher.region(start, limit).lookingAt()) {
                int end = matcher.end();
                if (suffix[end] != null) {
                    return end;
                }
                limit = end == start ? -1 : ends[end - 1];
            }
            return -1;
        }
    }
}
