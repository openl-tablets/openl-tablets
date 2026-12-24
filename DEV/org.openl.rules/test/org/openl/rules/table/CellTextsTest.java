package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class CellTextsTest {

    @Test
    void equalTextsAreOneObject() {
        assertSame(CellTexts.share("x".repeat(500)), CellTexts.share("x".repeat(500)));
    }

    @Test
    void aLongTextIsLeftAsItIs() {
        var text = "x".repeat(501);
        var equal = "x".repeat(501);

        assertSame(text, CellTexts.share(text));
        assertSame(equal, CellTexts.share(equal));
        assertEquals(text, equal);
        assertNotSame(text, equal);
    }

    @Test
    void aValueThatIsNoTextIsLeftAsItIs() {
        var number = Double.valueOf(1.5);

        assertSame(number, CellTexts.share(number));
        assertNull(CellTexts.share(null));
    }
}
