package org.openl.rules.ruleservice.storelogdata;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public abstract class AbstractStoreLogDataService implements StoreLogDataService {

    /**
     * Stores the data that is not stored at once, one after another. Its thread ends when nothing has been stored for
     * a while, so it does not keep the application in memory after it is stopped.
     */
    final ThreadPoolExecutor executorService = newExecutor();

    private static ThreadPoolExecutor newExecutor() {
        var executor = new ThreadPoolExecutor(1, 1, 60L, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    protected abstract void save(StoreLogData storeLogData, boolean sync) throws StoreLogDataException;

    @Override
    public final void save(StoreLogData storeLogData) throws StoreLogDataException {
        if (isSync(storeLogData)) {
            save(storeLogData, true);
        } else {
            executorService.execute(() -> {
                try {
                    save(storeLogData, false);
                } catch (StoreLogDataException | RuntimeException e) {
                    // Nothing waits for the result: a failure left to the thread would reach no log
                    log.error("Failed on data store operation.", e);
                }
            });
        }
    }
}
