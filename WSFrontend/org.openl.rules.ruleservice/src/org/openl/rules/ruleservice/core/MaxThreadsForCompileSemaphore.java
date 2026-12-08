package org.openl.rules.ruleservice.core;

import java.util.concurrent.Semaphore;

public final class MaxThreadsForCompileSemaphore {
    private final Semaphore limitCompilationThreadsSemaphore = new Semaphore(
            RuleServiceStaticConfigurationUtil.getMaxThreadsForCompile());
    private final ThreadLocal<Object> threadsMarker = new ThreadLocal<>();

    private MaxThreadsForCompileSemaphore() {
    }

    private static final class MaxThreadsForCompileSemaphoreHolder {
        private static final MaxThreadsForCompileSemaphore INSTANCE = new MaxThreadsForCompileSemaphore();
    }

    public static MaxThreadsForCompileSemaphore getInstance() {
        return MaxThreadsForCompileSemaphoreHolder.INSTANCE;
    }

    /**
     * Runs the task while holding one of the compilation permits. A task started by a task of this thread runs under
     * the permit its caller holds.
     *
     * <p>A thread interrupted while it waits for a permit runs nothing and holds none.
     */
    public <T> T run(Callable<T> callable) throws Exception {
        if (threadsMarker.get() != null) {
            return callable.call();
        }
        limitCompilationThreadsSemaphore.acquire();
        threadsMarker.set(Thread.currentThread());
        try {
            return callable.call();
        } finally {
            threadsMarker.remove();
            limitCompilationThreadsSemaphore.release();
        }
    }

    int availablePermits() {
        return limitCompilationThreadsSemaphore.availablePermits();
    }

    public interface Callable<T> {
        // Like java.util.concurrent.Callable: run() hands on whatever the task throws.
        @SuppressWarnings("java:S112")
        T call() throws Exception;
    }
}
