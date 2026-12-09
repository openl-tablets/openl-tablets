package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * The number of threads the {@code threadCount} parameter of the test goal sets.
 *
 * @author Yury Molchan
 */
class TestMojoThreadsTest {

    @Test
    void readsANumberOfThreads() {
        assertEquals(4, TestMojo.threadsOf("4", 8));
        assertEquals(10, TestMojo.threadsOf("auto", 8));
        assertEquals(12, TestMojo.threadsOf("1.5C", 8));
        assertEquals(16, TestMojo.threadsOf("2c", 8));
    }

    @Test
    void runsAtLeastOneThread() {
        assertEquals(1, TestMojo.threadsOf("0", 8));
        assertEquals(1, TestMojo.threadsOf("0.5C", 1));
        assertEquals(1, TestMojo.threadsOf("0C", 8));
    }

    @Test
    void rejectsAnotherValue() {
        assertThrows(IllegalArgumentException.class, () -> TestMojo.threadsOf("many", 8));
    }
}
