package org.openl.studio.projects.service.trace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.HashSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import org.openl.rules.testmethod.ParameterWithValueDeclaration;
import org.openl.rules.ui.WorkspaceResetEvent;

/**
 * The parameters of a trace a client reads later by their ids.
 */
class TraceParameterRegistryTest {

    private final TraceParameterRegistry registry = new TraceParameterRegistry();

    private static ParameterWithValueDeclaration parameter(String name) {
        return new ParameterWithValueDeclaration(name, name + "-value");
    }

    @Test
    void readsAParameterByItsId() {
        var first = parameter("a");
        var second = parameter("b");

        var firstId = registry.register(first);
        var secondId = registry.register(second);

        assertSame(first, registry.get(firstId));
        assertSame(second, registry.get(secondId));
        assertNull(registry.get(secondId + 1));
    }

    @Test
    void neverGivesAnIdOfAClearedParameterToANewOne() {
        var stale = registry.register(parameter("old"));

        registry.clear();
        var fresh = registry.register(parameter("new"));

        assertNull(registry.get(stale));
        assertEquals(stale + 1, fresh);
    }

    @Test
    void forgetsTheParametersWhenTheWorkspaceIsReset() {
        var id = registry.register(parameter("a"));

        registry.onWorkspaceReset(new WorkspaceResetEvent(this, null));

        assertNull(registry.get(id));
    }

    @Test
    void givesEachOfConcurrentRegistrationsAnIdOfItsOwn() {
        var ids = ConcurrentHashMap.<Integer>newKeySet();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            IntStream.range(0, 1000)
                    .forEach(i -> executor.submit(() -> ids.add(registry.register(parameter("p" + i)))));
        }

        assertEquals(1000, ids.size());
        var names = new HashSet<String>();
        ids.forEach(id -> names.add(registry.get(id).getName()));
        assertEquals(1000, names.size());
    }
}
