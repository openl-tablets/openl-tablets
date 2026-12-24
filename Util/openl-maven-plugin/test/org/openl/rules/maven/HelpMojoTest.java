package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The word wrap of the help page, which keeps the lines the help of the goals was printed in before.
 *
 * @author Yury Molchan
 */
class HelpMojoTest {

    private static final String EIGHTY = "x".repeat(80);

    @Test
    void wrap_keepsALineThatFits() {
        assertEquals(List.of("Compiles the rules."), HelpMojo.wrap("Compiles the rules."));
        var ninety = EIGHTY + " " + "y".repeat(9);
        assertEquals(List.of(ninety), HelpMojo.wrap(ninety));
        assertEquals(List.of("ends with a space "), HelpMojo.wrap("ends with a space "));
    }

    @Test
    void wrap_breaksAtTheLastSpaceThatFits() {
        // A space right after the last column still ends the line
        assertEquals(List.of(EIGHTY + " " + "y".repeat(9), "tail"),
                HelpMojo.wrap(EIGHTY + " " + "y".repeat(9) + " tail"));
        assertEquals(List.of(EIGHTY + " aa bb", "y".repeat(10) + " tail"),
                HelpMojo.wrap(EIGHTY + " aa bb " + "y".repeat(10) + " tail"));
    }

    @Test
    void wrap_keepsALongWordWhole() {
        var url = "https://openl-tablets.org/" + "x".repeat(100);
        assertEquals(List.of(url), HelpMojo.wrap(url));
        assertEquals(List.of("See", url, "for details."), HelpMojo.wrap("See " + url + " for details."));
        assertEquals(List.of(url, "next"), HelpMojo.wrap(url + " next"));
    }

    @Test
    void wrap_dropsTheSpacesALineStartsWith() {
        assertEquals(List.of("indented"), HelpMojo.wrap("   indented"));
        // The break is at the last space that fits: the spaces before it stay at the end of the line
        assertEquals(List.of(EIGHTY + "  ", EIGHTY), HelpMojo.wrap(EIGHTY + "   " + EIGHTY));
        assertEquals(List.of(), HelpMojo.wrap(""));
        assertEquals(List.of(), HelpMojo.wrap("   "));
    }
}
