package org.openl.rules.dt.type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.Date;

import org.junit.jupiter.api.Test;

class ITypeAdaptorTest {

    @Test
    void nextTextIsTheTextFollowedByTheSmallestCharacter() {
        assertEquals("abc\u0000", ITypeAdaptor.STRING.increment("abc"));
        assertEquals("ab￿\u0000", ITypeAdaptor.STRING.increment("ab￿"));
        assertEquals("\u0000", ITypeAdaptor.STRING.increment(""));
    }

    @Test
    void datesAreComparedWithTheirTimeOfDay() {
        var value = ITypeAdaptor.DATE.convert(new Date(-1));
        assertEquals(-1L, value);
        assertEquals(0L, ITypeAdaptor.DATE.increment(value));
        assertNull(ITypeAdaptor.DATE.increment(Long.MAX_VALUE));
        assertNull(ITypeAdaptor.DATE.convert(null));
    }

    @Test
    void bigDecimalHasNoNextValue() {
        assertThrows(UnsupportedOperationException.class, () -> ITypeAdaptor.BIGDECIMAL.increment(BigDecimal.ONE));
    }
}
