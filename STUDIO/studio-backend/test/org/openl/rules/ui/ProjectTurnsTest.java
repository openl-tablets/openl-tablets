package org.openl.rules.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import org.openl.rules.workspace.ProjectId;
import org.openl.studio.common.CurrentRequest;
import org.openl.studio.common.exception.ConflictException;

/** Which requests of a session work with their projects together, which wait, and which give way. */
@Timeout(30)
class ProjectTurnsTest {

    private static final ProjectId RATING = ProjectId.of("Rating");
    private static final ProjectId OFFER = ProjectId.of("Offer");
    /** Longer than any test runs. */
    private static final Duration LONG = Duration.ofMinutes(10);
    /** Over before another project asks. */
    private static final Duration NONE = Duration.ZERO;

    private final ExecutorService requests = Executors.newCachedThreadPool();

    @AfterEach
    void stopRequests() {
        requests.shutdownNow();
    }

    @Test
    void requestsForOneProjectWorkTogether() throws Exception {
        var turns = new ProjectTurns(LONG);
        var first = new Request(turns, RATING);

        var second = new Request(turns, RATING);

        first.end();
        second.end();
    }

    @Test
    void aRequestForAnotherProjectWaitsUntilTheProjectIsRead() throws Exception {
        // A read never gives way, however long another project has waited
        var turns = new ProjectTurns(NONE);
        var reading = new Request(turns, RATING);

        var other = start(turns, OFFER);
        assertWaits(other);

        reading.end();
        other.get(10, TimeUnit.SECONDS).end();
    }

    @Test
    void aCompilationGivesWayAndItsRequestIsRefused() throws Exception {
        var turns = new ProjectTurns(NONE);
        var compiled = new CountDownLatch(1);
        var waiting = new CountDownLatch(1);
        var compiling = requests.submit(() -> inRequest(() -> {
            turns.take(RATING);
            turns.await(() -> {
                waiting.countDown();
                join(compiled);
            });
        }));
        join(waiting);

        // The other project is opened though the compilation goes on
        var other = start(turns, OFFER).get(10, TimeUnit.SECONDS);
        compiled.countDown();

        var refused = assertThrows(ExecutionException.class, () -> compiling.get(10, TimeUnit.SECONDS));
        var conflict = (ConflictException) refused.getCause();
        assertEquals("openl.error.409.project.replaced.message", conflict.getErrorCode());
        // The request refused let go of nothing the other one holds
        assertWaits(start(turns, RATING));
        other.end();
    }

    @Test
    void aCompilationInTimeIsReadBeforeAnotherProjectIsOpened() throws Exception {
        var turns = new ProjectTurns(LONG);
        var compiled = new CountDownLatch(1);
        var waiting = new CountDownLatch(1);
        var read = new CountDownLatch(1);
        var compiling = requests.submit(() -> inRequest(() -> {
            turns.take(RATING);
            turns.await(() -> {
                waiting.countDown();
                join(compiled);
            });
            join(read);
        }));
        join(waiting);
        var other = start(turns, OFFER);

        assertWaits(other);
        compiled.countDown();
        assertWaits(other);

        read.countDown();
        compiling.get(10, TimeUnit.SECONDS);
        other.get(10, TimeUnit.SECONDS).end();
    }

    @Test
    void anExecutionIsStoppedWhenItGivesWay() throws Exception {
        var turns = new ProjectTurns(NONE);
        var execution = new CompletableFuture<Void>();
        var request = new Request(turns, RATING, () -> turns.keepWhile(execution, () -> execution.cancel(true)));
        request.end();
        assertFalse(execution.isDone(), "it goes on until another project is asked for");
        new Request(turns, RATING).end();
        assertFalse(execution.isDone(), "a request for its own project leaves it running");

        new Request(turns, OFFER).end();

        assertTrue(execution.isCancelled());
    }

    @Test
    void anotherProjectWaitsForAnExecutionInTime() throws Exception {
        var turns = new ProjectTurns(LONG);
        var execution = new CompletableFuture<Void>();
        new Request(turns, RATING, () -> turns.keepWhile(execution, () -> execution.cancel(true))).end();

        var other = start(turns, OFFER);
        assertWaits(other);
        execution.complete(null);

        other.get(10, TimeUnit.SECONDS).end();
        assertFalse(execution.isCancelled());
    }

    @Test
    void theProjectOpenTakesInRequestsUntilAnotherHasWaitedLong() throws Exception {
        var turns = new ProjectTurns(LONG);
        var first = new Request(turns, RATING);
        var other = start(turns, OFFER);
        assertWaits(other);

        // Read now, the project is not compiled again after the other one
        var second = new Request(turns, RATING);

        first.end();
        assertWaits(other);
        second.end();
        other.get(10, TimeUnit.SECONDS).end();
    }

    @Test
    void theProjectOpenDoesNotKeepAnotherWaitingForGood() throws Exception {
        var turns = new ProjectTurns(NONE);
        var first = new Request(turns, RATING);
        var other = start(turns, OFFER);
        assertWaits(other);

        var second = start(turns, RATING);
        assertWaits(second);

        first.end();
        var offer = other.get(10, TimeUnit.SECONDS);
        assertWaits(second);
        offer.end();
        second.get(10, TimeUnit.SECONDS).end();
    }

    @Test
    void aRequestThatGoesOnToAnotherProjectEndsItsTurnFirst() throws Exception {
        var turns = new ProjectTurns(LONG);
        // Held on to, the first turn makes the request wait for itself
        var request = new Request(turns, RATING, () -> turns.take(OFFER));

        var rating = start(turns, RATING);
        assertWaits(rating);
        request.end();
        rating.get(10, TimeUnit.SECONDS).end();
    }

    @Test
    void workInTheBackgroundHasATurnOfItsOwn() throws Exception {
        var turns = new ProjectTurns(LONG);
        var reading = new Request(turns, RATING);

        var work = requests.submit(() -> {
            turns.during(OFFER, () -> turns.during(RATING, () -> {
                // Done in the turn the work has already
            }));
            return null;
        });
        assertWaits(work);

        reading.end();
        work.get(10, TimeUnit.SECONDS);
        new Request(turns, RATING).end();
    }

    @Test
    void anExecutionThatCannotBeStoppedDoesNotBlockTheSession() throws Exception {
        var turns = new ProjectTurns(NONE);
        new Request(turns, RATING, () -> turns.keepWhile(new CompletableFuture<>(), () -> {
            throw new IllegalStateException("No session here");
        })).end();

        // Asked for in the background, as a module is compiled
        requests.submit(() -> {
            turns.during(OFFER, () -> {
            });
            return null;
        }).get(10, TimeUnit.SECONDS);

        new Request(turns, RATING).end();
    }

    @Test
    void launchedWorkTakesNoThreadOfTheExecutorWhileItWaits() throws Exception {
        var turns = new ProjectTurns(LONG);
        var reading = new Request(turns, RATING);
        var handedOver = new LinkedBlockingQueue<Runnable>();
        var opened = new CompletableFuture<Void>();

        turns.launch(OFFER, "Main", handedOver::add, () -> opened.complete(null));
        assertNull(handedOver.poll(200, TimeUnit.MILLISECONDS));

        reading.end();
        var work = handedOver.poll(10, TimeUnit.SECONDS);
        assertNotNull(work);
        work.run();
        assertTrue(opened.isDone());
        start(turns, RATING).get(10, TimeUnit.SECONDS).end();
    }

    /** The threads may be busy with the projects of other clients for minutes. */
    @Test
    void launchedWorkGivesWayWhileItWaitsForAThread() throws Exception {
        var turns = new ProjectTurns(NONE);
        var handedOver = new LinkedBlockingQueue<Runnable>();
        var opened = new CompletableFuture<Void>();
        turns.launch(OFFER, "Main", handedOver::add, () -> opened.complete(null));
        var gaveWay = handedOver.poll(10, TimeUnit.SECONDS);
        assertNotNull(gaveWay);

        var other = start(turns, RATING).get(10, TimeUnit.SECONDS);
        gaveWay.run();
        assertFalse(opened.isDone(), "the session holds the other project now");

        other.end();
        var again = handedOver.poll(10, TimeUnit.SECONDS);
        assertNotNull(again);
        again.run();
        assertTrue(opened.isDone());
    }

    @Test
    void launchedWorkKeepsItsTurnOnceItHasBegun() throws Exception {
        var turns = new ProjectTurns(NONE);
        var begun = new CountDownLatch(1);
        var compiled = new CountDownLatch(1);
        turns.launch(OFFER, "Main", requests, () -> {
            begun.countDown();
            join(compiled);
        });
        join(begun);

        var other = start(turns, RATING);
        assertWaits(other);

        compiled.countDown();
        other.get(10, TimeUnit.SECONDS).end();
    }

    @Test
    void launchedWorkCancelledWhileItWaitsForItsTurnNeverBegins() throws Exception {
        var turns = new ProjectTurns(LONG);
        var reading = new Request(turns, RATING);
        var handedOver = new LinkedBlockingQueue<Runnable>();
        turns.launch(OFFER, "Main", handedOver::add, () -> {
        });
        turns.launch(OFFER, "Other", handedOver::add, () -> {
        });

        turns.cancelLaunched(OFFER, "Main");
        reading.end();

        assertNotNull(handedOver.poll(10, TimeUnit.SECONDS), "the other module is compiled");
        assertNull(handedOver.poll(200, TimeUnit.MILLISECONDS));
    }

    @Test
    void launchedWorkCancelledWhileItWaitsForAThreadNeverBegins() throws Exception {
        var turns = new ProjectTurns(LONG);
        var handedOver = new LinkedBlockingQueue<Runnable>();
        var opened = new CompletableFuture<Void>();
        turns.launch(OFFER, "Main", handedOver::add, () -> opened.complete(null));
        var work = handedOver.poll(10, TimeUnit.SECONDS);
        assertNotNull(work);

        turns.cancelLaunched();
        work.run();

        assertFalse(opened.isDone());
        start(turns, RATING).get(10, TimeUnit.SECONDS).end();
    }

    /** The executor runs the work for whoever hands it over, and the thread that waits for the turn does that. */
    @Test
    void launchedWorkIsHandedOverAsTheUserOfTheRequest() throws Exception {
        var user = new CompletableFuture<String>();
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("jsmith", null));
        try {
            new ProjectTurns(LONG).launch(RATING, "Main", work -> {
                user.complete(SecurityContextHolder.getContext().getAuthentication().getName());
                work.run();
            }, () -> {
            });
        } finally {
            SecurityContextHolder.clearContext();
        }

        assertEquals("jsmith", user.get(10, TimeUnit.SECONDS));
    }

    @Test
    void launchedWorkTheExecutorHasNoRoomForIsOfferedAgain() throws Exception {
        var turns = new ProjectTurns(LONG);
        var refused = new CountDownLatch(1);
        var opened = new CompletableFuture<Void>();

        turns.launch(OFFER, "Main", work -> {
            if (refused.getCount() > 0) {
                refused.countDown();
                throw new RejectedExecutionException("The queue is full");
            }
            work.run();
        }, () -> opened.complete(null));
        join(refused);

        // Refused, the work keeps no turn meanwhile
        start(turns, RATING).get(10, TimeUnit.SECONDS).end();
        opened.get(10, TimeUnit.SECONDS);
    }

    @Test
    void aThreadWithoutARequestTakesNoTurn() throws Exception {
        var turns = new ProjectTurns(LONG);
        var reading = new Request(turns, RATING);

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            turns.take(OFFER);
            turns.await(() -> {
            });
            turns.keepWhile(new CompletableFuture<>(), () -> {
            });
        });

        reading.end();
        new Request(turns, OFFER).end();
    }

    @Test
    void aRequestStoppedWhileItWaitsLeavesTheLine() throws Exception {
        var turns = new ProjectTurns(LONG);
        var reading = new Request(turns, RATING);
        var thread = new CompletableFuture<Thread>();
        var stopped = requests.submit(() -> {
            thread.complete(Thread.currentThread());
            return inRequest(() -> turns.take(OFFER));
        });
        assertWaits(stopped);

        thread.join().interrupt();

        var refused = assertThrows(ExecutionException.class, () -> stopped.get(10, TimeUnit.SECONDS));
        assertEquals(ConflictException.class, refused.getCause().getClass());
        reading.end();
        new Request(turns, ProjectId.of("Third")).end();
    }

    private Future<Request> start(ProjectTurns turns, ProjectId project) {
        return requests.submit(() -> new Request(turns, project));
    }

    private static void assertWaits(Future<?> request) {
        assertThrows(TimeoutException.class, () -> request.get(200, TimeUnit.MILLISECONDS));
    }

    private static Object inRequest(Runnable work) throws Exception {
        return CurrentRequest.during(Executors.callable(work));
    }

    private static void join(CountDownLatch latch) {
        try {
            assertTrue(latch.await(20, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** A request with a turn for its project, at work on a thread of its own until it is ended. */
    private final class Request {

        private final CountDownLatch answered = new CountDownLatch(1);
        private final Future<?> thread;

        Request(ProjectTurns turns, ProjectId project) throws Exception {
            this(turns, project, () -> {
            });
        }

        Request(ProjectTurns turns, ProjectId project, Runnable work) throws Exception {
            var started = new CompletableFuture<Void>();
            thread = requests.submit(() -> inRequest(() -> {
                turns.take(project);
                work.run();
                started.complete(null);
                join(answered);
            }));
            started.get(20, TimeUnit.SECONDS);
        }

        void end() throws Exception {
            answered.countDown();
            thread.get(10, TimeUnit.SECONDS);
        }
    }
}
