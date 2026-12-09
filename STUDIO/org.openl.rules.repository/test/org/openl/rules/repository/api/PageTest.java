package org.openl.rules.repository.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

    /** An offset past the largest one is the largest one, so the page is past the end and empty. */
    @Test
    void anOffsetTooLargeIsTheLargestOne() {
        assertEquals(Integer.MAX_VALUE, Page.of(50_000, 50_000).getOffset());
        assertEquals(Integer.MAX_VALUE, Page.of(Integer.MAX_VALUE, Integer.MAX_VALUE).getOffset());
    }
}
