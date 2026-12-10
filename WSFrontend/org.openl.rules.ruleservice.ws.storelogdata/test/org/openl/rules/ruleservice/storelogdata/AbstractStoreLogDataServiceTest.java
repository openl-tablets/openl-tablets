package org.openl.rules.ruleservice.storelogdata;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/**
 * The storing of the data of a call in the background.
 *
 * @author Yury Molchan
 */
class AbstractStoreLogDataServiceTest {

    @Test
    void storesInTheBackgroundOnAThreadThatEndsWhenIdle() throws Exception {
        var stored = new CompletableFuture<StoreLogData>();
        var service = new AbstractStoreLogDataService() {
            @Override
            protected void save(StoreLogData storeLogData, boolean sync) {
                stored.complete(storeLogData);
            }

            @Override
            public boolean isSync(StoreLogData storeLogData) {
                return false;
            }
        };
        var data = new StoreLogData();

        service.save(data);

        assertSame(data, stored.get(10, TimeUnit.SECONDS));
        // Kept with nothing to store, the thread would keep the application in memory after it is stopped
        assertTrue(service.executorService.allowsCoreThreadTimeOut());
    }

    @Test
    void logsAFailureOfTheBackgroundStoreAndKeepsItsThread() throws Exception {
        var threads = new LinkedBlockingQueue<Thread>();
        var service = new AbstractStoreLogDataService() {
            @Override
            protected void save(StoreLogData storeLogData, boolean sync) {
                threads.add(Thread.currentThread());
                throw new IllegalStateException("The storage is broken");
            }

            @Override
            public boolean isSync(StoreLogData storeLogData) {
                return false;
            }
        };

        service.save(new StoreLogData());
        service.save(new StoreLogData());

        // A failure that escaped would end the thread and reach the standard error stream instead of the log
        var first = threads.poll(10, TimeUnit.SECONDS);
        assertSame(first, threads.poll(10, TimeUnit.SECONDS));
    }
}
