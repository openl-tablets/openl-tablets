package org.openl.studio.projects.service.trace;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import org.openl.rules.ui.KeptLibraries;
import org.openl.rules.workspace.ProjectIds;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.projects.model.trace.TraceDebugMapper;

class DebugSessionTest {

    private final AtomicInteger librariesReleased = new AtomicInteger();
    private final AtomicBoolean librariesOpen = new AtomicBoolean(true);

    private DebugSession session() {
        return session(null);
    }

    private DebugSession session(TraceReplay replay) {
        var libraries = new KeptLibraries() {
            @Override
            public boolean areOpen() {
                return librariesOpen.get();
            }

            @Override
            public void release() {
                librariesReleased.incrementAndGet();
            }
        };
        var projectId = ProjectIds.of("repo", "A");
        return new DebugSession(projectId, "table", new TraceDebugger(DebugListener.NOOP), null, replay, Map.of(),
                "session-1", libraries);
    }

    /** A trace cancelled while it is exported must not lose the rest of the file. */
    @Test
    void theLibrariesStayOpenUntilAnExportEnds() {
        var session = session();

        session.withLibraries(() -> {
            session.terminate();
            session.terminate();
            assertEquals(0, librariesReleased.get());
        });

        assertEquals(1, librariesReleased.get());
        assertThrows(NotFoundException.class, () -> session.withLibraries(() -> fail("the libraries are closed")));
    }

    /** A project closed under an export takes its libraries away, and the rules of the replay fail. */
    @Test
    void anExportIsRefusedWhenItsProjectIsClosedMeanwhile() throws Exception {
        var replaying = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        var session = session(tracer -> {
            replaying.countDown();
            assertTrue(assertDoesNotThrow(() -> closed.await(10, TimeUnit.SECONDS)));
            throw new NoClassDefFoundError("a class of a closed library");
        });
        var file = new StringWriter();
        var export = CompletableFuture.runAsync(() -> {
            try {
                new TraceExportServiceImpl().exportTrace(session, file, true);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        assertTrue(replaying.await(10, TimeUnit.SECONDS));

        librariesOpen.set(false);
        closed.countDown();

        var refused = assertThrows(ExecutionException.class, () -> export.get(10, TimeUnit.SECONDS));
        assertInstanceOf(NotFoundException.class, refused.getCause());
        assertEquals("", file.toString());
    }

    @Test
    void theLibrariesStayOpenUntilTheSessionEnds() {
        var session = session();
        assertEquals(0, librariesReleased.get());

        session.terminate();

        assertEquals(1, librariesReleased.get());
    }

    @Test
    void mapperIsBuiltOnceAndCached() {
        var session = session();
        var mapper = mock(TraceDebugMapper.class);
        var calls = new AtomicInteger();
        Supplier<TraceDebugMapper> factory = () -> {
            calls.incrementAndGet();
            return mapper;
        };

        assertSame(mapper, session.mapper(factory));
        assertSame(mapper, session.mapper(factory));
        assertSame(mapper, session.mapper(factory));
        assertEquals(1, calls.get(), "the heavy mapper must be built once and reused");
    }

    @Test
    void inLockReturnsTheSuppliedValue() {
        assertEquals("value", session().inLock(() -> "value"));
    }

    @Test
    void inLockRunsTheAction() {
        var ran = new AtomicBoolean();
        session().inLock(() -> ran.set(true));
        assertTrue(ran.get());
    }

    @Test
    void inLockSerialisesConcurrentAccess() throws InterruptedException {
        var session = session();
        var threads = 8;
        var iterations = 1_000;
        var inside = new AtomicInteger();
        var maxObserved = new AtomicInteger();
        var overlapped = new AtomicBoolean();

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        var start = new CountDownLatch(1);
        var done = new CountDownLatch(threads);
        for (var t = 0; t < threads; t++) {
            pool.execute(() -> {
                try {
                    start.await();
                    for (var i = 0; i < iterations; i++) {
                        session.inLock(() -> {
                            var now = inside.incrementAndGet();
                            if (now != 1) {
                                overlapped.set(true);
                            }
                            maxObserved.accumulateAndGet(now, Math::max);
                            inside.decrementAndGet();
                        });
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();
        assertTrue(done.await(30, TimeUnit.SECONDS), "lock workers did not finish");
        pool.shutdownNow();
        assertFalse(overlapped.get(), "two threads were inside the lock at once");
        assertEquals(1, maxObserved.get(), "the lock must admit one thread at a time");
    }
}
