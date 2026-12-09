package org.openl.spring.env;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class RandomValuePropertySourceTest {

    @Test
    void test() {
        var source = new RandomValuePropertySource();
        assertNotNull(source.getProperty("random.uuid"));
        assertNotNull(source.getProperty("random.int"));
        assertNotNull(source.getProperty("random.long"));
        assertNotNull(source.getProperty("random.int(10)"));
        assertNotNull(source.getProperty("random.int(10,20)"));
        assertNotNull(source.getProperty("random.long(10)"));
        assertNotNull(source.getProperty("random.long(10,20)"));
        assertNull(source.getProperty("random.float"));
        assertNull(source.getProperty("random."));
    }

    @Test
    void emptyRangeIsRejected() {
        var source = new RandomValuePropertySource();
        assertThrows(IllegalArgumentException.class, () -> source.getProperty("random.int()"));
        assertThrows(IllegalArgumentException.class, () -> source.getProperty("random.long()"));
    }

    @Test
    void rangeWithoutValuesIsRejected() {
        var source = new RandomValuePropertySource();
        assertEquals("Illegal range '5,5'",
                assertThrows(IllegalArgumentException.class, () -> source.getProperty("random.int(5,5)")).getMessage());
        assertEquals("Illegal range '0'",
                assertThrows(IllegalArgumentException.class, () -> source.getProperty("random.long(0)")).getMessage());
    }

    @Test
    void valueIsInRange() {
        var source = new RandomValuePropertySource();
        assertEquals(5, source.getProperty("random.int(5,6)"));
        assertEquals(0L, source.getProperty("random.long(1)"));
    }

}
