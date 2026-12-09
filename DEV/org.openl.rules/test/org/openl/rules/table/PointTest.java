package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class PointTest {

    @Test
    void testEquals() {
        Point point1 = Point.get(1, 2);
        Point point2 = Point.get(3, 4);
        Point point3 = Point.get(1, 2);

        assertNotEquals(point1, point2);
        assertEquals(point1, point3);
    }

    @Test
    void testHahCode() {
        Point point1 = Point.get(1, 2);
        Point point2 = Point.get(3, 4);
        Point point3 = Point.get(1, 2);

        assertNotEquals(point1.hashCode(), point2.hashCode());
        assertEquals(point1.hashCode(), point3.hashCode());
    }

    @Test
    void wideColumnsKeepTheirIndex() {
        assertEquals(127, Point.get(127, 5).getColumn());
        assertEquals(200, Point.get(200, 5).getColumn());
        assertEquals(255, Point.get(255, 5).getColumn());
        assertEquals(5, Point.get(255, 5).getRow());
    }
}
