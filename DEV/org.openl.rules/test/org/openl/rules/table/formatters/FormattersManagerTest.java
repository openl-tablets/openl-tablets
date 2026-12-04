package org.openl.rules.table.formatters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Calendar;
import java.util.GregorianCalendar;

import org.junit.jupiter.api.Test;

import org.openl.util.formatters.BooleanFormatter;
import org.openl.util.formatters.DateFormatter;
import org.openl.util.formatters.EnumFormatter;
import org.openl.util.formatters.FormatterAdapter;
import org.openl.util.formatters.IFormatter;

class FormattersManagerTest {

    private enum TestValues {
        FIRST_VALUE,
        SECOND_VALUE
    }

    @Test
    void testDouble() {
        var dd = 12.345;
        IFormatter formatter = FormattersManager.getFormatter(dd);
        assertInstanceOf(SmartNumberFormatter.class, formatter);
    }

    @Test
    void testNull() {
        IFormatter formatter = FormattersManager.getFormatter((Object) null);
        assertInstanceOf(FormatterAdapter.class, formatter);
    }

    @Test
    void testNaN() {
        assertEquals("NaN", FormattersManager.getFormatter(Double.NaN).format(Double.NaN));
        assertEquals("NaN", FormattersManager.getFormatter(Float.NaN).format(Float.NaN));
    }

    @Test
    void testString() {
        IFormatter formatter = FormattersManager.getFormatter("text");
        assertInstanceOf(FormatterAdapter.class, formatter);
    }

    @Test
    void testDate() {
        Calendar date = Calendar.getInstance();
        IFormatter formatter = FormattersManager.getFormatter(date.getTime());
        assertInstanceOf(DateFormatter.class, formatter);
    }

    @Test
    void testBoolean() {
        IFormatter formatter = FormattersManager.getFormatter(Boolean.TRUE);
        assertInstanceOf(BooleanFormatter.class, formatter);
    }

    @Test
    void testArray() {
        Integer[] intArray = {12, 34};
        IFormatter formatter = FormattersManager.getFormatter(intArray);
        assertInstanceOf(ArrayFormatter.class, formatter);
    }

    @Test
    void testEnums() {
        IFormatter formatter = FormattersManager.getFormatter(TestValues.FIRST_VALUE);
        assertInstanceOf(EnumFormatter.class, formatter);
    }

    @Test
    void testFormat() {
        assertEquals("null", FormattersManager.format(null));
        assertEquals("Str", FormattersManager.format("Str"));
        assertEquals("1", FormattersManager.format(1));
        assertEquals("0.1", FormattersManager.format(0.1));
        assertEquals("2", FormattersManager.format(BigDecimal.valueOf(2)));
        assertEquals("true", FormattersManager.format(true));
        assertEquals("1.2105263157894737", FormattersManager.format(23d / 19d));
        assertEquals("07/12/1980", FormattersManager.format(new GregorianCalendar(1980, 6, 12).getTime()));
        assertEquals("foo,bar", FormattersManager.format(new String[]{"foo", "bar"}));
        assertEquals("Object(id=0)[]", FormattersManager.format(new Object()));
        assertEquals("Arrays.ArrayList<String>{BAR, FOO}", FormattersManager.format(Arrays.asList("BAR", "FOO")));
    }
}
