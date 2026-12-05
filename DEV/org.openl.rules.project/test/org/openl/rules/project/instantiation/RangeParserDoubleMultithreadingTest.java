package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RangeParserDoubleMultithreadingTest {

    // EPBDS-8021. Just for mvn multithreading simulation, for example 7 threads
    private static final int THREADS = 7;

    private static final int RUNS = 50;

    @Test
    void doubleRangeMultithreadingRun() throws Exception {
        Runnable t1 = () -> {
            for (int i = 0; i < RUNS; i++) {
                try {
                    rangeParserDoubleWithBracket();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        };

        Thread[] treads = new Thread[THREADS];
        for (int i = 0; i < treads.length; i++) {
            treads[i] = new Thread(t1);
            treads[i].start();
        }

        for (Thread tread : treads) {
            tread.join();
        }
    }

    private void rangeParserDoubleWithBracket() throws Exception {
        SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<DoubleRange> builder = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>();
        SimpleProjectEngineFactory<DoubleRange> factory = builder.setProject("test-resources/concurrency-test")
                .setInterfaceClass(DoubleRange.class)
                .build();

        DoubleRange instance = factory.newInstance();

        for (var k = 1; k <= 154; k++) {
            assertEquals((double) k, instance.CupCapAdj(-748 - k));
        }
    }

    public interface DoubleRange {
        Double CupCapAdj(double expPremDDIFF);
    }
}
