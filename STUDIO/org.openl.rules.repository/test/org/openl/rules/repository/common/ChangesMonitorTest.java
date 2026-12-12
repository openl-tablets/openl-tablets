package org.openl.rules.repository.common;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ChangesMonitorTest {

    /** A period that never elapses during a test, so that only explicit {@link ChangesMonitor#run()} calls poll. */
    private static final int NEVER = 3600;

    private final AtomicReference<Object> revision = new AtomicReference<>("r1");
    private final AtomicInteger changes = new AtomicInteger();
    private ChangesMonitor monitor;

    @AfterEach
    void release() {
        if (monitor != null) {
            monitor.release();
        }
    }

    @Test
    void notifiesTheListenerWhenTheRevisionChanges() {
        monitor = new ChangesMonitor(revision::get, NEVER);
        monitor.setListener(changes::incrementAndGet);

        monitor.run();
        assertEquals(0, changes.get(), "the revision read on start is the baseline");

        revision.set("r2");
        monitor.run();
        assertEquals(1, changes.get());

        monitor.run();
        assertEquals(1, changes.get(), "an unchanged revision is not a change");
    }

    @Test
    void ignoresAnUnknownRevision() {
        monitor = new ChangesMonitor(revision::get, NEVER);
        monitor.setListener(changes::incrementAndGet);

        revision.set(null);
        monitor.run();
        assertEquals(0, changes.get());

        revision.set("r1");
        monitor.run();
        assertEquals(0, changes.get(), "an unknown revision does not replace the last known one");
    }

    @Test
    void ignoresAFailingRevisionGetter() {
        var failing = new AtomicInteger();
        monitor = new ChangesMonitor(() -> {
            if (failing.get() > 0) {
                throw new IllegalStateException("repository is not available");
            }
            return revision.get();
        }, NEVER);
        monitor.setListener(changes::incrementAndGet);

        failing.set(1);
        revision.set("r2");
        assertDoesNotThrow(monitor::run);
        assertEquals(0, changes.get());

        failing.set(0);
        monitor.run();
        assertEquals(1, changes.get(), "the change is reported once the repository answers again");
    }

    @Test
    void swallowsAFailureOfTheListener() {
        monitor = new ChangesMonitor(revision::get, NEVER);
        monitor.setListener(() -> {
            changes.incrementAndGet();
            throw new IllegalStateException("listener failed");
        });

        revision.set("r2");
        assertDoesNotThrow(monitor::run);
        revision.set("r3");
        assertDoesNotThrow(monitor::run);

        assertEquals(2, changes.get());
    }

    @Test
    void firesOnChangeWithoutAListener() {
        monitor = new ChangesMonitor(revision::get, NEVER);

        assertDoesNotThrow(monitor::fireOnChange);
        assertDoesNotThrow(monitor::run);
    }

    @Test
    void stopsNotifyingWhenTheListenerIsRemoved() {
        monitor = new ChangesMonitor(revision::get, NEVER);
        monitor.setListener(changes::incrementAndGet);
        monitor.setListener(null);

        revision.set("r2");
        monitor.run();
        monitor.fireOnChange();

        assertEquals(0, changes.get());
    }

    @Test
    void takesANewBaselineWhenTheListenerIsReplaced() {
        monitor = new ChangesMonitor(revision::get, NEVER);
        monitor.setListener(changes::incrementAndGet);
        revision.set("r2");

        var replaced = new AtomicInteger();
        monitor.setListener(replaced::incrementAndGet);
        monitor.run();

        assertEquals(0, changes.get());
        assertEquals(0, replaced.get(), "the revision at the time of replacement is the new baseline");
    }

    @Test
    void pollsTheRepositoryPeriodically() throws InterruptedException {
        var notified = new CountDownLatch(1);
        monitor = new ChangesMonitor(revision::get, 1);
        monitor.setListener(notified::countDown);

        revision.set("r2");

        assertTrue(notified.await(10, TimeUnit.SECONDS), "the change is detected by the polling task");
    }

    @Test
    void releasesWithoutAListener() {
        monitor = new ChangesMonitor(revision::get, NEVER);

        assertDoesNotThrow(monitor::release);
        assertDoesNotThrow(monitor::release);
    }

    @Test
    void stopsPollingAfterRelease() {
        var reads = new AtomicInteger();
        monitor = new ChangesMonitor(() -> {
            reads.incrementAndGet();
            return revision.get();
        }, NEVER);
        monitor.setListener(changes::incrementAndGet);
        monitor.release();
        reads.set(0);

        revision.set("r2");
        monitor.run();

        assertEquals(0, reads.get(), "a released monitor does not read revisions any more");
        assertEquals(0, changes.get());
    }

    @Test
    void notifiesNobodyAfterRelease() {
        monitor = new ChangesMonitor(revision::get, NEVER);
        monitor.setListener(changes::incrementAndGet);
        monitor.release();

        monitor.fireOnChange();

        assertEquals(0, changes.get(), "a change saved while the repository closes reaches no listener");
    }

    @Test
    void ignoresAListenerSetAfterRelease() {
        monitor = new ChangesMonitor(revision::get, NEVER);
        monitor.release();

        monitor.setListener(changes::incrementAndGet);
        monitor.fireOnChange();
        revision.set("r2");
        monitor.run();

        assertEquals(0, changes.get(), "a released monitor takes no listener");
    }
}
