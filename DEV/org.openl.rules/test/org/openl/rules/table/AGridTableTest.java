package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
}
