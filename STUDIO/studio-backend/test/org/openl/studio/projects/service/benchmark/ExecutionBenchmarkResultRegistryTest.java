package org.openl.studio.projects.service.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.ProjectIds;
import org.openl.studio.common.exception.GoneException;
import org.openl.studio.projects.service.ResultFormat;

class ExecutionBenchmarkResultRegistryTest {

    private static final ResultFormat FORMAT = new ResultFormat(new ObjectMapper(), null);

    private ExecutionBenchmarkResultRegistry registry;
    private ProjectId projectId;
    private ProjectId otherProjectId;

    private static BenchmarkMeasurement measurement(String id) {
        return new BenchmarkMeasurement(id, "table1", "Main", "Table", true, null, 1, 10, 3_000_000_000L, List.of());
    }

    private static List<String> idsOf(List<BenchmarkMeasurement> measurements) {
        return measurements.stream().map(BenchmarkMeasurement::id).toList();
    }

    @BeforeEach
    void setUp() {
        registry = new ExecutionBenchmarkResultRegistry();
        projectId = ProjectIds.of("design", "TestProject");
        otherProjectId = ProjectIds.of("design", "OtherProject");
    }

    @Test
    void collect_nothingTaken() {
        assertTrue(registry.collect(projectId).isEmpty());
    }

    @Test
    void collect_takesCompletedMeasurementsOnce() {
        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m1"))), FORMAT);

        assertIterableEquals(List.of("m1"), idsOf(registry.collect(projectId)));
        assertIterableEquals(List.of("m1"), idsOf(registry.collect(projectId)));
    }

    @Test
    void collect_newestFirst() {
        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m1"))), FORMAT);
        registry.collect(projectId);
        registry.setTask(projectId,
                CompletableFuture.completedFuture(List.of(measurement("m2"), measurement("m3"))),
                FORMAT);

        assertIterableEquals(List.of("m2", "m3", "m1"), idsOf(registry.collect(projectId)));
    }

    @Test
    void collect_runningBenchmarkAddsNothing() {
        registry.setTask(projectId, new CompletableFuture<>(), FORMAT);

        assertTrue(registry.collect(projectId).isEmpty());
    }

    @Test
    void collect_failedBenchmarkSaysWhy() {
        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m1"))), FORMAT);
        registry.collect(projectId);
        registry.setTask(projectId, CompletableFuture.failedFuture(new IllegalStateException("boom")), FORMAT);

        // A benchmark that could not be taken is not one that measured nothing: read, it says what went
        // wrong rather than answering with the rows of the benchmark before it.
        var failure = assertThrows(RuntimeException.class, () -> registry.collect(projectId));
        assertTrue(failure.getMessage().contains("boom"), failure.getMessage());

        // Read again, the measurements that were taken are there.
        assertIterableEquals(List.of("m1"), idsOf(registry.collect(projectId)));
    }

    @Test
    void setTask_keepsWhatTheBenchmarkBeforeItMeasured() {
        // The window was closed before the measurement was read; the next benchmark must not take it away.
        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m1"))), FORMAT);

        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m2"))), FORMAT);

        assertIterableEquals(List.of("m2", "m1"), idsOf(registry.collect(projectId)));
    }

    @Test
    void collect_cancelledBenchmarkAddsNothing() {
        var task = new CompletableFuture<List<BenchmarkMeasurement>>();
        registry.setTask(projectId, task, FORMAT);
        task.cancel(true);

        assertTrue(registry.collect(projectId).isEmpty());
    }

    @Test
    void drop_keepsTheMeasurementsTakenBefore() {
        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m1"))), FORMAT);
        var running = new CompletableFuture<List<BenchmarkMeasurement>>();
        registry.setTask(projectId, running, FORMAT);

        registry.dropping(running).run();

        assertTrue(running.isCancelled());
        assertFalse(registry.isOutdated(projectId));
        var kept = registry.getBenchmarks(projectId).taken();
        assertNotNull(kept);
        assertIterableEquals(List.of("m1"), idsOf(kept.result()));
        assertSame(FORMAT, kept.format());
        assertNull(registry.getBenchmarks(otherProjectId).taken());
    }

    @Test
    void getBenchmarks_tellsWhereTheBenchmarkOfTheProjectStands() {
        var running = new CompletableFuture<List<BenchmarkMeasurement>>();
        registry.setTask(projectId, running, FORMAT);
        assertEquals(new ExecutionBenchmarkResultRegistry.Benchmarks(true, null), registry.getBenchmarks(projectId));

        running.complete(List.of(measurement("m1")));
        assertFalse(registry.getBenchmarks(projectId).running());
        assertNotNull(registry.getBenchmarks(projectId).taken());

        registry.setTask(otherProjectId, new CompletableFuture<>(), FORMAT);
        assertThrows(GoneException.class, () -> registry.getBenchmarks(projectId), "never an empty list");
    }

    @Test
    void drop_tellsAProjectWithoutMeasurementsWhyItHasNone() {
        var running = new CompletableFuture<List<BenchmarkMeasurement>>();
        registry.setTask(projectId, running, FORMAT);

        registry.dropping(running).run();

        assertTrue(running.isCancelled());
        assertTrue(registry.isOutdated(projectId));
    }

    @Test
    void setTask_anotherProjectStartsANewList() {
        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m1"))), FORMAT);
        registry.collect(projectId);

        registry.setTask(otherProjectId, CompletableFuture.completedFuture(List.of(measurement("m2"))), FORMAT);

        assertIterableEquals(List.of("m2"), idsOf(registry.collect(otherProjectId)));
    }

    @Test
    void collect_anotherProjectHasNoMeasurementsOfItsOwn() {
        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m1"))), FORMAT);

        assertTrue(registry.collect(otherProjectId).isEmpty());
        // The benchmark of the measured project is still there to be read.
        assertIterableEquals(List.of("m1"), idsOf(registry.collect(projectId)));
    }

    @Test
    void forget_forgetsNamedMeasurements() {
        registry.setTask(projectId,
                CompletableFuture.completedFuture(List.of(measurement("m1"), measurement("m2"))),
                FORMAT);
        registry.collect(projectId);

        registry.forget(projectId, List.of("m1"));

        assertIterableEquals(List.of("m2"), idsOf(registry.collect(projectId)));
    }

    @Test
    void forget_withoutIdentifiersForgetsEveryMeasurementOfTheProject() {
        registry.setTask(projectId,
                CompletableFuture.completedFuture(List.of(measurement("m1"), measurement("m2"))),
                FORMAT);
        registry.collect(projectId);

        registry.forget(projectId, List.of());

        assertTrue(registry.collect(projectId).isEmpty());
    }

    @Test
    void forget_leavesTheMeasurementsOfAnotherProjectAlone() {
        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m1"))), FORMAT);
        registry.collect(projectId);

        registry.forget(otherProjectId, List.of());

        assertIterableEquals(List.of("m1"), idsOf(registry.collect(projectId)));
    }

    @Test
    void clear_forgetsEveryMeasurementAndCancelsTheBenchmark() {
        registry.setTask(projectId, CompletableFuture.completedFuture(List.of(measurement("m1"))), FORMAT);
        registry.collect(projectId);
        var running = new CompletableFuture<List<BenchmarkMeasurement>>();
        registry.setTask(projectId, running, FORMAT);

        registry.clear();

        assertTrue(running.isCancelled());
        assertFalse(registry.hasTask(projectId));
        assertEquals(List.of(), registry.collect(projectId));
    }
}
