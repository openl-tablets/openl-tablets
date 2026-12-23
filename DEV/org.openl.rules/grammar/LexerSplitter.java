import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Splits the method of the lexer JavaCC generates that reads the next character of a token, so that the JVM compiles
 * it.
 *
 * <p>JavaCC writes the states of all tokens into one method, {@code jjMoveNfa_0}. For the formula grammar it takes
 * more than 20 000 bytes of bytecode, and HotSpot never compiles a method above 8 000 bytes: it interprets the method
 * for every character of every formula. The cases of each {@code switch} over the states move into methods of their
 * own, each small enough to be compiled.
 *
 * <p>The build runs it on the generated source, right after JavaCC. A source that is split already stays as it is.
 *
 * <pre>
 * java LexerSplitter.java target/generated-sources/javacc/org/openl/grammar/bexgrammar/BExGrammarTokenManager.java
 * </pre>
 *
 * @author Yury Molchan
 */
public final class LexerSplitter {

    private static final String METHOD = "jjMoveNfa_0";
    private static final String SWITCH = "switch(jjstateSet[--i])";
    private static final Pattern CASE = Pattern.compile(" *case \\d+:");
    /** About nine bytes of bytecode come from a line, so a part stays well below the limit of 8 000 bytes. */
    private static final int MAX_LINES = 450;

    private LexerSplitter() {
    }

    public static void main(String[] args) throws IOException {
        var file = Path.of(args[0]);
        var lines = Files.readAllLines(file);
        var start = lines.indexOf("private int " + METHOD + "(int startState, int curPos)");
        if (start < 0) {
            throw new IllegalStateException("No %s in %s".formatted(METHOD, file));
        }
        var end = start + lines.subList(start, lines.size()).indexOf("}");
        var body = new ArrayList<>(lines.subList(start, end + 1));
        var parts = new ArrayList<String>();
        if (!split(body, parts)) {
            if (lines.contains("private int " + METHOD + "_1(int state, long l, int kind)")) {
                return;
            }
            throw new IllegalStateException("No switch over the states to split in %s of %s".formatted(METHOD, file));
        }
        var result = new ArrayList<>(lines.subList(0, start));
        result.addAll(body);
        result.addAll(parts);
        result.addAll(lines.subList(end + 1, lines.size()));
        Files.write(file, result);
    }

    /**
     * Replaces each switch over the states that reads only the bits of the character by a call of the first of its
     * parts.
     *
     * @param body  the lines of the method, changed in place
     * @param parts takes the lines of the methods the cases move to
     * @return {@code false} when the method has no such switch
     */
    private static boolean split(List<String> body, List<String> parts) {
        var count = 0;
        for (var i = 0; i < body.size(); i++) {
            // The switch for the characters above 127 reads more than the bits: it is small and stays
            if (body.get(i).trim().equals(SWITCH) && body.get(i - 3).trim().startsWith("long l = ")) {
                var last = i + body.subList(i, body.size()).indexOf(body.get(i).replace(SWITCH, "}"));
                var cases = new ArrayList<>(body.subList(i + 2, last - 1));
                if (!body.get(last - 1).trim().equals("default : break;")) {
                    throw new IllegalStateException("Unexpected end of a switch: " + body.get(last - 1));
                }
                body.subList(i + 1, last + 1).clear();
                body.set(i, body.get(i).replace(SWITCH, "kind = %s_%d(jjstateSet[--i], l, kind);"
                        .formatted(METHOD, count + 1)));
                count = addParts(cases, parts, count);
            }
        }
        return count > 0;
    }

    /** Writes the cases as a chain of methods: a state that is not among the cases of one goes to the next one. */
    private static int addParts(List<String> cases, List<String> parts, int count) {
        var from = 0;
        while (from < cases.size()) {
            var to = endOfPart(cases, from);
            count++;
            parts.add("private int %s_%d(int state, long l, int kind)".formatted(METHOD, count));
            parts.add("{");
            parts.add("   switch(state)");
            parts.add("   {");
            cases.subList(from, to).forEach(line -> parts.add(line.substring(9)));
            parts.add(to < cases.size() ? "      default : return %s_%d(state, l, kind);".formatted(METHOD, count + 1)
                    : "      default : break;");
            parts.add("   }");
            parts.add("   return kind;");
            parts.add("}");
            from = to;
        }
        return count;
    }

    /** The end of the part that starts at the given line: the last case that ends with a break within the limit. */
    private static int endOfPart(List<String> cases, int from) {
        if (cases.size() - from <= MAX_LINES) {
            return cases.size();
        }
        for (var to = from + MAX_LINES; to > from; to--) {
            var label = cases.get(to);
            var indent = label.length() - label.stripLeading().length();
            if (CASE.matcher(label).matches() && cases.get(to - 1).equals(" ".repeat(indent + 3) + "break;")) {
                return to;
            }
        }
        throw new IllegalStateException("No case to end a part at after line " + from);
    }
}
