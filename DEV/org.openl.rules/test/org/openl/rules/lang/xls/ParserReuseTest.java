package org.openl.rules.lang.xls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

import org.openl.source.impl.StringSourceCodeModule;

/**
 * Every module has a {@link Parser} of its own, and all of them read with one grammar parser.
 *
 * @author Yury Molchan
 */
class ParserReuseTest {

    @Test
    void parsersOfAllModulesShareOneSpareGrammarParser() {
        read(new Parser(), "a + b");
        var spare = Parser.SPARE.get();

        read(new Parser(), "c * d");

        assertSame(spare, Parser.SPARE.get());
    }

    @Test
    void aParserThatReadALongTextIsNotKept() {
        read(new Parser(), "a + b");
        var spare = Parser.SPARE.get();

        read(new Parser(), "1" + " + 1".repeat(2000));

        assertNotSame(spare, Parser.SPARE.get());
    }

    private static void read(Parser parser, String text) {
        assertEquals(0, parser.parseAsMethodBody(new StringSourceCodeModule(text, null)).getErrors().length);
    }
}
