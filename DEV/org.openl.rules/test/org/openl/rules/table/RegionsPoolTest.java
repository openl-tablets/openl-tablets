package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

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
}
