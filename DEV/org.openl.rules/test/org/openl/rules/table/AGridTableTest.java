package org.openl.rules.table;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

class AGridTableTest {

    @Test
    void neverGivesANullUriWhileAnotherThreadResetsIt() throws InterruptedException {
        var grid = mock(IGrid.class);
        when(grid.getRangeUri(anyInt(), anyInt(), anyInt(), anyInt())).thenReturn("file:/a.xlsx?sheet=s&range=A1:B2");
        var table = new GridTable(0, 0, 1, 1, grid);
        var stop = new AtomicBoolean();
        var resetter = Thread.ofPlatform().start(() -> {
            while (!stop.get()) {
                table.resetUri();
            }
        });
        var nulls = 0;
        try {
            var end = System.nanoTime() + 1_000_000_000L;
            while (System.nanoTime() < end) {
                if (table.getUri() == null) {
                    nulls++;
                }
            }
        } finally {
            stop.set(true);
            resetter.join();
        }
        assertEquals(0, nulls);
    }

    /** A reset waits for a parser being built, so the parser of the address before the reset is not kept after it. */
    @Test
    void aResetDuringTheBuildOfTheParserIsNotLost() throws InterruptedException {
        var building = new CountDownLatch(1);
        var built = new CountDownLatch(1);
        var grid = mock(IGrid.class);
        when(grid.getRangeUri(anyInt(), anyInt(), anyInt(), anyInt())).thenAnswer(call -> {
            building.countDown();
            assertTrue(built.await(10, TimeUnit.SECONDS));
            return "file:/a.xlsx?sheet=s&range=A1:B2";
        }).thenReturn("file:/a.xlsx?sheet=s&range=C3:D4");
        var table = new GridTable(0, 0, 1, 1, grid);
        var builder = Thread.ofPlatform().start(table::getUriParser);
        assertTrue(building.await(10, TimeUnit.SECONDS));

        var resetter = Thread.ofPlatform().start(table::resetUri);
        try {
            assertEquals(Thread.State.BLOCKED, blockedOrTerminated(resetter), "the reset waits for the parser");
        } finally {
            built.countDown();
            builder.join(10_000);
            resetter.join(10_000);
        }

        assertEquals("C3:D4", table.getUriParser().getRange());
    }

    /** The state of a thread once it waits for a monitor or ends, whichever comes first. */
    private static Thread.State blockedOrTerminated(Thread thread) {
        return await().atMost(Duration.ofSeconds(10))
                .pollDelay(Duration.ZERO)
                .pollInterval(Duration.ofMillis(1))
                .until(thread::getState, state -> state == Thread.State.BLOCKED || state == Thread.State.TERMINATED);
    }
}
