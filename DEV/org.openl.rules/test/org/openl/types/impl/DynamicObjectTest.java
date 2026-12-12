package org.openl.types.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * A dynamic object keeps the values of its fields, and has none until one is set.
 *
 * @author Yury Molchan
 */
class DynamicObjectTest {

    @Test
    void hasNoFieldUntilOneIsSet() {
        var object = new DynamicObject();

        assertFalse(object.containsField("a"));
        assertNull(object.getFieldValue("a"));
        assertEquals(Map.of(), object.getFieldValues());
    }

    @Test
    void keepsTheValuesOfItsFields() {
        var object = new DynamicObject();
        object.setFieldValue("a", 1);
        object.setFieldValue("b", null);

        assertTrue(object.containsField("a"));
        assertTrue(object.containsField("b"));
        assertEquals(1, object.getFieldValue("a"));
        var values = object.getFieldValues();
        values.put("c", 3);
        assertFalse(object.containsField("c"));
    }
}
