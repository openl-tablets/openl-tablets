package org.openl.rules.repository.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

/**
 * Tests the offset of a page.
 *
 * @author Yury Molchan
 */
class PageTest {

    @Test
    void theOffsetIsThePageTimesItsSize() {
        assertEquals(0, Page.of(0, 20).getOffset());
        assertEquals(60, Page.of(3, 20).getOffset());
    }

    @Test
    void equalsOnlyAPaginationOfItsOwnKind() {
        assertEquals(Page.of(2, 20), Page.of(2, 20));
        assertEquals(Page.of(2, 20).hashCode(), Page.of(2, 20).hashCode());
        assertNotEquals(Page.of(2, 20), Page.of(3, 20));
        assertNotEquals(Page.of(2, 20), Page.of(2, 10));
        assertEquals(Pageable.unpaged(), Pageable.unpaged());
        // Equal one way only once: no pagination compared its size alone
        assertNotEquals(Pageable.unpaged(), Page.of(0, 1));
        assertNotEquals(Page.of(0, 1), Pageable.unpaged());
        assertNotEquals(Pageable.unpaged(), Offset.of(0, 1));
        assertNotEquals(Offset.of(0, 1), Pageable.unpaged());
        assertNotEquals(Offset.of(0, 20), Page.of(0, 20));
        assertNotEquals(Page.of(0, 20), Offset.of(0, 20));
        assertEquals(Offset.of(5, 20), Offset.of(5, 20));
    }

    /** An offset past the largest one is the largest one, so the page is past the end and empty. */
    @Test
    void anOffsetTooLargeIsTheLargestOne() {
        assertEquals(Integer.MAX_VALUE, Page.of(50_000, 50_000).getOffset());
        assertEquals(Integer.MAX_VALUE, Page.of(Integer.MAX_VALUE, Integer.MAX_VALUE).getOffset());
    }
}
