package org.openl.syntax.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.source.impl.StringSourceCodeModule;
import org.openl.util.text.LocationUtils;

class TokenizerParserTest {

    @Test
    void testFirstToken1() {
        var testValue = "Rules double hello (int param1, String param2)";
        var source = new StringSourceCodeModule(testValue, null);
        var identifier = assertDoesNotThrow(() -> Tokenizer.firstHeaderToken(source).getIdentifier());
        assertEquals("Rules", identifier);
    }

    @Test
    void testFirstToken2() {
        var testValue = "   Rules double hello (int param1, String param2)";
        var source = new StringSourceCodeModule(testValue, null);
        var identifier = assertDoesNotThrow(() -> Tokenizer.firstHeaderToken(source).getIdentifier());
        assertEquals("Rules", identifier);
    }

    @Test
    void theFirstTokenStartsWhereTheFirstOfAllTokensDoes() throws Exception {
        var source = new StringSourceCodeModule("   Rules double hello()", null);

        var first = Tokenizer.firstHeaderToken(source);

        var firstOfAll = Tokenizer.headerTokens(source)[0].getLocation();
        assertEquals(3, first.getLocation().getStart().getAbsolutePosition(null));
        assertEquals(firstOfAll.getStart().getAbsolutePosition(null),
                first.getLocation().getStart().getAbsolutePosition(null));
        assertEquals(firstOfAll.getEnd().getAbsolutePosition(null),
                first.getLocation().getEnd().getAbsolutePosition(null));
    }

    @Test
    void stopsSkippingWhenTheLocationStartsBeyondTheEndOfTheSource() throws Exception {
        var source = new StringSourceCodeModule("ab", null);

        var tokens = Tokenizer.tokenize(source, " \n\r", LocationUtils.createTextInterval(10, 12));

        assertEquals(0, tokens.length);
    }

    @Test
    void splitsATableHeaderIntoItsWordsBySpacesAndLineBreaks() throws Exception {
        var header = new StringSourceCodeModule("  Data  Policy\npolicies\r\n", null);

        var words = Arrays.stream(Tokenizer.headerTokens(header)).map(IdentifierNode::getIdentifier).toList();

        assertEquals(List.of("Data", "Policy", "policies"), words);
        assertEquals("Data", Tokenizer.firstHeaderToken(header).getIdentifier());
    }

    @Test
    void keepsTheSignatureOfAMethodTableHeaderInWordsSplitBySpacesOnly() throws Exception {
        var header = new StringSourceCodeModule("Rules double hello(int a, String b)", null);

        var words = Arrays.stream(Tokenizer.headerTokens(header)).map(IdentifierNode::getIdentifier).toList();

        assertEquals(List.of("Rules", "double", "hello(int", "a,", "String", "b)"), words);
    }
}
