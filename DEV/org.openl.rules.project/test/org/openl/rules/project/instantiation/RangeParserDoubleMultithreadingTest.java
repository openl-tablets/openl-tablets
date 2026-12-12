package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class RangeParserDoubleMultithreadingTest {

    // EPBDS-8021. Just for mvn multithreading simulation, for example 7 threads
    private static final int THREADS = 7;

    private static final int RUNS = 50;

    @Test
    void doubleRangeMultithreadingRun() throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(THREADS)) {
            var futures = new ArrayList<Future<?>>();
            for (var t = 0; t < THREADS; t++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    for (var i = 0; i < RUNS; i++) {
                        rangeParserDoubleWithBracket();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (var future : futures) {
                // A failure of a thread fails the test with its cause
                future.get(5, TimeUnit.MINUTES);
            }
        }
    }

    private void rangeParserDoubleWithBracket() throws Exception {
        SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<DoubleRange> builder = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>();
        SimpleProjectEngineFactory<DoubleRange> factory = builder.setProject("test-resources/concurrency-test")
                .setInterfaceClass(DoubleRange.class)
                .build();

        DoubleRange instance = factory.newInstance();

        for (var k = 1; k <= 154; k++) {
            assertEquals(k, instance.CupCapAdj(-748 - k));
        }
    }

    public interface DoubleRange {
        Double CupCapAdj(double expPremDDIFF);
    }
}
