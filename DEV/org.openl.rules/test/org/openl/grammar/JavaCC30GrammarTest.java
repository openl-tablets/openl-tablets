package org.openl.grammar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.grammar.bexgrammar.BExGrammar;
import org.openl.rules.lang.xls.Parser;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.ISyntaxNode;
import org.openl.util.fast.FastStringReader;

/**
 * The parser reads a text of a known length with buffers of that length, and any other reader with the buffers of
 * JavaCC. Both ways must give the same nodes, the same places and the same errors.
 *
 * @author Yury Molchan
 */
class JavaCC30GrammarTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "a",
        "a + b * 2",
        "x > 5 ? \"high\" : \"low\"",
        "sum(amounts[(a) select all having a > 0.5])\n  + round(rate, 2)",
        "a +\tb\r\n- c",
        "a + ",
        "a + \"not closed",
        "contains(values, 1 2)"})
    void parsesATextOfAKnownLengthAsAnyOtherText(String code) {
        var sized = parse(code, new FastStringReader(code));
        var plain = parse(code, new StringReader(code));

        assertEquals(describe(plain.getTopNode()), describe(sized.getTopNode()));
        assertEquals(describe(plain), describe(sized));
    }

    @Test
    void parsesATextLongerThanTheBuffersOfJavaCC() {
        var code = new StringBuilder("sum(0");
        for (var i = 1; i < 3000; i++) {
            code.append(",\n ").append(i);
        }
        var text = code.append(')').toString();

        var sized = parse(text, new FastStringReader(text));
        var plain = parse(text, new StringReader(text));

        assertNull(sized.getError());
        assertEquals(describe(plain.getTopNode()), describe(sized.getTopNode()));
    }

    @Test
    void readsTextAfterTextWithTheSameParser() {
        var grammar = new BExGrammar();

        grammar.parseAsMethod(new FastStringReader("a + b"));
        var first = describe(grammar.getTopNode());
        grammar.parseAsMethod(new FastStringReader("c * (d - 1)"));
        var second = describe(grammar.getTopNode());
        grammar.parseAsType(new FastStringReader("String[]"));
        var type = describe(grammar.getTopNode());

        assertEquals(describe(parse("a + b", new StringReader("a + b")).getTopNode()), first);
        assertEquals(describe(parse("c * (d - 1)", new StringReader("c * (d - 1)")).getTopNode()), second);
        assertNotNull(type);
        assertNull(grammar.getError());
    }

    /**
     * The arguments of a call are parsed once the name and the bracket are read, so an error in them is told where
     * it is, not at the bracket.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
        foo(1 2)     | 7
        a.foo(1,)    | 9
        a.foo(1 +)   | 10
        f(,)         | 3
        x.f(;)       | 5
        f(g(h(1 2))) | 9
        foo(1,       | 6
        """, delimiter = '|')
    void tellsAnErrorInTheArgumentsOfACallWhereItIs(String code, int column) {
        var error = parse(code, new FastStringReader(code)).getError();

        assertNotNull(error);
        assertTrue(error.getMessage().contains("at line 1, column %d.".formatted(column)), error.getMessage());
    }

    @Test
    void forgetsTheErrorAndTheNodesOfTheTextBefore() {
        var grammar = new BExGrammar();
        grammar.setModule(new StringSourceCodeModule("a + ", null));
        grammar.parseAsMethod(new FastStringReader("a + "));
        assertNotNull(grammar.getError());

        grammar.parseAsMethod(new FastStringReader("\"not closed"));
        assertNotNull(grammar.getError());

        grammar.parseAsMethod(new FastStringReader("b * 2"));

        assertNull(grammar.getError());
        assertEquals(describe(parse("b * 2", new StringReader("b * 2")).getTopNode()), describe(grammar.getTopNode()));

        grammar.release();
        assertNull(grammar.getTopNode());
    }

    /** The parser of the engine reads every text with the parser the text before left, when that one is free. */
    @ParameterizedTest
    @ValueSource(ints = {10, 5000})
    void parsesTextAfterTextOfAnyLengthAndAfterAnError(int terms) {
        var parser = new Parser();
        var sum = "1" + " + 1".repeat(terms);

        for (var round = 0; round < 3; round++) {
            assertEquals(1, parser.parseAsMethodBody(new StringSourceCodeModule("f(1 2)", null)).getErrors().length);
            var parsed = parser.parseAsMethodBody(new StringSourceCodeModule(sum, null));
            assertEquals(0, parsed.getErrors().length);
            assertEquals(count(parse(sum, new StringReader(sum)).getTopNode()), count(parsed.getTopNode()));
            assertEquals(0, parser.parseAsType(new StringSourceCodeModule("String[]", null)).getErrors().length);
        }
    }

    /** A grammar that knows nothing of buffer sizes still gets the text, ended by an exception. */
    @Test
    void givesAGrammarWithoutSizedBuffersTheTextEndedByAnException() throws IOException {
        var given = new Reader[1];
        var grammar = new JavaCC30Grammar() {
            @Override
            public void parseTopNode(String rootType) {
                // nothing to parse: the test reads the text itself
            }

            @Override
            public void ReInit(Reader reader) {
                given[0] = reader;
            }
        };

        grammar.parseAsModule(new FastStringReader("ab"));

        try (var reader = given[0]) {
            var buffer = new char[8];
            assertEquals(2, reader.read(buffer, 0, buffer.length));
            assertEquals("ab", new String(buffer, 0, 2));
            var end = assertThrows(IOException.class, () -> reader.read(buffer, 0, buffer.length));
            assertEquals(0, end.getStackTrace().length);
        }
        assertThrows(IOException.class, () -> given[0].read());
    }

    private static BExGrammar parse(String code, Reader reader) {
        var grammar = new BExGrammar();
        grammar.setModule(new StringSourceCodeModule(code, null));
        grammar.parseAsMethod(reader);
        return grammar;
    }

    private static String describe(BExGrammar grammar) {
        var error = grammar.getError();
        return error == null ? "no error" : error.getMessage() + " at " + error.getLocation();
    }

    /** The number of nodes under a node, itself included; unlike {@link #describe} it suits a tree of any depth. */
    private static int count(ISyntaxNode top) {
        var left = new ArrayDeque<ISyntaxNode>(List.of(top));
        var nodes = 0;
        while (!left.isEmpty()) {
            var node = left.pop();
            nodes++;
            for (var i = 0; i < node.getNumberOfChildren(); i++) {
                left.push(node.getChild(i));
            }
        }
        return nodes;
    }

    /** The types, the texts and the places of a node and of all nodes under it. */
    private static String describe(ISyntaxNode node) {
        if (node == null) {
            return "nothing";
        }
        var text = new StringBuilder(node.getType()).append('@').append(node.getSourceLocation()).append('(');
        for (var i = 0; i < node.getNumberOfChildren(); i++) {
            text.append(describe(node.getChild(i))).append(' ');
        }
        return text.append(')').toString();
    }
}
