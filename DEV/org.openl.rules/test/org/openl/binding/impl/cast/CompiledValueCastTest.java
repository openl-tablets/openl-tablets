package org.openl.binding.impl.cast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import org.openl.rules.util.DatePattern;
import org.openl.rules.util.LikePattern;
import org.openl.rules.util.NumberPattern;

/**
 * A pattern that comes as a text when a call runs is built once for the text.
 *
 * @author Yury Molchan
 */
class CompiledValueCastTest {

    @Test
    void givesTheSameValueForTheSameTextAgain() {
        var cast = CompiledValueCast.of(String.class, DatePattern.class);
        assertNotNull(cast);

        var first = cast.convert("yyyy-MM-dd");

        assertEquals(DatePattern.of("yyyy-MM-dd"), first);
        assertSame(first, cast.convert(new String("yyyy-MM-dd")));
        assertNotSame(first, cast.convert("dd.MM.yyyy"));
        assertNull(cast.convert(null));
    }

    @Test
    void keepsNoValueOfAnInvalidText() {
        var strict = CompiledValueCast.of(String.class, LikePattern.class);
        assertNotNull(strict);
        assertThrows(IllegalArgumentException.class, () -> strict.convert("[a-A]"));
        assertThrows(IllegalArgumentException.class, () -> strict.convert("[a-A]"));

        var lenient = CompiledValueCast.of(String.class, NumberPattern.class);
        assertNotNull(lenient);
        assertNull(lenient.convert("#.#.#"));
        assertNull(lenient.convert("#.#.#"));
    }

    @Test
    void forgetsTheValuesWhenTextsNeverRepeat() {
        var cast = CompiledValueCast.of(String.class, LikePattern.class);
        assertNotNull(cast);
        var first = cast.convert("A0");
        for (var i = 1; i <= CompiledValueCast.KEPT_VALUES; i++) {
            cast.convert("A" + i);
        }

        assertEquals(first, cast.convert("A0"));
        assertNotSame(first, cast.convert("A0"));
    }

    @Test
    void buildsAValueOfAConstantAsTheTypeDoes() {
        var cast = CompiledValueCast.of(String.class, LikePattern.class);
        assertNotNull(cast);
        assertEquals(LikePattern.of("[A-D]#"), cast.build("[A-D]#"));
        assertThrows(IllegalArgumentException.class, () -> cast.build("[a-A]"));
    }
}
