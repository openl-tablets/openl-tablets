package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.DayOfWeek;

import org.junit.jupiter.api.Test;

class EnumUtilsTest {

    private enum Color {
        RED("Red color"),
        DARK_BLUE("Dark blue color");

        private final String label;

        Color(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    @Test
    void findsTheConstantIgnoringCase() {
        assertSame(Color.DARK_BLUE, EnumUtils.valueOf(Color.class, "DARK_BLUE"));
        assertSame(Color.DARK_BLUE, EnumUtils.valueOf(Color.class, "dark_blue"));
        assertSame(Color.RED, EnumUtils.valueOf(Color.values(), "Red"));
    }

    @Test
    void findsNoConstantForAnUnknownOrEmptyName() {
        assertNull(EnumUtils.valueOf(Color.class, "GREEN"));
        assertNull(EnumUtils.valueOf(Color.class, "Red color"), "the label of a constant is not its name");
        assertNull(EnumUtils.valueOf(Color.class, ""));
        assertNull(EnumUtils.valueOf(Color.class, null));
        assertNull(EnumUtils.valueOf(Color.values(), null));
    }

    @Test
    void refusesAClassThatIsNotAnEnumeration() {
        var e = assertThrows(IllegalArgumentException.class, () -> EnumUtils.valueOf(String.class, "RED"));

        assertEquals("The class 'java.lang.String' must be an enum.", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> EnumUtils.getNames(String.class));
        assertThrows(IllegalArgumentException.class, () -> EnumUtils.getValues(Object.class));
    }

    @Test
    void listsTheNamesAndTheValuesOfTheConstants() {
        assertArrayEquals(new String[]{"RED", "DARK_BLUE"}, EnumUtils.getNames(Color.class));
        assertArrayEquals(new String[]{"Red color", "Dark blue color"}, EnumUtils.getValues(Color.class));
        assertEquals("DARK_BLUE", EnumUtils.getName(Color.DARK_BLUE));
    }

    @Test
    void skipsMissingConstantsWhenListingNames() {
        assertArrayEquals(new String[]{"RED"}, EnumUtils.getNames(new Object[]{null, Color.RED}));
    }

    @Test
    void tellsEnumerationValuesAndArrays() {
        assertTrue(EnumUtils.isEnum(DayOfWeek.MONDAY));
        assertFalse(EnumUtils.isEnum("MONDAY"));
        assertFalse(EnumUtils.isEnum(null));

        assertTrue(EnumUtils.isEnumArray(new DayOfWeek[0]));
        assertFalse(EnumUtils.isEnumArray(new Object[]{DayOfWeek.MONDAY}));
        assertFalse(EnumUtils.isEnumArray(DayOfWeek.MONDAY));
        assertFalse(EnumUtils.isEnumArray(null));
    }
}
