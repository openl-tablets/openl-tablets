package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class StringPoolTest {

    @AfterEach
    void cleanUp() {
        StringPool.STRING_POOL.clear();
    }

    @Test
    void testEmpty() {
        assertTrue(StringPool.STRING_POOL.isEmpty(), "String pool is not empty on before usage");
    }

    @Test
    void testFirstIntern() {
        var str = "FirstIntern";
        String res = StringPool.intern(str);

        assertSame(str, res, "The returned string has not the same reference");
        assertTrue(StringPool.STRING_POOL.containsKey(str), "String pool has wrong key");
        assertEquals(1, StringPool.STRING_POOL.size(), "String pool has wrong size");
    }

    @Test
    void testSecondIntern() {
        var str1 = new String("intern");
        String res1 = StringPool.intern(str1);
        var str2 = new String("intern");
        String res2 = StringPool.intern(str2);

        assertNotSame(str1, str2, "The test params has the same reference");
        assertSame(str1, res1, "The returned string has not the same reference");
        assertSame(res1, res2, "The returned string has not the same reference");
        assertTrue(StringPool.STRING_POOL.containsKey("intern"), "String pool has wrong key");
        assertEquals(1, StringPool.STRING_POOL.size(), "String pool has wrong size");
    }

    @Test
    void testPoolMemory() {
        StringPool.intern("intern1");
        StringPool.intern("intern2");
        assertFalse(StringPool.STRING_POOL.containsKey("intern"), "String pool has wrong key");
        assertTrue(StringPool.STRING_POOL.containsKey("intern1"), "String pool has wrong key");
        assertTrue(StringPool.STRING_POOL.containsKey("intern2"), "String pool has wrong key");
        assertEquals(2, StringPool.STRING_POOL.size(), "String pool has wrong size");
    }

    @Test
    void testGC() {
        StringPool.intern(new String("intern1"));
        var str = new String("intern2"); // Strong Reference
        StringPool.intern(str);
        StringPool.intern(new String("intern3"));
        System.gc();
        assertFalse(StringPool.STRING_POOL.containsKey("intern1"), "String pool has garbage collected string");
        assertTrue(StringPool.STRING_POOL.containsKey("intern2"), "String pool has not strong referenced string");
        assertFalse(StringPool.STRING_POOL.containsKey("intern3"), "String pool has garbage collected string");
        str.isEmpty(); // Strong Reference for IBM's JDK
    }

    @Test
    void testManyThreadsShareOneInstance() throws Exception {
        var threads = 8;
        var values = 20_000;
        var results = new String[threads][values];
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(threads)) {
            var futures = new Future<?>[threads];
            for (var t = 0; t < threads; t++) {
                var row = results[t];
                futures[t] = executor.submit(() -> {
                    start.await();
                    for (var i = 0; i < values; i++) {
                        row[i] = StringPool.intern("value" + i);
                    }
                    return null;
                });
            }
            start.countDown();
            for (var future : futures) {
                future.get(1, TimeUnit.MINUTES);
            }
        }
        for (var i = 0; i < values; i++) {
            for (var t = 1; t < threads; t++) {
                assertSame(results[0][i], results[t][i], "Threads got different instances of one string");
            }
        }
    }
}
