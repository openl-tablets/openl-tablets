package org.openl.types.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.Serial;

import org.junit.jupiter.api.Test;

class JavaOpenClassCacheTest {

    /** Many threads read the cache under a shared lock, so a read must leave the map as it is. */
    @Test
    void readsLeaveTheMapUnchangedAndWritesDropTheClearedEntries() {
        var cache = new CountingSoftCache();
        cache.put(String.class, "string");
        var purgesAfterPut = cache.purges;

        assertEquals("string", cache.get(String.class));
        assertNull(cache.get(Integer.class));
        assertEquals(purgesAfterPut, cache.purges);

        cache.put(Integer.class, "integer");
        assertEquals(purgesAfterPut + 1, cache.purges);
    }

    @Test
    void givesTheSameOpenClassForAClass() {
        var openClass = JavaOpenClass.getOpenClass(JavaOpenClassCacheTest.class);

        assertSame(openClass, JavaOpenClass.getOpenClass(JavaOpenClassCacheTest.class));
    }

    private static final class CountingSoftCache extends JavaOpenClassCache.SoftCache<Class<?>, String> {
        @Serial
        private static final long serialVersionUID = 1L;
        private int purges;

        @Override
        protected void purge() {
            purges++;
            super.purge();
        }
    }
}
