package org.openl.rules.repository.common;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import lombok.extern.slf4j.Slf4j;

import org.openl.rules.repository.api.Listener;

/**
 * For monitoring changes in a repository. If the difference is detected then a {@link Listener#onChange()} will be
 * called. Monitor uses {@link RevisionGetter#getRevision()} to retrieve the current change set revision.
 *
 * @author Yury Molchan
 */
@Slf4j
public class ChangesMonitor implements Runnable {
    private final RevisionGetter getter;
    private final int period;

    private ScheduledExecutorService scheduledPool;
    private ScheduledFuture<?> scheduled;
    /** Read by the repository threads that report their own changes, besides the polling thread. */
    private final AtomicReference<Listener> callback = new AtomicReference<>();
    private Object lastChange;
    private boolean released;

    /**
     * Creates a monitor instance. In the end of the life cycle, {@link #release()} should be called to stop a
     * monitoring thread and release all instances of task and objects, those are held by this monitor.
     *
     * @param getter for retrieving revisions of the monitored repository
     * @param period the comparison period of revisions in seconds
     */
    public ChangesMonitor(RevisionGetter getter, int period) {
        this.getter = getter;
        this.period = period;
    }

    /**
     * Sets the listener to notify of changes, or removes it with {@code null}.
     *
     * <p>A released monitor keeps no listener and polls no more.
     */
    public synchronized void setListener(Listener listener) {
        if (released) {
            return;
        }
        callback.set(listener);
        if (scheduled != null) {
            // stop the previous task
            scheduled.cancel(true);
        }
        if (listener == null) {
            // stop
            scheduled = null;
            lastChange = null;
        } else {
            if (scheduledPool == null) {
                // the first initialization of the thread pool.
                scheduledPool = Executors.newSingleThreadScheduledExecutor();
            }
            lastChange = getRevision();
            // run a new monitoring task
            scheduled = scheduledPool.scheduleWithFixedDelay(this, period, period, TimeUnit.SECONDS);
        }
    }

    @Override
    public void run() {
        if (callback.get() == null) {
            // Nobody listens: the monitor is released or its listener is removed.
            return;
        }
        try {
            var currentChange = getRevision();
            if (currentChange == null) {
                // Ignore unknown changes
                return;
            }
            if (currentChange.equals(lastChange)) {
                // Ignore no changes
                return;
            }
            lastChange = currentChange;

            fireOnChange();
        } catch (Exception e) {
            log.warn("An exception has occurred during checking the repository.", e);
        }
    }

    /**
     * Notifies the listener of a change. A released monitor notifies nobody.
     */
    public void fireOnChange() {
        var listener = callback.get();
        try {
            if (listener != null) {
                listener.onChange();
            }
        } catch (Exception e) {
            log.warn("An exception is occurred in onChange() method in '{}' listener.", listener, e);
        }
    }

    /**
     * Stops the monitor and forgets its listener. Notifications that come later reach nobody.
     *
     * @see <a href="https://docs.oracle.com/javase/7/docs/api/java/util/concurrent/ExecutorService.html">ExecutorService</a>
     */
    public synchronized void release() {
        released = true;
        callback.set(null);
        scheduled = null;
        if (scheduledPool == null) {
            return;
        }
        scheduledPool.shutdown(); // Disable new tasks from being submitted
        try {
            // Wait a while for existing tasks to terminate
            if (!scheduledPool.awaitTermination(period * 3L, TimeUnit.SECONDS)) {
                scheduledPool.shutdownNow(); // Cancel currently executing tasks
                // Wait a while for tasks to respond to being cancelled
                if (!scheduledPool.awaitTermination(period * 3L, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Unable to terminate changes monitor task.");
                }
            }
        } catch (InterruptedException e) {
            log.debug("Ignored error: ", e);
            // (Re-)Cancel if current thread also interrupted
            scheduledPool.shutdownNow();
            // Preserve interrupt status
            Thread.currentThread().interrupt();
        }
        scheduledPool = null;
    }

    private Object getRevision() {
        try {
            return getter.getRevision();
        } catch (Exception e) {
            log.warn("An exception is occurred during retrieving the last change set from the repository.", e);
            return null;
        }
    }
}
