package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class RegionsPoolTest {

    @Test
    void findsTheRegionCoveringACell() {
        var pool = new RegionsPool();
        var upper = new GridRegion(2, 1, 3, 4);
        var lower = new GridRegion(5, 0, 5, 2);
        pool.add(upper);
        pool.add(lower);

        assertSame(upper, pool.getRegionContaining(1, 2));
        assertSame(upper, pool.getRegionContaining(4, 3));
        assertSame(lower, pool.getRegionContaining(0, 5));
        assertNull(pool.getRegionContaining(0, 2));
        assertNull(pool.getRegionContaining(1, 4));
        assertNull(pool.getRegionContaining(1, 0));
    }

    @Test
    void findsNoRegionOutsideTheRowsItCovers() {
        var pool = new RegionsPool();
        pool.add(new GridRegion(1, 1, 1, 1));

        assertNull(pool.getRegionContaining(1, -1));
        assertNull(pool.getRegionContaining(1, 2));
        assertNull(pool.getRegionContaining(1, 1_000_000));
        assertNull(new RegionsPool().getRegionContaining(0, 0));
    }

    @Test
    void forgetsARemovedRegionOnEveryRowItCovered() {
        var pool = new RegionsPool();
        var removed = new GridRegion(0, 0, 2, 1);
        var kept = new GridRegion(1, 3, 1, 5);
        pool.add(removed);
        pool.add(kept);

        pool.remove(1, 2);
        pool.remove(0, 1);
        pool.remove(7, 7);

        assertNull(pool.getRegionContaining(0, 0));
        assertNull(pool.getRegionContaining(1, 2));
        assertSame(kept, pool.getRegionContaining(4, 1));
    }

    @Test
    void keepsNoRowAboveTheFirstRegion() {
        var pool = new RegionsPool();
        var far = new GridRegion(1_000_000, 0, 1_000_001, 1);
        pool.add(far);

        assertEquals(2, pool.rows.size());
        assertSame(far, pool.getRegionContaining(1, 1_000_001));
        assertNull(pool.getRegionContaining(0, 999_999));

        var above = new GridRegion(999_998, 0, 999_998, 0);
        pool.add(above);

        assertEquals(4, pool.rows.size());
        assertSame(above, pool.getRegionContaining(0, 999_998));
        assertNull(pool.getRegionContaining(0, 999_999));
        assertSame(far, pool.getRegionContaining(0, 1_000_000));
    }

    @Test
    void releasesTheRowsOfRemovedRegions() {
        var pool = new RegionsPool();
        var top = new GridRegion(10, 0, 11, 0);
        var middle = new GridRegion(15, 0, 15, 0);
        var bottom = new GridRegion(20, 0, 22, 0);
        pool.add(top);
        pool.add(middle);
        pool.add(bottom);

        pool.remove(0, 10);
        pool.remove(0, 21);

        assertEquals(6, pool.rows.size());
        assertSame(middle, pool.getRegionContaining(0, 15));
        assertNull(pool.getRegionContaining(0, 10));
        assertNull(pool.getRegionContaining(0, 20));

        pool.remove(0, 15);
        assertTrue(pool.rows.isEmpty());

        var again = new GridRegion(3, 0, 3, 0);
        pool.add(again);
        assertSame(again, pool.getRegionContaining(0, 3));
        assertEquals(1, pool.rows.size());
    }

    @Test
    void findsTheRegionsAddedFromTheBottomUp() {
        var pool = new RegionsPool();
        for (var row = 200_000; row >= 0; row -= 2) {
            pool.add(new GridRegion(row, 0, row, 1));
        }

        for (var row = 0; row <= 200_000; row += 2) {
            assertEquals(row, pool.getRegionContaining(1, row).getTop());
            assertNull(pool.getRegionContaining(0, row + 1));
        }
        assertEquals(200_001, pool.rows.size());
    }
}
