package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.domain.EnumDomain;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * @author Yury Molchan
 */
class OpenClassUtilsTest {

    @Test
    void aTextBelongsToADomainOfTexts() {
        var domain = new EnumDomain<>(new String[]{"Red", null, "Green"});

        assertTrue(OpenClassUtils.belongsToEnum(domain, "Red"));
        assertTrue(OpenClassUtils.belongsToEnum(domain, "Green"));
        assertFalse(OpenClassUtils.belongsToEnum(domain, "green"));
        assertFalse(OpenClassUtils.belongsToEnum(domain, "null"));
    }

    /** Values of other types are compared by the text they are written as. */
    @Test
    void aTextBelongsToADomainOfOtherValues() {
        var numbers = new EnumDomain<>(new Integer[]{1, 20});
        assertTrue(OpenClassUtils.belongsToEnum(numbers, "20"));
        assertFalse(OpenClassUtils.belongsToEnum(numbers, "2"));

        var arrays = new EnumDomain<>(new Object[]{new String[]{"A", null, "B"}, new String[]{"C"}});
        assertTrue(OpenClassUtils.belongsToEnum(arrays, "A,B"));
        assertTrue(OpenClassUtils.belongsToEnum(arrays, "C"));
        assertFalse(OpenClassUtils.belongsToEnum(arrays, "A"));
    }

    @Test
    void aValueOutsideOfTheDomainIsReported() {
        var domain = new EnumDomain<>(new String[]{"Red", "Green"});
        var type = new DomainOpenClass("Color", JavaOpenClass.STRING, domain, null, null);

        assertNull(OpenClassUtils.isValidValue(null, type));
        assertNull(OpenClassUtils.isValidValue("Red", type));
        assertNull(OpenClassUtils.isValidValue(List.of("Red", "Green"), type));
        var expected = "The value 'Blue' is outside of valid domain 'Color'. Valid values: [Red, Green]";
        assertEquals(expected, OpenClassUtils.isValidValue("Blue", type));
        assertEquals(expected, OpenClassUtils.isValidValue(new String[]{"Red", "Blue"}, type));
    }
}
